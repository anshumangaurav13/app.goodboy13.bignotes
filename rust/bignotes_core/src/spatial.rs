#[inline]
pub fn is_point_in_polygon(px: f32, py: f32, poly_xy: &[f32]) -> bool {
    let vert_count = poly_xy.len() / 2;
    if vert_count < 3 {
        return false;
    }
    let mut inside = false;
    let mut j = vert_count - 1;
    for i in 0..vert_count {
        let xi = poly_xy[i * 2];
        let yi = poly_xy[i * 2 + 1];
        let xj = poly_xy[j * 2];
        let yj = poly_xy[j * 2 + 1];

        if ((yi > py) != (yj > py)) && (px < (xj - xi) * (py - yi) / (yj - yi) + xi) {
            inside = !inside;
        }
        j = i;
    }
    inside
}

/// Tests candidate strokes against a closed polygon in a single native pass.
/// `probes` packs 8 floats per stroke: `[cx, cy, x0, y0, x_last, y_last, x_mid, y_mid]`.
/// Returns matching candidate indices `0..candidate_count`.
pub fn filter_strokes_in_polygon(poly_xy: &[f32], probes: &[f32], candidate_count: usize) -> Vec<i32> {
    if poly_xy.len() < 6 || probes.len() < candidate_count * 8 {
        return Vec::new();
    }
    let mut out = Vec::new();
    for idx in 0..candidate_count {
        let base = idx * 8;
        if is_point_in_polygon(probes[base], probes[base + 1], poly_xy)
            || is_point_in_polygon(probes[base + 2], probes[base + 3], poly_xy)
            || is_point_in_polygon(probes[base + 4], probes[base + 5], poly_xy)
            || is_point_in_polygon(probes[base + 6], probes[base + 7], poly_xy)
        {
            out.push(idx as i32);
        }
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn test_polygon_filter() {
        let square = [0.0f32, 0.0, 100.0, 0.0, 100.0, 100.0, 0.0, 100.0];
        let probes = [
            // Candidate 0: inside
            50.0, 50.0, 40.0, 40.0, 60.0, 60.0, 50.0, 50.0,
            // Candidate 1: completely outside
            150.0, 150.0, 140.0, 140.0, 160.0, 160.0, 150.0, 150.0,
            // Candidate 2: centroid outside, endpoint inside
            120.0, 50.0, 90.0, 50.0, 130.0, 50.0, 120.0, 50.0,
        ];
        let hits = filter_strokes_in_polygon(&square, &probes, 3);
        assert_eq!(hits, vec![0, 2]);
    }
}
