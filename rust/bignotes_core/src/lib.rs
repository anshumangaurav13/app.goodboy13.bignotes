pub mod clusterer;
pub mod dabs;
pub mod eraser;
pub mod spatial;
pub mod spline;
pub mod tessellator;

use jni::objects::{JByteBuffer, JClass, JFloatArray};
use jni::sys::{jboolean, jfloat, jfloatArray, jint, jintArray, jlong, JNI_FALSE, JNI_TRUE};
use jni::JNIEnv;

use crate::clusterer::cluster_stroke_bounds;
use crate::eraser::{clip_stroke_by_circle, does_stroke_intersect_circle, ERASER_FLOATS_PER_POINT};
use crate::spatial::filter_strokes_in_polygon;
use crate::spline::StrokePoint;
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
