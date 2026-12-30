"""Unit tests for Koy Video Downloader Python engine modules."""

from __future__ import annotations

import json
import sys
import tempfile
import threading
import time
import unittest
from pathlib import Path

PYTHON_SRC = str(Path(__file__).resolve().parents[2] / "main" / "python")
if PYTHON_SRC not in sys.path:
    sys.path.insert(0, PYTHON_SRC)

import config  # noqa: E402
import download_manager  # noqa: E402
import downloader  # noqa: E402
import extractor  # noqa: E402
import progress  # noqa: E402


class TestUrlValidation(unittest.TestCase):
    def test_accepts_valid_https_and_http(self) -> None:
        self.assertEqual(
            extractor.validate_and_sanitize_url("  https://example.com/watch?v=123\n"),
            "https://example.com/watch?v=123",
        )
        self.assertEqual(
            extractor.validate_and_sanitize_url("http://media.example.org/video.mp4"),
            "http://media.example.org/video.mp4",
        )

    def test_rejects_non_http_schemes(self) -> None:
        for bad in ("", "file:///etc/passwd", "javascript:alert(1)", "ftp://example.com/v.mp4"):
            with self.assertRaises(ValueError):
                extractor.validate_and_sanitize_url(bad)


class TestFormatExtraction(unittest.TestCase):
    def test_never_invents_unavailable_qualities_and_emits_mp3_tiers(self) -> None:
        fake_info = {
            "duration": 120,
            "formats": [
                {"format_id": "18", "ext": "mp4", "height": 360, "vcodec": "avc1.42001E", "acodec": "mp4a", "filesize": 5_000_000},
                {"format_id": "22", "ext": "mp4", "height": 720, "vcodec": "avc1.64001F", "acodec": "mp4a", "filesize": 15_000_000},
                {"format_id": "140", "ext": "m4a", "vcodec": "none", "acodec": "mp4a", "abr": 128, "filesize": 2_000_000},
            ],
        }
        v_opts = extractor.build_video_format_options(fake_info)
        v_labels = [o["label"] for o in v_opts]
        self.assertIn("Best Available", v_labels)
        self.assertIn("720p", v_labels)
        self.assertIn("360p", v_labels)
        self.assertNotIn("4K (2160p)", v_labels)
        self.assertNotIn("1440p", v_labels)
        self.assertNotIn("1080p", v_labels)
        self.assertNotIn("480p", v_labels)
        opt_720 = next(o for o in v_opts if o["id"] == "video_720")
        self.assertEqual(opt_720["vcodec"], "H.264")
        self.assertFalse(opt_720["isEstimatedSize"])

        a_opts = extractor.build_audio_format_options(fake_info)
        a_ids = [o["id"] for o in a_opts]
        self.assertEqual(a_ids, ["audio_mp3_320", "audio_mp3_192", "audio_mp3_128", "audio_best"])
        mp3_320 = next(o for o in a_opts if o["id"] == "audio_mp3_320")
        self.assertTrue(mp3_320["isEstimatedSize"])
        self.assertEqual(mp3_320["targetBitrateKbps"], 320)
        self.assertEqual(mp3_320["fileSizeBytes"], int((320 * 1000 / 8) * 120))
        best_audio = next(o for o in a_opts if o["id"] == "audio_best")
        self.assertFalse(best_audio["isEstimatedSize"])
        self.assertEqual(best_audio["fileSizeBytes"], 2_000_000)

    def test_adaptive_4k_marks_requires_merge_and_normalizes_codec(self) -> None:
        fake_info = {
            "duration": 60,
            "formats": [
                {"format_id": "313", "ext": "webm", "height": 2160, "vcodec": "vp09.00.51.08", "acodec": "none", "filesize_approx": 80_000_000},
                {"format_id": "137", "ext": "mp4", "height": 1080, "vcodec": "avc1.640028", "acodec": "none", "filesize": 30_000_000},
                {"format_id": "140", "ext": "m4a", "vcodec": "none", "acodec": "mp4a", "abr": 128, "filesize": 1_000_000},
            ],
        }
        options = extractor.build_video_format_options(fake_info)
        opt_4k = next(o for o in options if o["id"] == "video_2160")
        self.assertEqual(opt_4k["label"], "4K (2160p)")
        self.assertTrue(opt_4k["requiresMerge"])
        self.assertTrue(opt_4k["isEstimatedSize"])
        self.assertEqual(opt_4k["vcodec"], "VP9")
        self.assertEqual(opt_4k["videoFormatId"], "313")
        self.assertEqual(opt_4k["audioFormatId"], "140")
        self.assertEqual(opt_4k["fileSizeBytes"], 81_000_000)

    def test_unknown_size_not_fabricated(self) -> None:
        fake_info = {
            "formats": [
                {"format_id": "direct", "ext": "mp4", "height": 480, "vcodec": "avc1", "acodec": "mp4a"},
            ],
        }
        v_opts = extractor.build_video_format_options(fake_info)
        a_opts = extractor.build_audio_format_options(fake_info)
        self.assertIsNone(v_opts[0]["fileSizeBytes"])
        self.assertFalse(v_opts[0]["isEstimatedSize"])
        self.assertIsNone(a_opts[0]["fileSizeBytes"])
        self.assertFalse(a_opts[0]["isEstimatedSize"])

    def test_playlist_entries_builder(self) -> None:
        pl = {
            "extractor_key": "YoutubeTab",
            "entries": [
                {"id": "abc123", "title": "Track One", "duration": 180},
                {"id": "def456", "title": "Track Two", "url": "https://example.com/v2", "duration": 200},
            ],
        }
        entries = extractor._build_playlist_entries(pl)
        self.assertEqual(len(entries), 2)
        self.assertEqual(entries[0]["url"], "https://www.youtube.com/watch?v=abc123")
        self.assertEqual(entries[1]["url"], "https://example.com/v2")

    def test_get_video_audio_and_playlist_json_helpers(self) -> None:
        fake_info = {
            "webpage_url": "https://example.com/v/1",
            "duration": 90,
            "formats": [
                {"format_id": "22", "ext": "mp4", "height": 720, "vcodec": "avc1", "acodec": "mp4a", "filesize": 9_000_000},
                {"format_id": "140", "ext": "m4a", "vcodec": "none", "acodec": "mp4a", "abr": 128, "filesize": 1_500_000},
            ],
        }
        orig = extractor._extract_info_with_fallback
        extractor._extract_info_with_fallback = lambda url, extra_opts=None, cookie_path=None: fake_info
        try:
            v_resp = json.loads(extractor.get_video_formats("https://example.com/v/1"))
            self.assertTrue(v_resp["success"])
            self.assertTrue(all(not f["isAudioOnly"] for f in v_resp["formats"]))

            a_resp = json.loads(extractor.get_audio_formats("https://example.com/v/1"))
            self.assertTrue(a_resp["success"])
            self.assertTrue(all(f["isAudioOnly"] for f in a_resp["formats"]))

            p_resp = json.loads(extractor.get_playlist_entries("https://example.com/v/1"))
            self.assertTrue(p_resp["success"])
            self.assertFalse(p_resp["isPlaylist"])
            self.assertIn("playlistThumbnailUrl", p_resp)
        finally:
            extractor._extract_info_with_fallback = orig

    def test_detects_hls_and_dash_stream_types(self) -> None:
        hls_info = {
            "formats": [
                {"format_id": "hls-1", "ext": "mp4", "protocol": "m3u8_native", "height": 720, "vcodec": "avc1", "acodec": "mp4a"},
            ]
        }
        dash_info = {
            "formats": [
                {"format_id": "dash-1", "ext": "mp4", "protocol": "http_dash_segments", "height": 1080, "vcodec": "avc1", "acodec": "none"},
            ]
        }
        self.assertEqual(extractor._detect_stream_type("https://example.com/master.m3u8", hls_info), "HLS (M3U8)")
        self.assertEqual(extractor._detect_stream_type("https://example.com/video", hls_info), "HLS (M3U8)")
        self.assertEqual(extractor._detect_stream_type("https://example.com/manifest.mpd", dash_info), "DASH (MPD)")
        self.assertEqual(extractor._detect_stream_type("https://example.com/video", dash_info), "DASH (MPD)")
        opts = extractor.build_video_format_options(hls_info)
        self.assertEqual(opts[0]["streamProtocol"], "HLS")


class TestProgressAndErrors(unittest.TestCase):
    def test_parse_hook_downloading_and_finished(self) -> None:
        p = progress.parse_ytdlp_progress_hook(
            {"status": "downloading", "downloaded_bytes": 500, "total_bytes": 1000, "speed": 250, "eta": 2}
        )
        self.assertAlmostEqual(p.percent, 50.0)
        self.assertEqual(p.speed_bytes_per_sec, 250)
        self.assertEqual(p.eta_seconds, 2)

        done = progress.parse_ytdlp_progress_hook({"status": "finished", "downloaded_bytes": 1000, "total_bytes": 1000})
        self.assertAlmostEqual(done.percent, 100.0)
        self.assertEqual(done.eta_seconds, 0)

    def test_combine_stream_progress_two_streams(self) -> None:
        s0 = progress.ProgressState("downloading", 500, 1000, 100, 5, 50.0)
        c0 = progress.combine_stream_progress(0, 2, s0, 0, 1200)
        self.assertAlmostEqual(c0.percent, (500 / 1200) * 100.0, places=2)

        s1 = progress.ProgressState("downloading", 100, 200, 100, 1, 50.0)
        c1 = progress.combine_stream_progress(1, 2, s1, 1000, 1200)
        self.assertAlmostEqual(c1.percent, (1100 / 1200) * 100.0, places=2)

    def test_transient_error_classification(self) -> None:
        self.assertTrue(progress.is_transient_error("HTTP Error 503: Service Unavailable"))
        self.assertTrue(progress.is_transient_error("Connection reset by peer"))
        self.assertFalse(progress.is_transient_error("ERROR: This video is DRM protected"))
        self.assertFalse(progress.is_transient_error("HTTP Error 404: Not Found"))

    def test_translate_error_message_friendly(self) -> None:
        msg = progress.translate_error_message(RuntimeError("ERROR: \x1b[0;31mDRM protected stream\x1b[0m"))
        self.assertIn("DRM", msg)

    def test_classify_access_restrictions(self) -> None:
        self.assertEqual(progress.classify_access_restriction("Widevine DRM encrypted")[0], "DRM_PROTECTED")
        self.assertEqual(progress.classify_access_restriction("Join this channel to get access members-only")[0], "MEMBERS_ONLY")
        self.assertEqual(progress.classify_access_restriction("This is a private video")[0], "PRIVATE")
        self.assertEqual(progress.classify_access_restriction("Sign in required to confirm")[0], "AUTH_REQUIRED")
        self.assertEqual(progress.classify_access_restriction("Sign in required to confirm", had_cookies=True)[0], "SESSION_EXPIRED")
        self.assertEqual(progress.classify_access_restriction("Video not available in your country")[0], "GEO_RESTRICTED")

    def test_rejects_private_redirect_hosts(self) -> None:
        self.assertFalse(extractor._is_safe_remote_host("http://127.0.0.1/secret"))
        self.assertFalse(extractor._is_safe_remote_host("http://localhost:8080/a"))
        self.assertFalse(extractor._is_safe_remote_host("http://192.168.1.5/v.mp4"))
        self.assertTrue(extractor._is_safe_remote_host("https://www.tiktok.com/@u/video/1"))

    def test_inspect_media_blocks_all_drm_formats(self) -> None:
        drm_info = {
            "webpage_url": "https://example.com/drm",
            "title": "DRM Clip",
            "formats": [
                {"format_id": "1", "ext": "mp4", "height": 1080, "has_drm": True},
            ],
        }
        orig = extractor._extract_info_with_fallback
        extractor._extract_info_with_fallback = lambda url, extra_opts=None, cookie_path=None: drm_info
        try:
            resp = json.loads(extractor.inspect_media("https://example.com/drm"))
            self.assertTrue(resp["mediaDetected"])
            self.assertTrue(resp["authChecked"])
            self.assertTrue(resp["formatsChecked"])
            self.assertFalse(resp["canDownload"])
            self.assertEqual(resp["accessStatus"], "DRM_PROTECTED")
            self.assertEqual(resp["formats"], [])
        finally:
            extractor._extract_info_with_fallback = orig

    def test_inspect_media_allows_accessible_stream(self) -> None:
        ok_info = {
            "webpage_url": "https://example.com/ok",
            "title": "Open Video",
            "artist": "Test Artist",
            "album": "Test Album",
            "duration": 60,
            "formats": [
                {"format_id": "22", "ext": "mp4", "height": 720, "vcodec": "avc1", "acodec": "mp4a", "filesize": 6_000_000},
            ],
        }
        orig = extractor._extract_info_with_fallback
        extractor._extract_info_with_fallback = lambda url, extra_opts=None, cookie_path=None: ok_info
        try:
            resp = json.loads(extractor.inspect_media("https://example.com/ok"))
            self.assertTrue(resp["canDownload"])
            self.assertEqual(resp["accessStatus"], "ACCESSIBLE")
            self.assertEqual(resp["artist"], "Test Artist")
            self.assertEqual(resp["album"], "Test Album")
            self.assertGreater(len(resp["formats"]), 0)
        finally:
            extractor._extract_info_with_fallback = orig


class TestTempDirAndLifecycle(unittest.TestCase):
    def test_find_completed_stream_skips_part_files(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            Path(tmp, "video.mp4.part").write_bytes(b"partial")
            self.assertIsNone(downloader.find_completed_stream(tmp, "video"))
            target = Path(tmp, "video.mp4")
            target.write_bytes(b"complete-data")
            self.assertEqual(downloader.find_completed_stream(tmp, "video"), str(target))
            self.assertEqual(downloader.measure_temp_dir_bytes(tmp), len(b"partial") + len(b"complete-data"))

    def test_build_format_selector_adds_safe_fallbacks(self) -> None:
        self.assertEqual(downloader.build_format_selector("140", "audio", True), "140/ba/b")
        self.assertEqual(downloader.build_format_selector("140", "media", True), "140/ba/b")
        self.assertEqual(downloader.build_format_selector("137", "video", False), "137/bv*/b")
        self.assertEqual(downloader.build_format_selector("22", "media", False), "22/b/bv*")
        self.assertEqual(downloader.build_format_selector("137+140", "media", False), "137+140")

    def test_manager_prevents_duplicate_and_pauses(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            paused_event = threading.Event()
            started_event = threading.Event()

            class FakeCallback:
                def onProgress(self, *args) -> None:
                    pass

                def onStreamsReady(self, *args) -> None:
                    pass

                def onPaused(self, task_id, downloaded, total, resumable) -> None:
                    paused_event.set()

                def onCancelled(self, task_id) -> None:
                    pass

                def onError(self, task_id, msg, resumable) -> None:
                    pass

            mgr = download_manager.DownloadManager()
            orig_download = downloader.DownloadJob._download_single_stream

            def fake_stream(self_job, *args, **kwargs):
                started_event.set()
                while True:
                    self_job._check_control_flags()
                    time.sleep(0.02)

            downloader.DownloadJob._download_single_stream = fake_stream
            try:
                cfg = json.dumps(
                    {
                        "taskId": "task-1",
                        "url": "https://example.com/v",
                        "tempDir": tmp,
                        "videoFormatId": "best",
                        "outputExt": "mp4",
                        "isAudioOnly": False,
                        "requiresMerge": False,
                    }
                )
                self.assertTrue(mgr.start_download(cfg, FakeCallback()))
                self.assertTrue(started_event.wait(timeout=2.0))
                self.assertFalse(mgr.start_download(cfg, FakeCallback()))
                self.assertTrue(mgr.pause_download("task-1"))
                self.assertTrue(paused_event.wait(timeout=2.0))
            finally:
                downloader.DownloadJob._download_single_stream = orig_download

    def test_start_download_four_arg_signature(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            cancelled_event = threading.Event()
            started_event = threading.Event()

            class FakeCallback:
                def onProgress(self, *args) -> None:
                    pass

                def onStreamsReady(self, *args) -> None:
                    pass

                def onPaused(self, *args) -> None:
                    pass

                def onCancelled(self, task_id) -> None:
                    cancelled_event.set()

                def onError(self, *args) -> None:
                    pass

            orig_download = downloader.DownloadJob._download_single_stream

            def fake_stream(self_job, *args, **kwargs):
                started_event.set()
                while True:
                    self_job._check_control_flags()
                    time.sleep(0.02)

            downloader.DownloadJob._download_single_stream = fake_stream
            try:
                ok = download_manager.start_download(
                    "https://example.com/video",
                    "22",
                    "task-4arg",
                    FakeCallback(),
                    temp_dir=tmp,
                )
                self.assertTrue(ok)
                self.assertTrue(started_event.wait(timeout=2.0))
                self.assertTrue(download_manager.cancel_download("task-4arg"))
                self.assertTrue(cancelled_event.wait(timeout=2.0))
            finally:
                downloader.DownloadJob._download_single_stream = orig_download


class TestConfigInfo(unittest.TestCase):
    def test_engine_info_returns_valid_json(self) -> None:
        info = json.loads(config.get_engine_info())
        self.assertIn("ytDlpVersion", info)
        self.assertIn("pythonVersion", info)
        self.assertIn("jsRuntimeStatus", info)

    def test_base_opts_do_not_force_mobile_user_agent(self) -> None:
        opts = config.build_base_ytdlp_opts()
        self.assertNotIn("http_headers", opts)

    def test_normalizes_youtube_channel_and_playlist_urls(self) -> None:
        self.assertEqual(
            extractor._normalize_youtube_collection_url("https://youtube.com/@mrkoy25?si=abc"),
            "https://www.youtube.com/@mrkoy25/videos",
        )
        self.assertEqual(
            extractor._normalize_youtube_collection_url("https://m.youtube.com/playlist?list=PL123"),
            "https://www.youtube.com/playlist?list=PL123",
        )


class TestSubtitleSupport(unittest.TestCase):
    def test_build_subtitle_options_prioritizes_km_zh_en_and_skips_live_chat(self) -> None:
        info = {
            "subtitles": {
                "fr": [{"ext": "vtt"}],
                "en": [{"ext": "srt"}, {"ext": "vtt"}],
                "live_chat": [{"ext": "json"}],
            },
            "automatic_captions": {
                "km": [{"ext": "vtt"}],
                "zh-Hans": [{"ext": "vtt"}],
                "en": [{"ext": "vtt"}],  # should be deduplicated by manual "en"
                "ja": [{"ext": "vtt"}],
            },
        }
        options = extractor.build_subtitle_options(info)
        codes = [o["code"] for o in options]
        self.assertEqual(codes[:3], ["km", "zh-Hans", "en"])
        self.assertNotIn("live_chat", codes)
        self.assertEqual(len(codes), 5)  # km, zh-Hans, en, fr, ja (en not duplicated)

        km = next(o for o in options if o["code"] == "km")
        self.assertTrue(km["isAuto"])
        self.assertIn("Khmer", km["label"])

        en = next(o for o in options if o["code"] == "en")
        self.assertFalse(en["isAuto"])
        self.assertEqual(en["ext"], "srt")

    def test_build_subtitle_options_returns_empty_when_none(self) -> None:
        self.assertEqual(extractor.build_subtitle_options({}), [])
        self.assertEqual(extractor.build_subtitle_options({"subtitles": {"en": []}}), [])

    def test_find_subtitle_file_prefers_srt_and_ignores_part(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            Path(tmp, "subtitle.en.srt.part").write_bytes(b"partial")
            self.assertIsNone(downloader.find_subtitle_file(tmp))
            vtt = Path(tmp, "subtitle.vtt")
            vtt.write_bytes(b"WEBVTT\n")
            self.assertEqual(downloader.find_subtitle_file(tmp), str(vtt))
            srt = Path(tmp, "subtitle.srt")
            srt.write_bytes(b"1\n00:00:00,000 --> 00:00:01,000\nHi\n")
            self.assertEqual(downloader.find_subtitle_file(tmp), str(srt))

    def test_inspect_media_includes_subtitles(self) -> None:
        info = {
            "webpage_url": "https://example.com/sub",
            "title": "Subtitled Video",
            "duration": 60,
            "subtitles": {
                "km": [{"ext": "srt"}],
                "zh-Hans": [{"ext": "vtt"}],
                "en": [{"ext": "vtt"}],
            },
            "formats": [
                {"format_id": "22", "ext": "mp4", "height": 720, "vcodec": "avc1", "acodec": "mp4a", "filesize": 5_000_000},
            ],
        }
        orig = extractor._extract_info_with_fallback
        extractor._extract_info_with_fallback = lambda url, extra_opts=None, cookie_path=None: info
        try:
            resp = json.loads(extractor.inspect_media("https://example.com/sub"))
            self.assertEqual([s["code"] for s in resp["subtitles"]], ["km", "zh-Hans", "en"])
        finally:
            extractor._extract_info_with_fallback = orig


class TestSpeedThreadsAndYouTubeFeeds(unittest.TestCase):
    def test_build_download_opts_applies_speed_limit_and_clamps_threads(self) -> None:
        opts = downloader.build_download_opts(
            format_id="137",
            prefix="video",
            is_audio_only=False,
            outtmpl="/tmp/v.%(ext)s",
            progress_hook=lambda d: None,
            speed_limit_bytes=2 * 1024 * 1024,
            download_threads=99,
        )
        self.assertEqual(opts["ratelimit"], 2 * 1024 * 1024)
        self.assertEqual(opts["concurrent_fragment_downloads"], 16)

        unlimited = downloader.build_download_opts(
            format_id="140",
            prefix="audio",
            is_audio_only=True,
            outtmpl="/tmp/a.%(ext)s",
            progress_hook=lambda d: None,
            speed_limit_bytes=0,
            download_threads=0,
        )
        self.assertNotIn("ratelimit", unlimited)
        self.assertEqual(unlimited["concurrent_fragment_downloads"], 1)

    def test_pick_playback_streams_prefers_adaptive_h264_and_m4a(self) -> None:
        info = {
            "http_headers": {"User-Agent": "TestUA/1.0"},
            "formats": [
                {"format_id": "137", "ext": "mp4", "height": 1080, "vcodec": "avc1.640028", "acodec": "none", "protocol": "https", "url": "https://cdn.example/v1080.mp4"},
                {"format_id": "313", "ext": "webm", "height": 2160, "vcodec": "vp09", "acodec": "none", "protocol": "https", "url": "https://cdn.example/v4k.webm"},
                {"format_id": "140", "ext": "m4a", "vcodec": "none", "acodec": "mp4a.40.2", "abr": 128, "protocol": "https", "url": "https://cdn.example/a140.mp4"},
                {"format_id": "234", "ext": "mp4", "vcodec": "none", "acodec": "mp4a.40.2", "abr": 128, "protocol": "m3u8_native", "url": "https://cdn.example/a.m3u8"},
                {"format_id": "269", "ext": "mp4", "height": 360, "vcodec": "avc1", "acodec": "none", "protocol": "m3u8_native", "url": "https://cdn.example/v.m3u8"},
            ]
        }
        v_url, a_url, fb_url, ua = extractor._pick_playback_streams(info)
        self.assertEqual(v_url, "https://cdn.example/v1080.mp4")
        self.assertEqual(a_url, "https://cdn.example/a140.mp4")
        self.assertEqual(fb_url, "https://cdn.example/v.m3u8")
        self.assertEqual(ua, "TestUA/1.0")

    def test_video_format_options_include_144p_and_240p_when_present(self) -> None:
        info = {
            "duration": 60,
            "formats": [
                {"format_id": "160", "ext": "mp4", "height": 144, "vcodec": "avc1", "acodec": "none"},
                {"format_id": "133", "ext": "mp4", "height": 240, "vcodec": "avc1", "acodec": "none"},
                {"format_id": "134", "ext": "mp4", "height": 360, "vcodec": "avc1", "acodec": "none"},
                {"format_id": "140", "ext": "m4a", "vcodec": "none", "acodec": "mp4a", "abr": 128},
            ],
        }
        labels = [o["label"] for o in extractor.build_video_format_options(info)]
        self.assertIn("144p", labels)
        self.assertIn("240p", labels)
        self.assertIn("360p", labels)
        self.assertNotIn("720p", labels)

    def test_search_feed_and_channel_helpers(self) -> None:
        fake_feed = {
            "channel": "Demo Channel",
            "channel_url": "https://www.youtube.com/channel/UC123",
            "entries": [
                {
                    "id": "dQw4w9WgXcQ",
                    "title": "Sample Song",
                    "duration": 213,
                    "view_count": 1500000,
                    "channel": "Demo Channel",
                }
            ],
        }
        orig = extractor._extract_info_with_fallback
        extractor._extract_info_with_fallback = lambda url, extra_opts=None, cookie_path=None: fake_feed
        try:
            search_res = json.loads(extractor.search_youtube("Khmer song", 5))
            self.assertTrue(search_res["success"])
            self.assertEqual(search_res["items"][0]["url"], "https://www.youtube.com/watch?v=dQw4w9WgXcQ")
            self.assertIn("hqdefault.jpg", search_res["items"][0]["thumbnailUrl"])

            feed_res = json.loads(extractor.fetch_youtube_feed("Khmer Music", 5))
            self.assertTrue(feed_res["success"])
            self.assertEqual(feed_res["category"], "Khmer Music")

            ch_res = json.loads(extractor.fetch_channel_videos("https://youtube.com/@demo", 10))
            self.assertTrue(ch_res["success"])
            self.assertEqual(ch_res["channelName"], "Demo Channel")
            self.assertEqual(len(ch_res["items"]), 1)
        finally:
            extractor._extract_info_with_fallback = orig

    def test_feed_deduplicates_duplicate_urls(self) -> None:
        dup_entries = [
            {"id": "abc12345678", "title": "First"},
            {"id": "abc12345678", "title": "Duplicate"},
            {"id": "xyz98765432", "title": "Second"},
        ]
        items = extractor._build_feed_items(dup_entries)
        self.assertEqual([i["id"] for i in items], ["abc12345678", "xyz98765432"])

    def test_fetch_video_comments_and_like_counts(self) -> None:
        info = {
            "webpage_url": "https://www.youtube.com/watch?v=test",
            "title": "Liked Video",
            "like_count": 20356,
            "comment_count": 2,
            "comments": [
                {"id": "c1", "author": "@alice", "text": "Great video!", "like_count": 12, "_time_text": "2 days ago"},
                {"id": "c2", "author": "@bob", "text": "Nice", "like_count": 0, "_time_text": "1 day ago"},
            ],
            "formats": [
                {"format_id": "22", "ext": "mp4", "height": 720, "vcodec": "avc1", "acodec": "mp4a", "filesize": 5_000_000},
            ],
        }
        orig = extractor._extract_info_with_fallback
        extractor._extract_info_with_fallback = lambda url, extra_opts=None, cookie_path=None: info
        try:
            meta = json.loads(extractor.inspect_media("https://www.youtube.com/watch?v=test"))
            self.assertEqual(meta["likeCount"], 20356)
            self.assertEqual(meta["commentCount"], 2)

            c_resp = json.loads(extractor.fetch_video_comments("https://www.youtube.com/watch?v=test", 10))
            self.assertTrue(c_resp["success"])
            self.assertEqual(len(c_resp["comments"]), 2)
            self.assertEqual(c_resp["comments"][0]["author"], "@alice")
            self.assertEqual(c_resp["comments"][0]["likeCount"], 12)
        finally:
            extractor._extract_info_with_fallback = orig

    def test_search_pagination_sets_playliststart_and_next_offset(self) -> None:
        captured = {}

        def fake_extract(url, extra_opts=None, cookie_path=None):
            captured["url"] = url
            captured["opts"] = extra_opts or {}
            return {"entries": [{"id": f"vid{i:08d}", "title": f"V{i}"} for i in range(5)]}

        orig = extractor._extract_info_with_fallback
        extractor._extract_info_with_fallback = fake_extract
        try:
            res = json.loads(extractor.search_youtube("Khmer", max_results=5, offset=10))
            self.assertEqual(captured["url"], "ytsearch15:Khmer")
            self.assertEqual(captured["opts"]["playliststart"], 11)
            self.assertEqual(captured["opts"]["playlistend"], 15)
            self.assertEqual(res["nextOffset"], 15)
            self.assertTrue(res["hasMore"])
        finally:
            extractor._extract_info_with_fallback = orig

    def test_format_fallback_and_preview_stream_helpers(self) -> None:
        self.assertTrue(downloader._is_format_unavailable_error("ERROR: Requested format is not available"))
        self.assertFalse(downloader._is_format_unavailable_error("HTTP Error 500"))

        fb = downloader.build_fallback_download_opts(
            prefix="media",
            is_audio_only=True,
            outtmpl="/tmp/m.%(ext)s",
            progress_hook=lambda d: None,
            speed_limit_bytes=0,
            download_threads=4,
        )
        self.assertEqual(fb["format"], "bestaudio/best")
        self.assertNotIn("extractor_args", fb)
        self.assertTrue(downloader._is_http_403_error("ERROR: HTTP Error 403: Forbidden"))
        self.assertFalse(downloader._is_http_403_error("Connection reset by peer"))

        info = {
            "duration": 90,
            "subtitles": {"en": [{"ext": "vtt"}]},
            "formats": [
                {"format_id": "18", "ext": "mp4", "height": 360, "vcodec": "avc1", "acodec": "mp4a", "protocol": "https", "url": "https://cdn/360.mp4"},
                {"format_id": "137", "ext": "mp4", "height": 1080, "vcodec": "avc1", "acodec": "none", "protocol": "https", "url": "https://cdn/1080.mp4"},
            ],
        }
        orig = extractor._extract_info_with_fallback
        extractor._extract_info_with_fallback = lambda url, extra_opts=None, cookie_path=None: info
        try:
            pv = json.loads(extractor.get_preview_stream("https://www.youtube.com/watch?v=abc"))
            self.assertTrue(pv["success"])
            self.assertEqual(pv["videoUrl"], "https://cdn/360.mp4")
            self.assertTrue(pv["hasSubtitles"])
        finally:
            extractor._extract_info_with_fallback = orig


if __name__ == "__main__":
    unittest.main()
