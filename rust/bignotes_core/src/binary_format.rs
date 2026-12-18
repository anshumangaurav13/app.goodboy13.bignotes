use flate2::read::ZlibDecoder;
use flate2::write::ZlibEncoder;
use flate2::Compression;
use std::io::{Read, Write};

pub const VERSION_V1_DEFLATED: u8 = 1;
pub const VERSION_V3_DEFLATED: u8 = 3;
pub const VERSION_V4_DEFLATED: u8 = 4;
pub const VERSION_V5_DEFLATED: u8 = 5;
pub const VERSION_V6_DEFLATED: u8 = 6;

const QUANTIZE_SCALE: f32 = 20.0;
const TWO_PI: f32 = std::f32::consts::TAU;

#[inline]
fn java_round_to_i32(v: f32) -> i32 {
    if !v.is_finite() {
        return 0;
    }
    (v + 0.5).floor() as i32
}

#[inline]
fn encode_orient_byte(orient_rad: f32) -> u8 {
    let mut norm = (orient_rad / TWO_PI + 0.5) % 1.0;
    if norm < 0.0 {
        norm += 1.0;
    }
    java_round_to_i32(norm * 255.0).clamp(0, 255) as u8
}

#[inline]
fn decode_orient_byte(b: u8) -> f32 {
    let norm = (b as f32) / 255.0;
    (norm - 0.5) * TWO_PI
}

/// Converts a Rust UTF-8 string into Java DataOutputStream Modified UTF-8 bytes
/// and appends it with a 2-byte big-endian unsigned length prefix.
fn write_java_utf(out: &mut Vec<u8>, s: &str) -> Result<(), ()> {
    let mut mutf8 = Vec::with_capacity(s.len());
    for ch in s.chars() {
        let code = ch as u32;
        if code >= 0x0001 && code <= 0x007F {
            mutf8.push(code as u8);
        } else if code == 0 || (code >= 0x0080 && code <= 0x07FF) {
            mutf8.push((0xC0 | (0x1F & (code >> 6))) as u8);
            mutf8.push((0x80 | (0x3F & code)) as u8);
        } else if code <= 0xFFFF {
            mutf8.push((0xE0 | (0x0F & (code >> 12))) as u8);
            mutf8.push((0x80 | (0x3F & (code >> 6))) as u8);
            mutf8.push((0x80 | (0x3F & code)) as u8);
        } else {
            // Supplementary Unicode -> encode UTF-16 surrogate pair in CESU-8 / MUTF-8
            let u = code - 0x10000;
            let hi = 0xD800 + ((u >> 10) & 0x3FF);
            let lo = 0xDC00 + (u & 0x3FF);
            for sur in [hi, lo] {
                mutf8.push((0xE0 | (0x0F & (sur >> 12))) as u8);
                mutf8.push((0x80 | (0x3F & (sur >> 6))) as u8);
                mutf8.push((0x80 | (0x3F & sur)) as u8);
            }
        }
    }
    if mutf8.len() > 65535 {
        return Err(());
    }
    out.extend_from_slice(&(mutf8.len() as u16).to_be_bytes());
    out.extend_from_slice(&mutf8);
    Ok(())
}

struct Reader<'a> {
    data: &'a [u8],
    pos: usize,
}

impl<'a> Reader<'a> {
    fn new(data: &'a [u8]) -> Self {
        Self { data, pos: 0 }
    }

    #[inline]
    fn read_u8(&mut self) -> Option<u8> {
        let b = *self.data.get(self.pos)?;
        self.pos += 1;
        Some(b)
    }

    #[inline]
    fn read_u16_be(&mut self) -> Option<u16> {
        let slice = self.data.get(self.pos..self.pos + 2)?;
        self.pos += 2;
        Some(u16::from_be_bytes([slice[0], slice[1]]))
    }

    #[inline]
    fn read_i16_be(&mut self) -> Option<i16> {
        let slice = self.data.get(self.pos..self.pos + 2)?;
        self.pos += 2;
        Some(i16::from_be_bytes([slice[0], slice[1]]))
    }

    #[inline]
    fn read_i32_be(&mut self) -> Option<i32> {
        let slice = self.data.get(self.pos..self.pos + 4)?;
        self.pos += 4;
        Some(i32::from_be_bytes([slice[0], slice[1], slice[2], slice[3]]))
    }

    #[inline]
    fn read_i64_be(&mut self) -> Option<i64> {
        let slice = self.data.get(self.pos..self.pos + 8)?;
        self.pos += 8;
        Some(i64::from_be_bytes([
            slice[0], slice[1], slice[2], slice[3], slice[4], slice[5], slice[6], slice[7],
        ]))
    }

    #[inline]
    fn read_f32_be(&mut self) -> Option<f32> {
        let slice = self.data.get(self.pos..self.pos + 4)?;
        self.pos += 4;
        Some(f32::from_be_bytes([slice[0], slice[1], slice[2], slice[3]]))
    }

    fn read_java_utf_to_utf8(&mut self) -> Option<String> {
        let len = self.read_u16_be()? as usize;
        let bytes = self.data.get(self.pos..self.pos + len)?;
        self.pos += len;

        // Fast path: pure ASCII without 0x00 / high bits
        if bytes.iter().all(|&b| b > 0 && b < 0x80) {
            return std::str::from_utf8(bytes).ok().map(|s| s.to_owned());
        }

        // General Modified UTF-8 -> UTF-16 units -> String
        let mut units = Vec::with_capacity(len);
        let mut i = 0;
        while i < len {
            let c = bytes[i];
            if c < 0x80 {
                units.push(c as u16);
                i += 1;
            } else if (c & 0xE0) == 0xC0 {
                if i + 1 >= len {
                    return None;
                }
                let c2 = bytes[i + 1];
                units.push((((c & 0x1F) as u16) << 6) | ((c2 & 0x3F) as u16));
                i += 2;
            } else if (c & 0xF0) == 0xE0 {
                if i + 2 >= len {
                    return None;
                }
                let c2 = bytes[i + 1];
                let c3 = bytes[i + 2];
                units.push(
                    (((c & 0x0F) as u16) << 12)
                        | (((c2 & 0x3F) as u16) << 6)
                        | ((c3 & 0x3F) as u16),
                );
                i += 3;
            } else {
                return None;
            }
        }
        String::from_utf16(&units).ok()
    }
}

/// Encodes V6 stroke payload in Java big-endian format and compresses with Zlib BEST_SPEED.
pub fn compress_strokes_v6(
    stroke_count: usize,
    stroke_id_utf8: &[u8],
    stroke_id_lens: &[i32],
    stroke_meta_ints: &[i32], // [toneId, paletteIndex, isInk, isHighlighter, pointCount] * S
    stroke_base_widths: &[f32],
    stroke_color_rgbs: &[i64],
    point_floats: &[f32], // [x, y, pressure, tilt, orientation, speed] * totalPts
    point_times: &[i64],  // [timeMillis] * totalPts
) -> Option<Vec<u8>> {
    let meta_req = stroke_count.checked_mul(5)?;
    if stroke_id_lens.len() < stroke_count
        || stroke_meta_ints.len() < meta_req
        || stroke_base_widths.len() < stroke_count
        || stroke_color_rgbs.len() < stroke_count
        || i32::try_from(stroke_count).is_err()
    {
        return None;
    }

    let initial_cap = stroke_count
        .saturating_mul(64)
        .saturating_add(128)
        .min(16 * 1024 * 1024);
    let mut raw = Vec::with_capacity(initial_cap);
    raw.extend_from_slice(&(stroke_count as i32).to_be_bytes());

    let mut id_cursor = 0usize;
    let mut pt_cursor = 0usize;

    for s in 0..stroke_count {
        let raw_id_len = stroke_id_lens[s];
        if raw_id_len < 0 {
            return None;
        }
        let id_len = raw_id_len as usize;
        let next_id_cursor = id_cursor.checked_add(id_len)?;
        let id_slice = stroke_id_utf8.get(id_cursor..next_id_cursor)?;
        id_cursor = next_id_cursor;
        let id_str = std::str::from_utf8(id_slice).ok()?;
        write_java_utf(&mut raw, id_str).ok()?;

        let m_base = s * 5;
        let tone_id = stroke_meta_ints[m_base];
        let palette_index = stroke_meta_ints[m_base + 1];
        let is_ink: u8 = if stroke_meta_ints[m_base + 2] != 0 { 1 } else { 0 };
        let is_hl: u8 = if stroke_meta_ints[m_base + 3] != 0 { 1 } else { 0 };
        let raw_pt_count = stroke_meta_ints[m_base + 4];
        if raw_pt_count < 0 {
            return None;
        }
        let pt_count = raw_pt_count as usize;
        if pt_count > MAX_POINTS_PER_STROKE as usize {
            return None;
        }

        raw.extend_from_slice(&tone_id.to_be_bytes());
        raw.extend_from_slice(&stroke_base_widths[s].to_be_bytes());
        raw.extend_from_slice(&stroke_color_rgbs[s].to_be_bytes());
        raw.extend_from_slice(&palette_index.to_be_bytes());
        raw.push(is_ink);
        raw.push(is_hl);
        raw.extend_from_slice(&(pt_count as i32).to_be_bytes());

        if pt_count > 0 {
            let next_pt_cursor = pt_cursor.checked_add(pt_count)?;
            if next_pt_cursor > MAX_TOTAL_POINTS {
                return None;
            }
            let pfloats_req = next_pt_cursor.checked_mul(6)?;
            if pfloats_req > point_floats.len() || next_pt_cursor > point_times.len() {
                return None;
            }
            let f0 = pt_cursor * 6;
            let mut last_x = point_floats[f0];
            let mut last_y = point_floats[f0 + 1];
            let p0 = java_round_to_i32(point_floats[f0 + 2].clamp(0.0, 1.0) * 255.0).clamp(0, 255) as u8;
            let mut last_time = point_times[pt_cursor];
            let t0 = java_round_to_i32(point_floats[f0 + 3].clamp(0.0, 1.0) * 255.0).clamp(0, 255) as u8;
            let o0 = encode_orient_byte(point_floats[f0 + 4]);
            let s0 = java_round_to_i32(point_floats[f0 + 5].clamp(0.0, 1.0) * 255.0).clamp(0, 255) as u8;

            raw.extend_from_slice(&last_x.to_be_bytes());
            raw.extend_from_slice(&last_y.to_be_bytes());
            raw.push(p0);
            raw.extend_from_slice(&last_time.to_be_bytes());
            raw.push(t0);
            raw.push(o0);
            raw.push(s0);

            for p in 1..pt_count {
                let idx = pt_cursor + p;
                let fb = idx * 6;
                let px = point_floats[fb];
                let py = point_floats[fb + 1];
                let dx_quant = java_round_to_i32((px - last_x) * QUANTIZE_SCALE).clamp(-32768, 32767) as i16;
                let dy_quant = java_round_to_i32((py - last_y) * QUANTIZE_SCALE).clamp(-32768, 32767) as i16;
                let pb = java_round_to_i32(point_floats[fb + 2].clamp(0.0, 1.0) * 255.0).clamp(0, 255) as u8;
                let time = point_times[idx];
                let dt = (time.wrapping_sub(last_time)) as i32;
                let tb = java_round_to_i32(point_floats[fb + 3].clamp(0.0, 1.0) * 255.0).clamp(0, 255) as u8;
                let ob = encode_orient_byte(point_floats[fb + 4]);
                let sb = java_round_to_i32(point_floats[fb + 5].clamp(0.0, 1.0) * 255.0).clamp(0, 255) as u8;

                raw.extend_from_slice(&dx_quant.to_be_bytes());
                raw.extend_from_slice(&dy_quant.to_be_bytes());
                raw.push(pb);
                raw.extend_from_slice(&dt.to_be_bytes());
                raw.push(tb);
                raw.push(ob);
                raw.push(sb);

                last_x += (dx_quant as f32) / QUANTIZE_SCALE;
                last_y += (dy_quant as f32) / QUANTIZE_SCALE;
                last_time += dt as i64;
            }
            pt_cursor += pt_count;
        }
    }

    let mut encoder = ZlibEncoder::new(Vec::with_capacity(raw.len() / 2 + 64), Compression::fast());
    encoder.write_all(&raw).ok()?;
    encoder.finish().ok()
}

/// Decompresses Zlib stroke payload (V1/V3/V4/V5/V6) into a flat little-endian unpack buffer
/// so Kotlin can construct Stroke & StrokePoint objects via a single ByteBuffer pass.
///
/// Output format (all integers/floats little-endian):
/// - `strokeCount: i32`
/// - For each stroke:
///   - `idLen: i32`, `idUtf8: [u8; idLen]`
///   - `toneId: i32`
///   - `baseWidth: f32`
///   - `colorRgb: i64`
///   - `paletteIndex: i32`
///   - `isInk: u8`, `isHighlighter: u8`
///   - `pointCount: i32`
///   - For each point (32 bytes):
///     - `x: f32, y: f32, pressure: f32, timeMillis: i64, tilt: f32, orientation: f32, speed: f32`
const MAX_INFLATED_BYTES: usize = 64 * 1024 * 1024;
const MAX_STROKES: i32 = 500_000;
const MAX_POINTS_PER_STROKE: i32 = 2_000_000;
const MAX_TOTAL_POINTS: usize = 10_000_000;
const MAX_OUT_BYTES: usize = 384 * 1024 * 1024;

pub fn decompress_strokes_block(compressed: &[u8], version: u8) -> Option<Vec<u8>> {
    if version != VERSION_V1_DEFLATED
        && version != VERSION_V3_DEFLATED
        && version != VERSION_V4_DEFLATED
        && version != VERSION_V5_DEFLATED
        && version != VERSION_V6_DEFLATED
    {
        return None;
    }

    let mut decoder = ZlibDecoder::new(compressed).take((MAX_INFLATED_BYTES + 1) as u64);
    let initial_cap = compressed.len().saturating_mul(3).min(1024 * 1024);
    let mut inflated = Vec::with_capacity(initial_cap);
    decoder.read_to_end(&mut inflated).ok()?;
    if inflated.len() > MAX_INFLATED_BYTES {
        return None;
    }

    let mut r = Reader::new(&inflated);
    let stroke_count = r.read_i32_be()?;
    if stroke_count < 0 || stroke_count > MAX_STROKES {
        return None;
    }

    let mut out = Vec::with_capacity(inflated.len().min(4 * 1024 * 1024));
    out.extend_from_slice(&stroke_count.to_le_bytes());

    let has_highlighter = version >= VERSION_V3_DEFLATED;
    let has_stylus_dyn = version >= VERSION_V6_DEFLATED;
    let mut total_points: usize = 0;

    for _ in 0..stroke_count {
        let stroke_id = r.read_java_utf_to_utf8()?;
        let tone_id = r.read_i32_be()?;
        let base_width = r.read_f32_be()?;
        let color_rgb = r.read_i64_be()?;
        let palette_index = r.read_i32_be()?;
        let is_ink = if r.read_u8()? != 0 { 1u8 } else { 0u8 };
        let is_hl = if has_highlighter {
            if r.read_u8()? != 0 { 1u8 } else { 0u8 }
        } else {
            0u8
        };
        let point_count = r.read_i32_be()?;
        if point_count < 0 || point_count > MAX_POINTS_PER_STROKE {
            return None;
        }
        total_points = total_points.checked_add(point_count as usize)?;
        if total_points > MAX_TOTAL_POINTS {
            return None;
        }

        let id_bytes = stroke_id.as_bytes();
        let entry_bytes = 26usize
            .checked_add(id_bytes.len())?
            .checked_add((point_count as usize).checked_mul(32)?)?;
        if out.len().checked_add(entry_bytes)? > MAX_OUT_BYTES {
            return None;
        }
        let id_len_i32 = i32::try_from(id_bytes.len()).ok()?;
        out.extend_from_slice(&id_len_i32.to_le_bytes());
        out.extend_from_slice(id_bytes);
        out.extend_from_slice(&tone_id.to_le_bytes());
        out.extend_from_slice(&base_width.to_le_bytes());
        out.extend_from_slice(&color_rgb.to_le_bytes());
        out.extend_from_slice(&palette_index.to_le_bytes());
        out.push(is_ink);
        out.push(is_hl);
        out.extend_from_slice(&point_count.to_le_bytes());

        if point_count > 0 {
            let mut cur_x = r.read_f32_be()?;
            let mut cur_y = r.read_f32_be()?;
            let cur_p = (r.read_u8()? as f32) / 255.0;
            let mut cur_time = r.read_i64_be()?;
            let (init_tilt, init_orient, init_speed) = if has_stylus_dyn {
                let t = (r.read_u8()? as f32) / 255.0;
                let o = decode_orient_byte(r.read_u8()?);
                let s = (r.read_u8()? as f32) / 255.0;
                (t, o, s)
            } else {
                (0.0, 0.0, 0.0)
            };

            out.extend_from_slice(&cur_x.to_le_bytes());
            out.extend_from_slice(&cur_y.to_le_bytes());
            out.extend_from_slice(&cur_p.to_le_bytes());
            out.extend_from_slice(&cur_time.to_le_bytes());
            out.extend_from_slice(&init_tilt.to_le_bytes());
            out.extend_from_slice(&init_orient.to_le_bytes());
            out.extend_from_slice(&init_speed.to_le_bytes());

            for _ in 1..point_count {
                let dx = r.read_i16_be()?;
                let dy = r.read_i16_be()?;
                let raw_p = r.read_u8()?;
                let dt = r.read_i32_be()?;
                let (pt_tilt, pt_orient, pt_speed) = if has_stylus_dyn {
                    let t = (r.read_u8()? as f32) / 255.0;
                    let o = decode_orient_byte(r.read_u8()?);
                    let s = (r.read_u8()? as f32) / 255.0;
                    (t, o, s)
                } else {
                    (0.0, 0.0, 0.0)
                };

                cur_x += (dx as f32) / QUANTIZE_SCALE;
                cur_y += (dy as f32) / QUANTIZE_SCALE;
                let pt_p = (raw_p as f32) / 255.0;
                cur_time = cur_time.wrapping_add(dt as i64);

                out.extend_from_slice(&cur_x.to_le_bytes());
                out.extend_from_slice(&cur_y.to_le_bytes());
                out.extend_from_slice(&pt_p.to_le_bytes());
                out.extend_from_slice(&cur_time.to_le_bytes());
                out.extend_from_slice(&pt_tilt.to_le_bytes());
                out.extend_from_slice(&pt_orient.to_le_bytes());
                out.extend_from_slice(&pt_speed.to_le_bytes());
            }
        }
    }

    Some(out)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn test_v6_roundtrip() {
        let id = "stroke-123";
        let compressed = compress_strokes_v6(
            1,
            id.as_bytes(),
            &[id.len() as i32],
            &[2, 1, 1, 0, 2],
            &[4.5],
            &[0xFF112233u32 as i64],
            &[
                10.0, 20.0, 0.5, 0.25, 1.0, 0.4,
                25.5, 32.0, 0.8, 0.5, -1.0, 0.7,
            ],
            &[1000, 1016],
        )
        .expect("compress should succeed");

        let unpacked = decompress_strokes_block(&compressed, VERSION_V6_DEFLATED)
            .expect("decompress should succeed");

        let stroke_count = i32::from_le_bytes(unpacked[0..4].try_into().unwrap());
        assert_eq!(stroke_count, 1);
        let id_len = i32::from_le_bytes(unpacked[4..8].try_into().unwrap()) as usize;
        assert_eq!(&unpacked[8..8 + id_len], id.as_bytes());
        let p_off = 8 + id_len;
        let tone_id = i32::from_le_bytes(unpacked[p_off..p_off + 4].try_into().unwrap());
        assert_eq!(tone_id, 2);
        let base_w = f32::from_le_bytes(unpacked[p_off + 4..p_off + 8].try_into().unwrap());
        assert_eq!(base_w, 4.5);
        let pt_count = i32::from_le_bytes(unpacked[p_off + 22..p_off + 26].try_into().unwrap());
        assert_eq!(pt_count, 2);
        let pts_start = p_off + 26;
        let x0 = f32::from_le_bytes(unpacked[pts_start..pts_start + 4].try_into().unwrap());
        let y0 = f32::from_le_bytes(unpacked[pts_start + 4..pts_start + 8].try_into().unwrap());
        let x1 = f32::from_le_bytes(unpacked[pts_start + 32..pts_start + 36].try_into().unwrap());
        let y1 = f32::from_le_bytes(unpacked[pts_start + 36..pts_start + 40].try_into().unwrap());
        assert!((x0 - 10.0).abs() < 1e-4);
        assert!((y0 - 20.0).abs() < 1e-4);
        assert!((x1 - 25.5).abs() < 0.1);
        assert!((y1 - 32.0).abs() < 0.1);
    }

    #[test]
    fn test_decompression_bomb_rejected() {
        use flate2::write::ZlibEncoder;
        use flate2::Compression;
        use std::io::Write;

        let chunk = vec![0u8; 1024 * 1024];
        let mut encoder = ZlibEncoder::new(Vec::new(), Compression::best());
        for _ in 0..66 {
            encoder.write_all(&chunk).unwrap();
        }
        let bomb = encoder.finish().unwrap();
        assert!(decompress_strokes_block(&bomb, VERSION_V6_DEFLATED).is_none());
    }
}
