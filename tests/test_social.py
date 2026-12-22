import unittest
from unittest.mock import patch

import social

VIDEO = "https://rr1.googlevideo.com/video"
AUDIO = "https://rr1.googlevideo.com/audio"
REEL = "https://video.cdninstagram.com/file"
PAGE = "https://www.youtube.com/watch?v=aBcD-_98765"


def stream(url, **fields):
    return dict(url=url, ext="mp4", protocol="https", **fields)


class ResolveTests(unittest.TestCase):
    def test_combined(self):
        combined = stream(VIDEO, acodec="mp4a.40.2", vcodec="avc1")
        self.assertEqual(social._choose({"formats": [combined]}, False), [VIDEO])

    def test_separate_audio(self):
        video = stream(VIDEO, acodec="none", vcodec="avc1.42")
        audio = stream(AUDIO, vcodec="none", acodec="mp4a.40.2")
        self.assertEqual(social._choose({"formats": [audio, video]}, False), [VIDEO, AUDIO])
        self.assertFalse(social._choose({"formats": [video]}, False))

    def test_silent_reels(self):
        silent = stream(REEL, acodec="none")
        self.assertEqual(social._choose({"formats": [silent]}, True), [REEL])

    def test_reject_untrusted_or_protected(self):
        urls = ["https://127.0.0.1/a", "https://googlevideo.com.invalid/x",
                "https://name@googlevideo.com/", "http://googlevideo.com",
                "https://googlevideo.com:8080/", "https://googlevideo.com/\n"]
        for url in urls:
            self.assertFalse(social._choose({"formats": [stream(url)]}, False))
        self.assertFalse(social._choose({"formats": [stream(VIDEO, has_drm=True)]}, False))
        self.assertFalse(social._choose({"is_live": True, "formats": [stream(VIDEO)]}, False))
        self.assertFalse(social.resolve("https://www.youtube.com.example/watch?v=aBcD-_98765"))

    def test_real_library_dispatch_with_mocked_extraction(self):
        import yt_dlp
        with patch.object(yt_dlp.YoutubeDL, "extract_info", return_value={"formats": [stream(VIDEO)]}) as call:
            self.assertEqual(social.resolve(PAGE), [VIDEO])
            call.assert_called_once_with(PAGE, download=False)

    def test_quality_caps_for_landscape_and_portrait(self):
        low = stream(VIDEO + "low", width=480, height=854)
        mid = stream(VIDEO + "mid", width=1280, height=720)
        high = stream(VIDEO + "high", width=1080, height=1920, filesize=123456)
        options = social._options({"formats": [low, mid, high]}, False)
        self.assertEqual(options["480"]["urls"], [VIDEO + "low"])
        self.assertEqual(options["720"]["height"], 720)
        self.assertEqual(options["0"]["size"], 123456)
        self.assertNotIn("480", social._options({"formats": [high]}, False))

    def test_preview_and_restriction_redaction(self):
        import json
        import yt_dlp
        info = {"formats": [stream(VIDEO)], "title": "Wave", "duration": 32,
                "uploader": "Creator", "thumbnail": "https://i.ytimg.com/test.jpg"}
        with patch.object(yt_dlp.YoutubeDL, "extract_info", return_value=info):
            result = json.loads(social.preview(PAGE))
            self.assertEqual(result["author"], "Creator")
            self.assertEqual(result["thumb"], info["thumbnail"])
        with patch.object(yt_dlp.YoutubeDL, "extract_info", side_effect=ValueError("private video /secret")):
            self.assertEqual(json.loads(social.preview(PAGE)), {"error": "restricted"})

    def test_uhd_and_portrait_qhd(self):
        high = stream(VIDEO, vcodec="vp9", acodec="none", width=3840, height=2160,
                      fps=59.94, dynamic_range="HDR10")
        high["ext"] = "webm"
        opus = stream(AUDIO, acodec="opus", vcodec="none")
        opus["ext"] = "webm"
        mid = stream(VIDEO+"m", width=1440, height=2560, fps=29.97, dynamic_range="SDR")
        item = {"formats": [high, mid, opus]}
        options = social._options(item, False)
        self.assertEqual(options["2160"]["urls"], [VIDEO, AUDIO])
        self.assertTrue(options["2160"]["webm"])
        self.assertEqual(options["1440"]["height"], 1440)
        self.assertEqual(options["0"]["height"], 2160)
        self.assertEqual(social._details(item), dict(width=3840, height=2160,
                          fps=59.94, rates=[29.97, 59.94], range="HDR10"))
        self.assertNotIn("2160", social._options({"formats": [high, mid]}, False))
        self.assertNotIn("1440", social._options({"formats": [stream(VIDEO, height=1080)]}, False))

    def test_android_av1_gate_and_missing_metadata(self):
        high = stream(VIDEO, vcodec="av01", acodec="none", width=3840, height=2160)
        item = {"formats": [high, stream(AUDIO, vcodec="none", acodec="mp4a.40.2")]}
        self.assertNotIn("2160", social._options(item, False, 33))
        self.assertEqual(social._options(item, False, 34)["2160"]["urls"], [VIDEO, AUDIO])
        self.assertEqual(social._details(item)["range"], "")
        self.assertEqual(social._details(item)["rates"], [])

    def test_best_allowed_cover(self):
        low, high = "https://i.ytimg.com/low.jpg", "https://i.ytimg.com/high.jpg"
        item = {"thumbnail": low, "thumbnails": [
            dict(width=1920, height=1080, url=high), dict(width=200, height=80, url=low),
            dict(width=3840, height=2160, url="https://example.org/x.jpg")]}
        self.assertEqual(social._pictures(item, ("ytimg.com",)), [high, low])

    def test_preserve_alternative_codecs_and_offer_compatible_h264(self):
        safe = stream(VIDEO+"safe", vcodec="avc1.640028", fps=30, height=1080, width=1920)
        high = stream(VIDEO+"high", vcodec="av01", height=2160, width=3840, fps=60, acodec="none")
        other = stream(VIDEO+"alternate", vcodec="vp9", height=2160, width=3840, fps=60, acodec="none")
        other["ext"] = "webm"
        opus = stream(AUDIO+"opus", vcodec="none", acodec="opus")
        opus["ext"] = "webm"
        aac = stream(AUDIO, vcodec="none", acodec="mp4a.40.2")
        choices = social._options({"formats": [safe, high, other, opus, aac]}, False, 34)
        self.assertEqual(choices["avc"]["urls"], [VIDEO+"safe"])
        top = choices["2160"]
        self.assertEqual({v["codec"] for v in [top] + top["alternatives"]}, {"VP9", "AV1"})
        self.assertEqual(top["widthPx"], 3840)
        self.assertEqual(top["heightPx"], 2160)
