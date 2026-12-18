pub const ERASER_FLOATS_PER_POINT: usize = 7;

#[inline]
pub fn dist_sq_point_to_segment(
    px: f32,
    py: f32,
    x1: f32,
    y1: f32,
    x2: f32,
    y2: f32,
) -> f32 {
    let dx = x2 - x1;
    let dy = y2 - y1;
    let len_sq = dx * dx + dy * dy;
    if len_sq < 1e-6 {
        let sx = px - x1;
        let sy = py - y1;
        return sx * sx + sy * sy;
    }
    let t = (((px - x1) * dx + (py - y1) * dy) / len_sq).clamp(0.0, 1.0);
    let proj_x = x1 + t * dx;
    let proj_y = y1 + t * dy;
    let diff_x = px - proj_x;
    let diff_y = py - proj_y;
    diff_x * diff_x + diff_y * diff_y
}

pub fn does_stroke_intersect_circle(
    points_xy: &[f32],
    point_count: usize,
    cx: f32,
    cy: f32,
    radius: f32,
    base_width: f32,
) -> bool {
    if point_count == 0 || points_xy.len() < point_count * 2 {
        return false;
    }
    let threshold = radius + base_width * 0.5;
    let thresh_sq = threshold * threshold;
    if point_count == 1 {
        let dx = points_xy[0] - cx;
        let dy = points_xy[1] - cy;
        return (dx * dx + dy * dy) <= thresh_sq;
    }
    for i in 0..(point_count - 1) {
        let idx0 = i * 2;
        let idx1 = idx0 + 2;
        if dist_sq_point_to_segment(
            cx,
            cy,
            points_xy[idx0],
            points_xy[idx0 + 1],
            points_xy[idx1],
            points_xy[idx1 + 1],
        ) <= thresh_sq
        {
            return true;
        }
    }
    false
}

#[derive(Clone, Copy)]
struct EraserPt {
    x: f32,
    y: f32,
    pressure: f32,
    dt_ms: f32,
    tilt: f32,
    orientation: f32,
    speed: f32,
}

#[inline]
fn interpolate_pt(p1: EraserPt, p2: EraserPt, t: f32) -> EraserPt {
    let ct = t.clamp(0.0, 1.0);
    EraserPt {
        x: p1.x + ct * (p2.x - p1.x),
        y: p1.y + ct * (p2.y - p1.y),
        pressure: p1.pressure + ct * (p2.pressure - p1.pressure),
        dt_ms: p1.dt_ms + ct * (p2.dt_ms - p1.dt_ms),
        tilt: p1.tilt + ct * (p2.tilt - p1.tilt),
        orientation: p1.orientation,
        speed: p1.speed + ct * (p2.speed - p1.speed),
    }
}

#[inline]
fn push_dedup(cluster: &mut Vec<EraserPt>, pt: EraserPt) {
    if let Some(last) = cluster.last() {
        let dx = pt.x - last.x;
        let dy = pt.y - last.y;
        if (dx * dx + dy * dy) < 1e-4 {
            return;
        }
    }
    cluster.push(pt);
}

/// Precision circle clipping matching `EraserEngine.clipStrokeByCircle`.
/// Returns `None` when the circle does not intersect the stroke at all.
/// Otherwise returns `Some(packed)` formatted as:
/// `[sub_count, len0, (x, y, pressure, dt_ms, tilt, orient, speed)*len0, len1, ...]`
pub fn clip_stroke_by_circle(
    packed: &[f32],
    point_count: usize,
    cx: f32,
    cy: f32,
    radius: f32,
) -> Option<Vec<f32>> {
    if point_count == 0
        || !cx.is_finite()
        || !cy.is_finite()
        || !radius.is_finite()
        || radius <= 0.0
    {
        return None;
    }
    let required = point_count.checked_mul(ERASER_FLOATS_PER_POINT)?;
    if packed.len() < required {
        return None;
    }

    let rad_sq = radius * radius;
    if !rad_sq.is_finite() {
        return None;
    }
    let pts: Vec<EraserPt> = packed
        .chunks_exact(ERASER_FLOATS_PER_POINT)
        .take(point_count)
        .map(|c| EraserPt {
            x: c[0],
            y: c[1],
            pressure: c[2],
            dt_ms: c[3],
            tilt: c[4],
            orientation: c[5],
            speed: c[6],
        })
        .collect();

    if pts.len() == 1 {
        let dx = pts[0].x - cx;
        let dy = pts[0].y - cy;
        let d2 = dx * dx + dy * dy;
        return if d2.is_finite() && d2 <= rad_sq {
            Some(vec![0.0])
        } else {
            None
        };
    }

    let mut has_intersected = false;
    let mut sub_strokes: Vec<Vec<EraserPt>> = Vec::new();
    let mut current_cluster: Vec<EraserPt> = Vec::new();

    let first_dx = pts[0].x - cx;
    let first_dy = pts[0].y - cy;
    let first_d2 = first_dx * first_dx + first_dy * first_dy;
    if !first_d2.is_finite() || first_d2 > rad_sq {
        current_cluster.push(pts[0]);
    } else {
        has_intersected = true;
    }

    for i in 0..(pts.len() - 1) {
        let p1 = pts[i];
        let p2 = pts[i + 1];

        if !p1.x.is_finite() || !p1.y.is_finite() || !p2.x.is_finite() || !p2.y.is_finite() {
            if p2.x.is_finite() && p2.y.is_finite() {
                let fx = p2.x - cx;
                let fy = p2.y - cy;
                if (fx * fx + fy * fy) > rad_sq {
                    push_dedup(&mut current_cluster, p2);
                }
            }
            continue;
        }

        let dx = p2.x - p1.x;
        let dy = p2.y - p1.y;
        let a = dx * dx + dy * dy;

        let f1x = p1.x - cx;
        let f1y = p1.y - cy;
        let p1_dist_sq = f1x * f1x + f1y * f1y;
        let p1_inside = p1_dist_sq <= rad_sq;

        let f2x = p2.x - cx;
        let f2y = p2.y - cy;
        let p2_dist_sq = f2x * f2x + f2y * f2y;
        let p2_inside = p2_dist_sq <= rad_sq;

        if p1_inside || p2_inside {
            has_intersected = true;
        }

        if a < 1e-8 {
            if !p2_inside {
                push_dedup(&mut current_cluster, p2);
            }
            continue;
        }

        let b = 2.0 * (f1x * dx + f1y * dy);
        let c = p1_dist_sq - rad_sq;
        let disc = b * b - 4.0 * a * c;

        if !disc.is_finite() || disc < 0.0 {
            if !p1_inside && !p2_inside {
                push_dedup(&mut current_cluster, p2);
            } else if p1_inside && !p2_inside {
                push_dedup(&mut current_cluster, p1);
                push_dedup(&mut current_cluster, p2);
            } else if !p1_inside && p2_inside && !current_cluster.is_empty() {
                sub_strokes.push(std::mem::take(&mut current_cluster));
            }
        } else {
            let sqrt_disc = disc.sqrt();
            let t1 = (-b - sqrt_disc) / (2.0 * a);
            let t2 = (-b + sqrt_disc) / (2.0 * a);

            if !t1.is_finite() || !t2.is_finite() || t2 < 0.0 || t1 > 1.0 {
                if !p1_inside && !p2_inside {
                    push_dedup(&mut current_cluster, p2);
                } else if p1_inside && !p2_inside {
                    push_dedup(&mut current_cluster, p1);
                    push_dedup(&mut current_cluster, p2);
                } else if !p1_inside && p2_inside && !current_cluster.is_empty() {
                    sub_strokes.push(std::mem::take(&mut current_cluster));
                }
            } else {
                has_intersected = true;
                let mut handled_exit = false;
                if (0.0..=1.0).contains(&t1) && !p1_inside {
                    let entry_pt = interpolate_pt(p1, p2, t1);
                    push_dedup(&mut current_cluster, entry_pt);
                    if !current_cluster.is_empty() {
                        sub_strokes.push(std::mem::take(&mut current_cluster));
                    }
                }
                if (0.0..=1.0).contains(&t2) && !p2_inside {
                    let exit_pt = interpolate_pt(p1, p2, t2);
                    push_dedup(&mut current_cluster, exit_pt);
                    push_dedup(&mut current_cluster, p2);
                    handled_exit = true;
                }
                // Preserve exterior segment when FP drift causes boundary t2 == 0 or t1 == 1 edge cases
                if !handled_exit && p1_inside && !p2_inside {
                    push_dedup(&mut current_cluster, p1);
                    push_dedup(&mut current_cluster, p2);
                } else if !p1_inside && p2_inside && !current_cluster.is_empty() {
                    sub_strokes.push(std::mem::take(&mut current_cluster));
                }
            }
        }
    }

    if !current_cluster.is_empty() {
        sub_strokes.push(current_cluster);
    }

    if !has_intersected {
        return None;
    }

    let total_floats = 1 + sub_strokes
        .iter()
        .map(|s| 1 + s.len() * ERASER_FLOATS_PER_POINT)
        .sum::<usize>();
    let mut out = Vec::with_capacity(total_floats);
    out.push(sub_strokes.len() as f32);
    for s in sub_strokes {
        out.push(s.len() as f32);
        for pt in s {
            out.push(pt.x);
            out.push(pt.y);
            out.push(pt.pressure);
            out.push(pt.dt_ms);
            out.push(pt.tilt);
            out.push(pt.orientation);
            out.push(pt.speed);
        }
    }
    Some(out)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn test_intersect_and_split() {
        // Horizontal segment from (0, 0) to (100, 0), circle at (50, 0) radius 10
        let xy = [0.0f32, 0.0, 100.0, 0.0];
        assert!(does_stroke_intersect_circle(&xy, 2, 50.0, 0.0, 10.0, 4.0));
        assert!(!does_stroke_intersect_circle(&xy, 2, 50.0, 30.0, 10.0, 4.0));

        let packed = [
            0.0, 0.0, 0.5, 0.0, 0.0, 0.0, 0.2,
            100.0, 0.0, 0.5, 100.0, 0.0, 0.0, 0.2,
        ];
        let clipped = clip_stroke_by_circle(&packed, 2, 50.0, 0.0, 10.0).unwrap();
        assert_eq!(clipped[0] as usize, 2);
        // Sub-stroke 0 ends at x=40, sub-stroke 1 starts at x=60
        assert_eq!(clipped[1] as usize, 2);
        assert!((clipped[2 + ERASER_FLOATS_PER_POINT] - 40.0).abs() < 1e-3);
        let sub1_start = 2 + 2 * ERASER_FLOATS_PER_POINT;
        assert_eq!(clipped[sub1_start] as usize, 2);
        assert!((clipped[sub1_start + 1] - 60.0).abs() < 1e-3);
    }

    #[test]
    fn test_no_intersection_returns_none() {
        let packed = [
            0.0, 0.0, 0.5, 0.0, 0.0, 0.0, 0.2,
            100.0, 0.0, 0.5, 100.0, 0.0, 0.0, 0.2,
        ];
        assert!(clip_stroke_by_circle(&packed, 2, 50.0, 40.0, 10.0).is_none());
    }

    #[test]
    fn test_boundary_touch_and_invalid_inputs() {
        // Starts exactly on boundary (60, 0) and exits to (100, 0)
        let exit_packed = [
            60.0, 0.0, 0.5, 0.0, 0.0, 0.0, 0.2,
            100.0, 0.0, 0.5, 100.0, 0.0, 0.0, 0.2,
        ];
        let clipped = clip_stroke_by_circle(&exit_packed, 2, 50.0, 0.0, 10.0).unwrap();
        assert_eq!(clipped[0] as usize, 1);
        assert_eq!(clipped[1] as usize, 2);
        assert!((clipped[2] - 60.0).abs() < 1e-3);
        assert!((clipped[2 + ERASER_FLOATS_PER_POINT] - 100.0).abs() < 1e-3);

        // Short buffer / negative radius return None instead of wiping the stroke
        assert!(clip_stroke_by_circle(&[0.0, 0.0], 2, 50.0, 0.0, 10.0).is_none());
        assert!(clip_stroke_by_circle(&exit_packed, 2, 50.0, 0.0, -10.0).is_none());
        assert!(clip_stroke_by_circle(&exit_packed, 2, f32::NAN, 0.0, 10.0).is_none());
    }
}
