"""Resumable, cancellable yt-dlp download worker with .part file preservation."""

from __future__ import annotations

import os
import shutil
import threading
import time
from typing import Any, Dict, List, Optional
from urllib.parse import urlparse

import config
import progress


class DownloadPausedException(Exception):
    """Raised inside yt-dlp progress hooks to immediately stop network I/O for pause."""


class DownloadCancelledException(Exception):
    """Raised inside yt-dlp progress hooks to immediately abort download for cancel."""


def measure_temp_dir_bytes(temp_dir: str) -> int:
    """Measure real bytes currently written in temp_dir (including .part files)."""
    if not temp_dir or not os.path.isdir(temp_dir):
        return 0
    total = 0
    for root, _, files in os.walk(temp_dir):
        for name in files:
            path = os.path.join(root, name)
            try:
                total += os.path.getsize(path)
            except OSError:
                pass
    return total


def find_completed_stream(temp_dir: str, prefix: str) -> Optional[str]:
    """Return path to a fully downloaded stream file (excluding .part/.ytdl)."""
    if not temp_dir or not os.path.isdir(temp_dir):
        return None
    for name in sorted(os.listdir(temp_dir)):
        if not name.startswith(prefix + "."):
            continue
        if name.endswith(".part") or name.endswith(".ytdl") or name.endswith(".temp"):
            continue
        full = os.path.join(temp_dir, name)
        if os.path.isfile(full) and os.path.getsize(full) > 0:
            return full
    return None


_SUBTITLE_EXT_PRIORITY = (".srt", ".vtt", ".ass", ".ssa", ".lrc")


def find_subtitle_file(temp_dir: str) -> Optional[str]:
    """Return path to a downloaded subtitle file in temp_dir, preferring .srt then .vtt."""
    if not temp_dir or not os.path.isdir(temp_dir):
        return None
    candidates: List[str] = []
    for name in sorted(os.listdir(temp_dir)):
        low = name.lower()
        if not low.startswith("subtitle."):
            continue
        if low.endswith(".part") or low.endswith(".ytdl") or low.endswith(".temp"):
            continue
        if any(low.endswith(ext) for ext in _SUBTITLE_EXT_PRIORITY):
            full = os.path.join(temp_dir, name)
            if os.path.isfile(full) and os.path.getsize(full) > 0:
                candidates.append(full)
    if not candidates:
        return None

    def _rank(path: str) -> int:
        low = path.lower()
        for idx, ext in enumerate(_SUBTITLE_EXT_PRIORITY):
            if low.endswith(ext):
                return idx
        return len(_SUBTITLE_EXT_PRIORITY)

    return min(candidates, key=_rank)


def build_format_selector(format_id: str, prefix: str, is_audio_only: bool) -> str:
    """Wrap an exact yt-dlp format_id with safe fallbacks in case IDs rotate."""
    cleaned = str(format_id or "").strip()
    if "/" in cleaned or "+" in cleaned:
        return cleaned
    if prefix == "audio" or is_audio_only:
        return f"{cleaned}/ba/b" if cleaned else "ba/b"
    if prefix == "video":
        return f"{cleaned}/bv*/b" if cleaned else "bv*/b"
    return f"{cleaned}/b/bv*" if cleaned else "b/bv*"


def build_download_opts(
    format_id: str,
    prefix: str,
    is_audio_only: bool,
    outtmpl: str,
    progress_hook: Any,
    speed_limit_bytes: int = 0,
    download_threads: int = 4,
) -> Dict[str, Any]:
    """Build yt-dlp download options including user-configured speed cap & threads."""
    clamped_threads = max(1, min(16, int(download_threads or 1)))
    extra_opts: Dict[str, Any] = {
        "format": build_format_selector(format_id, prefix, is_audio_only),
        "outtmpl": outtmpl,
        "progress_hooks": [progress_hook],
        "continuedl": True,
        "nopart": False,
        "overwrites": False,
        "fixup": "never",  # Post-processing handled natively by FFmpegKit
        "concurrent_fragment_downloads": clamped_threads,
    }
    limit = int(speed_limit_bytes or 0)
    if limit > 0:
        extra_opts["ratelimit"] = limit
    return extra_opts


def _is_format_unavailable_error(msg: str) -> bool:
    low = (msg or "").lower()
    return (
        "requested format is not available" in low
        or "no video formats found" in low
        or "only images are available" in low
        or "format is not available" in low
    )


def _is_http_403_error(msg: str) -> bool:
    low = (msg or "").lower()
    return (
        "http error 403" in low
        or "403: forbidden" in low
        or "403 forbidden" in low
        or "status code 403" in low
        or "access denied" in low
    )


def build_fallback_download_opts(
    prefix: str,
    is_audio_only: bool,
    outtmpl: str,
    progress_hook: Any,
    speed_limit_bytes: int = 0,
    download_threads: int = 4,
) -> Dict[str, Any]:
    """Broad fallback options when exact format IDs, cookies, or CDN URLs return 403."""
    selector = (
        "bestaudio/best"
        if (prefix == "audio" or is_audio_only)
        else ("bestvideo[ext=mp4]/bestvideo/best" if prefix == "video" else "best")
    )
    opts = build_download_opts(
        format_id=selector,
        prefix=prefix,
        is_audio_only=is_audio_only,
        outtmpl=outtmpl,
        progress_hook=progress_hook,
        speed_limit_bytes=speed_limit_bytes,
        download_threads=download_threads,
    )
    return opts


def cleanup_temp_dir(temp_dir: str) -> None:
    """Safely remove a task's temporary directory."""
    if temp_dir and os.path.isdir(temp_dir):
        shutil.rmtree(temp_dir, ignore_errors=True)


class DownloadJob:
    """Runs a single download task on a dedicated background thread."""

    _RETRY_BACKOFF_SECONDS = (2, 4, 8)

    def __init__(self, cfg: Dict[str, Any], callback: Any, on_finished_cb: Any) -> None:
        self.cfg = cfg
        self.task_id: str = str(cfg["taskId"])
        self.url: str = str(cfg["url"])
        self.temp_dir: str = str(cfg["tempDir"])
        self.video_format_id: str = str(cfg.get("videoFormatId") or "best")
        self.audio_format_id: Optional[str] = cfg.get("audioFormatId") or None
        self.output_ext: str = str(cfg.get("outputExt") or "mp4").lower()
        self.is_audio_only: bool = bool(cfg.get("isAudioOnly", False))
        self.requires_merge: bool = bool(cfg.get("requiresMerge", False)) and bool(self.audio_format_id)
        self.expected_total_bytes: int = max(0, int(cfg.get("totalBytes") or 0))
        self.fallback_title: str = str(cfg.get("title") or "Untitled Video")
        self.duration_seconds: int = max(0, int(cfg.get("durationSeconds") or 0))
        self.cookie_file_path: Optional[str] = cfg.get("cookieFilePath") or None
        self.subtitle_lang: str = str(cfg.get("subtitleLang") or "").strip()
        self.subtitle_auto: bool = bool(cfg.get("subtitleAuto", False))
        self.speed_limit_bytes: int = max(0, int(cfg.get("speedLimitBytesPerSec") or 0))
        self.download_threads: int = max(1, min(16, int(cfg.get("downloadThreads") or 4)))

        self.callback = callback
        self._on_finished_cb = on_finished_cb
        self.pause_event = threading.Event()
        self.cancel_event = threading.Event()
        self._last_progress_emit = 0.0
        self._last_downloaded_bytes = 0
        self._last_total_bytes = self.expected_total_bytes
        self._resumable = True
        self.thread: Optional[threading.Thread] = None

    def request_pause(self) -> None:
        self.pause_event.set()

    def request_cancel(self) -> None:
        self.cancel_event.set()

    def start(self) -> None:
        self.thread = threading.Thread(
            target=self._run_guarded,
            name=f"koy-dl-{self.task_id[:8]}",
            daemon=True,
        )
        self.thread.start()

    def _check_control_flags(self) -> None:
        if self.cancel_event.is_set():
            raise DownloadCancelledException("Download cancelled by user.")
        if self.pause_event.is_set():
            raise DownloadPausedException("Download paused by user.")

    def _sleep_interruptible(self, seconds: float) -> None:
        deadline = time.monotonic() + seconds
        while time.monotonic() < deadline:
            self._check_control_flags()
            time.sleep(min(0.25, max(0.05, deadline - time.monotonic())))

    def _emit_progress(self, state: progress.ProgressState, force: bool = False) -> None:
        now = time.monotonic()
        if not force and state.status == "downloading" and (now - self._last_progress_emit) < 0.25:
            return
        self._last_progress_emit = now
        self._last_downloaded_bytes = max(self._last_downloaded_bytes, state.downloaded_bytes)
        if state.total_bytes > 0:
            self._last_total_bytes = max(self._last_total_bytes, state.total_bytes)
        try:
            self.callback.onProgress(
                self.task_id,
                float(round(state.percent, 2)),
                int(state.downloaded_bytes),
                int(state.total_bytes),
                int(state.speed_bytes_per_sec),
                int(state.eta_seconds),
            )
        except Exception:
            pass

    def _download_single_stream(
        self,
        format_id: str,
        prefix: str,
        stream_index: int,
        stream_count: int,
        completed_bytes_before: int,
    ) -> str:
        import yt_dlp

        existing = find_completed_stream(self.temp_dir, prefix)
        if existing:
            return existing

        def hook(d: Dict[str, Any]) -> None:
            self._check_control_flags()
            parsed = progress.parse_ytdlp_progress_hook(d)
            # Detect non-resumable live/fragment-less unknown streams conservatively.
            if d.get("status") == "downloading" and not d.get("filename", "").endswith(".part"):
                if d.get("fragment_count") is None and parsed.total_bytes == 0:
                    self._resumable = False
            combined = progress.combine_stream_progress(
                stream_index=stream_index,
                stream_count=stream_count,
                current_state=parsed,
                completed_bytes=completed_bytes_before,
                estimated_total_bytes=self.expected_total_bytes,
            )
            self._emit_progress(combined, force=(parsed.status == "finished"))

        outtmpl = os.path.join(self.temp_dir, f"{prefix}.%(ext)s")

        # Use the exact same default yt-dlp client as extractor.py so extracted
        # format IDs remain valid; wrap with safe fallbacks for rotating IDs.
        extra_opts = build_download_opts(
            format_id=format_id,
            prefix=prefix,
            is_audio_only=self.is_audio_only,
            outtmpl=outtmpl,
            progress_hook=hook,
            speed_limit_bytes=self.speed_limit_bytes,
            download_threads=self.download_threads,
        )

        opts = config.build_base_ytdlp_opts(extra_opts, cookie_file=self.cookie_file_path)

        last_exc: Optional[Exception] = None
        for attempt in range(len(self._RETRY_BACKOFF_SECONDS) + 1):
            self._check_control_flags()
            try:
                with yt_dlp.YoutubeDL(opts) as ydl:
                    ydl.download([self.url])
                found = find_completed_stream(self.temp_dir, prefix)
                if not found:
                    raise RuntimeError("Download finished, but output stream file was not found.")
                return found
            except (DownloadPausedException, DownloadCancelledException):
                raise
            except Exception as exc:
                last_exc = exc
                msg = str(exc)
                if _is_format_unavailable_error(msg) or _is_http_403_error(msg):
                    # On HTTP 403, drop threads to 1 to avoid CDN rate-limit/403 blocks.
                    safe_threads = 1 if _is_http_403_error(msg) else self.download_threads

                    # Fallback 1: retry exact format WITHOUT cookie_file (stale/mismatched
                    # YouTube cookies often cause 403 Forbidden or hide formats).
                    if self.cookie_file_path:
                        try:
                            nc_extra = build_download_opts(
                                format_id=format_id,
                                prefix=prefix,
                                is_audio_only=self.is_audio_only,
                                outtmpl=outtmpl,
                                progress_hook=hook,
                                speed_limit_bytes=self.speed_limit_bytes,
                                download_threads=safe_threads,
                            )
                            no_cookie_opts = config.build_base_ytdlp_opts(nc_extra, cookie_file=None)
                            with yt_dlp.YoutubeDL(no_cookie_opts) as ydl:
                                ydl.download([self.url])
                            found = find_completed_stream(self.temp_dir, prefix)
                            if found:
                                return found
                        except (DownloadPausedException, DownloadCancelledException):
                            raise
                        except Exception as nc_exc:
                            last_exc = nc_exc

                    # Fallback 2: fresh broad selector using default yt-dlp client (no android_vr 403).
                    try:
                        fb_extra = build_fallback_download_opts(
                            prefix=prefix,
                            is_audio_only=self.is_audio_only,
                            outtmpl=outtmpl,
                            progress_hook=hook,
                            speed_limit_bytes=self.speed_limit_bytes,
                            download_threads=safe_threads,
                        )
                        fb_opts = config.build_base_ytdlp_opts(fb_extra, cookie_file=None)
                        with yt_dlp.YoutubeDL(fb_opts) as ydl:
                            ydl.download([self.url])
                        found = find_completed_stream(self.temp_dir, prefix)
                        if found:
                            return found
                    except (DownloadPausedException, DownloadCancelledException):
                        raise
                    except Exception as fb_exc:
                        last_exc = fb_exc

                    # Fallback 3: for persistent 403s, try web_embedded / tv_embedded client.
                    if _is_http_403_error(str(last_exc)):
                        try:
                            alt_extra = build_fallback_download_opts(
                                prefix=prefix,
                                is_audio_only=self.is_audio_only,
                                outtmpl=outtmpl,
                                progress_hook=hook,
                                speed_limit_bytes=self.speed_limit_bytes,
                                download_threads=1,
                            )
                            alt_extra["extractor_args"] = {"youtube": {"player_client": ["web_embedded", "web"]}}
                            alt_opts = config.build_base_ytdlp_opts(alt_extra, cookie_file=None)
                            with yt_dlp.YoutubeDL(alt_opts) as ydl:
                                ydl.download([self.url])
                            found = find_completed_stream(self.temp_dir, prefix)
                            if found:
                                return found
                        except (DownloadPausedException, DownloadCancelledException):
                            raise
                        except Exception as alt_exc:
                            last_exc = alt_exc
                    raise last_exc
                if attempt < len(self._RETRY_BACKOFF_SECONDS) and progress.is_transient_error(msg):
                    self._sleep_interruptible(self._RETRY_BACKOFF_SECONDS[attempt])
                    continue
                raise

        raise last_exc or RuntimeError("Download failed after retries.")

    def _download_subtitle(self) -> str:
        """Best-effort subtitle download. Never fails the video download if CC fetch errors."""
        if not self.subtitle_lang or self.is_audio_only:
            return ""
        existing = find_subtitle_file(self.temp_dir)
        if existing:
            return existing
        self._check_control_flags()
        import yt_dlp

        extra_opts: Dict[str, Any] = {
            "skip_download": True,
            "writesubtitles": True,
            "writeautomaticsub": self.subtitle_auto,
            "subtitleslangs": [self.subtitle_lang],
            "subtitlesformat": "srt/vtt/ass/best",
            "outtmpl": os.path.join(self.temp_dir, "subtitle.%(ext)s"),
            "overwrites": False,
        }
        opts = config.build_base_ytdlp_opts(extra_opts, cookie_file=self.cookie_file_path)
        try:
            with yt_dlp.YoutubeDL(opts) as ydl:
                ydl.download([self.url])
        except (DownloadPausedException, DownloadCancelledException):
            raise
        except Exception:
            pass
        return find_subtitle_file(self.temp_dir) or ""

    def _run_guarded(self) -> None:
        try:
            os.makedirs(self.temp_dir, exist_ok=True)
            self._check_control_flags()

            stream_plan: List[tuple[str, str]] = []
            if self.requires_merge and self.audio_format_id:
                stream_plan.append((self.video_format_id, "video"))
                stream_plan.append((self.audio_format_id, "audio"))
            else:
                stream_plan.append((self.video_format_id, "media"))

            stream_count = len(stream_plan)
            downloaded_paths: List[str] = []
            completed_bytes = 0

            for idx, (fmt_id, prefix) in enumerate(stream_plan):
                self._check_control_flags()
                path = self._download_single_stream(
                    format_id=fmt_id,
                    prefix=prefix,
                    stream_index=idx,
                    stream_count=stream_count,
                    completed_bytes_before=completed_bytes,
                )
                downloaded_paths.append(path)
                try:
                    completed_bytes += os.path.getsize(path)
                except OSError:
                    pass

            self._check_control_flags()

            if stream_count == 2:
                video_path, audio_path = downloaded_paths[0], downloaded_paths[1]
            else:
                video_path = downloaded_paths[0]
                audio_path = ""

            subtitle_path = self._download_subtitle()
            self._check_control_flags()

            self.callback.onStreamsReady(
                self.task_id,
                video_path,
                audio_path,
                self.output_ext,
                self.is_audio_only,
                self.requires_merge,
                int(self.duration_seconds),
                self.fallback_title,
                subtitle_path,
            )

        except DownloadPausedException:
            on_disk = max(self._last_downloaded_bytes, measure_temp_dir_bytes(self.temp_dir))
            try:
                self.callback.onPaused(
                    self.task_id,
                    int(on_disk),
                    int(self._last_total_bytes),
                    bool(self._resumable),
                )
            except Exception:
                pass
        except DownloadCancelledException:
            cleanup_temp_dir(self.temp_dir)
            try:
                self.callback.onCancelled(self.task_id)
            except Exception:
                pass
        except Exception as exc:
            friendly = progress.translate_error_message(exc)
            try:
                self.callback.onError(self.task_id, friendly, bool(self._resumable))
            except Exception:
                pass
        finally:
            self._on_finished_cb(self.task_id, self)
