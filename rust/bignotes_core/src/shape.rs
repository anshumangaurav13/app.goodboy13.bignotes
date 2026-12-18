use crate::rdp::rdp_simplify_indices;

#[inline]
fn perpendicular_distance(px: f32, py: f32, x1: f32, y1: f32, x2: f32, y2: f32) -> f32 {
    let dx = x2 - x1;
    let dy = y2 - y1;
    let len_sq = dx * dx + dy * dy;
    if len_sq < 1e-6 {
        return (px - x1).hypot(py - y1);
    }
    (dx * (y1 - py) - (x1 - px) * dy).abs() / len_sq.sqrt()
}

#[inline]
fn snap_angle(x1: f32, y1: f32, x2: f32, y2: f32) -> (f32, f32, bool) {
    let dx = x2 - x1;
    let dy = y2 - y1;
    let dist = dx.hypot(dy);
    if dist < 1e-3 {
        return (x2, y2, false);
    }

    let mut angle_deg = dy.atan2(dx).to_degrees();
    if angle_deg < 0.0 {
        angle_deg += 360.0;
    }

    let tol = 7.0f32;
    if angle_deg <= tol || angle_deg >= 360.0 - tol {
        return (x1 + dist, y1, true);
    }
    if (angle_deg - 180.0).abs() <= tol {
        return (x1 - dist, y1, true);
    }
    if (angle_deg - 90.0).abs() <= tol {
        return (x1, y1 + dist, true);
    }
    if (angle_deg - 270.0).abs() <= tol {
        return (x1, y1 - dist, true);
    }

    let diag_tol = 6.0f32;
    for target_deg in [45.0f32, 135.0, 225.0, 315.0] {
        if (angle_deg - target_deg).abs() <= diag_tol {
            let rad = target_deg.to_radians();
            return (x1 + dist * rad.cos(), y1 + dist * rad.sin(), true);
        }
    }

    (x2, y2, false)
}

#[inline]
fn snap_rectangle_angle(raw_angle_rad: f32) -> f32 {
    let mut deg = raw_angle_rad.to_degrees() % 360.0;
    if deg < 0.0 {
        deg += 360.0;
    }

    let tol = 7.0f32;
    let diag_tol = 5.0f32;
    let pi = std::f32::consts::PI;

    if deg <= tol || deg >= 360.0 - tol {
        return 0.0;
    }
    if (deg - 90.0).abs() <= tol {
        return pi * 0.5;
    }
    if (deg - 180.0).abs() <= tol {
        return pi;
    }
    if (deg - 270.0).abs() <= tol {
        return pi * 1.5;
    }
    if (deg - 45.0).abs() <= diag_tol {
        return pi * 0.25;
    }
    if (deg - 135.0).abs() <= diag_tol {
        return pi * 0.75;
    }
    if (deg - 225.0).abs() <= diag_tol {
        return pi * 1.25;
    }
    if (deg - 315.0).abs() <= diag_tol {
        return pi * 1.75;
    }
    raw_angle_rad
}

#[inline]
fn corner_angle(x1: f32, y1: f32, x2: f32, y2: f32, x3: f32, y3: f32) -> f32 {
    let v1x = x1 - x2;
    let v1y = y1 - y2;
    let v2x = x3 - x2;
    let v2y = y3 - y2;
    let dot = v1x * v2x + v1y * v2y;
    let len1 = v1x.hypot(v1y);
    let len2 = v2x.hypot(v2y);
    if len1 < 1e-4 || len2 < 1e-4 {
        return 90.0;
    }
    let cos_val = (dot / (len1 * len2)).clamp(-1.0, 1.0);
    cos_val.acos().to_degrees()
}

#[inline]
fn compute_signed_loop_area(xy: &[f32], n: usize, cx: f32, cy: f32) -> f32 {
    let mut area = 0.0f32;
    for i in 0..(n - 1) {
        let ax = xy[i * 2] - cx;
        let ay = xy[i * 2 + 1] - cy;
        let bx = xy[(i + 1) * 2] - cx;
        let by = xy[(i + 1) * 2 + 1] - cy;
        area += ax * by - ay * bx;
    }
    area
}

fn check_arrow(xy: &[f32], n: usize) -> Option<Vec<f32>> {
    if n < 12 {
        return None;
    }
    let p0x = xy[0];
    let p0y = xy[1];

    let mut max_dist_idx = 0usize;
    let mut max_dist = 0.0f32;
    for i in 1..n {
        let d = (xy[i * 2] - p0x).hypot(xy[i * 2 + 1] - p0y);
        if d > max_dist {
            max_dist = d;
            max_dist_idx = i;
        }
    }

    if max_dist_idx < ((n as f32) * 0.65) as usize || max_dist_idx >= n - 2 {
        return None;
    }
    let tip_x = xy[max_dist_idx * 2];
    let tip_y = xy[max_dist_idx * 2 + 1];

    let shaft_chord = (tip_x - p0x).hypot(tip_y - p0y);
    if shaft_chord < 30.0 {
        return None;
    }

    let mut shaft_arc = 0.0f32;
    for i in 0..max_dist_idx {
        shaft_arc += (xy[(i + 1) * 2] - xy[i * 2]).hypot(xy[(i + 1) * 2 + 1] - xy[i * 2 + 1]);
    }
    if shaft_chord / shaft_arc < 0.84 {
        return None;
    }

    let after_x = xy[(n - 1) * 2];
    let after_y = xy[(n - 1) * 2 + 1];
    let back_dist = (after_x - tip_x).hypot(after_y - tip_y);
    if back_dist < 8.0 || back_dist > shaft_chord * 0.50 {
        return None;
    }

    let shaft_angle = (tip_y - p0y).atan2(tip_x - p0x);
    let barb_angle = (after_y - tip_y).atan2(after_x - tip_x);
    let mut diff = (shaft_angle - barb_angle).abs();
    let pi = std::f32::consts::PI;
    if diff > pi {
        diff = 2.0 * pi - diff;
    }

    if diff >= pi * 0.55 {
        let head_len = (back_dist * 1.2).min(shaft_chord * 0.28).clamp(12.0, 40.0);
        let (snapped_tip_x, snapped_tip_y, _) = snap_angle(p0x, p0y, tip_x, tip_y);
        return Some(vec![1.0, p0x, p0y, snapped_tip_x, snapped_tip_y, head_len]);
    }
    None
}

fn fit_ellipse(xy: &[f32], n: usize, cx: f32, cy: f32) -> Option<Vec<f32>> {
    let mut mxx = 0.0f64;
    let mut myy = 0.0f64;
    let mut mxy = 0.0f64;
    for i in 0..n {
        let dx = (xy[i * 2] - cx) as f64;
        let dy = (xy[i * 2 + 1] - cy) as f64;
        mxx += dx * dx;
        myy += dy * dy;
        mxy += dx * dy;
    }
    let nf = n as f64;
    mxx /= nf;
    myy /= nf;
    mxy /= nf;

    let delta = ((mxx - myy) * (mxx - myy) + 4.0 * mxy * mxy).sqrt();
    let l1 = (mxx + myy + delta) * 0.5;
    let l2 = (mxx + myy - delta) * 0.5;
    if l1 <= 1e-4 || l2 <= 1e-4 {
        return None;
    }

    let a = 2.0 * l1.sqrt();
    let b = 2.0 * l2.sqrt();
    if b / a < 0.20 {
        return None;
    }

    let angle = 0.5 * (2.0 * mxy).atan2(mxx - myy);
    let mut angle_snapped = angle as f32;
    let deg = angle.to_degrees() as f32;
    if deg.abs() <= 8.0 || (deg.abs() - 180.0).abs() <= 8.0 {
        angle_snapped = 0.0;
    } else if (deg.abs() - 90.0).abs() <= 8.0 {
        angle_snapped = std::f32::consts::FRAC_PI_2;
    }

    let dx0 = xy[0] - cx;
    let dy0 = xy[1] - cy;
    let cos_inv = (-angle_snapped).cos();
    let sin_inv = (-angle_snapped).sin();
    let lx0 = dx0 * cos_inv - dy0 * sin_inv;
    let ly0 = dx0 * sin_inv + dy0 * cos_inv;
    let start_theta = (ly0 / (b as f32)).atan2(lx0 / (a as f32));
    let is_cw = if compute_signed_loop_area(xy, n, cx, cy) >= 0.0 {
        1.0f32
    } else {
        0.0f32
    };

    Some(vec![
        3.0,
        cx,
        cy,
        a as f32,
        b as f32,
        angle_snapped,
        start_theta,
        is_cw,
    ])
}

fn are_edges_straight(xy: &[f32], kept_indices: &[usize]) -> bool {
    for c in 0..(kept_indices.len() - 1) {
        let i1 = kept_indices[c];
        let i2 = kept_indices[c + 1];
        let c1x = xy[i1 * 2];
        let c1y = xy[i1 * 2 + 1];
        let c2x = xy[i2 * 2];
        let c2y = xy[i2 * 2 + 1];
        let edge_len = (c2x - c1x).hypot(c2y - c1y);
        if edge_len < 5.0 {
            continue;
        }
        let mut max_dev = 0.0f32;
        for p_idx in i1..=i2 {
            let dev = perpendicular_distance(xy[p_idx * 2], xy[p_idx * 2 + 1], c1x, c1y, c2x, c2y);
            if dev > max_dev {
                max_dev = dev;
            }
        }
        if max_dev > 10.0f32.max(edge_len * 0.10) {
            return false;
        }
    }
    true
}

fn check_polygon(xy: &[f32], arc_length: f32) -> Option<Vec<f32>> {
    for factor in [0.04f32, 0.06, 0.08] {
        let epsilon = arc_length * factor;
        let kept = rdp_simplify_indices(xy, epsilon);

        if kept.len() == 4 {
            let (i0, i1, i2) = (kept[0], kept[1], kept[2]);
            let (v0x, v0y) = (xy[i0 * 2], xy[i0 * 2 + 1]);
            let (v1x, v1y) = (xy[i1 * 2], xy[i1 * 2 + 1]);
            let (v2x, v2y) = (xy[i2 * 2], xy[i2 * 2 + 1]);
            let d01 = (v1x - v0x).hypot(v1y - v0y);
            let d12 = (v2x - v1x).hypot(v2y - v1y);
            let d20 = (v0x - v2x).hypot(v0y - v2y);
            let min_edge = d01.min(d12).min(d20);
            if min_edge >= arc_length * 0.12 && are_edges_straight(xy, &kept) {
                return Some(vec![4.0, v0x, v0y, v1x, v1y, v2x, v2y]);
            }
        }

        if kept.len() == 5 {
            if !are_edges_straight(xy, &kept) {
                continue;
            }
            let (i0, i1, i2, i3) = (kept[0], kept[1], kept[2], kept[3]);
            let (v0x, v0y) = (xy[i0 * 2], xy[i0 * 2 + 1]);
            let (v1x, v1y) = (xy[i1 * 2], xy[i1 * 2 + 1]);
            let (v2x, v2y) = (xy[i2 * 2], xy[i2 * 2 + 1]);
            let (v3x, v3y) = (xy[i3 * 2], xy[i3 * 2 + 1]);

            let a0 = corner_angle(v3x, v3y, v0x, v0y, v1x, v1y);
            let a1 = corner_angle(v0x, v0y, v1x, v1y, v2x, v2y);
            let a2 = corner_angle(v1x, v1y, v2x, v2y, v3x, v3y);
            let a3 = corner_angle(v2x, v2y, v3x, v3y, v0x, v0y);

            let right_tol = 28.0f32;
            let is_rect = (a0 - 90.0).abs() <= right_tol
                && (a1 - 90.0).abs() <= right_tol
                && (a2 - 90.0).abs() <= right_tol
                && (a3 - 90.0).abs() <= right_tol;

            if is_rect {
                let cx = (v0x + v1x + v2x + v3x) * 0.25;
                let cy = (v0y + v1y + v2y + v3y) * 0.25;

                let e0 = (v1x - v0x).hypot(v1y - v0y);
                let e1 = (v2x - v1x).hypot(v2y - v1y);
                let e2 = (v3x - v2x).hypot(v3y - v2y);
                let e3 = (v0x - v3x).hypot(v0y - v3y);

                let mut w = 16.0f32.max((e0 + e2) * 0.5);
                let mut h = 16.0f32.max((e1 + e3) * 0.5);
                let is_square = (w - h).abs() / w.max(h) <= 0.18;
                if is_square {
                    let side = (w + h) * 0.5;
                    w = side;
                    h = side;
                }

                let raw_angle = (v1y - v0y).atan2(v1x - v0x);
                let snapped_angle = snap_rectangle_angle(raw_angle);

                let cross = (v1x - v0x) * (v2y - v1y) - (v1y - v0y) * (v2x - v1x);
                let is_cw = cross >= 0.0;

                let ux = snapped_angle.cos();
                let uy = snapped_angle.sin();
                let vx = if is_cw { -uy } else { uy };
                let vy = if is_cw { ux } else { -ux };

                let hw = w * 0.5;
                let hh = h * 0.5;

                let p0x = cx - hw * ux - hh * vx;
                let p0y = cy - hw * uy - hh * vy;
                let p1x = cx + hw * ux - hh * vx;
                let p1y = cy + hw * uy - hh * vy;
                let p2x = cx + hw * ux + hh * vx;
                let p2y = cy + hw * uy + hh * vy;
                let p3x = cx - hw * ux + hh * vx;
                let p3y = cy - hw * uy + hh * vy;

                let cx_arr = [p0x, p1x, p2x, p3x];
                let cy_arr = [p0y, p1y, p2y, p3y];
                let mut best_corner = 0usize;
                let mut best_dist_sq = f32::INFINITY;
                for ci in 0..4 {
                    let dx = v0x - cx_arr[ci];
                    let dy = v0y - cy_arr[ci];
                    let d_sq = dx * dx + dy * dy;
                    if d_sq < best_dist_sq {
                        best_dist_sq = d_sq;
                        best_corner = ci;
                    }
                }

                return Some(vec![
                    5.0,
                    p0x,
                    p0y,
                    p1x,
                    p1y,
                    p2x,
                    p2y,
                    p3x,
                    p3y,
                    if is_square { 1.0 } else { 0.0 },
                    snapped_angle,
                    w,
                    h,
                    cx,
                    cy,
                    if is_cw { 1.0 } else { 0.0 },
                    best_corner as f32,
                ]);
            }
        }
    }
    None
}

pub fn recognize_shape(xy: &[f32]) -> Option<Vec<f32>> {
    let n = xy.len() / 2;
    if n < 6 {
        return None;
    }

    let mut arc_length = 0.0f32;
    for i in 0..(n - 1) {
        arc_length += (xy[(i + 1) * 2] - xy[i * 2]).hypot(xy[(i + 1) * 2 + 1] - xy[i * 2 + 1]);
    }
    if arc_length < 25.0 {
        return None;
    }

    let (sx, sy) = (xy[0], xy[1]);
    let (ex, ey) = (xy[(n - 1) * 2], xy[(n - 1) * 2 + 1]);
    let chord_dist = (ex - sx).hypot(ey - sy);

    if chord_dist / arc_length >= 0.86 {
        let mut max_dev = 0.0f32;
        for i in 1..(n - 1) {
            let dev = perpendicular_distance(xy[i * 2], xy[i * 2 + 1], sx, sy, ex, ey);
            if dev > max_dev {
                max_dev = dev;
            }
        }
        if max_dev <= 20.0f32.max(chord_dist * 0.12) {
            let (snapped_x, snapped_y, snapped) = snap_angle(sx, sy, ex, ey);
            return Some(vec![
                0.0,
                sx,
                sy,
                snapped_x,
                snapped_y,
                if snapped { 1.0 } else { 0.0 },
            ]);
        }
    }

    if let Some(arrow) = check_arrow(xy, n) {
        return Some(arrow);
    }

    let loop_closing_ratio = chord_dist / arc_length;
    if loop_closing_ratio <= 0.28 {
        if let Some(poly) = check_polygon(xy, arc_length) {
            return Some(poly);
        }

        let mut sum_x = 0.0f32;
        let mut sum_y = 0.0f32;
        for i in 0..n {
            sum_x += xy[i * 2];
            sum_y += xy[i * 2 + 1];
        }
        let cx = sum_x / (n as f32);
        let cy = sum_y / (n as f32);

        let mut sum_r = 0.0f32;
        let mut rads = Vec::with_capacity(n);
        for i in 0..n {
            let r = (xy[i * 2] - cx).hypot(xy[i * 2 + 1] - cy);
            rads.push(r);
            sum_r += r;
        }
        let mean_r = sum_r / (n as f32);
        if mean_r > 8.0 {
            let mut variance = 0.0f32;
            for r in rads {
                let d = r - mean_r;
                variance += d * d;
            }
            let std_dev = (variance / (n as f32)).sqrt();
            let cov = std_dev / mean_r;

            if cov <= 0.14 {
                let start_angle = (sy - cy).atan2(sx - cx);
                let is_cw = if compute_signed_loop_area(xy, n, cx, cy) >= 0.0 {
                    1.0f32
                } else {
                    0.0f32
                };
                return Some(vec![2.0, cx, cy, mean_r, start_angle, is_cw]);
            }

            if cov <= 0.32 {
                if let Some(ellipse) = fit_ellipse(xy, n, cx, cy) {
                    return Some(ellipse);
                }
            }
        }
    }

    None
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn test_recognize_horizontal_line() {
        let mut pts = Vec::new();
        for i in 0..20 {
            pts.push(10.0 + (i as f32) * 10.0);
            pts.push(100.0 + ((i % 2) as f32) * 0.5);
        }
        let res = recognize_shape(&pts).unwrap();
        assert_eq!(res[0], 0.0);
        assert_eq!(res[5], 1.0); // snapped
        assert!((res[4] - 100.0).abs() < 1e-3);
    }

    #[test]
    fn test_recognize_circle() {
        let mut pts = Vec::new();
        let r = 80.0f32;
        for i in 0..=40 {
            let theta = (i as f32 / 40.0) * std::f32::consts::TAU;
            pts.push(200.0 + r * theta.cos());
            pts.push(200.0 + r * theta.sin());
        }
        let res = recognize_shape(&pts).unwrap();
        assert_eq!(res[0], 2.0);
        assert!((res[3] - r).abs() < 3.0);
    }
}
