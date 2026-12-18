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

use std::collections::HashMap;
use std::sync::atomic::{AtomicI64, Ordering};
use std::sync::{Arc, Mutex, OnceLock};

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

/// Upper bound on element count allocated for any single JNI array transfer.
/// Prevents bogus counts from triggering OOM aborts under `panic = "abort"`.
const MAX_JNI_ELEMENTS: usize = 32 * 1024 * 1024;
const MAX_BVH_CAPACITY: usize = 1_000_000;

static NEXT_BVH_HANDLE: AtomicI64 = AtomicI64::new(1);
static BVH_REGISTRY: OnceLock<Mutex<HashMap<jlong, Arc<Mutex<NativeBvh>>>>> = OnceLock::new();

fn bvh_registry() -> &'static Mutex<HashMap<jlong, Arc<Mutex<NativeBvh>>>> {
    BVH_REGISTRY.get_or_init(|| Mutex::new(HashMap::new()))
}

fn lock_unpoisoned<T>(m: &Mutex<T>) -> std::sync::MutexGuard<'_, T> {
    m.lock().unwrap_or_else(|e| e.into_inner())
}

fn get_bvh_handle(handle: jlong) -> Option<Arc<Mutex<NativeBvh>>> {
    if handle <= 0 {
        return None;
    }
    lock_unpoisoned(bvh_registry()).get(&handle).cloned()
}

#[inline]
fn clear_exc(env: &JNIEnv) {
    let _ = env.exception_clear();
}

#[inline]
fn check_mul(a: usize, b: usize) -> Option<usize> {
    let n = a.checked_mul(b)?;
    if n <= MAX_JNI_ELEMENTS {
        Some(n)
    } else {
        None
    }
}

fn read_f32_array(env: &JNIEnv, arr: &JFloatArray, expected_len: usize) -> Option<Vec<f32>> {
    if arr.is_null() || expected_len > MAX_JNI_ELEMENTS {
        return None;
    }
    let actual_len = match env.get_array_length(arr) {
        Ok(n) if n >= 0 => n as usize,
        _ => {
            clear_exc(env);
            return None;
        }
    };
    if actual_len < expected_len {
        return None;
    }
    let mut buf = vec![0.0f32; expected_len];
    if expected_len > 0 && env.get_float_array_region(arr, 0, &mut buf).is_err() {
        clear_exc(env);
        return None;
    }
    Some(buf)
}

fn read_f32_into_slice(env: &JNIEnv, arr: &JFloatArray, out: &mut [f32]) -> bool {
    if arr.is_null() {
        return false;
    }
    let actual_len = match env.get_array_length(arr) {
        Ok(n) if n >= 0 => n as usize,
        _ => {
            clear_exc(env);
            return false;
        }
    };
    if actual_len < out.len() {
        return false;
    }
    if !out.is_empty() && env.get_float_array_region(arr, 0, out).is_err() {
        clear_exc(env);
        return false;
    }
    true
}

fn write_f32_from_slice(env: &JNIEnv, arr: &JFloatArray, data: &[f32]) -> bool {
    if arr.is_null() {
        return false;
    }
    let actual_len = match env.get_array_length(arr) {
        Ok(n) if n >= 0 => n as usize,
        _ => {
            clear_exc(env);
            return false;
        }
    };
    if actual_len < data.len() {
        return false;
    }
    if !data.is_empty() && env.set_float_array_region(arr, 0, data).is_err() {
        clear_exc(env);
        return false;
    }
    true
}

fn read_i32_array(env: &JNIEnv, arr: &JIntArray, expected_len: usize) -> Option<Vec<i32>> {
    if arr.is_null() || expected_len > MAX_JNI_ELEMENTS {
        return None;
    }
    let actual_len = match env.get_array_length(arr) {
        Ok(n) if n >= 0 => n as usize,
        _ => {
            clear_exc(env);
            return None;
        }
    };
    if actual_len < expected_len {
        return None;
    }
    let mut buf = vec![0i32; expected_len];
    if expected_len > 0 && env.get_int_array_region(arr, 0, &mut buf).is_err() {
        clear_exc(env);
        return None;
    }
    Some(buf)
}

fn read_i64_array(env: &JNIEnv, arr: &JLongArray, expected_len: usize) -> Option<Vec<i64>> {
    if arr.is_null() || expected_len > MAX_JNI_ELEMENTS {
        return None;
    }
    let actual_len = match env.get_array_length(arr) {
        Ok(n) if n >= 0 => n as usize,
        _ => {
            clear_exc(env);
            return None;
        }
    };
    if actual_len < expected_len {
        return None;
    }
    let mut buf = vec![0i64; expected_len];
    if expected_len > 0 && env.get_long_array_region(arr, 0, &mut buf).is_err() {
        clear_exc(env);
        return None;
    }
    Some(buf)
}

fn read_i64_into_slice(env: &JNIEnv, arr: &JLongArray, out: &mut [i64]) -> bool {
    if arr.is_null() {
        return false;
    }
    let actual_len = match env.get_array_length(arr) {
        Ok(n) if n >= 0 => n as usize,
        _ => {
            clear_exc(env);
            return false;
        }
    };
    if actual_len < out.len() {
        return false;
    }
    if !out.is_empty() && env.get_long_array_region(arr, 0, out).is_err() {
        clear_exc(env);
        return false;
    }
    true
}

fn write_i64_from_slice(env: &JNIEnv, arr: &JLongArray, data: &[i64]) -> bool {
    if arr.is_null() {
        return false;
    }
    let actual_len = match env.get_array_length(arr) {
        Ok(n) if n >= 0 => n as usize,
        _ => {
            clear_exc(env);
            return false;
        }
    };
    if actual_len < data.len() {
        return false;
    }
    if !data.is_empty() && env.set_long_array_region(arr, 0, data).is_err() {
        clear_exc(env);
        return false;
    }
    true
}

fn read_byte_array(env: &JNIEnv, arr: &JByteArray, max_len: usize) -> Option<Vec<u8>> {
    if arr.is_null() {
        return None;
    }
    let actual_len = match env.get_array_length(arr) {
        Ok(n) if n >= 0 => n as usize,
        _ => {
            clear_exc(env);
            return None;
        }
    };
    if actual_len > max_len {
        return None;
    }
    match env.convert_byte_array(arr) {
        Ok(b) => Some(b),
        Err(_) => {
            clear_exc(env);
            None
        }
    }
}

fn make_f32_array(env: &JNIEnv, data: &[f32]) -> jfloatArray {
    let len = match i32::try_from(data.len()) {
        Ok(n) => n,
        Err(_) => return std::ptr::null_mut(),
    };
    let result_array = match env.new_float_array(len) {
        Ok(arr) => arr,
        Err(_) => {
            clear_exc(env);
            return std::ptr::null_mut();
        }
    };
    if !data.is_empty() && env.set_float_array_region(&result_array, 0, data).is_err() {
        clear_exc(env);
        return std::ptr::null_mut();
    }
    result_array.into_raw()
}

fn make_i32_array(env: &JNIEnv, data: &[i32]) -> jintArray {
    let len = match i32::try_from(data.len()) {
        Ok(n) => n,
        Err(_) => return std::ptr::null_mut(),
    };
    let result_array = match env.new_int_array(len) {
        Ok(arr) => arr,
        Err(_) => {
            clear_exc(env);
            return std::ptr::null_mut();
        }
    };
    if !data.is_empty() && env.set_int_array_region(&result_array, 0, data).is_err() {
        clear_exc(env);
        return std::ptr::null_mut();
    }
    result_array.into_raw()
}

fn make_byte_array(env: &JNIEnv, data: &[u8]) -> jbyteArray {
    if i32::try_from(data.len()).is_err() {
        return std::ptr::null_mut();
    }
    match env.byte_array_from_slice(data) {
        Ok(arr) => arr.into_raw(),
        Err(_) => {
            clear_exc(env);
            std::ptr::null_mut()
        }
    }
}

fn direct_buffer_parts(env: &JNIEnv, buf: &JByteBuffer) -> Option<(*mut u8, usize)> {
    if buf.is_null() {
        return None;
    }
    let ptr = match env.get_direct_buffer_address(buf) {
        Ok(p) => p,
        Err(_) => {
            clear_exc(env);
            return None;
        }
    };
    let cap = match env.get_direct_buffer_capacity(buf) {
        Ok(c) => c,
        Err(_) => {
            clear_exc(env);
            return None;
        }
    };
    if ptr.is_null() {
        return None;
    }
    Some((ptr, cap))
}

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
    if point_count <= 0 {
        return std::ptr::null_mut();
    }
    let pc = point_count as usize;
    let required_floats = match check_mul(pc, 6) {
        Some(n) => n,
        None => return std::ptr::null_mut(),
    };
    let raw_points = match read_f32_array(&env, &points_array, required_floats) {
        Some(v) => v,
        None => return std::ptr::null_mut(),
    };

    let mut points = Vec::with_capacity(pc);
    for chunk in raw_points.chunks_exact(6) {
        points.push(StrokePoint::with_dynamics(
            chunk[0], chunk[1], chunk[2], 0, chunk[3], chunk[4], chunk[5],
        ));
    }

    let output_floats = tessellate_stroke(
        &points,
        base_width,
        color_rgb,
        is_ink == JNI_TRUE,
        is_highlighter == JNI_TRUE,
        quad_margin_ratio,
    );

    if output_floats.is_empty() {
        return std::ptr::null_mut();
    }

    make_f32_array(&env, &output_floats)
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
    if segment_count <= 0 {
        return 0;
    }
    let seg_count = segment_count as usize;
    let required = match check_mul(seg_count, RAW_SEGMENT_STRIDE) {
        Some(n) => n,
        None => return 0,
    };
    let raw_segments = match read_f32_array(&env, &raw_segments_array, required) {
        Some(v) => v,
        None => return 0,
    };
    let (buf_ptr, buf_bytes) = match direct_buffer_parts(&env, &out_direct_buffer) {
        Some(p) => p,
        None => return 0,
    };
    if (buf_ptr as usize) % std::mem::align_of::<f32>() != 0 {
        return 0;
    }

    let out_floats = unsafe { std::slice::from_raw_parts_mut(buf_ptr as *mut f32, buf_bytes / 4) };
    let verts = tessellate_raw_segments_into(
        &raw_segments,
        seg_count,
        base_width,
        color_rgb,
        is_ink == JNI_TRUE,
        is_highlighter == JNI_TRUE,
        quad_margin_ratio,
        out_floats,
    );
    i32::try_from(verts).unwrap_or(0)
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
    if segment_count <= 0 {
        return 0;
    }
    let seg_count = segment_count as usize;
    let required = match check_mul(seg_count, RAW_SEGMENT_STRIDE) {
        Some(n) => n,
        None => return 0,
    };
    let raw_segments = match read_f32_array(&env, &raw_segments_array, required) {
        Some(v) => v,
        None => return 0,
    };
    let (buf_ptr, buf_bytes) = match direct_buffer_parts(&env, &out_direct_buffer) {
        Some(p) => p,
        None => return 0,
    };
    if (buf_ptr as usize) % std::mem::align_of::<f32>() != 0 {
        return 0;
    }

    let out_floats = unsafe { std::slice::from_raw_parts_mut(buf_ptr as *mut f32, buf_bytes / 4) };
    let verts = tessellate_raw_segments_in_rect_into(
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
    );
    i32::try_from(verts).unwrap_or(0)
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
    if point_count <= 0 {
        return JNI_FALSE;
    }
    let count = point_count as usize;
    let required = match check_mul(count, 2) {
        Some(n) => n,
        None => return JNI_FALSE,
    };
    let coords = match read_f32_array(&env, &points_xy, required) {
        Some(v) => v,
        None => return JNI_FALSE,
    };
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
    if point_count <= 0 || !cx.is_finite() || !cy.is_finite() || !radius.is_finite() || radius <= 0.0 {
        return std::ptr::null_mut();
    }
    let count = point_count as usize;
    let required = match check_mul(count, ERASER_FLOATS_PER_POINT) {
        Some(n) => n,
        None => return std::ptr::null_mut(),
    };
    let input = match read_f32_array(&env, &packed_points, required) {
        Some(v) => v,
        None => return std::ptr::null_mut(),
    };
    // 3-way contract: null = JNI/input error, empty float[0] = no intersection, [subCount, ...] = clipped result
    let output = match clip_stroke_by_circle(&input, count, cx, cy, radius) {
        Some(v) => v,
        None => return make_f32_array(&env, &[]),
    };
    make_f32_array(&env, &output)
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
    if count <= 0 {
        return std::ptr::null_mut();
    }
    let n = count as usize;
    let (vx0, vy0, vx1, vy1) = match (
        read_f32_array(&env, &min_x, n),
        read_f32_array(&env, &min_y, n),
        read_f32_array(&env, &max_x, n),
        read_f32_array(&env, &max_y, n),
    ) {
        (Some(a), Some(b), Some(c), Some(d)) => (a, b, c, d),
        _ => return std::ptr::null_mut(),
    };
    let roots = cluster_stroke_bounds(&vx0, &vy0, &vx1, &vy1);
    make_i32_array(&env, &roots)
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
    if poly_vertex_count < 3 || candidate_count <= 0 {
        return std::ptr::null_mut();
    }
    let poly_len = match check_mul(poly_vertex_count as usize, 2) {
        Some(n) => n,
        None => return std::ptr::null_mut(),
    };
    let probes_len = match check_mul(candidate_count as usize, 8) {
        Some(n) => n,
        None => return std::ptr::null_mut(),
    };
    let (vpoly, vprobes) = match (
        read_f32_array(&env, &poly_xy, poly_len),
        read_f32_array(&env, &probes, probes_len),
    ) {
        (Some(p), Some(pr)) => (p, pr),
        _ => return std::ptr::null_mut(),
    };
    let hits = filter_strokes_in_polygon(&vpoly, &vprobes, candidate_count as usize);
    make_i32_array(&env, &hits)
}

#[no_mangle]
pub extern "system" fn Java_app_goodboy13_bignotes_core_geometry_NativeStrokeTessellator_nativeGeneratePaperNoise(
    env: JNIEnv,
    _class: JClass,
    out_direct_buffer: JByteBuffer,
    is_multi_scale_rg: jboolean,
) -> jboolean {
    let (buf_ptr, buf_bytes) = match direct_buffer_parts(&env, &out_direct_buffer) {
        Some(p) => p,
        None => return JNI_FALSE,
    };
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
    make_byte_array(&env, &out)
}

#[no_mangle]
pub extern "system" fn Java_app_goodboy13_bignotes_core_geometry_NativeStrokeTessellator_nativeRdpSimplify(
    env: JNIEnv,
    _class: JClass,
    xy_array: JFloatArray,
    point_count: jint,
    epsilon: jfloat,
) -> jintArray {
    if point_count <= 0 {
        return std::ptr::null_mut();
    }
    let required = match check_mul(point_count as usize, 2) {
        Some(n) => n,
        None => return std::ptr::null_mut(),
    };
    let coords = match read_f32_array(&env, &xy_array, required) {
        Some(v) => v,
        None => return std::ptr::null_mut(),
    };
    let kept: Vec<i32> = if !epsilon.is_finite() || epsilon < 0.0 {
        (0..point_count).collect()
    } else {
        rdp_simplify_indices(&coords, epsilon)
            .into_iter()
            .filter_map(|i| i32::try_from(i).ok())
            .collect()
    };
    make_i32_array(&env, &kept)
}

#[no_mangle]
pub extern "system" fn Java_app_goodboy13_bignotes_core_geometry_NativeStrokeTessellator_nativeRecognizeShape(
    env: JNIEnv,
    _class: JClass,
    xy_array: JFloatArray,
    point_count: jint,
) -> jfloatArray {
    if point_count < 6 {
        return std::ptr::null_mut();
    }
    let required = match check_mul(point_count as usize, 2) {
        Some(n) => n,
        None => return std::ptr::null_mut(),
    };
    let coords = match read_f32_array(&env, &xy_array, required) {
        Some(v) => v,
        None => return std::ptr::null_mut(),
    };
    let encoded = match recognize_shape(&coords) {
        Some(v) => v,
        None => return std::ptr::null_mut(),
    };
    make_f32_array(&env, &encoded)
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
    if !write_f32_from_slice(&env, &fstate, &fs)
        || !write_i64_from_slice(&env, &lstate, &ls)
        || !write_f32_from_slice(&env, &out_pt, &opt)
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
    let mut fs = [0.0f32; STATE_FLOATS];
    let mut ls = [0i64; 1];
    let mut opt = [0.0f32; OUTPUT_POINT_FLOATS];
    if !read_f32_into_slice(&env, &fstate, &mut fs) || !read_i64_into_slice(&env, &lstate, &mut ls)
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
    if !write_f32_from_slice(&env, &fstate, &fs)
        || !write_i64_from_slice(&env, &lstate, &ls)
        || !write_f32_from_slice(&env, &out_pt, &opt)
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
    let mut fs = [0.0f32; STATE_FLOATS];
    let mut ls = [0i64; 1];
    let mut opts = [0.0f32; OUTPUT_POINT_FLOATS * 4];
    let mut onanos = [0i64; 4];
    if !read_f32_into_slice(&env, &fstate, &mut fs) || !read_i64_into_slice(&env, &lstate, &mut ls)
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
    if !write_f32_from_slice(&env, &fstate, &fs)
        || !write_i64_from_slice(&env, &lstate, &ls)
        || (count > 0 && !write_f32_from_slice(&env, &out_pts, &opts[..count * OUTPUT_POINT_FLOATS]))
        || (count > 0 && !write_i64_from_slice(&env, &out_nanos, &onanos[..count]))
    {
        return 0;
    }
    i32::try_from(count).unwrap_or(0)
}

#[no_mangle]
pub extern "system" fn Java_app_goodboy13_bignotes_core_geometry_NativeStrokeTessellator_nativeBvhCreate(
    _env: JNIEnv,
    _class: JClass,
    initial_capacity: jint,
) -> jlong {
    let cap = (initial_capacity.max(64) as usize).min(MAX_BVH_CAPACITY);
    let handle = NEXT_BVH_HANDLE.fetch_add(1, Ordering::Relaxed);
    if handle <= 0 {
        return 0;
    }
    let bvh = Arc::new(Mutex::new(NativeBvh::new(cap)));
    lock_unpoisoned(bvh_registry()).insert(handle, bvh);
    handle
}

#[no_mangle]
pub extern "system" fn Java_app_goodboy13_bignotes_core_geometry_NativeStrokeTessellator_nativeBvhDestroy(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
) {
    if handle > 0 {
        lock_unpoisoned(bvh_registry()).remove(&handle);
    }
}

#[no_mangle]
pub extern "system" fn Java_app_goodboy13_bignotes_core_geometry_NativeStrokeTessellator_nativeBvhClear(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
) {
    if let Some(bvh) = get_bvh_handle(handle) {
        lock_unpoisoned(&bvh).clear();
    }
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
    let bvh = match get_bvh_handle(handle) {
        Some(b) => b,
        None => return,
    };
    if slot_id < 0
        || (slot_id as usize) > crate::bvh::MAX_SLOT_ID
        || !min_x.is_finite()
        || !min_y.is_finite()
        || !max_x.is_finite()
        || !max_y.is_finite()
        || min_x > max_x
        || min_y > max_y
    {
        return;
    }
    let mut p = [0.0f32; 8];
    if !read_f32_into_slice(&env, &probe8, &mut p) {
        return;
    }
    lock_unpoisoned(&bvh).insert(slot_id, min_x, min_y, max_x, max_y, &p);
}

#[no_mangle]
pub extern "system" fn Java_app_goodboy13_bignotes_core_geometry_NativeStrokeTessellator_nativeBvhRemove(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
    slot_id: jint,
) {
    if let Some(bvh) = get_bvh_handle(handle) {
        lock_unpoisoned(&bvh).remove(slot_id);
    }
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
    let bvh = match get_bvh_handle(handle) {
        Some(b) => b,
        None => return,
    };
    if count <= 0 {
        lock_unpoisoned(&bvh).clear();
        return;
    }
    let n = count as usize;
    let bounds_len = match check_mul(n, 4) {
        Some(v) => v,
        None => return,
    };
    let probes_len = match check_mul(n, 8) {
        Some(v) => v,
        None => return,
    };
    let (ids, bnd, prb) = match (
        read_i32_array(&env, &slot_ids, n),
        read_f32_array(&env, &bounds, bounds_len),
        read_f32_array(&env, &probes, probes_len),
    ) {
        (Some(a), Some(b), Some(c)) => (a, b, c),
        _ => return,
    };
    lock_unpoisoned(&bvh).rebuild(&ids, &bnd, &prb);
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
    let bvh = match get_bvh_handle(handle) {
        Some(b) => b,
        None => return std::ptr::null_mut(),
    };
    let hits = lock_unpoisoned(&bvh).query_circle(cx, cy, radius);
    make_i32_array(&env, &hits)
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
    let bvh = match get_bvh_handle(handle) {
        Some(b) => b,
        None => return std::ptr::null_mut(),
    };
    let hits = lock_unpoisoned(&bvh).query_rect(min_x, min_y, max_x, max_y);
    make_i32_array(&env, &hits)
}

#[no_mangle]
pub extern "system" fn Java_app_goodboy13_bignotes_core_geometry_NativeStrokeTessellator_nativeBvhQueryPolygon(
    env: JNIEnv,
    _class: JClass,
    handle: jlong,
    poly_xy: JFloatArray,
    vert_count: jint,
) -> jintArray {
    if vert_count < 3 {
        return std::ptr::null_mut();
    }
    let bvh = match get_bvh_handle(handle) {
        Some(b) => b,
        None => return std::ptr::null_mut(),
    };
    let required = match check_mul(vert_count as usize, 2) {
        Some(n) => n,
        None => return std::ptr::null_mut(),
    };
    let coords = match read_f32_array(&env, &poly_xy, required) {
        Some(v) => v,
        None => return std::ptr::null_mut(),
    };
    let hits = lock_unpoisoned(&bvh).query_polygon(&coords);
    make_i32_array(&env, &hits)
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
    if stroke_count < 0 {
        return std::ptr::null_mut();
    }

    let sc = stroke_count as usize;
    let meta_len = match check_mul(sc, 5) {
        Some(n) => n,
        None => return std::ptr::null_mut(),
    };
    let id_bytes = match read_byte_array(&env, &id_utf8, MAX_JNI_ELEMENTS) {
        Some(b) => b,
        None => return std::ptr::null_mut(),
    };
    let (lens, meta, widths, colors) = match (
        read_i32_array(&env, &id_lens, sc),
        read_i32_array(&env, &meta_ints, meta_len),
        read_f32_array(&env, &base_widths, sc),
        read_i64_array(&env, &color_rgbs, sc),
    ) {
        (Some(a), Some(b), Some(c), Some(d)) => (a, b, c, d),
        _ => return std::ptr::null_mut(),
    };

    let mut total_id_bytes: usize = 0;
    for &id_len in &lens {
        if id_len < 0 {
            return std::ptr::null_mut();
        }
        total_id_bytes = match total_id_bytes.checked_add(id_len as usize) {
            Some(n) if n <= id_bytes.len() => n,
            _ => return std::ptr::null_mut(),
        };
    }

    let mut total_pts: usize = 0;
    for chunk in meta.chunks_exact(5) {
        if chunk[4] < 0 {
            return std::ptr::null_mut();
        }
        total_pts = match total_pts.checked_add(chunk[4] as usize) {
            Some(n) if n <= MAX_JNI_ELEMENTS => n,
            _ => return std::ptr::null_mut(),
        };
    }
    let pfloats_len = match check_mul(total_pts, 6) {
        Some(n) => n,
        None => return std::ptr::null_mut(),
    };
    let (pfloats, ptimes) = match (
        read_f32_array(&env, &point_floats, pfloats_len),
        read_i64_array(&env, &point_times, total_pts),
    ) {
        (Some(a), Some(b)) => (a, b),
        _ => return std::ptr::null_mut(),
    };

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

    make_byte_array(&env, &compressed)
}

#[no_mangle]
pub extern "system" fn Java_app_goodboy13_bignotes_core_geometry_NativeStrokeTessellator_nativeDecompressStrokesBlock(
    env: JNIEnv,
    _class: JClass,
    compressed: JByteArray,
    version: jint,
) -> jbyteArray {
    if version < 1 || version > 255 {
        return std::ptr::null_mut();
    }
    let bytes = match read_byte_array(&env, &compressed, MAX_JNI_ELEMENTS) {
        Some(b) => b,
        None => return std::ptr::null_mut(),
    };
    let unpacked = match decompress_strokes_block(&bytes, version as u8) {
        Some(u) => u,
        None => return std::ptr::null_mut(),
    };
    make_byte_array(&env, &unpacked)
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

    #[test]
    fn test_bvh_registry_double_destroy_and_invalid_handle() {
        let h = NEXT_BVH_HANDLE.fetch_add(1, Ordering::Relaxed);
        lock_unpoisoned(bvh_registry()).insert(h, Arc::new(Mutex::new(NativeBvh::new(64))));
        assert!(get_bvh_handle(h).is_some());
        lock_unpoisoned(bvh_registry()).remove(&h);
        assert!(get_bvh_handle(h).is_none());
        // Removing again or looking up bogus handles is a safe no-op
        assert!(lock_unpoisoned(bvh_registry()).remove(&h).is_none());
        assert!(get_bvh_handle(0).is_none());
        assert!(get_bvh_handle(-42).is_none());
        assert!(get_bvh_handle(999_999_999).is_none());
    }
}
