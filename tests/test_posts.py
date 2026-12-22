import json
import unittest
from types import SimpleNamespace
from unittest.mock import patch

import yt_dlp
from yt_dlp.extractor.tiktok import TikTokIE, TikTokVMIE

import social

POST = "https://www.instagram.com/p/Abc-123/"
PHOTO = "https://s.cdninstagram.com/original.jpg"
PAGE = "https://www.tiktok.com/@creator/video/7206382937372134662"
CLIP = "https://v16-webapp.tiktokcdn-us.com/video.mp4"


class PostTests(unittest.TestCase):
    def test_tiktok_and_short_link_dispatch_through_pinned_extractors(self):
        data = {"id": "7206382937372134662", "desc": "Travel",
                "author": {"uniqueId": "creator"},
                "video": {"playAddr": CLIP, "width": 1080, "height": 1920,
                          "duration": 10, "cover": "https://p.tiktokcdn.com/cover.jpg"}}
        for page in [PAGE, "https://vm.tiktok.com/ZTR45GpSF/",
                     "https://vt.tiktok.com/ZTR45GpSF/", "https://www.tiktok.com/t/ZTR45GpSF/"]:
            with self.subTest(page=page), patch.object(TikTokVMIE, "_request_webpage",
                    return_value=SimpleNamespace(url=PAGE)), patch.object(
                        TikTokIE, "_extract_web_data_and_status", return_value=(data, 0)):
                result = social._lookup(page)
                self.assertEqual(result["choices"]["1080"]["urls"], [CLIP])
                self.assertEqual(result["choices"]["audio"]["urls"], [CLIP])
                self.assertEqual(result["author"], "creator")
                self.assertIn(data["video"]["cover"], result["pictures"])

    def test_reject_unsupported_and_foreign_tiktok_media(self):
        for page in ["https://www.tiktok.com/@creator", PAGE + "/other",
                     "https://vt.tiktok.com.invalid/post/", "http://vm.tiktok.com/abc123/"]:
            self.assertFalse(social._lookup(page))
        for url in ["https://tiktokcdn.com.invalid/video.mp4", "http://v.tiktokcdn.com/v", PHOTO]:
            entry = dict(protocol="https", ext="mp4", url=url)
            self.assertFalse(social._options(dict(formats=[entry]), False, tiktok=True))

    def test_private_and_protected_images_never_publish(self):
        for blocked in [dict(availability="private"), dict(has_drm=True), dict(availability="needs_auth")]:
            with patch.object(yt_dlp.YoutubeDL, "extract_info", return_value=dict(thumbnail=PHOTO, **blocked)):
                self.assertEqual(json.loads(social.preview(POST)), {"error": "restricted"})

    def test_photo_and_mixed_album_keep_order_and_largest_image(self):
        photo = dict(title="Photo", thumbnails=[
            dict(url="https://x.cdninstagram.com/small.jpg", width=80, height=60),
            dict(url=PHOTO, width=1080, height=1350)])
        video = dict(title="Clip", formats=[
            dict(url="https://v.cdninstagram.com/file", protocol="https", ext="mp4")])
        with patch.object(yt_dlp.YoutubeDL, "extract_info", return_value=photo):
            self.assertEqual(social._lookup(POST)["choices"]["photo"]["urls"], [PHOTO])
        with patch.object(yt_dlp.YoutubeDL, "extract_info", return_value={
                "_type": "playlist", "entries": [photo, video, photo]}):
            rows = social._lookup(POST)["entries"]
            self.assertEqual(len(rows), 3)
            self.assertIn("photo", rows[0]["choices"])
            self.assertIn("0", rows[1]["choices"])
            self.assertNotIn("photo", rows[1]["choices"])
            self.assertTrue(rows[2]["title"].startswith("03"))

    def test_video_cover_never_substitutes_for_unusable_video(self):
        entry = dict(thumbnail=PHOTO, formats=[dict(protocol="m3u8_native", ext="mp4")])
        self.assertFalse(social._describe(entry, True, False, 35)["choices"])
        self.assertFalse(social._describe(dict(thumbnail=PHOTO), False, True, 35)["choices"])
