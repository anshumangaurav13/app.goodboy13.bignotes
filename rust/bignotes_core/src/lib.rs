pub mod binary_format;
pub mod bvh;
pub mod clusterer;
pub mod dabs;
pub mod eraser;
pub mod noise;
pub mod rdp;
pub mod shape;
pub mod spatial;
pub mod spline;
pub mod stabilizer;
pub mod tessellator;

use jni::objects::{JByteArray, JByteBuffer, JClass, JFloatArray, JIntArray, JLongArray};
use jni::sys::{
    jboolean, jbyteArray, jfloat, jfloatArray, jint, jintArray, jlong, JNI_FALSE, JNI_TRUE,
};
use jni::JNIEnv;

use crate::binary_format::{compress_strokes_v6, decompress_strokes_block};
use crate::bvh::NativeBvh;
use crate::clusterer::cluster_stroke_bounds;
use crate::eraser::{clip_stroke_by_circle, does_stroke_intersect_circle, ERASER_FLOATS_PER_POINT};
use crate::noise::{generate_multiscale_rg_into, generate_raw_noise_into, TEXTURE_SIZE};
use crate::rdp::rdp_simplify_indices;
use crate::shape::recognize_shape;
use crate::spatial::filter_strokes_in_polygon;
use crate::spline::StrokePoint;
use crate::stabilizer::{
    stabilizer_finish, stabilizer_start, stabilizer_update, OUTPUT_POINT_FLOATS, STATE_FLOATS,
};
use crate::tessellator::{
    tessellate_raw_segments_in_rect_into, tessellate_raw_segments_into, tessellate_stroke,
    RAW_SEGMENT_STRIDE,
};

#[no_mangle]
pub extern "system" fn Java_app_goodboy13_bignotes_core_geometry_NativeStrokeTessellator_nativeTessellateStroke(
    env: JNIEnv,
    _class: JClass,
    points_array: JFloatArray,
    point_count: jint,
    base_width: jfloat,
    color_rgb: jlong,
    is_ink: jboolean,
    is_highlighter: jboolean,
    quad_margin_ratio: jfloat,
) -> jfloatArray {
    if point_count <= 0 || points_array.is_null() {
        return std::ptr::null_mut();
    }

    let required_floats = (point_count as usize) * 6;
    let mut raw_points = vec![0.0f32; required_floats];

    if env
        .get_float_array_region(&points_array, 0, &mut raw_points)
        .is_err()
    {
        return std::ptr::null_mut();
    }

    let mut points = Vec::with_capacity(point_count as usize);
    for chunk in raw_points.chunks_exact(6) {
        points.push(StrokePoint::with_dynamics(
            chunk[0], chunk[1], chunk[2], 0, chunk[3], chunk[4], chunk[5],
        ));
    }

    let is_ink_bool = is_ink == JNI_TRUE;
    let is_hl_bool = is_highlighter == JNI_TRUE;

    let output_floats = tessellate_stroke(
        &points,
        base_width,
        color_rgb,
        is_ink_bool,
        is_hl_bool,
        quad_margin_ratio,
    );

    if output_floats.is_empty() {
        return std::ptr::null_mut();
    }

    let result_array = match env.new_float_array(output_floats.len() as jint) {
        Ok(arr) => arr,
        Err(_) => return std::ptr::null_mut(),
    };

    if env
        .set_float_array_region(&result_array, 0, &output_floats)
        .is_err()
    {
        return std::ptr::null_mut();
    }

    result_array.into_raw()
}

#[no_mangle]
pub extern "system" fn Java_app_goodboy13_bignotes_core_geometry_NativeStrokeTessellator_nativeTessellateRawSegments(
    env: JNIEnv,
    _class: JClass,
    raw_segments_array: JFloatArray,
    segment_count: jint,
    base_width: jfloat,
    color_rgb: jlong,
    is_ink: jboolean,
    is_highlighter: jboolean,
    quad_margin_ratio: jfloat,
    out_direct_buffer: JByteBuffer,
) -> jint {
    if segment_count <= 0 || raw_segments_array.is_null() || out_direct_buffer.is_null() {
        return 0;
    }
    let seg_count = segment_count as usize;
    let mut raw_segments = vec![0.0f32; seg_count * RAW_SEGMENT_STRIDE];
    if env
        .get_float_array_region(&raw_segments_array, 0, &mut raw_segments)
        .is_err()
    {
        return 0;
    }

    let buf_ptr = match env.get_direct_buffer_address(&out_direct_buffer) {
        Ok(ptr) => ptr,
        Err(_) => return 0,
    };
    let buf_bytes = match env.get_direct_buffer_capacity(&out_direct_buffer) {
        Ok(cap) => cap,
        Err(_) => return 0,
    };
    if buf_ptr.is_null() || (buf_ptr as usize) % std::mem::align_of::<f32>() != 0 {
        return 0;
    }

    let out_floats = unsafe { std::slice::from_raw_parts_mut(buf_ptr as *mut f32, buf_bytes / 4) };
    tessellate_raw_segments_into(
        &raw_segments,
        seg_count,
        base_width,
        color_rgb,
        is_ink == JNI_TRUE,
        is_highlighter == JNI_TRUE,
        quad_margin_ratio,
        out_floats,
    ) as jint
}

#[no_mangle]
pub extern "system" fn Java_app_goodboy13_bignotes_core_geometry_NativeStrokeTessellator_nativeTessellateRawSegmentsInRect(
    env: JNIEnv,
    _class: JClass,
    raw_segments_array: JFloatArray,
    segment_count: jint,
    rect_min_x: jfloat,
    rect_min_y: jfloat,
    rect_max_x: jfloat,
    rect_max_y: jfloat,
    base_width: jfloat,
    color_rgb: jlong,
    is_ink: jboolean,
    is_highlighter: jboolean,
    quad_margin_ratio: jfloat,
    out_direct_buffer: JByteBuffer,
) -> jint {
    if segment_count <= 0 || raw_segments_array.is_null() || out_direct_buffer.is_null() {
        return 0;
    }
    let seg_count = segment_count as usize;
    let mut raw_segments = vec![0.0f32; seg_count * RAW_SEGMENT_STRIDE];
    if env
        .get_float_array_region(&raw_segments_array, 0, &mut raw_segments)
        .is_err()
    {
        return 0;
    }

    let buf_ptr = match env.get_direct_buffer_address(&out_direct_buffer) {
        Ok(ptr) => ptr,
        Err(_) => return 0,
    };
    let buf_bytes = match env.get_direct_buffer_capacity(&out_direct_buffer) {
        Ok(cap) => cap,
        Err(_) => return 0,
    };
    if buf_ptr.is_null() || (buf_ptr as usize) % std::mem::align_of::<f32>() != 0 {
        return 0;
    }

    let out_floats = unsafe { std::slice::from_raw_parts_mut(buf_ptr as *mut f32, buf_bytes / 4) };
    tessellate_raw_segments_in_rect_into(
        &raw_segments,
        seg_count,
        rect_min_x,
        rect_min_y,
        rect_max_x,
        rect_max_y,
        base_width,
        color_rgb,
        is_ink == JNI_TRUE,
        is_highlighter == JNI_TRUE,
        quad_margin_ratio,
        out_floats,
    ) as jint
}

#[no_mangle]
pub extern "system" fn Java_app_goodboy13_bignotes_core_geometry_NativeStrokeTessellator_nativeDoesStrokeIntersectCircle(
    env: JNIEnv,
    _class: JClass,
    points_xy: JFloatArray,
    point_count: jint,
    cx: jfloat,
    cy: jfloat,
    radius: jfloat,
    base_width: jfloat,
) -> jboolean {
    if point_count <= 0 || points_xy.is_null() {
        return JNI_FALSE;
    }
    let count = point_count as usize;
    let mut coords = vec![0.0f32; count * 2];
    if env.get_float_array_region(&points_xy, 0, &mut coords).is_err() {
        return JNI_FALSE;
    }
    if does_stroke_intersect_circle(&coords, count, cx, cy, radius, base_width) {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

#[no_mangle]
pub extern "system" fn Java_app_goodboy13_bignotes_core_geometry_NativeStrokeTessellator_nativeClipStrokeByCircle(
    env: JNIEnv,
    _class: JClass,
    packed_points: JFloatArray,
    point_count: jint,
    cx: jfloat,
    cy: jfloat,
    radius: jfloat,
) -> jfloatArray {
    if point_count <= 0 || packed_points.is_null() {
        return std::ptr::null_mut();
    }
    let count = point_count as usize;
    let mut input = vec![0.0f32; count * ERASER_FLOATS_PER_POINT];
    if env.get_float_array_region(&packed_points, 0, &mut input).is_err() {
        return std::ptr::null_mut();
    }
    let output = match clip_stroke_by_circle(&input, count, cx, cy, radius) {
        Some(v) => v,
        None => return std::ptr::null_mut(),
    };
    let result_array = match env.new_float_array(output.len() as jint) {
        Ok(arr) => arr,
        Err(_) => return std::ptr::null_mut(),
    };
    if env.set_float_array_region(&result_array, 0, &output).is_err() {
        return std::ptr::null_mut();
    }
    result_array.into_raw()
}

#[no_mangle]
pub extern "system" fn Java_app_goodboy13_bignotes_core_geometry_NativeStrokeTessellator_nativeClusterStrokeBounds(
    env: JNIEnv,
    _class: JClass,
    min_x: JFloatArray,
    min_y: JFloatArray,
    max_x: JFloatArray,
    max_y: JFloatArray,
    count: jint,
) -> jintArray {
    if count <= 0 || min_x.is_null() || min_y.is_null() || max_x.is_null() || max_y.is_null() {
        return std::ptr::null_mut();
    }
    let n = count as usize;
    let mut vx0 = vec![0.0f32; n];
    let mut vy0 = vec![0.0f32; n];
    let mut vx1 = vec![0.0f32; n];
    let mut vy1 = vec![0.0f32; n];
    if env.get_float_array_region(&min_x, 0, &mut vx0).is_err()
        || env.get_float_array_region(&min_y, 0, &mut vy0).is_err()
        || env.get_float_array_region(&max_x, 0, &mut vx1).is_err()
        || env.get_float_array_region(&max_y, 0, &mut vy1).is_err()
    {
        return std::ptr::null_mut();
    }
    let roots = cluster_stroke_bounds(&vx0, &vy0, &vx1, &vy1);
    let result_array = match env.new_int_array(roots.len() as jint) {
        Ok(arr) => arr,
        Err(_) => return std::ptr::null_mut(),
    };
    if env.set_int_array_region(&result_array, 0, &roots).is_err() {
        return std::ptr::null_mut();
    }
    result_array.into_raw()
}

#[no_mangle]
pub extern "system" fn Java_app_goodboy13_bignotes_core_geometry_NativeStrokeTessellator_nativeFilterStrokesInPolygon(
    env: JNIEnv,
    _class: JClass,
    poly_xy: JFloatArray,
    poly_vertex_count: jint,
    probes: JFloatArray,
    candidate_count: jint,
) -> jintArray {
    if poly_vertex_count < 3 || candidate_count <= 0 || poly_xy.is_null() || probes.is_null() {
        return std::ptr::null_mut();
    }
    let vc = poly_vertex_count as usize;
    let cc = candidate_count as usize;
    let mut vpoly = vec![0.0f32; vc * 2];
    let mut vprobes = vec![0.0f32; cc * 8];
    if env.get_float_array_region(&poly_xy, 0, &mut vpoly).is_err()
        || env.get_float_array_region(&probes, 0, &mut vprobes).is_err()
    {
        return std::ptr::null_mut();
    }
    let hits = filter_strokes_in_polygon(&vpoly, &vprobes, cc);
    let result_array = match env.new_int_array(hits.len() as jint) {
        Ok(arr) => arr,
        Err(_) => return std::ptr::null_mut(),
    };
    if !hits.is_empty() && env.set_int_array_region(&result_array, 0, &hits).is_err() {
        return std::ptr::null_mut();
    }
    result_array.into_raw()
}

#[no_mangle]
pub extern "system" fn Java_app_goodboy13_bignotes_core_geometry_NativeStrokeTessellator_nativeGeneratePaperNoise(
    env: JNIEnv,
    _class: JClass,
    out_direct_buffer: JByteBuffer,
    is_multi_scale_rg: jboolean,
) -> jboolean {
    if out_direct_buffer.is_null() {
        return JNI_FALSE;
    }
    let buf_ptr = match env.get_direct_buffer_address(&out_direct_buffer) {
        Ok(ptr) => ptr,
        Err(_) => return JNI_FALSE,
    };
    let buf_bytes = match env.get_direct_buffer_capacity(&out_direct_buffer) {
        Ok(cap) => cap,
        Err(_) => return JNI_FALSE,
    };
    if buf_ptr.is_null() {
        return JNI_FALSE;
    }
    let out_slice = unsafe { std::slice::from_raw_parts_mut(buf_ptr, buf_bytes) };
    let ok = if is_multi_scale_rg == JNI_TRUE {
        generate_multiscale_rg_into(out_slice)
    } else {
        generate_raw_noise_into(out_slice)
    };
    if ok { JNI_TRUE } else { JNI_FALSE }
}

#[no_mangle]
pub extern "system" fn Java_app_goodboy13_bignotes_core_geometry_NativeStrokeTessellator_nativeGeneratePaperNoiseBytes(
    env: JNIEnv,
    _class: JClass,
    is_multi_scale_rg: jboolean,
) -> jbyteArray {
    let pixel_count = TEXTURE_SIZE * TEXTURE_SIZE;
    let mut out = if is_multi_scale_rg == JNI_TRUE {
        vec![0u8; pixel_count * 2]
    } else {
        vec![0u8; pixel_count]
    };
    let ok = if is_multi_scale_rg == JNI_TRUE {
        generate_multiscale_rg_into(&mut out)
    } else {
        generate_raw_noise_into(&mut out)
    };
    if !ok {
        return std::ptr::null_mut();
    }
    match env.byte_array_from_slice(&out) {
        Ok(arr) => arr.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}

#[no_mangle]
pub extern "system" fn Java_app_goodboy13_bignotes_core_geometry_NativeStrokeTessellator_nativeRdpSimplify(
    env: JNIEnv,
    _class: JClass,
    xy_array: JFloatArray,
    point_count: jint,
    epsilon: jfloat,
) -> jintArray {
    if point_count <= 0 || xy_array.is_null() {
        return std::ptr::null_mut();
    }
    let count = point_count as usize;
    let mut coords = vec![0.0f32; count * 2];
    if env.get_float_array_region(&xy_array, 0, &mut coords).is_err() {
        return std::ptr::null_mut();
    }
    let kept: Vec<i32> = rdp_simplify_indices(&coords, epsilon)
        .into_iter()
        .map(|i| i as i32)
        .collect();
    let result_array = match env.new_int_array(kept.len() as jint) {
        Ok(arr) => arr,
        Err(_) => return std::ptr::null_mut(),
    };
    if !kept.is_empty() && env.set_int_array_region(&result_array, 0, &kept).is_err() {
        return std::ptr::null_mut();
    }
    result_array.into_raw()
}

#[no_mangle]
pub extern "system" fn Java_app_goodboy13_bignotes_core_geometry_NativeStrokeTessellator_nativeRecognizeShape(
    env: JNIEnv,
    _class: JClass,
    xy_array: JFloatArray,
    point_count: jint,
) -> jfloatArray {
    if point_count < 6 || xy_array.is_null() {
        return std::ptr::null_mut();
    }
    let count = point_count as usize;
    let mut coords = vec![0.0f32; count * 2];
    if env.get_float_array_region(&xy_array, 0, &mut coords).is_err() {
        return std::ptr::null_mut();
    }
    let encoded = match recognize_shape(&coords) {
        Some(v) => v,
        None => return std::ptr::null_mut(),
    };
    let result_array = match env.new_float_array(encoded.len() as jint) {
        Ok(arr) => arr,
        Err(_) => return std::ptr::null_mut(),
    };
    if env.set_float_array_region(&result_array, 0, &encoded).is_err() {
        return std::ptr::null_mut();
    }
    result_array.into_raw()
}

#[no_mangle]
pub extern "system" fn Java_app_goodboy13_bignotes_core_geometry_NativeStrokeTessellator_nativeStabilizerStart(
    env: JNIEnv,
    _class: JClass,
    fstate: JFloatArray,
    lstate: JLongArray,
    x: jfloat,
    y: jfloat,
    pressure: jfloat,
    time_nanos: jlong,
    tilt: jfloat,
    orientation: jfloat,
    speed: jfloat,
    out_pt: JFloatArray,
) -> jboolean {
    if fstate.is_null() || lstate.is_null() || out_pt.is_null() {
        return JNI_FALSE;
    }
    let mut fs = [0.0f32; STATE_FLOATS];
    let mut ls = [0i64; 1];
    let mut opt = [0.0f32; OUTPUT_POINT_FLOATS];
    if !stabilizer_start(
        &mut fs,
        &mut ls,
        x,
        y,
        pressure,
        time_nanos,
        tilt,
        orientation,
        speed,
        &mut opt,
    ) {
        return JNI_FALSE;
    }
    if env.set_float_array_region(&fstate, 0, &fs).is_err()
        || env.set_long_array_region(&lstate, 0, &ls).is_err()
        || env.set_float_array_region(&out_pt, 0, &opt).is_err()
    {
        return JNI_FALSE;
    }
    JNI_TRUE
}

#[no_mangle]
pub extern "system" fn Java_app_goodboy13_bignotes_core_geometry_NativeStrokeTessellator_nativeStabilizerUpdate(
    env: JNIEnv,
    _class: JClass,
    fstate: JFloatArray,
    lstate: JLongArray,
    enabled: jboolean,
    level: jfloat,
    raw_x: jfloat,
    raw_y: jfloat,
    raw_pressure: jfloat,
    time_nanos: jlong,
    raw_tilt: jfloat,
    raw_orientation: jfloat,
    raw_speed: jfloat,
    out_pt: JFloatArray,
) -> jboolean {
    if fstate.is_null() || lstate.is_null() || out_pt.is_null() {
        return JNI_FALSE;
    }
    let mut fs = [0.0f32; STATE_FLOATS];
    let mut ls = [0i64; 1];
    let mut opt = [0.0f32; OUTPUT_POINT_FLOATS];
    if env.get_float_array_region(&fstate, 0, &mut fs).is_err()
        || env.get_long_array_region(&lstate, 0, &mut ls).is_err()
    {
        return JNI_FALSE;
    }
    if !stabilizer_update(
        &mut fs,
        &mut ls,
        enabled == JNI_TRUE,
        level,
        raw_x,
        raw_y,
        raw_pressure,
        time_nanos,
        raw_tilt,
        raw_orientation,
        raw_speed,
        &mut opt,
    ) {
        return JNI_FALSE;
    }
    if env.set_float_array_region(&fstate, 0, &fs).is_err()
        || env.set_long_array_region(&lstate, 0, &ls).is_err()
        || env.set_float_array_region(&out_pt, 0, &opt).is_err()
    {
        return JNI_FALSE;
    }
    JNI_TRUE
}

#[no_mangle]
pub extern "system" fn Java_app_goodboy13_bignotes_core_geometry_NativeStrokeTessellator_nativeStabilizerFinish(
    env: JNIEnv,
    _class: JClass,
    fstate: JFloatArray,
    lstate: JLongArray,
    enabled: jboolean,
    level: jfloat,
    raw_x: jfloat,
    raw_y: jfloat,
    raw_pressure: jfloat,
    time_nanos: jlong,
    raw_tilt: jfloat,
    raw_orientation: jfloat,
    raw_speed: jfloat,
    out_pts: JFloatArray,
    out_nanos: JLongArray,
) -> jint {
    if fstate.is_null() || lstate.is_null() || out_pts.is_null() || out_nanos.is_null() {
        return 0;
    }
    let mut fs = [0.0f32; STATE_FLOATS];
    let mut ls = [0i64; 1];
    let mut opts = [0.0f32; OUTPUT_POINT_FLOATS * 4];
    let mut onanos = [0i64; 4];
    if env.get_float_array_region(&fstate, 0, &mut fs).is_err()
        || env.get_long_array_region(&lstate, 0, &mut ls).is_err()
    {
        return 0;
    }
    let count = stabilizer_finish(
        &mut fs,
        &mut ls,
        enabled == JNI_TRUE,
        level,
        raw_x,
        raw_y,
        raw_pressure,
        time_nanos,
        raw_tilt,
        raw_orientation,
        raw_speed,
        &mut opts,
        &mut onanos,
    );
    if env.set_float_array_region(&fstate, 0, &fs).is_err()
        || env.set_long_array_region(&lstate, 0, &ls).is_err()
        || (count > 0 && env.set_float_array_region(&out_pts, 0, &opts[..count * OUTPUT_POINT_FLOATS]).is_err())
        || (count > 0 && env.set_long_array_region(&out_nanos, 0, &onanos[..count]).is_err())
    {
        return 0;
    }
    count as jint
}

#[no_mangle]
pub extern "system" fn Java_app_goodboy13_bignotes_core_geometry_NativeStrokeTessellator_nativeBvhCreate(
    _env: JNIEnv,
    _class: JClass,
    initial_capacity: jint,
) -> jlong {
    let bvh = Box::new(NativeBvh::new(initial_capacity.max(64) as usize));
    Box::into_raw(bvh) as jlong
}

#[no_mangle]
pub extern "system" fn Java_app_goodboy13_bignotes_core_geometry_NativeStrokeTessellator_nativeBvhDestroy(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
) {
    if handle != 0 {
        unsafe {
            drop(Box::from_raw(handle as *mut NativeBvh));
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_app_goodboy13_bignotes_core_geometry_NativeStrokeTessellator_nativeBvhClear(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
) {
    if handle == 0 {
        return;
    }
    let bvh = unsafe { &mut *(handle as *mut NativeBvh) };
    bvh.clear();
}

#[no_mangle]
pub extern "system" fn Java_app_goodboy13_bignotes_core_geometry_NativeStrokeTessellator_nativeBvhInsert(
    env: JNIEnv,
    _class: JClass,
    handle: jlong,
    slot_id: jint,
    min_x: jfloat,
    min_y: jfloat,
    max_x: jfloat,
    max_y: jfloat,
    probe8: JFloatArray,
) {
    if handle == 0 || probe8.is_null() {
        return;
    }
    let mut p = [0.0f32; 8];
    if env.get_float_array_region(&probe8, 0, &mut p).is_err() {
        return;
    }
    let bvh = unsafe { &mut *(handle as *mut NativeBvh) };
    bvh.insert(slot_id, min_x, min_y, max_x, max_y, &p);
}

#[no_mangle]
pub extern "system" fn Java_app_goodboy13_bignotes_core_geometry_NativeStrokeTessellator_nativeBvhRemove(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
    slot_id: jint,
) {
    if handle == 0 {
        return;
    }
    let bvh = unsafe { &mut *(handle as *mut NativeBvh) };
    bvh.remove(slot_id);
}

#[no_mangle]
pub extern "system" fn Java_app_goodboy13_bignotes_core_geometry_NativeStrokeTessellator_nativeBvhRebuild(
    env: JNIEnv,
    _class: JClass,
    handle: jlong,
    slot_ids: JIntArray,
    bounds: JFloatArray,
    probes: JFloatArray,
    count: jint,
) {
    if handle == 0 || count <= 0 || slot_ids.is_null() || bounds.is_null() || probes.is_null() {
        if handle != 0 && count <= 0 {
            let bvh = unsafe { &mut *(handle as *mut NativeBvh) };
            bvh.clear();
        }
        return;
    }
    let n = count as usize;
    let mut ids = vec![0i32; n];
    let mut bnd = vec![0.0f32; n * 4];
    let mut prb = vec![0.0f32; n * 8];
    if env.get_int_array_region(&slot_ids, 0, &mut ids).is_err()
        || env.get_float_array_region(&bounds, 0, &mut bnd).is_err()
        || env.get_float_array_region(&probes, 0, &mut prb).is_err()
    {
        return;
    }
    let bvh = unsafe { &mut *(handle as *mut NativeBvh) };
    bvh.rebuild(&ids, &bnd, &prb);
}

#[no_mangle]
pub extern "system" fn Java_app_goodboy13_bignotes_core_geometry_NativeStrokeTessellator_nativeBvhQueryCircle(
    env: JNIEnv,
    _class: JClass,
    handle: jlong,
    cx: jfloat,
    cy: jfloat,
    radius: jfloat,
) -> jintArray {
    if handle == 0 {
        return std::ptr::null_mut();
    }
    let bvh = unsafe { &*(handle as *const NativeBvh) };
    let hits = bvh.query_circle(cx, cy, radius);
    let result_array = match env.new_int_array(hits.len() as jint) {
        Ok(arr) => arr,
        Err(_) => return std::ptr::null_mut(),
    };
    if !hits.is_empty() && env.set_int_array_region(&result_array, 0, &hits).is_err() {
        return std::ptr::null_mut();
    }
    result_array.into_raw()
}

#[no_mangle]
pub extern "system" fn Java_app_goodboy13_bignotes_core_geometry_NativeStrokeTessellator_nativeBvhQueryRect(
    env: JNIEnv,
    _class: JClass,
    handle: jlong,
    min_x: jfloat,
    min_y: jfloat,
    max_x: jfloat,
    max_y: jfloat,
) -> jintArray {
    if handle == 0 {
        return std::ptr::null_mut();
    }
    let bvh = unsafe { &*(handle as *const NativeBvh) };
    let hits = bvh.query_rect(min_x, min_y, max_x, max_y);
    let result_array = match env.new_int_array(hits.len() as jint) {
        Ok(arr) => arr,
        Err(_) => return std::ptr::null_mut(),
    };
    if !hits.is_empty() && env.set_int_array_region(&result_array, 0, &hits).is_err() {
        return std::ptr::null_mut();
    }
    result_array.into_raw()
}

#[no_mangle]
pub extern "system" fn Java_app_goodboy13_bignotes_core_geometry_NativeStrokeTessellator_nativeBvhQueryPolygon(
    env: JNIEnv,
    _class: JClass,
    handle: jlong,
    poly_xy: JFloatArray,
    vert_count: jint,
) -> jintArray {
    if handle == 0 || vert_count < 3 || poly_xy.is_null() {
        return std::ptr::null_mut();
    }
    let vc = vert_count as usize;
    let mut coords = vec![0.0f32; vc * 2];
    if env.get_float_array_region(&poly_xy, 0, &mut coords).is_err() {
        return std::ptr::null_mut();
    }
    let bvh = unsafe { &*(handle as *const NativeBvh) };
    let hits = bvh.query_polygon(&coords);
    let result_array = match env.new_int_array(hits.len() as jint) {
        Ok(arr) => arr,
        Err(_) => return std::ptr::null_mut(),
    };
    if !hits.is_empty() && env.set_int_array_region(&result_array, 0, &hits).is_err() {
        return std::ptr::null_mut();
    }
    result_array.into_raw()
}

#[no_mangle]
pub extern "system" fn Java_app_goodboy13_bignotes_core_geometry_NativeStrokeTessellator_nativeCompressStrokesV6(
    env: JNIEnv,
    _class: JClass,
    stroke_count: jint,
    id_utf8: JByteArray,
    id_lens: JIntArray,
    meta_ints: JIntArray,
    base_widths: JFloatArray,
    color_rgbs: JLongArray,
    point_floats: JFloatArray,
    point_times: JLongArray,
) -> jbyteArray {
    if stroke_count < 0
        || id_utf8.is_null()
        || id_lens.is_null()
        || meta_ints.is_null()
        || base_widths.is_null()
        || color_rgbs.is_null()
        || point_floats.is_null()
        || point_times.is_null()
    {
        return std::ptr::null_mut();
    }

    let sc = stroke_count as usize;
    let id_bytes = match env.convert_byte_array(&id_utf8) {
        Ok(b) => b,
        Err(_) => return std::ptr::null_mut(),
    };

    let mut lens = vec![0i32; sc];
    let mut meta = vec![0i32; sc * 5];
    let mut widths = vec![0.0f32; sc];
    let mut colors = vec![0i64; sc];
    if sc > 0
        && (env.get_int_array_region(&id_lens, 0, &mut lens).is_err()
            || env.get_int_array_region(&meta_ints, 0, &mut meta).is_err()
            || env.get_float_array_region(&base_widths, 0, &mut widths).is_err()
            || env.get_long_array_region(&color_rgbs, 0, &mut colors).is_err())
    {
        return std::ptr::null_mut();
    }

    let total_pts: usize = meta.chunks_exact(5).map(|c| c[4].max(0) as usize).sum();
    let mut pfloats = vec![0.0f32; total_pts * 6];
    let mut ptimes = vec![0i64; total_pts];
    if total_pts > 0
        && (env.get_float_array_region(&point_floats, 0, &mut pfloats).is_err()
            || env.get_long_array_region(&point_times, 0, &mut ptimes).is_err())
    {
        return std::ptr::null_mut();
    }

    let compressed = match compress_strokes_v6(
        sc,
        &id_bytes,
        &lens,
        &meta,
        &widths,
        &colors,
        &pfloats,
        &ptimes,
    ) {
        Some(c) => c,
        None => return std::ptr::null_mut(),
    };

    match env.byte_array_from_slice(&compressed) {
        Ok(arr) => arr.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}

#[no_mangle]
pub extern "system" fn Java_app_goodboy13_bignotes_core_geometry_NativeStrokeTessellator_nativeDecompressStrokesBlock(
    env: JNIEnv,
    _class: JClass,
    compressed: JByteArray,
    version: jint,
) -> jbyteArray {
    if compressed.is_null() || version < 1 || version > 255 {
        return std::ptr::null_mut();
    }
    let bytes = match env.convert_byte_array(&compressed) {
        Ok(b) => b,
        Err(_) => return std::ptr::null_mut(),
    };
    let unpacked = match decompress_strokes_block(&bytes, version as u8) {
        Some(u) => u,
        None => return std::ptr::null_mut(),
    };
    match env.byte_array_from_slice(&unpacked) {
        Ok(arr) => arr.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::spline::CatmullRomSpline;
    use crate::tessellator::{FLOATS_PER_SEGMENT, FLOATS_PER_VERTEX, VERTICES_PER_SEGMENT};

    #[test]
    fn test_empty_stroke() {
        let out = tessellate_stroke(&[], 5.0, 0xFF000000, true, false, 0.25);
        assert!(out.is_empty());
    }

    #[test]
    fn test_single_point_stroke() {
        let pts = vec![StrokePoint::new(10.0, 20.0, 0.5, 0)];
        let out = tessellate_stroke(&pts, 5.0, 0xFF000000, true, false, 0.25);
        // Single point produces 1 capsule dot = 6 vertices * 22 floats = 132 floats
        assert_eq!(out.len(), VERTICES_PER_SEGMENT * FLOATS_PER_VERTEX);
        assert_eq!(out[2], 10.0);
        assert_eq!(out[3], 20.0);
    }

    #[test]
    fn test_two_point_stroke() {
        let pts = vec![
            StrokePoint::new(0.0, 0.0, 0.5, 0),
            StrokePoint::new(10.0, 0.0, 0.5, 0),
        ];
        let out = tessellate_stroke(&pts, 5.0, 0xFF000000, true, false, 0.25);
        assert_eq!(out.len(), FLOATS_PER_SEGMENT);
    }

    #[test]
    fn test_spline_interpolation() {
        let pts = vec![
            StrokePoint::new(0.0, 0.0, 0.5, 0),
            StrokePoint::new(10.0, 10.0, 0.5, 10),
            StrokePoint::new(20.0, 0.0, 0.5, 20),
        ];
        let interpolated = CatmullRomSpline::interpolate(&pts, 2.0);
        assert!(interpolated.len() > pts.len());
    }
}
