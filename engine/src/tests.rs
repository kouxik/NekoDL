use super::*;
use rustls::{ServerConfig, ServerConnection, StreamOwned, pki_types::PrivatePkcs8KeyDer};
use std::{
    io::Read,
    net::TcpListener,
    sync::{Arc, Mutex},
    thread,
};

#[derive(Default, Clone)]
struct Memory(Arc<Mutex<Vec<u8>>>);
impl Write for Memory {
    fn write(&mut self, data: &[u8]) -> std::io::Result<usize> {
        self.0.lock().unwrap().extend_from_slice(data);
        Ok(data.len())
    }
    fn flush(&mut self) -> std::io::Result<()> {
        Ok(())
    }
}
#[derive(Default)]
struct Capture {
    memory: Memory,
    kind: Option<Kind>,
    last: (i64, i64),
    cancel: bool,
    partial: Option<Partial>,
    appended: bool,
}
impl Sink for Capture {
    type Output = Memory;
    fn partial(&mut self) -> Result<Option<Partial>> {
        Ok(self.partial.clone())
    }
    fn prepare(&mut self, _: &str, append: bool) -> Result<()> {
        self.appended = append;
        Ok(())
    }
    fn open(&mut self, kind: Kind) -> Result<Memory> {
        self.kind = Some(kind);
        Ok(self.memory.clone())
    }
    fn report(&mut self, bytes: i64, total: i64) -> Result<()> {
        self.last = (bytes, total);
        if self.cancel {
            Err(Failure::Cancelled)
        } else {
            Ok(())
        }
    }
}

// Loopback only. The temporary root is scoped to this test client.
fn fixture(replies: Vec<Vec<u8>>) -> (Client, Url) {
    paced_fixture(replies, Duration::ZERO)
}

fn paced_fixture(replies: Vec<Vec<u8>>, pause: Duration) -> (Client, Url) {
    let cert = rcgen::generate_simple_self_signed(vec!["127.0.0.1".into()]).unwrap();
    let key = PrivatePkcs8KeyDer::from(cert.signing_key.serialize_der());
    #[expect(
        deprecated,
        reason = "loopback TLS fixture uses the same ring provider as reqwest 0.12"
    )]
    let config = Arc::new(
        ServerConfig::builder_with_provider(rustls::crypto::ring::default_provider().into())
            .with_safe_default_protocol_versions()
            .unwrap()
            .with_no_client_auth()
            .with_single_cert(vec![cert.cert.der().clone()], key.into())
            .unwrap(),
    );
    let listener = TcpListener::bind("127.0.0.1:0").unwrap();
    let url = parse(&format!("https://{}/file", listener.local_addr().unwrap())).unwrap();
    thread::spawn(move || {
        for reply in replies {
            let (stream, _) = listener.accept().unwrap();
            let mut tls = StreamOwned::new(ServerConnection::new(config.clone()).unwrap(), stream);
            let mut buf = [0; 2048];
            let _ = tls.read(&mut buf).unwrap();
            for block in reply.chunks(64 * 1024) {
                if !pause.is_zero() {
                    thread::sleep(pause);
                }
                tls.write_all(block).unwrap();
            }
            tls.flush().unwrap();
            tls.conn.send_close_notify();
            let _ = tls.flush();
        }
    });
    let trusted = reqwest::Certificate::from_der(cert.cert.der()).unwrap();
    (
        client()
            .no_proxy()
            .add_root_certificate(trusted)
            .build()
            .unwrap(),
        url,
    )
}

#[test]
fn rejects_unsafe_input() {
    for bad in [
        "http://host/x",
        "file:///x",
        "https://user:pass@example.org",
        "https://example.org/\nx",
        "https://",
        "https://bad host",
        "https://example.org/\\x",
    ] {
        assert_eq!(parse(bad), Err(Failure::Url));
    }
    assert!(parse("https://example.org/a%20b?v=1").is_ok());
}

#[tokio::test]
async fn follows_relative_redirect_and_copies_exact_bytes() {
    let mut payload = b"\0\0\0\x18ftypisom".to_vec();
    payload.extend((0..600_000).map(|i| i as u8));
    let mut reply = format!(
        "HTTP/1.1 200 OK\r\nContent-Type: video/mp4\r\nContent-Length: {}\r\n\r\n",
        payload.len()
    )
    .into_bytes();
    reply.extend_from_slice(&payload);
    let (client, url) = fixture(vec![
        b"HTTP/1.1 302 Found\r\nLocation: /media\r\nConnection: close\r\nContent-Length: 0\r\n\r\n"
            .to_vec(),
        reply,
    ]);
    let mut capture = Capture::default();
    download(&client, url, &mut capture).await.unwrap();
    assert_eq!(capture.kind, Some(Kind::Mp4));
    assert_eq!(capture.last, (600012, 600012));
    assert_eq!(*capture.memory.0.lock().unwrap(), payload);
}

#[tokio::test]
async fn rejects_downgrade_error_html_and_truncation() {
    for (reply, expected) in [
        (
            "302 Found\r\nLocation: http://example.org\r\n\r\n",
            Failure::Url,
        ),
        ("404 Not Found\r\n\r\n", Failure::Response),
        ("206 Partial Content\r\n\r\n", Failure::Response),
        (
            "200 OK\r\nContent-Type: video/mp4\r\n\r\n<html>sign in here</html>",
            Failure::Media,
        ),
        (
            "200 OK\r\nContent-Length: 200\r\n\r\n\0\0\0\x18ftypisom1234",
            Failure::Network,
        ),
    ] {
        let (client, url) = fixture(vec![format!("HTTP/1.1 {reply}").into_bytes()]);
        assert_eq!(
            download(&client, url, &mut Capture::default()).await,
            Err(expected)
        );
    }
}

#[tokio::test]
async fn unknown_length_and_split_header() {
    let (client,url) = fixture(vec![b"HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\nContent-Type: audio/mpeg\r\n\r\n3\r\nID3\r\nD\r\n1234567890123\r\n0\r\n\r\n".to_vec()]);
    let mut capture = Capture::default();
    download(&client, url, &mut capture).await.unwrap();
    assert_eq!(capture.last, (16, -1));
    assert_eq!(capture.kind, Some(Kind::Mp3));
}

#[tokio::test]
async fn cancellation_stops_before_open() {
    let (client, url) = fixture(vec![b"HTTP/1.1 200 OK\r\n\r\n".to_vec()]);
    let mut capture = Capture {
        cancel: true,
        ..Default::default()
    };
    assert_eq!(
        download(&client, url, &mut capture).await,
        Err(Failure::Cancelled)
    );
    assert!(capture.kind.is_none());
}

#[tokio::test]
async fn validates_resume_identity_and_range() {
    for (tag, range, ok) in [
        ("v1", "16-19/20", true),
        ("v2", "16-19/20", false),
        ("v1", "10-13/14", false),
    ] {
        let body = format!(
            "HTTP/1.1 206 Partial Content\r\nContent-Range: bytes {range}\r\nContent-Length: 4\r\nETag: \"{tag}\"\r\n\r\ntail"
        );
        let (client, url) = fixture(vec![body.into_bytes()]);
        let mut capture = Capture {
            partial: Some(Partial {
                offset: 16,
                kind: 1,
                etag: "\"v1\"".into(),
            }),
            ..Default::default()
        };
        assert_eq!(download(&client, url, &mut capture).await.is_ok(), ok);
        assert_eq!(capture.appended, ok);
        if ok {
            assert_eq!(capture.last, (20, 20));
            assert_eq!(*capture.memory.0.lock().unwrap(), b"tail");
        }
    }
}

#[tokio::test]
async fn ignored_range_restarts_from_zero() {
    let (client, url) = fixture(vec![
        b"HTTP/1.1 200 OK\r\nContent-Length: 16\r\n\r\n\0\0\0\x18ftypisom1234".to_vec(),
    ]);
    let mut capture = Capture {
        partial: Some(Partial {
            offset: 16,
            kind: 1,
            etag: "\"v1\"".into(),
        }),
        ..Default::default()
    };
    download(&client, url, &mut capture).await.unwrap();
    assert!(!capture.appended);
    assert_eq!(capture.last, (16, 16));
}

#[test]
fn webm_track_mime_is_checked_before_muxing() {
    let mut prefix = [0u8; 12];
    prefix[..4].copy_from_slice(&[0x1a, 0x45, 0xdf, 0xa3]);
    assert_eq!(detect("audio/webm", &prefix), Ok(Kind::AudioWebm));
    assert_eq!(detect("video/webm", &prefix), Ok(Kind::Webm));
    assert!(detect("text/html", &prefix).is_err());
    assert!(detect("audio/webm", &[0u8; 12]).is_err());
}

// Independent TLS endpoints model a server with a per-connection rate limit.
#[test]
#[ignore = "manual throughput comparison"]
fn split_timing() {
    fn track(mib: usize) -> (Client, Url) {
        let size = mib * 1024 * 1024;
        let mut reply =
            format!("HTTP/1.1 200 OK\r\nContent-Type: video/mp4\r\nContent-Length: {size}\r\n\r\n")
                .into_bytes();
        reply.extend_from_slice(b"\0\0\0\x18ftypisom");
        reply.resize(reply.len() + size - 12, 42);
        paced_fixture(vec![reply], Duration::from_millis(4))
    }
    fn run((client, url): (Client, Url), mib: i64) {
        let mut sink = Capture::default();
        tokio::runtime::Builder::new_current_thread()
            .enable_all()
            .build()
            .unwrap()
            .block_on(download(&client, url, &mut sink))
            .unwrap();
        assert_eq!(sink.last.0, mib * 1024 * 1024);
        assert!(sink.memory.0.lock().unwrap()[12..].iter().all(|n| *n == 42));
    }
    for concurrent in [false, true, true, false, false, true] {
        let a = track(8);
        let b = track(2);
        let start = std::time::Instant::now();
        if concurrent {
            let other = thread::spawn(move || run(b, 2));
            run(a, 8);
            other.join().unwrap();
        } else {
            run(a, 8);
            run(b, 2);
        }
        println!("concurrent={concurrent} {} ms", start.elapsed().as_millis());
    }
}

#[test]
fn photo_signatures_must_match_mime() {
    let jpeg = [0xff, 0xd8, 0xff, 0xe0, 0, 16, 74, 70, 73, 70, 0, 0];
    assert_eq!(detect("image/jpeg", &jpeg), Ok(Kind::Jpeg));
    assert_eq!(detect("image/png", b"\x89PNG\r\n\x1a\n1234"), Ok(Kind::Png));
    assert_eq!(detect("image/webp", b"RIFF1234WEBP"), Ok(Kind::Webp));
    assert_eq!(detect("image/png", &jpeg), Err(Failure::Media));
    assert_eq!(detect("image/jpeg", b"<html>denied"), Err(Failure::Media));
}

#[test]
fn media_referer_is_scoped_to_the_destination() {
    let origin = |s| media_origin(&parse(s).unwrap());
    assert_eq!(
        origin("https://v.tiktokcdn-us.com/a"),
        Some("https://www.tiktok.com/")
    );
    assert_eq!(
        origin("https://scontent.cdninstagram.com/img"),
        Some("https://www.instagram.com/")
    );
    assert_eq!(origin("https://eviltiktok.com/a"), None);
    assert_eq!(origin("https://www.tiktok.com.example.org/"), None);
}
