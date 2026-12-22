//! The Android decoder writes PCM to a pipe. Neither side buffers a full track.
use audio2mp3_core::{Bitrate, EncoderConfig, Mp3Encoder, PcmConverter, SampleFormat};
use jni::{JNIEnv, objects::JObject, sys::jint};
use std::{
    fs::File,
    io::{Read, Write},
    os::fd::BorrowedFd,
};

fn transcode(mut input: impl Read, mut out: impl Write, hz: u32, channels: u8) -> Option<()> {
    let mut converter = PcmConverter::new(hz, channels, SampleFormat::S16).ok()?;
    let mut encoder = Mp3Encoder::new(EncoderConfig {
        sample_rate: converter.out_rate(),
        channels: converter.out_channels(),
        bitrate: Bitrate::Kbps192,
    })
    .ok()?;
    let mut raw = [0u8; 8192];
    let mut pcm = vec![
        0;
        converter
            .max_output_samples(raw.len() + 16)
            .max(converter.max_flush_samples())
    ];
    let mut bytes = Vec::with_capacity(16384);
    let mut received = false;
    loop {
        let n = input.read(&mut raw).ok()?;
        let samples = if n == 0 {
            converter.flush_into(&mut pcm).ok()?
        } else {
            received = true;
            converter.process_into(&raw[..n], &mut pcm).ok()?
        };
        bytes.clear();
        encoder.encode(&pcm[..samples], &mut bytes).ok()?;
        if n == 0 {
            encoder.flush(&mut bytes).ok()?;
        }
        out.write_all(&bytes).ok()?;
        if n == 0 {
            break;
        }
    }
    out.flush().ok()?;
    received.then_some(())
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_nekodl_NativeEngine_mp3(
    _env: JNIEnv,
    _instance: JObject,
    input: jint,
    output: jint,
    rate: jint,
    channels: jint,
) -> jint {
    if input < 0 || output < 0 || !(1..=8).contains(&channels) {
        return 8;
    }
    let result = std::panic::catch_unwind(|| {
        // SAFETY: the pipe and target remain owned by Kotlin throughout this call.
        let open = |fd| {
            unsafe { BorrowedFd::borrow_raw(fd) }
                .try_clone_to_owned()
                .ok()
                .map(File::from)
        };
        transcode(open(input)?, open(output)?, rate as u32, channels as u8)
    });
    if matches!(result, Ok(Some(()))) { 0 } else { 8 }
}

#[test]
fn streams_mp3() {
    let mut output = vec![];
    let pcm: Vec<u8> = (0..44100)
        .flat_map(|i| (((i as f64 * 0.06).sin() * 16000.0) as i16).to_le_bytes())
        .collect();
    assert_eq!(transcode(&pcm[..], &mut output, 44100, 1), Some(()));
    assert!((23000..26000).contains(&output.len()));
    assert_eq!(output[0], 0xff);
    assert_eq!(output[1] & 0xe0, 0xe0);
    assert_eq!(transcode(&[][..], Vec::new(), 44100, 2), None);
}
