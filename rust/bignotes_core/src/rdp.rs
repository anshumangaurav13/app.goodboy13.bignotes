/// Iterative Ramer-Douglas-Peucker simplification returning kept point indices.
/// `xy` packs `[x0, y0, x1, y1, ...]`.
pub fn rdp_simplify_indices(xy: &[f32], epsilon: f32) -> Vec<usize> {
    let n = xy.len() / 2;
    if n <= 2 || !epsilon.is_finite() || epsilon < 0.0 {
        return (0..n).collect();
    }

    let mut keep = vec![false; n];
    keep[0] = true;
    keep[n - 1] = true;

    let mut stack = Vec::with_capacity(64);
    stack.push((0usize, n - 1));

    while let Some((start, end)) = stack.pop() {
        if end <= start + 1 {
            continue;
        }

        let x1 = xy[start * 2];
        let y1 = xy[start * 2 + 1];
        let x2 = xy[end * 2];
        let y2 = xy[end * 2 + 1];

        let dx = x2 - x1;
        let dy = y2 - y1;
        let seg_len_sq = dx * dx + dy * dy;
        let inv_len = if seg_len_sq >= 1e-6 {
            1.0f32 / seg_len_sq.sqrt()
        } else {
            0.0f32
        };

        let mut max_dist = 0.0f32;
        let mut max_idx = start;

        for i in (start + 1)..end {
            let px = xy[i * 2];
            let py = xy[i * 2 + 1];
            let dist = if seg_len_sq < 1e-6 {
                let ex = px - x1;
                let ey = py - y1;
                (ex * ex + ey * ey).sqrt()
            } else {
                (dx * (y1 - py) - (x1 - px) * dy).abs() * inv_len
            };

            if dist.is_finite() && dist > max_dist {
                max_dist = dist;
                max_idx = i;
            }
        }

        if max_dist > epsilon && max_idx > start && max_idx < end {
            keep[max_idx] = true;
            stack.push((start, max_idx));
            stack.push((max_idx, end));
        }
    }

    let mut out = Vec::with_capacity(n);
    for (i, &k) in keep.iter().enumerate() {
        if k {
            out.push(i);
        }
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn test_rdp_collinear_and_corner() {
        let pts = [
            0.0f32, 0.0,
            25.0, 0.05,
            50.0, 0.0,
            50.0, 50.0,
            50.02, 75.0,
            50.0, 100.0,
        ];
        let kept = rdp_simplify_indices(&pts, 0.5);
        assert_eq!(kept, vec![0, 2, 5]);
    }

    #[test]
    fn test_rdp_negative_and_nan_epsilon_terminates() {
        let pts = [0.0f32, 0.0, 10.0, 0.0, 20.0, 0.0];
        assert_eq!(rdp_simplify_indices(&pts, -1.0), vec![0, 1, 2]);
        assert_eq!(rdp_simplify_indices(&pts, f32::NAN), vec![0, 1, 2]);
    }
}
