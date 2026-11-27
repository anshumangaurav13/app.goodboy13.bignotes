const MAX_HORIZONTAL_GAP: f32 = 160.0;
const MAX_VERTICAL_GAP_TOLERANCE: f32 = 25.0;
const VERTICAL_CENTER_FACTOR: f32 = 0.85;
const MIN_STROKE_HEIGHT: f32 = 45.0;

#[inline]
fn find_root(parent: &mut [i32], mut i: usize) -> usize {
    let mut root = i;
    while root != parent[root] as usize {
        root = parent[root] as usize;
    }
    while i != root {
        let next = parent[i] as usize;
        parent[i] = root as i32;
        i = next;
    }
    root
}

/// Performs sweep-line sorting and disjoint-set union-find over stroke bounding boxes.
/// Input slices must all have length `n`.
/// Returns `Vec<i32>` of length `n` mapping each input stroke index `0..n` to its canonical root ID.
pub fn cluster_stroke_bounds(
    min_x: &[f32],
    min_y: &[f32],
    max_x: &[f32],
    max_y: &[f32],
) -> Vec<i32> {
    let n = min_x.len();
    if n == 0 || min_y.len() != n || max_x.len() != n || max_y.len() != n {
        return Vec::new();
    }

    let mut parent: Vec<i32> = (0..n as i32).collect();
    let mut order: Vec<usize> = (0..n).collect();
    order.sort_by(|&a, &b| min_y[a].total_cmp(&min_y[b]));

    let mut cy = Vec::with_capacity(n);
    let mut h = Vec::with_capacity(n);
    for i in 0..n {
        cy.push((min_y[i] + max_y[i]) * 0.5);
        h.push((max_y[i] - min_y[i]).max(12.0));
    }

    for oi in 0..n {
        let idx_a = order[oi];
        let a_min_x = min_x[idx_a];
        let a_max_x = max_x[idx_a];
        let a_min_y = min_y[idx_a];
        let a_max_y = max_y[idx_a];
        let a_cy = cy[idx_a];
        let a_h = h[idx_a];
        let a_max_y_tol = a_max_y + MAX_VERTICAL_GAP_TOLERANCE;

        for oj in (oi + 1)..n {
            let idx_b = order[oj];
            let b_min_y = min_y[idx_b];
            if b_min_y > a_max_y_tol {
                break;
            }

            let b_max_y = max_y[idx_b];
            let vertical_overlap = a_max_y.min(b_max_y) - a_min_y.max(b_min_y);
            if vertical_overlap >= -MAX_VERTICAL_GAP_TOLERANCE {
                let center_dy = (a_cy - cy[idx_b]).abs();
                let max_allowed_dy = a_h.max(h[idx_b]).max(MIN_STROKE_HEIGHT) * VERTICAL_CENTER_FACTOR;
                if center_dy <= max_allowed_dy {
                    let h_gap = (a_min_x.max(min_x[idx_b]) - a_max_x.min(max_x[idx_b])).max(0.0);
                    if h_gap <= MAX_HORIZONTAL_GAP {
                        let root_a = find_root(&mut parent, idx_a);
                        let root_b = find_root(&mut parent, idx_b);
                        if root_a != root_b {
                            parent[root_b] = root_a as i32;
                        }
                    }
                }
            }
        }
    }

    for i in 0..n {
        let root = find_root(&mut parent, i);
        parent[i] = root as i32;
    }
    parent
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn test_sweep_line_clustering() {
        // Two strokes on line y~100 and one distant stroke on line y~500
        let min_x = [100.0, 500.0, 145.0];
        let min_y = [90.0, 490.0, 95.0];
        let max_x = [130.0, 560.0, 190.0];
        let max_y = [120.0, 520.0, 125.0];

        let roots = cluster_stroke_bounds(&min_x, &min_y, &max_x, &max_y);
        assert_eq!(roots.len(), 3);
        assert_eq!(roots[0], roots[2]);
        assert_ne!(roots[0], roots[1]);
    }
}
