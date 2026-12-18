use crate::spatial::is_point_in_polygon;

#[derive(Clone, Copy)]
struct BvhNode {
    min_x: f32,
    min_y: f32,
    max_x: f32,
    max_y: f32,
    parent: i32,
    left: i32,
    right: i32,
    height: i32,
    slot_id: i32,
}

impl BvhNode {
    fn empty() -> Self {
        Self {
            min_x: 0.0,
            min_y: 0.0,
            max_x: 0.0,
            max_y: 0.0,
            parent: -1,
            left: -1,
            right: -1,
            height: 0,
            slot_id: -1,
        }
    }

    #[inline]
    fn is_leaf(&self) -> bool {
        self.left == -1
    }

    #[inline]
    fn surface_area(&self) -> f32 {
        2.0 * ((self.max_x - self.min_x) + (self.max_y - self.min_y))
    }

    #[inline]
    fn set_union(&mut self, b1: &BvhNode, b2: &BvhNode) {
        self.min_x = b1.min_x.min(b2.min_x);
        self.min_y = b1.min_y.min(b2.min_y);
        self.max_x = b1.max_x.max(b2.max_x);
        self.max_y = b1.max_y.max(b2.max_y);
    }
}

pub const MAX_SLOT_ID: usize = 1_000_000;

#[inline]
fn is_valid_aabb(min_x: f32, min_y: f32, max_x: f32, max_y: f32) -> bool {
    min_x.is_finite()
        && min_y.is_finite()
        && max_x.is_finite()
        && max_y.is_finite()
        && min_x <= max_x
        && min_y <= max_y
}

pub struct NativeBvh {
    nodes: Vec<BvhNode>,
    root_index: i32,
    free_list_head: i32,
    slot_to_leaf: Vec<i32>,
    // 8 floats per slot: [cx, cy, x0, y0, x_last, y_last, x_mid, y_mid]
    slot_probes: Vec<f32>,
}

impl NativeBvh {
    pub fn new(initial_capacity: usize) -> Self {
        let cap = initial_capacity.max(64);
        let mut nodes = vec![BvhNode::empty(); cap];
        for i in 0..(cap - 1) {
            nodes[i].parent = (i + 1) as i32;
        }
        nodes[cap - 1].parent = -1;
        Self {
            nodes,
            root_index: -1,
            free_list_head: 0,
            slot_to_leaf: Vec::new(),
            slot_probes: Vec::new(),
        }
    }

    fn allocate_node(&mut self) -> Option<i32> {
        if self.free_list_head == -1 {
            let old_cap = self.nodes.len();
            let new_cap = old_cap.checked_mul(2)?.min((i32::MAX as usize).max(old_cap));
            if new_cap <= old_cap {
                return None;
            }
            self.nodes.resize(new_cap, BvhNode::empty());
            for i in old_cap..(new_cap - 1) {
                self.nodes[i].parent = (i + 1) as i32;
            }
            self.nodes[new_cap - 1].parent = -1;
            self.free_list_head = old_cap as i32;
        }
        let id = self.free_list_head;
        let idx = id as usize;
        self.free_list_head = self.nodes[idx].parent;
        self.nodes[idx].parent = -1;
        self.nodes[idx].left = -1;
        self.nodes[idx].right = -1;
        self.nodes[idx].height = 0;
        self.nodes[idx].slot_id = -1;
        Some(id)
    }

    fn free_node(&mut self, id: i32) {
        let idx = id as usize;
        self.nodes[idx].slot_id = -1;
        self.nodes[idx].parent = self.free_list_head;
        self.nodes[idx].left = -1;
        self.nodes[idx].right = -1;
        self.free_list_head = id;
    }

    pub fn clear(&mut self) {
        self.root_index = -1;
        let cap = self.nodes.len();
        for i in 0..(cap - 1) {
            self.nodes[i].parent = (i + 1) as i32;
            self.nodes[i].left = -1;
            self.nodes[i].right = -1;
            self.nodes[i].slot_id = -1;
        }
        if cap > 0 {
            self.nodes[cap - 1].parent = -1;
            self.nodes[cap - 1].left = -1;
            self.nodes[cap - 1].right = -1;
            self.nodes[cap - 1].slot_id = -1;
            self.free_list_head = 0;
        } else {
            self.free_list_head = -1;
        }
        self.slot_to_leaf.fill(-1);
    }

    fn ensure_slot(&mut self, slot_id: usize) -> bool {
        if slot_id > MAX_SLOT_ID {
            return false;
        }
        if slot_id >= self.slot_to_leaf.len() {
            let new_len = match slot_id.checked_add(1) {
                Some(v) => v,
                None => return false,
            };
            let new_probes_len = match new_len.checked_mul(8) {
                Some(v) => v,
                None => return false,
            };
            self.slot_to_leaf.resize(new_len, -1);
            self.slot_probes.resize(new_probes_len, f32::NAN);
        }
        true
    }

    pub fn insert(
        &mut self,
        slot_id: i32,
        min_x: f32,
        min_y: f32,
        max_x: f32,
        max_y: f32,
        probe8: &[f32],
    ) {
        if slot_id < 0 || !is_valid_aabb(min_x, min_y, max_x, max_y) {
            return;
        }
        let sid = slot_id as usize;
        if !self.ensure_slot(sid) {
            return;
        }
        if self.slot_to_leaf[sid] != -1 {
            self.remove(slot_id);
        }

        if probe8.len() >= 8 {
            self.slot_probes[sid * 8..(sid + 1) * 8].copy_from_slice(&probe8[..8]);
        }

        let leaf = match self.allocate_node() {
            Some(id) => id,
            None => return,
        };
        let lidx = leaf as usize;
        self.nodes[lidx].slot_id = slot_id;
        self.nodes[lidx].min_x = min_x;
        self.nodes[lidx].min_y = min_y;
        self.nodes[lidx].max_x = max_x;
        self.nodes[lidx].max_y = max_y;
        self.nodes[lidx].height = 0;

        if !self.insert_leaf(leaf) {
            self.free_node(leaf);
            return;
        }
        self.slot_to_leaf[sid] = leaf;
    }

    pub fn remove(&mut self, slot_id: i32) {
        if slot_id < 0 {
            return;
        }
        let sid = slot_id as usize;
        if sid >= self.slot_to_leaf.len() {
            return;
        }
        let leaf = self.slot_to_leaf[sid];
        if leaf == -1 {
            return;
        }
        self.slot_to_leaf[sid] = -1;
        self.remove_leaf(leaf);
        self.free_node(leaf);
    }

    fn insert_leaf(&mut self, leaf: i32) -> bool {
        if self.root_index == -1 {
            self.root_index = leaf;
            self.nodes[leaf as usize].parent = -1;
            return true;
        }

        let leaf_min_x = self.nodes[leaf as usize].min_x;
        let leaf_min_y = self.nodes[leaf as usize].min_y;
        let leaf_max_x = self.nodes[leaf as usize].max_x;
        let leaf_max_y = self.nodes[leaf as usize].max_y;

        let mut sibling = self.root_index;
        while !self.nodes[sibling as usize].is_leaf() {
            let snode = &self.nodes[sibling as usize];
            let left = snode.left;
            let right = snode.right;
            let area = snode.surface_area();

            let combined_area = 2.0
                * ((snode.max_x.max(leaf_max_x) - snode.min_x.min(leaf_min_x))
                    + (snode.max_y.max(leaf_max_y) - snode.min_y.min(leaf_min_y)));

            let cost = 2.0 * combined_area;
            let inheritance = 2.0 * (combined_area - area);

            let lnode = &self.nodes[left as usize];
            let l_area = 2.0
                * ((lnode.max_x.max(leaf_max_x) - lnode.min_x.min(leaf_min_x))
                    + (lnode.max_y.max(leaf_max_y) - lnode.min_y.min(leaf_min_y)));
            let cost_left = if lnode.is_leaf() {
                l_area + inheritance
            } else {
                (l_area - lnode.surface_area()) + inheritance
            };

            let rnode = &self.nodes[right as usize];
            let r_area = 2.0
                * ((rnode.max_x.max(leaf_max_x) - rnode.min_x.min(leaf_min_x))
                    + (rnode.max_y.max(leaf_max_y) - rnode.min_y.min(leaf_min_y)));
            let cost_right = if rnode.is_leaf() {
                r_area + inheritance
            } else {
                (r_area - rnode.surface_area()) + inheritance
            };

            if cost < cost_left && cost < cost_right {
                break;
            }
            sibling = if cost_left < cost_right { left } else { right };
        }

        let old_parent = self.nodes[sibling as usize].parent;
        let new_parent = match self.allocate_node() {
            Some(id) => id,
            None => return false,
        };
        let leaf_node = self.nodes[leaf as usize];
        let sib_node = self.nodes[sibling as usize];
        {
            let np = &mut self.nodes[new_parent as usize];
            np.parent = old_parent;
            np.set_union(&leaf_node, &sib_node);
            np.height = sib_node.height + 1;
            np.left = sibling;
            np.right = leaf;
        }
        self.nodes[sibling as usize].parent = new_parent;
        self.nodes[leaf as usize].parent = new_parent;

        if old_parent != -1 {
            if self.nodes[old_parent as usize].left == sibling {
                self.nodes[old_parent as usize].left = new_parent;
            } else {
                self.nodes[old_parent as usize].right = new_parent;
            }
        } else {
            self.root_index = new_parent;
        }

        let mut current = self.nodes[leaf as usize].parent;
        while current != -1 {
            current = self.balance(current);
            let l = self.nodes[current as usize].left as usize;
            let r = self.nodes[current as usize].right as usize;
            let ln = self.nodes[l];
            let rn = self.nodes[r];
            let cn = &mut self.nodes[current as usize];
            cn.height = 1 + ln.height.max(rn.height);
            cn.set_union(&ln, &rn);
            current = cn.parent;
        }
        true
    }

    fn remove_leaf(&mut self, leaf: i32) {
        if leaf == self.root_index {
            self.root_index = -1;
            return;
        }

        let parent = self.nodes[leaf as usize].parent;
        let grand_parent = self.nodes[parent as usize].parent;
        let sibling = if self.nodes[parent as usize].left == leaf {
            self.nodes[parent as usize].right
        } else {
            self.nodes[parent as usize].left
        };

        if grand_parent != -1 {
            if self.nodes[grand_parent as usize].left == parent {
                self.nodes[grand_parent as usize].left = sibling;
            } else {
                self.nodes[grand_parent as usize].right = sibling;
            }
            self.nodes[sibling as usize].parent = grand_parent;
            self.free_node(parent);

            let mut current = grand_parent;
            while current != -1 {
                current = self.balance(current);
                let l = self.nodes[current as usize].left as usize;
                let r = self.nodes[current as usize].right as usize;
                let ln = self.nodes[l];
                let rn = self.nodes[r];
                let cn = &mut self.nodes[current as usize];
                cn.set_union(&ln, &rn);
                cn.height = 1 + ln.height.max(rn.height);
                current = cn.parent;
            }
        } else {
            self.root_index = sibling;
            self.nodes[sibling as usize].parent = -1;
            self.free_node(parent);
        }
    }

    fn balance(&mut self, i_a: i32) -> i32 {
        let a = self.nodes[i_a as usize];
        if a.is_leaf() || a.height < 2 {
            return i_a;
        }

        let i_b = a.left;
        let i_c = a.right;
        let b = self.nodes[i_b as usize];
        let c = self.nodes[i_c as usize];
        let bal = c.height - b.height;

        if bal > 1 {
            let i_f = c.left;
            let i_g = c.right;
            let f = self.nodes[i_f as usize];
            let g = self.nodes[i_g as usize];

            self.nodes[i_c as usize].left = i_a;
            self.nodes[i_c as usize].parent = a.parent;
            self.nodes[i_a as usize].parent = i_c;

            let c_parent = self.nodes[i_c as usize].parent;
            if c_parent != -1 {
                if self.nodes[c_parent as usize].left == i_a {
                    self.nodes[c_parent as usize].left = i_c;
                } else {
                    self.nodes[c_parent as usize].right = i_c;
                }
            } else {
                self.root_index = i_c;
            }

            if f.height > g.height {
                self.nodes[i_c as usize].right = i_f;
                self.nodes[i_a as usize].right = i_g;
                self.nodes[i_g as usize].parent = i_a;
                let bn = self.nodes[i_b as usize];
                let gn = self.nodes[i_g as usize];
                self.nodes[i_a as usize].set_union(&bn, &gn);
                self.nodes[i_a as usize].height = 1 + bn.height.max(gn.height);
                let an = self.nodes[i_a as usize];
                let fn_ = self.nodes[i_f as usize];
                self.nodes[i_c as usize].set_union(&an, &fn_);
                self.nodes[i_c as usize].height = 1 + an.height.max(fn_.height);
            } else {
                self.nodes[i_c as usize].right = i_g;
                self.nodes[i_a as usize].right = i_f;
                self.nodes[i_f as usize].parent = i_a;
                let bn = self.nodes[i_b as usize];
                let fn_ = self.nodes[i_f as usize];
                self.nodes[i_a as usize].set_union(&bn, &fn_);
                self.nodes[i_a as usize].height = 1 + bn.height.max(fn_.height);
                let an = self.nodes[i_a as usize];
                let gn = self.nodes[i_g as usize];
                self.nodes[i_c as usize].set_union(&an, &gn);
                self.nodes[i_c as usize].height = 1 + an.height.max(gn.height);
            }
            return i_c;
        }

        if bal < -1 {
            let i_d = b.left;
            let i_e = b.right;
            let d = self.nodes[i_d as usize];
            let e = self.nodes[i_e as usize];

            self.nodes[i_b as usize].left = i_a;
            self.nodes[i_b as usize].parent = a.parent;
            self.nodes[i_a as usize].parent = i_b;

            let b_parent = self.nodes[i_b as usize].parent;
            if b_parent != -1 {
                if self.nodes[b_parent as usize].left == i_a {
                    self.nodes[b_parent as usize].left = i_b;
                } else {
                    self.nodes[b_parent as usize].right = i_b;
                }
            } else {
                self.root_index = i_b;
            }

            if d.height > e.height {
                self.nodes[i_b as usize].right = i_d;
                self.nodes[i_a as usize].left = i_e;
                self.nodes[i_e as usize].parent = i_a;
                let cn = self.nodes[i_c as usize];
                let en = self.nodes[i_e as usize];
                self.nodes[i_a as usize].set_union(&cn, &en);
                self.nodes[i_a as usize].height = 1 + cn.height.max(en.height);
                let an = self.nodes[i_a as usize];
                let dn = self.nodes[i_d as usize];
                self.nodes[i_b as usize].set_union(&an, &dn);
                self.nodes[i_b as usize].height = 1 + an.height.max(dn.height);
            } else {
                self.nodes[i_b as usize].right = i_e;
                self.nodes[i_a as usize].left = i_d;
                self.nodes[i_d as usize].parent = i_a;
                let cn = self.nodes[i_c as usize];
                let dn = self.nodes[i_d as usize];
                self.nodes[i_a as usize].set_union(&cn, &dn);
                self.nodes[i_a as usize].height = 1 + cn.height.max(dn.height);
                let an = self.nodes[i_a as usize];
                let en = self.nodes[i_e as usize];
                self.nodes[i_b as usize].set_union(&an, &en);
                self.nodes[i_b as usize].height = 1 + an.height.max(en.height);
            }
            return i_b;
        }

        i_a
    }

    /// `bounds` packs 4 floats per item `[minX, minY, maxX, maxY]`; `probes` packs 8 floats per item.
    pub fn rebuild(&mut self, slot_ids: &[i32], bounds: &[f32], probes: &[f32]) {
        self.clear();
        let count = slot_ids.len();
        let bounds_req = match count.checked_mul(4) {
            Some(v) => v,
            None => return,
        };
        let probes_req = match count.checked_mul(8) {
            Some(v) => v,
            None => return,
        };
        if count == 0 || bounds.len() < bounds_req || probes.len() < probes_req {
            return;
        }

        let max_slot = slot_ids
            .iter()
            .copied()
            .filter(|&sid| sid >= 0 && (sid as usize) <= MAX_SLOT_ID)
            .max()
            .unwrap_or(0) as usize;
        if !self.ensure_slot(max_slot) {
            return;
        }

        let mut leaves = Vec::with_capacity(count);
        for i in 0..count {
            let sid = slot_ids[i];
            if sid < 0 {
                continue;
            }
            let su = sid as usize;
            if su > MAX_SLOT_ID || self.slot_to_leaf[su] != -1 {
                // Skip out-of-range or duplicate slot_ids to prevent OOM and ghost leaves
                continue;
            }
            let bbase = i * 4;
            let min_x = bounds[bbase];
            let min_y = bounds[bbase + 1];
            let max_x = bounds[bbase + 2];
            let max_y = bounds[bbase + 3];
            if !is_valid_aabb(min_x, min_y, max_x, max_y) {
                continue;
            }
            self.slot_probes[su * 8..(su + 1) * 8].copy_from_slice(&probes[i * 8..(i + 1) * 8]);

            let leaf = match self.allocate_node() {
                Some(id) => id,
                None => break,
            };
            let n = &mut self.nodes[leaf as usize];
            n.slot_id = sid;
            n.min_x = min_x;
            n.min_y = min_y;
            n.max_x = max_x;
            n.max_y = max_y;
            n.height = 0;
            self.slot_to_leaf[su] = leaf;
            leaves.push(leaf);
        }

        if leaves.is_empty() {
            return;
        }
        let len = leaves.len();
        self.root_index = self.build_recursive(&mut leaves[0..len]);
        if self.root_index != -1 {
            self.nodes[self.root_index as usize].parent = -1;
        }
    }

    fn build_recursive(&mut self, leaves: &mut [i32]) -> i32 {
        let count = leaves.len();
        if count == 0 {
            return -1;
        }
        if count == 1 {
            return leaves[0];
        }
        if count == 2 {
            let parent = match self.allocate_node() {
                Some(id) => id,
                None => return leaves[0],
            };
            let left = leaves[0];
            let right = leaves[1];
            let ln = self.nodes[left as usize];
            let rn = self.nodes[right as usize];
            {
                let p = &mut self.nodes[parent as usize];
                p.left = left;
                p.right = right;
                p.set_union(&ln, &rn);
                p.height = 1;
            }
            self.nodes[left as usize].parent = parent;
            self.nodes[right as usize].parent = parent;
            return parent;
        }

        let mut min_x = f32::INFINITY;
        let mut min_y = f32::INFINITY;
        let mut max_x = f32::NEG_INFINITY;
        let mut max_y = f32::NEG_INFINITY;
        for &id in leaves.iter() {
            let n = &self.nodes[id as usize];
            let cx = (n.min_x + n.max_x) * 0.5;
            let cy = (n.min_y + n.max_y) * 0.5;
            if cx < min_x {
                min_x = cx;
            }
            if cx > max_x {
                max_x = cx;
            }
            if cy < min_y {
                min_y = cy;
            }
            if cy > max_y {
                max_y = cy;
            }
        }

        let split_x = (max_x - min_x) >= (max_y - min_y);
        let mid = count / 2;
        let nodes_ref = &self.nodes;
        leaves.select_nth_unstable_by(mid, |&a, &b| {
            let na = &nodes_ref[a as usize];
            let nb = &nodes_ref[b as usize];
            let ca = if split_x { na.min_x + na.max_x } else { na.min_y + na.max_y };
            let cb = if split_x { nb.min_x + nb.max_x } else { nb.min_y + nb.max_y };
            ca.total_cmp(&cb)
        });

        let (left_slice, right_slice) = leaves.split_at_mut(mid);
        let left_child = self.build_recursive(left_slice);
        let right_child = self.build_recursive(right_slice);

        let parent = match self.allocate_node() {
            Some(id) => id,
            None => return left_child,
        };
        let ln = self.nodes[left_child as usize];
        let rn = self.nodes[right_child as usize];
        {
            let p = &mut self.nodes[parent as usize];
            p.left = left_child;
            p.right = right_child;
            p.set_union(&ln, &rn);
            p.height = 1 + ln.height.max(rn.height);
        }
        self.nodes[left_child as usize].parent = parent;
        self.nodes[right_child as usize].parent = parent;
        parent
    }

    pub fn query_circle(&self, cx: f32, cy: f32, radius: f32) -> Vec<i32> {
        if self.root_index == -1
            || !cx.is_finite()
            || !cy.is_finite()
            || !radius.is_finite()
            || radius < 0.0
        {
            return Vec::new();
        }
        let rad_sq = radius * radius;
        let mut results = Vec::with_capacity(32);
        let mut stack = Vec::with_capacity(64);
        stack.push(self.root_index);

        while let Some(curr) = stack.pop() {
            let n = &self.nodes[curr as usize];
            if !is_valid_aabb(n.min_x, n.min_y, n.max_x, n.max_y) {
                continue;
            }
            // Non-panicking clamp avoiding f32::clamp abort on NaN or inverted bounds
            let clamped_x = cx.max(n.min_x).min(n.max_x);
            let clamped_y = cy.max(n.min_y).min(n.max_y);
            let dx = cx - clamped_x;
            let dy = cy - clamped_y;
            if dx * dx + dy * dy <= rad_sq {
                if n.is_leaf() {
                    if n.slot_id >= 0 {
                        results.push(n.slot_id);
                    }
                } else {
                    stack.push(n.left);
                    stack.push(n.right);
                }
            }
        }
        results
    }

    pub fn query_rect(&self, min_x: f32, min_y: f32, max_x: f32, max_y: f32) -> Vec<i32> {
        if self.root_index == -1 {
            return Vec::new();
        }
        let mut results = Vec::with_capacity(32);
        let mut stack = Vec::with_capacity(64);
        stack.push(self.root_index);

        while let Some(curr) = stack.pop() {
            let n = &self.nodes[curr as usize];
            if n.min_x <= max_x && n.max_x >= min_x && n.min_y <= max_y && n.max_y >= min_y {
                if n.is_leaf() {
                    if n.slot_id >= 0 {
                        results.push(n.slot_id);
                    }
                } else {
                    stack.push(n.left);
                    stack.push(n.right);
                }
            }
        }
        results
    }

    pub fn query_polygon(&self, poly_xy: &[f32]) -> Vec<i32> {
        let vert_count = poly_xy.len() / 2;
        if vert_count < 3 || self.root_index == -1 {
            return Vec::new();
        }

        let mut min_x = f32::INFINITY;
        let mut min_y = f32::INFINITY;
        let mut max_x = f32::NEG_INFINITY;
        let mut max_y = f32::NEG_INFINITY;
        for i in 0..vert_count {
            let px = poly_xy[i * 2];
            let py = poly_xy[i * 2 + 1];
            if px < min_x {
                min_x = px;
            }
            if px > max_x {
                max_x = px;
            }
            if py < min_y {
                min_y = py;
            }
            if py > max_y {
                max_y = py;
            }
        }

        let candidates = self.query_rect(min_x, min_y, max_x, max_y);
        if candidates.is_empty() {
            return Vec::new();
        }

        let simplified_owned: Vec<f32>;
        let eff_poly: &[f32] = if vert_count > 48 {
            let step = (vert_count / 40).max(1);
            let mut s = Vec::with_capacity(96);
            for i in (0..vert_count).step_by(step) {
                s.push(poly_xy[i * 2]);
                s.push(poly_xy[i * 2 + 1]);
            }
            let lx = poly_xy[(vert_count - 1) * 2];
            let ly = poly_xy[(vert_count - 1) * 2 + 1];
            if s.len() >= 2 && (s[s.len() - 2] != lx || s[s.len() - 1] != ly) {
                s.push(lx);
                s.push(ly);
            }
            simplified_owned = s;
            &simplified_owned
        } else {
            poly_xy
        };

        let mut selected = Vec::with_capacity(candidates.len());
        for sid in candidates {
            let base = (sid as usize) * 8;
            if base + 8 > self.slot_probes.len() {
                continue;
            }
            let p = &self.slot_probes[base..base + 8];
            if p[0].is_nan() {
                continue;
            }
            if is_point_in_polygon(p[0], p[1], eff_poly)
                || is_point_in_polygon(p[2], p[3], eff_poly)
                || is_point_in_polygon(p[4], p[5], eff_poly)
                || is_point_in_polygon(p[6], p[7], eff_poly)
            {
                selected.push(sid);
            }
        }
        selected
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn test_bvh_rebuild_insert_remove_queries() {
        let mut bvh = NativeBvh::new(16);
        let ids = [0, 1];
        let bounds = [
            0.0f32, 0.0, 20.0, 20.0,
            100.0, 100.0, 120.0, 120.0,
        ];
        let probes = [
            10.0f32, 10.0, 0.0, 0.0, 20.0, 20.0, 10.0, 10.0,
            110.0, 110.0, 100.0, 100.0, 120.0, 120.0, 110.0, 110.0,
        ];
        bvh.rebuild(&ids, &bounds, &probes);
        assert_eq!(bvh.query_circle(10.0, 10.0, 5.0), vec![0]);
        assert_eq!(bvh.query_rect(95.0, 95.0, 125.0, 125.0), vec![1]);

        let square = [80.0f32, 80.0, 140.0, 80.0, 140.0, 140.0, 80.0, 140.0];
        assert_eq!(bvh.query_polygon(&square), vec![1]);

        bvh.insert(2, 12.0, 12.0, 18.0, 18.0, &[15.0, 15.0, 12.0, 12.0, 18.0, 18.0, 15.0, 15.0]);
        let mut hits = bvh.query_circle(15.0, 15.0, 4.0);
        hits.sort();
        assert_eq!(hits, vec![0, 2]);

        bvh.remove(0);
        assert_eq!(bvh.query_circle(15.0, 15.0, 4.0), vec![2]);
    }

    #[test]
    fn test_bvh_rejects_nan_inverted_huge_and_duplicate_slots() {
        let mut bvh = NativeBvh::new(16);
        let probe = [10.0f32, 10.0, 0.0, 0.0, 20.0, 20.0, 10.0, 10.0];
        // NaN, inverted, and out-of-range slot_ids must be ignored without panicking or OOM
        bvh.insert(0, f32::NAN, 0.0, 10.0, 10.0, &probe);
        bvh.insert(1, 20.0, 0.0, 10.0, 10.0, &probe);
        bvh.insert(i32::MAX, 0.0, 0.0, 10.0, 10.0, &probe);
        assert!(bvh.query_circle(10.0, 10.0, 50.0).is_empty());

        // Duplicate slot_id in rebuild must not leave ghost leaves after remove()
        let ids = [5, 5];
        let bounds = [0.0f32, 0.0, 10.0, 10.0, 20.0, 20.0, 30.0, 30.0];
        let probes = [
            5.0f32, 5.0, 0.0, 0.0, 10.0, 10.0, 5.0, 5.0,
            25.0, 25.0, 20.0, 20.0, 30.0, 30.0, 25.0, 25.0,
        ];
        bvh.rebuild(&ids, &bounds, &probes);
        bvh.remove(5);
        assert!(bvh.query_circle(5.0, 5.0, 50.0).is_empty());
        assert!(bvh.query_circle(f32::NAN, 5.0, 10.0).is_empty());
        assert!(bvh.query_circle(5.0, 5.0, -1.0).is_empty());
    }
}
