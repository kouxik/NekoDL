mod audio;
mod bridge;
#[cfg(test)]
mod tests;

use reqwest::{Client, StatusCode, Url, header, redirect};
use std::{
    io::{BufWriter, Write},
    time::Duration,
};
use tokio::time::{MissedTickBehavior, interval};

#[derive(Debug, PartialEq, Eq)]
#[repr(i32)]
enum Failure {
    Url = 1,
    Network,
    Response,
    Media,
    Storage,
    Cancelled,
    Internal,
    Full,
}
type Result<T> = std::result::Result<T, Failure>;

#[derive(Debug, PartialEq, Eq)]
#[repr(i32)]
enum Kind {
    Mp4 = 1,
    Webm,
    M4a,
    Mp3,
    AudioWebm,
    Jpeg,
    Png,
    Webp,
}

#[derive(Clone, Debug)]
struct Partial {
    offset: i64,
    etag: String,
    kind: i32,
}

fn strong(tag: &str) -> bool {
    tag.len() >= 2
        && tag.len() <= 256
        && tag.starts_with('"')
        && tag.ends_with('"')
        && tag.bytes().all(|b| (0x21..=0x7e).contains(&b))
}

trait Sink {
    fn partial(&mut self) -> Result<Option<Partial>> {
        Ok(None)
    }
    fn prepare(&mut self, _etag: &str, _append: bool) -> Result<()> {
        Ok(())
    }
    type Output: Write;
    fn open(&mut self, kind: Kind) -> Result<Self::Output>;
    fn report(&mut self, bytes: i64, total: i64) -> Result<()>;
}

fn storage_failure(error: std::io::Error) -> Failure {
    match error.kind() {
        std::io::ErrorKind::StorageFull => Failure::Full,
        _ => Failure::Storage,
    }
}

fn validate(url: Url) -> Result<Url> {
    if url.scheme() != "https"
        || url.host().is_none()
        || !url.username().is_empty()
        || url.password().is_some()
        || url.as_str().len() > 8192
    {
        return Err(Failure::Url);
    }
    Ok(url)
}

fn parse(input: &str) -> Result<Url> {
    if input.len() > 8192
        || input
            .chars()
            .any(|c| c.is_control() || c.is_whitespace() || c == '\\')
        || !input
            .get(..8)
            .is_some_and(|p| p.eq_ignore_ascii_case("https://"))
    {
        return Err(Failure::Url);
    }
    validate(Url::parse(input).map_err(|_| Failure::Url)?)
}

fn client() -> reqwest::ClientBuilder {
    Client::builder()
        .https_only(true)
        .redirect(redirect::Policy::none())
        .referer(false)
        .connect_timeout(Duration::from_secs(15))
        .read_timeout(Duration::from_secs(30))
        .user_agent("NekoDL/0.1")
}

// Re-evaluate each redirect. Only send a site origin to its media hosts,
// never a shared page URL, tracking parameters or account cookies.
fn media_origin(url: &Url) -> Option<&'static str> {
    let host = url.domain()?;
    let belongs =
        |name: &str| host == name || host.strip_suffix(name).is_some_and(|s| s.ends_with('.'));
    if [
        "tiktokcdn.com",
        "tiktokcdn-us.com",
        "tiktokcdn-eu.com",
        "tiktokv.com",
        "tiktokv.us",
        "tiktok.com",
        "tiktokcdn-in.com",
        "byteoversea.com",
        "ibytedtos.com",
    ]
    .into_iter()
    .any(belongs)
    {
        Some("https://www.tiktok.com/")
    } else if ["cdninstagram.com", "fbcdn.net"].into_iter().any(belongs) {
        Some("https://www.instagram.com/")
    } else {
        None
    }
}

async fn request(
    client: &Client,
    mut url: Url,
    partial: Option<&Partial>,
) -> Result<reqwest::Response> {
    for _ in 0..=5 {
        let mut req = client.get(url.clone());
        if let Some(origin) = media_origin(&url) {
            req = req.header(header::REFERER, origin);
        }
        if let Some(part) = partial {
            req = req
                .header(header::RANGE, format!("bytes={}-", part.offset))
                .header(header::IF_RANGE, &part.etag);
        }
        let response = req.send().await.map_err(|_| Failure::Network)?;
        match response.status() {
            StatusCode::OK
                if !response.headers().contains_key(header::CONTENT_RANGE)
                    && !response.headers().contains_key(header::CONTENT_ENCODING) =>
            {
                return Ok(response);
            }
            StatusCode::PARTIAL_CONTENT
                if partial.is_some()
                    && !response.headers().contains_key(header::CONTENT_ENCODING) =>
            {
                return Ok(response);
            }
            StatusCode::MOVED_PERMANENTLY
            | StatusCode::FOUND
            | StatusCode::SEE_OTHER
            | StatusCode::TEMPORARY_REDIRECT
            | StatusCode::PERMANENT_REDIRECT => {
                let location = response
                    .headers()
                    .get(header::LOCATION)
                    .and_then(|v| v.to_str().ok())
                    .ok_or(Failure::Response)?;
                url = validate(url.join(location).map_err(|_| Failure::Url)?)?;
            }
            _ => return Err(Failure::Response),
        }
    }
    Err(Failure::Response)
}

// A small signature check rejects HTML, playlists and mislabeled executables.
// This is a file type filter, not a decoder or a safety guarantee.
fn detect(mime: &str, prefix: &[u8; 12]) -> Result<Kind> {
    let generic = matches!(mime, "" | "application/octet-stream");
    if (generic || mime == "image/jpeg") && prefix.starts_with(&[0xff, 0xd8, 0xff]) {
        return Ok(Kind::Jpeg);
    }
    if (generic || mime == "image/png") && prefix.starts_with(b"\x89PNG\r\n\x1a\n") {
        return Ok(Kind::Png);
    }
    if (generic || mime == "image/webp") && prefix.starts_with(b"RIFF") && &prefix[8..] == b"WEBP" {
        return Ok(Kind::Webp);
    }
    let brand = &prefix[8..12];
    if &prefix[4..8] == b"ftyp" && u32::from_be_bytes(prefix[..4].try_into().unwrap()) >= 16 {
        if (generic || matches!(mime, "audio/mp4" | "audio/x-m4a")) && brand == b"M4A " {
            return Ok(Kind::M4a);
        }
        if matches!(
            brand,
            b"isom"
                | b"iso2"
                | b"iso4"
                | b"iso5"
                | b"iso6"
                | b"mp41"
                | b"mp42"
                | b"avc1"
                | b"M4V "
                | b"dash"
                | b"MSNV"
        ) {
            if mime == "audio/mp4" {
                return Ok(Kind::M4a);
            }
            if generic || matches!(mime, "video/mp4" | "application/mp4" | "video/x-m4v") {
                return Ok(Kind::Mp4);
            }
        }
    }
    if prefix.starts_with(&[0x1a, 0x45, 0xdf, 0xa3]) {
        return match mime {
            "video/webm" => Ok(Kind::Webm),
            "audio/webm" => Ok(Kind::AudioWebm),
            _ => Err(Failure::Media),
        };
    }
    if mime == "audio/mpeg"
        && (prefix.starts_with(b"ID3") || (prefix[0] == 0xff && prefix[1] & 0xe6 == 0xe2))
    {
        return Ok(Kind::Mp3);
    }
    Err(Failure::Media)
}

async fn download(client: &Client, url: Url, sink: &mut impl Sink) -> Result<()> {
    let mut tick = interval(Duration::from_millis(250));
    tick.set_missed_tick_behavior(MissedTickBehavior::Skip);
    let partial = sink
        .partial()?
        .filter(|p| p.offset >= 12 && strong(&p.etag));
    let request = request(client, url, partial.as_ref());
    tokio::pin!(request);
    let mut response = loop {
        tokio::select! {
            result = &mut request => break result?,
            _ = tick.tick() => sink.report(0, -1)?,
        }
    };
    let mut total = match response.content_length() {
        Some(n) => i64::try_from(n).map_err(|_| Failure::Response)?,
        None => -1,
    };
    let mime = response
        .headers()
        .get(header::CONTENT_TYPE)
        .map(|v| v.to_str().unwrap_or("invalid"))
        .unwrap_or("")
        .split(';')
        .next()
        .unwrap_or("")
        .trim()
        .to_ascii_lowercase();
    let mut written = 0i64;
    let mut prefix = [0u8; 12];
    let mut filled = 0;
    let mut output = None;
    let tag = response
        .headers()
        .get(header::ETAG)
        .and_then(|v| v.to_str().ok())
        .filter(|t| strong(t))
        .unwrap_or("")
        .to_owned();
    if response.status() == StatusCode::PARTIAL_CONTENT {
        // Never append if the endpoint returns a different representation, offset or length.
        let part = partial.as_ref().ok_or(Failure::Response)?;
        let full = part.offset.checked_add(total).ok_or(Failure::Response)?;
        let range = format!("bytes {}-{}/{}", part.offset, full - 1, full);
        if total <= 0
            || tag != part.etag
            || response
                .headers()
                .get(header::CONTENT_RANGE)
                .and_then(|v| v.to_str().ok())
                != Some(&range)
        {
            return Err(Failure::Response);
        }
        let kind = match part.kind {
            1 => Kind::Mp4,
            2 => Kind::Webm,
            3 => Kind::M4a,
            4 => Kind::Mp3,
            5 => Kind::AudioWebm,
            6 => Kind::Jpeg,
            7 => Kind::Png,
            8 => Kind::Webp,
            _ => return Err(Failure::Media),
        };
        sink.prepare(&tag, true)?;
        output = Some(BufWriter::with_capacity(128 * 1024, sink.open(kind)?));
        total = full;
        written = part.offset;
        filled = prefix.len();
    } else {
        sink.prepare(&tag, false)?;
    }
    sink.report(written, total)?;
    loop {
        let next = response.chunk();
        tokio::pin!(next);
        let chunk = loop {
            tokio::select! {
                biased;
                _ = tick.tick() => sink.report(written, total)?,
                result = &mut next => break result.map_err(|_| Failure::Network)?,
            }
        };
        let Some(chunk) = chunk else { break };
        let mut data = &chunk[..];
        if filled < prefix.len() {
            let n = data.len().min(prefix.len() - filled);
            prefix[filled..filled + n].copy_from_slice(&data[..n]);
            filled += n;
            data = &data[n..];
            if filled < prefix.len() {
                continue;
            }
            let file = sink.open(detect(&mime, &prefix)?)?;
            let mut writer = BufWriter::with_capacity(128 * 1024, file);
            writer.write_all(&prefix).map_err(storage_failure)?;
            output = Some(writer);
            written = prefix.len() as i64;
        }
        output
            .as_mut()
            .ok_or(Failure::Internal)?
            .write_all(data)
            .map_err(storage_failure)?;
        written = written
            .checked_add(data.len() as i64)
            .ok_or(Failure::Response)?;
    }
    if total >= 0 && written != total {
        return Err(Failure::Response);
    }
    if written < 16 {
        return Err(Failure::Media);
    }
    output
        .ok_or(Failure::Media)?
        .flush()
        .map_err(storage_failure)?;
    sink.report(written, total)
}
