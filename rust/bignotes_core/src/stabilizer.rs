pub const STATE_FLOATS: usize = 17;
pub const OUTPUT_POINT_FLOATS: usize = 7;

// Float state indices:
// 0: has_started (0.0 or 1.0)
// 1: last_raw_x, 2: last_raw_y, 3: last_raw_p
// 4: anchor_x, 5: anchor_y, 6: smoothed_speed_world_per_sec
// 7: tip_x, 8: tip_y, 9: tip_vx, 10: tip_vy
// 11: smoothed_pressure, 12: smoothed_tilt_x, 13: smoothed_tilt_y
// 14: last_tilt, 15: last_orientation, 16: last_speed

pub fn stabilizer_start(
    fstate: &mut [f32],
    lstate: &mut [i64],
    x: f32,
    y: f32,
    pressure: f32,
    time_nanos: i64,
    tilt: f32,
    orientation: f32,
    speed: f32,
    out_pt: &mut [f32],
) -> bool {
    if fstate.len() < STATE_FLOATS || lstate.is_empty() || out_pt.len() < OUTPUT_POINT_FLOATS {
        return false;
    }

    let sp = pressure.clamp(0.01, 1.0);
    let ct = tilt.clamp(0.0, 1.0);
    let cs = speed.clamp(0.0, 1.0);

    fstate[0] = 1.0;
    fstate[1] = x;
    fstate[2] = y;
    fstate[3] = pressure;
    lstate[0] = time_nanos;

    fstate[4] = x;
    fstate[5] = y;
    fstate[6] = 0.0;

    fstate[7] = x;
    fstate[8] = y;
    fstate[9] = 0.0;
    fstate[10] = 0.0;

    fstate[11] = sp;
    fstate[12] = ct * orientation.cos();
    fstate[13] = ct * orientation.sin();
    fstate[14] = ct;
    fstate[15] = orientation;
    fstate[16] = cs;

    out_pt[0] = x;
    out_pt[1] = y;
    out_pt[2] = sp;
    out_pt[3] = ct;
    out_pt[4] = orientation;
    out_pt[5] = cs;
    out_pt[6] = 1.0;
    true
}

pub fn stabilizer_update(
    fstate: &mut [f32],
    lstate: &mut [i64],
    enabled: bool,
    level: f32,
    raw_x: f32,
    raw_y: f32,
    raw_pressure: f32,
    time_nanos: i64,
    raw_tilt: f32,
    raw_orientation: f32,
    raw_speed: f32,
    out_pt: &mut [f32],
) -> bool {
    if fstate.len() < STATE_FLOATS || lstate.is_empty() || out_pt.len() < OUTPUT_POINT_FLOATS {
        return false;
    }

    if fstate[0] < 0.5 {
        return stabilizer_start(
            fstate,
            lstate,
            raw_x,
            raw_y,
            raw_pressure,
            time_nanos,
            raw_tilt,
            raw_orientation,
            raw_speed,
            out_pt,
        );
    }

    let c_tilt = raw_tilt.clamp(0.0, 1.0);
    let c_speed = raw_speed.clamp(0.0, 1.0);
    let lvl = level.clamp(0.0, 1.0);

    if !enabled || lvl <= 0.001 {
        fstate[1] = raw_x;
        fstate[2] = raw_y;
        fstate[3] = raw_pressure;
        lstate[0] = time_nanos;
        fstate[7] = raw_x;
        fstate[8] = raw_y;
        fstate[9] = 0.0;
        fstate[10] = 0.0;
        fstate[11] = raw_pressure;
        fstate[14] = c_tilt;
        fstate[15] = raw_orientation;
        fstate[16] = c_speed;

        out_pt[0] = raw_x;
        out_pt[1] = raw_y;
        out_pt[2] = raw_pressure;
        out_pt[3] = c_tilt;
        out_pt[4] = raw_orientation;
        out_pt[5] = c_speed;
        out_pt[6] = 1.0;
        return true;
    }

    let last_time = lstate[0];
    let dt_nanos = if last_time > 0 && time_nanos > last_time {
        time_nanos - last_time
    } else {
        1_000_000
    };
    let dt_sec = ((dt_nanos as f32) / 1_000_000_000.0).clamp(0.0005, 0.050);

    let raw_dist = (raw_x - fstate[1]).hypot(raw_y - fstate[2]);
    let inst_speed = raw_dist / dt_sec;
    fstate[6] = fstate[6] * 0.70 + inst_speed * 0.30;

    let speed_factor = (fstate[6] / (fstate[6] + 600.0)).clamp(0.0, 1.0);

    let tau_wobble = (0.012 + 0.038 * lvl) * (1.0 - 0.75 * speed_factor);
    let alpha_wobble = (1.0 - (-dt_sec / tau_wobble).exp()).clamp(0.05, 1.0);
    fstate[4] += alpha_wobble * (raw_x - fstate[4]);
    fstate[5] += alpha_wobble * (raw_y - fstate[5]);

    let base_omega = 18.0 + 150.0 * (1.0 - lvl).powf(1.5);
    let eff_omega = base_omega * (1.0 + 1.25 * speed_factor);

    let dx = fstate[7] - fstate[4];
    let dy = fstate[8] - fstate[5];
    let decay = (-eff_omega * dt_sec).exp();
    let temp_x = fstate[9] + eff_omega * dx;
    let temp_y = fstate[10] + eff_omega * dy;

    fstate[7] = fstate[4] + (dx + temp_x * dt_sec) * decay;
    fstate[8] = fstate[5] + (dy + temp_y * dt_sec) * decay;
    fstate[9] = (fstate[9] - eff_omega * temp_x * dt_sec) * decay;
    fstate[10] = (fstate[10] - eff_omega * temp_y * dt_sec) * decay;

    let tau_pressure = 0.015 + 0.035 * lvl;
    let alpha_pressure = (1.0 - (-dt_sec / tau_pressure).exp()).clamp(0.05, 1.0);
    fstate[11] += alpha_pressure * (raw_pressure - fstate[11]);

    let raw_tx = c_tilt * raw_orientation.cos();
    let raw_ty = c_tilt * raw_orientation.sin();
    fstate[12] += alpha_pressure * (raw_tx - fstate[12]);
    fstate[13] += alpha_pressure * (raw_ty - fstate[13]);

    let last_tilt = fstate[12].hypot(fstate[13]).clamp(0.0, 1.0);
    let last_orient = if last_tilt > 0.01 {
        fstate[13].atan2(fstate[12])
    } else {
        raw_orientation
    };

    fstate[14] = last_tilt;
    fstate[15] = last_orient;
    fstate[16] = c_speed;
    fstate[1] = raw_x;
    fstate[2] = raw_y;
    fstate[3] = raw_pressure;
    lstate[0] = time_nanos;

    out_pt[0] = fstate[7];
    out_pt[1] = fstate[8];
    out_pt[2] = fstate[11].clamp(0.01, 1.0);
    out_pt[3] = last_tilt;
    out_pt[4] = last_orient;
    out_pt[5] = c_speed;
    out_pt[6] = 1.0;
    true
}

pub fn stabilizer_finish(
    fstate: &mut [f32],
    lstate: &mut [i64],
    enabled: bool,
    level: f32,
    raw_x: f32,
    raw_y: f32,
    raw_pressure: f32,
    time_nanos: i64,
    raw_tilt: f32,
    raw_orientation: f32,
    raw_speed: f32,
    out_pts: &mut [f32],
    out_nanos: &mut [i64],
) -> usize {
    if fstate.len() < STATE_FLOATS || lstate.is_empty() || out_pts.len() < OUTPUT_POINT_FLOATS * 4 || out_nanos.len() < 4 {
        return 0;
    }

    let lvl = level.clamp(0.0, 1.0);
    if fstate[0] < 0.5 || !enabled || lvl <= 0.001 {
        fstate.fill(0.0);
        fstate[11] = 0.5;
        lstate[0] = 0;

        out_pts[0] = raw_x;
        out_pts[1] = raw_y;
        out_pts[2] = raw_pressure;
        out_pts[3] = raw_tilt;
        out_pts[4] = raw_orientation;
        out_pts[5] = raw_speed;
        out_pts[6] = 1.0;
        out_nanos[0] = time_nanos;
        return 1;
    }

    let mut count = 0usize;
    let remaining_dist = (raw_x - fstate[7]).hypot(raw_y - fstate[8]);
    if remaining_dist > 0.5 {
        let catchup_omega = 120.0f32;
        let substep_dt = 0.006f32;
        let steps = if remaining_dist > 4.0 { 3 } else { 2 };
        let last_time = lstate[0];
        let p_clamped = fstate[11].clamp(0.01, 1.0);

        for s in 1..=steps {
            let dx = fstate[7] - raw_x;
            let dy = fstate[8] - raw_y;
            let decay = (-catchup_omega * substep_dt).exp();
            let temp_x = fstate[9] + catchup_omega * dx;
            let temp_y = fstate[10] + catchup_omega * dy;

            fstate[7] = raw_x + (dx + temp_x * substep_dt) * decay;
            fstate[8] = raw_y + (dy + temp_y * substep_dt) * decay;
            fstate[9] = (fstate[9] - catchup_omega * temp_x * substep_dt) * decay;
            fstate[10] = (fstate[10] - catchup_omega * temp_y * substep_dt) * decay;

            let base = count * OUTPUT_POINT_FLOATS;
            out_pts[base] = fstate[7];
            out_pts[base + 1] = fstate[8];
            out_pts[base + 2] = p_clamped;
            out_pts[base + 3] = fstate[14];
            out_pts[base + 4] = fstate[15];
            out_pts[base + 5] = fstate[16];
            out_pts[base + 6] = 1.0;
            out_nanos[count] = last_time + (s as i64) * 2_000_000;
            count += 1;
        }
    }

    let base = count * OUTPUT_POINT_FLOATS;
    out_pts[base] = raw_x;
    out_pts[base + 1] = raw_y;
    out_pts[base + 2] = raw_pressure.clamp(0.01, 1.0);
    out_pts[base + 3] = raw_tilt.clamp(0.0, 1.0);
    out_pts[base + 4] = raw_orientation;
    out_pts[base + 5] = raw_speed.clamp(0.0, 1.0);
    out_pts[base + 6] = 1.0;
    out_nanos[count] = time_nanos;
    count += 1;

    fstate.fill(0.0);
    fstate[11] = 0.5;
    lstate[0] = 0;

    count
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn test_stabilizer_smooths_and_converges_on_finish() {
        let mut fstate = [0.0f32; STATE_FLOATS];
        let mut lstate = [0i64; 1];
        let mut out_pt = [0.0f32; OUTPUT_POINT_FLOATS];

        assert!(stabilizer_start(&mut fstate, &mut lstate, 0.0, 0.0, 0.5, 1_000_000, 0.0, 0.0, 0.0, &mut out_pt));
        assert!(stabilizer_update(&mut fstate, &mut lstate, true, 0.7, 50.0, 0.0, 0.8, 9_000_000, 0.0, 0.0, 0.2, &mut out_pt));
        assert!(out_pt[0] > 0.0 && out_pt[0] < 50.0);

        let mut finish_pts = [0.0f32; OUTPUT_POINT_FLOATS * 4];
        let mut finish_nanos = [0i64; 4];
        let cnt = stabilizer_finish(
            &mut fstate, &mut lstate, true, 0.7, 60.0, 0.0, 0.6, 17_000_000, 0.0, 0.0, 0.1,
            &mut finish_pts, &mut finish_nanos,
        );
        assert!(cnt >= 2);
        let last_base = (cnt - 1) * OUTPUT_POINT_FLOATS;
        assert_eq!(finish_pts[last_base], 60.0);
        assert_eq!(finish_pts[last_base + 1], 0.0);
    }
}
