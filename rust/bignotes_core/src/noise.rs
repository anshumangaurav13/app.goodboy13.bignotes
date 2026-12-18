pub const TEXTURE_SIZE: usize = 512;

const GRADIENTS_X: [f32; 8] = [1.0, -1.0, 0.0, 0.0, 0.7071, -0.7071, 0.7071, -0.7071];
const GRADIENTS_Y: [f32; 8] = [0.0, 0.0, 1.0, -1.0, 0.7071, 0.7071, -0.7071, -0.7071];

const BASE_PERM: [u8; 256] = [
    151, 160, 137, 91, 90, 15, 131, 13, 201, 95, 96, 53, 194, 233, 7, 225, 140, 36, 103, 30, 69, 142,
    8, 99, 37, 240, 21, 10, 23, 190, 6, 148, 247, 120, 234, 75, 0, 26, 197, 62, 94, 252, 219, 203, 117,
    35, 11, 32, 57, 177, 33, 88, 237, 149, 56, 87, 174, 20, 125, 136, 171, 168, 68, 175, 74, 165, 71,
    134, 139, 48, 27, 166, 77, 146, 158, 231, 83, 111, 229, 122, 60, 211, 133, 230, 220, 105, 92, 41,
    55, 46, 245, 40, 244, 102, 143, 54, 65, 25, 63, 161, 1, 216, 80, 73, 209, 76, 132, 187, 208, 89,
    18, 169, 200, 196, 135, 130, 116, 188, 159, 86, 164, 100, 109, 198, 173, 186, 3, 64, 52, 217, 226,
    250, 124, 123, 5, 202, 38, 147, 118, 126, 255, 82, 85, 212, 207, 206, 59, 227, 47, 16, 58, 17, 182,
    189, 28, 42, 223, 183, 170, 213, 119, 248, 152, 2, 44, 154, 163, 70, 221, 153, 101, 155, 167, 43,
    172, 9, 129, 22, 39, 253, 19, 98, 108, 110, 79, 113, 224, 232, 178, 185, 112, 104, 218, 246, 97,
    228, 251, 34, 242, 193, 238, 210, 144, 12, 191, 179, 162, 241, 81, 51, 145, 235, 249, 14, 239,
    107, 49, 192, 214, 31, 181, 199, 106, 157, 184, 84, 204, 176, 115, 121, 50, 45, 127, 4, 150, 254,
    138, 236, 205, 93, 222, 114, 67, 29, 24, 72, 243, 141, 128, 195, 78, 66, 215, 61, 156, 180,
];

const fn build_perm() -> [usize; 512] {
    let mut out = [0usize; 512];
    let mut i = 0;
    while i < 256 {
        let v = BASE_PERM[i] as usize;
        out[i] = v;
        out[i + 256] = v;
        i += 1;
    }
    out
}

const PERM: [usize; 512] = build_perm();

#[inline]
fn fade(t: f32) -> f32 {
    t * t * t * (t * (t * 6.0 - 15.0) + 10.0)
}

#[inline]
fn grad(hash: usize, x: f32, y: f32) -> f32 {
    let h = hash & 7;
    GRADIENTS_X[h] * x + GRADIENTS_Y[h] * y
}

#[inline]
fn seamless_noise(x: f32, y: f32, period_w: i32, period_h: i32) -> f32 {
    let x_floor = x.floor() as i32;
    let y_floor = y.floor() as i32;
    let x0 = ((x_floor % period_w) + period_w) % period_w;
    let y0 = ((y_floor % period_h) + period_h) % period_h;
    let x1 = ((x0 + 1) % period_w) as usize;
    let y1 = ((y0 + 1) % period_h) as usize;
    let x0 = x0 as usize;
    let y0 = y0 as usize;

    let u = x - (x_floor as f32);
    let v = y - (y_floor as f32);

    let fu = fade(u);
    let fv = fade(v);

    let g00 = grad(PERM[PERM[x0] + y0], u, v);
    let g10 = grad(PERM[PERM[x1] + y0], u - 1.0, v);
    let g01 = grad(PERM[PERM[x0] + y1], u, v - 1.0);
    let g11 = grad(PERM[PERM[x1] + y1], u - 1.0, v - 1.0);

    let nx0 = g00 + fu * (g10 - g00);
    let nx1 = g01 + fu * (g11 - g01);
    nx0 + fv * (nx1 - nx0)
}

pub fn generate_raw_noise_into(out: &mut [u8]) -> bool {
    let pixel_count = TEXTURE_SIZE * TEXTURE_SIZE;
    if out.len() < pixel_count {
        return false;
    }

    let mut float_buf = vec![0.0f32; pixel_count];
    let mut min_val = f32::MAX;
    let mut max_val = f32::MIN;
    let inv_size = 1.0f32 / (TEXTURE_SIZE as f32);

    for y in 0..TEXTURE_SIZE {
        let v = (y as f32) * inv_size;
        let row_offset = y * TEXTURE_SIZE;
        for x in 0..TEXTURE_SIZE {
            let u = (x as f32) * inv_size;
            let mut total = 0.0f32;
            let mut amp = 0.40f32;
            let mut freq = 10i32;
            for _ in 0..5 {
                let ff = freq as f32;
                total += seamless_noise(u * ff, v * ff, freq, freq) * amp;
                amp *= 0.50;
                freq *= 2;
            }
            float_buf[row_offset + x] = total;
            if total < min_val {
                min_val = total;
            }
            if total > max_val {
                max_val = total;
            }
        }
    }

    let range = (max_val - min_val).max(1e-4f32);
    for i in 0..pixel_count {
        let mut norm = ((float_buf[i] - min_val) / range).clamp(0.0, 1.0);
        norm = norm * norm * (3.0 - 2.0 * norm);
        out[i] = (norm * 255.0) as u8;
    }
    true
}

pub fn generate_multiscale_rg_into(out: &mut [u8]) -> bool {
    let pixel_count = TEXTURE_SIZE * TEXTURE_SIZE;
    if out.len() < pixel_count * 2 {
        return false;
    }

    let mut coarse_buf = vec![0.0f32; pixel_count];
    let mut fiber_buf = vec![0.0f32; pixel_count];
    let mut min_c = f32::MAX;
    let mut max_c = f32::MIN;
    let mut min_f = f32::MAX;
    let mut max_f = f32::MIN;
    let inv_size = 1.0f32 / (TEXTURE_SIZE as f32);

    for y in 0..TEXTURE_SIZE {
        let v = (y as f32) * inv_size;
        let row_offset = y * TEXTURE_SIZE;
        for x in 0..TEXTURE_SIZE {
            let u = (x as f32) * inv_size;

            let mut coarse = 0.0f32;
            let mut amp_c = 0.45f32;
            let mut freq_c = 8i32;
            for _ in 0..4 {
                let ff = freq_c as f32;
                coarse += seamless_noise(u * ff, v * ff, freq_c, freq_c) * amp_c;
                amp_c *= 0.50;
                freq_c *= 2;
            }

            let f1 = seamless_noise(u * 24.0, v * 96.0, 24, 96) * 0.42;
            let f2 = seamless_noise(u * 96.0 + 0.31, v * 24.0 + 0.17, 96, 24) * 0.42;
            let f3 = seamless_noise(u * 128.0, v * 128.0, 128, 128) * 0.25;
            let f4 = seamless_noise(u * 256.0, v * 256.0, 256, 256) * 0.15;
            let fiber = f1 + f2 + f3 + f4;

            let idx = row_offset + x;
            coarse_buf[idx] = coarse;
            fiber_buf[idx] = fiber;
            if coarse < min_c {
                min_c = coarse;
            }
            if coarse > max_c {
                max_c = coarse;
            }
            if fiber < min_f {
                min_f = fiber;
            }
            if fiber > max_f {
                max_f = fiber;
            }
        }
    }

    let range_c = (max_c - min_c).max(1e-4f32);
    let range_f = (max_f - min_f).max(1e-4f32);
    for i in 0..pixel_count {
        let mut norm_c = ((coarse_buf[i] - min_c) / range_c).clamp(0.0, 1.0);
        norm_c = norm_c * norm_c * (3.0 - 2.0 * norm_c);
        let mut norm_f = ((fiber_buf[i] - min_f) / range_f).clamp(0.0, 1.0);
        norm_f = norm_f * norm_f * (3.0 - 2.0 * norm_f);

        out[i * 2] = (norm_c * 255.0) as u8;
        out[i * 2 + 1] = (norm_f * 255.0) as u8;
    }
    true
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn test_generate_raw_noise() {
        let mut buf = vec![0u8; TEXTURE_SIZE * TEXTURE_SIZE];
        assert!(generate_raw_noise_into(&mut buf));
        assert_eq!(*buf.iter().min().unwrap(), 0);
        assert_eq!(*buf.iter().max().unwrap(), 255);
    }

    #[test]
    fn test_generate_multiscale_rg_noise() {
        let mut buf = vec![0u8; TEXTURE_SIZE * TEXTURE_SIZE * 2];
        assert!(generate_multiscale_rg_into(&mut buf));
        let r_min = buf.iter().step_by(2).copied().min().unwrap();
        let r_max = buf.iter().step_by(2).copied().max().unwrap();
        let g_min = buf.iter().skip(1).step_by(2).copied().min().unwrap();
        let g_max = buf.iter().skip(1).step_by(2).copied().max().unwrap();
        assert_eq!(r_min, 0);
        assert_eq!(r_max, 255);
        assert_eq!(g_min, 0);
        assert_eq!(g_max, 255);
    }
}
