"""Metadata only. Keep the network client, cookies and signed links scoped to one job."""

import json
import re
from urllib.parse import urlsplit, urljoin


INSTAGRAM = ("cdninstagram.com", "fbcdn.net", "instagram.com")
TIKTOK = ("tiktokcdn.com", "tiktokcdn-us.com", "tiktokcdn-eu.com", "tiktokv.com",
          "tiktokv.us", "tiktok.com", "tiktokcdn-in.com", "byteoversea.com", "ibytedtos.com")
IG_PAGE = re.compile(r"https://www\.instagram\.com/(?:reel|p|tv)/[A-Za-z0-9_-]{3,64}/")
IG_SHARE = re.compile(r"https://www\.instagram\.com/share/(?:p/|reel/)?[A-Za-z0-9_-]{3,64}/")
TT_PAGE = re.compile(r"https://www\.tiktok\.com/(?:@[A-Za-z0-9_.-]{1,128}|share)/video/[0-9]{10,22}")
TT_SHORT = re.compile(r"https://(?:v[mt]\.tiktok\.com|www\.tiktok\.com/t)/[A-Za-z0-9_-]{4,64}/")


class Quiet:
    def debug(self, *args, **kwargs):
        pass

    info = warning = error = debug


def _allowed(url, domains):
    if not isinstance(url, str) or len(url) > 8192 or "\\" in url or any(ord(c) < 33 for c in url):
        return False
    try:
        parsed = urlsplit(url)
        return (parsed.scheme == "https" and parsed.port in (443, None)
                and parsed.username is None and parsed.hostname is not None
                and any(parsed.hostname == d or parsed.hostname.endswith("." + d) for d in domains))
    except ValueError:
        return False


def _number(value):
    return value if isinstance(value, (float, int)) and 0 < value <= 100000 else 0


def _resolution(f):
    return min((n for n in (_number(f.get("width")), _number(f.get("height"))) if n), default=0)


def _range(f):
    value = str(f.get("dynamic_range") or "").upper()
    return value if value in {"SDR", "HDR", "HDR10", "HDR10+", "HLG", "DV", "HDR12"} else ""


def _details(item):
    # Source metadata may include segmented formats which cannot be saved by this build.
    videos = [f for f in item.get("formats") or () if not f.get("has_drm")
              and f.get("vcodec") != "none" and (f.get("vcodec") or f.get("height"))]
    if not videos:
        return {}
    top = max(videos, key=lambda f: (_resolution(f), _number(f.get("fps"))))
    rates = sorted({_number(f.get("fps")) for f in videos} - {0})
    ranges = {_range(f) for f in videos}
    hdr = (ranges - {"", "SDR"})
    return {"width": _number(top.get("width")), "height": _number(top.get("height")),
            "fps": _number(top.get("fps")), "rates": rates,
            "range": " / ".join(sorted(hdr)) if hdr else ("SDR" if ranges == {"SDR"} else "")}


def _pictures(item, hosts):
    candidates = [t for t in item.get("thumbnails") or () if _allowed(t.get("url"), hosts)]
    candidates.sort(key=lambda t: _number(t.get("width")) * _number(t.get("height")), reverse=True)
    default = item.get("thumbnail")
    urls = [t["url"] for t in candidates]
    if _allowed(default, hosts):
        urls.insert(0 if not candidates or not candidates[0].get("width") else 1, default)
    return list(dict.fromkeys(urls))[:4]


def _options(item, instagram, sdk=29, tiktok=False):
    if item.get("is_live") or item.get("has_drm"):
        return {}
    domains = INSTAGRAM if instagram else TIKTOK if tiktok else ("googlevideo.com",)
    combined, videos, audio, vp9, opus = [], [], [], [], []
    for f in item.get("formats") or ():
        if (f.get("protocol") != "https" or f.get("has_drm") or f.get("fragments")
                or not _allowed(f.get("url"), domains)):
            continue
        ext, codec, sound = f.get("ext"), f.get("vcodec") or "", f.get("acodec") or ""
        if tiktok and (codec == "bytevc2" or f.get("format_note") == "UNPLAYABLE"):
            continue
        if codec == "none":
            if ext in ("mp4", "m4a") and sound.startswith("mp4a"):
                audio.append(f)
            elif ext == "webm" and sound == "opus":
                opus.append(f)
        elif ext in ("mp4", "webm"):
            if sound != "none":
                combined.append(f)
            elif codec.startswith(("vp9", "vp09")):
                vp9.append(f)
            elif ext == "mp4" and (codec.startswith(("avc", "hvc", "hev"))
                                    or (sdk >= 34 and codec.startswith("av01"))
                                    or (instagram and not codec)):
                videos.append(f)

    def codec_name(f):
        codec = (f.get("vcodec") or "").lower()
        for prefixes, name in [(("avc", "h264"), "H.264"), (("vp09", "vp9"), "VP9"),
                               (("hev", "hvc"), "HEVC"), (("av01", "av1"), "AV1")]:
            if codec.startswith(prefixes):
                return name
        return ""

    def choice(parts):
        sizes = [p.get("filesize") or p.get("filesize_approx") for p in parts]
        first = parts[0]
        return {"urls": [p["url"] for p in parts], "size": sum(sizes) if all(sizes) else -1,
                "approx": any(not p.get("filesize") for p in parts), "height": _resolution(first),
                "fps": _number(first.get("fps")), "range": _range(first),
                "widthPx": _number(first.get("width")), "heightPx": _number(first.get("height")),
                "codec": codec_name(first),
                "webm": first.get("ext") == "webm" or (len(parts) == 2 and parts[1].get("ext") == "webm")}

    choices = {}
    variants = [[v] for v in combined]
    if audio:
        variants.extend([v, audio[-1]] for v in videos)
    elif instagram and not combined:
        variants.extend([v] for v in videos)
    if opus:
        variants.extend([v, opus[-1]] for v in vp9)
    for limit in (0, 2160, 1440, 1080, 720, 480):
        eligible = [v for v in variants if not limit or 0 < _resolution(v[0]) <= limit]
        # Never offer a lower resolution labelled as 2K or 4K.
        if limit in (1440, 2160):
            eligible = [v for v in eligible if _resolution(v[0]) == limit]
        if eligible:
            eligible.sort(key=lambda v: (_resolution(v[0]), _number(v[0].get("fps")),
                                         -len(v), v[-1].get("ext") != "webm"))
            # Retain distinct alternatives for Android's actual decoder capabilities.
            formats = {}
            for parts in reversed(eligible):
                f = parts[0]
                key = (_resolution(f), codec_name(f), _number(f.get("fps")), _range(f))
                formats.setdefault(key, parts)
            best, *other = formats.values()
            selected = choice(best)
            selected["alternatives"] = [choice(parts) for parts in other[:24]]
            choices[str(limit)] = selected
    compatible = [v for v in variants if codec_name(v[0]) == "H.264"
                  and 0 < _resolution(v[0]) <= 1080 and _range(v[0]) in ("SDR", "")]
    if compatible:
        choices["avc"] = choice(max(compatible, key=lambda v: (
            _number(v[0].get("fps")) <= 30, _resolution(v[0]), -len(v))))
    if audio or opus or combined:
        choices["audio"] = choice([(audio or opus or combined)[-1]])
    return choices


def _choose(item, instagram):
    return _options(item, instagram).get("0", {}).get("urls", [])


def _instagram_share(url):
    # Only follow public Instagram redirects. A login page is never a media source.
    import certifi
    import ssl
    from urllib.request import HTTPRedirectHandler, HTTPSHandler, Request, build_opener
    from urllib.error import HTTPError

    class StopRedirect(HTTPRedirectHandler):
        def redirect_request(self, *args):
            return None

    opener = build_opener(StopRedirect(), HTTPSHandler(context=ssl.create_default_context(cafile=certifi.where())))
    for _ in range(4):
        if not IG_SHARE.fullmatch(url):
            break
        try:
            with opener.open(Request(url), timeout=8):
                break
        except HTTPError as response:
            with response:
                if response.code not in (301, 302, 303, 307, 308):
                    raise
                target = urlsplit(urljoin(url, response.headers.get('Location', '')))
                if target.scheme != 'https' or target.netloc not in ('www.instagram.com', 'instagram.com'):
                    break
                url = 'https://www.instagram.com' + target.path.rstrip('/') + '/'
                if IG_PAGE.fullmatch(url):
                    return url
                if target.path.startswith('/accounts/login'):
                    raise ValueError('login required')
    raise ValueError('unavailable')


def _describe(item, instagram, tiktok, sdk):
    if item.get('is_live') or item.get('has_drm') or item.get('availability') in (
            'private', 'premium_only', 'subscriber_only', 'needs_auth'):
        raise ValueError('private or protected')
    hosts = INSTAGRAM if instagram else TIKTOK if tiktok else ('ytimg.com',)
    pictures = _pictures(item, hosts)
    choices = _options(item, instagram, sdk, tiktok)
    # Instagram's public photo entries have thumbnails but no video formats.
    # Never turn a broken/filtered video into a successful cover download.
    if instagram and not item.get('formats') and pictures and not item.get('duration'):
        choices['photo'] = {'urls': pictures[:1]}
    thumb = item.get('thumbnail')
    return {'title': (item.get('title') or '')[:250],
            'author': (item.get('uploader') or item.get('channel') or '')[:120],
            'duration': int(item.get('duration') or 0),
            'thumb': thumb if _allowed(thumb, hosts) else '',
            'pictures': pictures, 'info': _details(item), 'choices': choices}


def _lookup(url, sdk=29):
    if IG_SHARE.fullmatch(url):
        url = _instagram_share(url)
    instagram = bool(IG_PAGE.fullmatch(url))
    tiktok = bool(TT_PAGE.fullmatch(url) or TT_SHORT.fullmatch(url))
    if instagram:
        allowed = ['Instagram']
    elif tiktok:
        # yt-dlp filters on IE_NAME, which differs from the TikTokVM class name.
        allowed = ['TikTok', r'vm\.tiktok']
    elif re.fullmatch(r"https://www\.youtube\.com/watch\?v=[\w-]{11}", url):
        allowed = ['Youtube']
    else:
        return {}
    import yt_dlp
    options = {
        "allowed_extractors": allowed,
        "quiet": True, "no_warnings": True, "logger": Quiet(), "cachedir": False,
        "noplaylist": not instagram, "playlistend": 20 if instagram else 1,
        "ignore_no_formats_error": instagram, "skip_download": True, "format": "all",
        "check_formats": False, "socket_timeout": 12, "extractor_retries": 1,
        "retries": 0, "js_runtimes": {}, "remote_components": set(),
    }
    with yt_dlp.YoutubeDL(options) as ydl:
        item = ydl.extract_info(url, download=False) or {}
        if item.get("_type") == "playlist":
            if not instagram or item.get("availability") in ("private", "needs_auth") or item.get("has_drm"):
                return {}
            entries = []
            for index, entry in enumerate(item.get("entries") or (), 1):
                if index > 20:
                    break
                result = _describe(entry or {}, True, False, sdk)
                result["title"] = f'{index:02d} · {result["title"] or item.get("title") or "Instagram"}'
                entries.append(result)
            return {"entries": entries}
        return _describe(item, instagram, tiktok, sdk)


def resolve(url):
    return _lookup(url).get("choices", {}).get("0", {}).get("urls", [])


def preview(url, sdk=29):
    try:
        return json.dumps(_lookup(url, sdk))
    except Exception as exc:
        # Never include URLs, tokens or raw server responses in Android errors.
        message = str(exc).lower()
        private = any(term in message for term in ("private", "login", "log in", "sign in", "members-only"))
        return json.dumps({"error": "restricted" if private else "unavailable"})
