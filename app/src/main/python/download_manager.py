"""Thread-safe download task registry exposed to Kotlin via Chaquopy."""

from __future__ import annotations

import json
import os
import tempfile
import threading
from typing import Any, Dict, Optional

import config
import downloader


class DownloadManager:
    """Tracks active DownloadJob threads safely and prevents duplicate execution."""

    def __init__(self) -> None:
        self._lock = threading.RLock()
        self._jobs: Dict[str, downloader.DownloadJob] = {}

    def _on_job_finished(self, task_id: str, job: downloader.DownloadJob) -> None:
        with self._lock:
            if self._jobs.get(task_id) is job:
                del self._jobs[task_id]

    def start_download_config(self, cfg: Dict[str, Any], callback: Any) -> bool:
        task_id = str(cfg["taskId"])
        with self._lock:
            existing = self._jobs.get(task_id)
            if existing is not None and existing.thread is not None and existing.thread.is_alive():
                return False
            job = downloader.DownloadJob(cfg=cfg, callback=callback, on_finished_cb=self._on_job_finished)
            self._jobs[task_id] = job
            job.start()
            return True

    def start_download(self, config_json: str, callback: Any) -> bool:
        cfg = json.loads(config_json)
        return self.start_download_config(cfg, callback)

    def pause_download(self, task_id: str) -> bool:
        with self._lock:
            job = self._jobs.get(str(task_id))
            if job is None:
                return False
            job.request_pause()
            return True

    def cancel_download(self, task_id: str) -> bool:
        with self._lock:
            job = self._jobs.get(str(task_id))
            if job is None:
                return False
            job.request_cancel()
            return True

    def is_running(self, task_id: str) -> bool:
        with self._lock:
            job = self._jobs.get(str(task_id))
            return bool(job is not None and job.thread is not None and job.thread.is_alive())

    def active_count(self) -> int:
        with self._lock:
            return sum(
                1 for job in self._jobs.values()
                if job.thread is not None and job.thread.is_alive()
            )


_MANAGER = DownloadManager()


def start_download(
    *args: Any,
    temp_dir: Optional[str] = None,
    audio_format_id: Optional[str] = None,
    output_ext: str = "mp4",
    is_audio_only: bool = False,
    requires_merge: bool = False,
    total_bytes: int = 0,
    title: str = "Untitled Video",
    duration_seconds: int = 0,
) -> bool:
    """Start a download task.

    Supports both:
    - start_download(config_json, callback)
    - start_download(url, format_id, task_id, callback, ...)
    """
    if len(args) == 2:
        config_json, callback = args
        return _MANAGER.start_download(str(config_json), callback)
    if len(args) >= 4:
        url, format_id, task_id, callback = args[:4]
        resolved_temp_dir = temp_dir or os.path.join(tempfile.gettempdir(), f"koy_{task_id}")
        cfg: Dict[str, Any] = {
            "taskId": str(task_id),
            "url": str(url),
            "tempDir": str(resolved_temp_dir),
            "videoFormatId": str(format_id),
            "audioFormatId": audio_format_id,
            "outputExt": output_ext,
            "isAudioOnly": is_audio_only,
            "requiresMerge": requires_merge,
            "totalBytes": int(total_bytes),
            "title": str(title),
            "durationSeconds": int(duration_seconds),
        }
        return _MANAGER.start_download_config(cfg, callback)
    raise TypeError(
        "start_download expects (config_json, callback) or (url, format_id, task_id, callback)"
    )


def pause_download(task_id: str) -> bool:
    return _MANAGER.pause_download(task_id)


def cancel_download(task_id: str) -> bool:
    return _MANAGER.cancel_download(task_id)


def is_running(task_id: str) -> bool:
    return _MANAGER.is_running(task_id)


def cleanup_temp_dir(temp_dir: str) -> None:
    downloader.cleanup_temp_dir(temp_dir)


def get_engine_info() -> str:
    return config.get_engine_info()


def check_and_update_extractor(updates_dir: str) -> str:
    return config.check_and_update_extractor(updates_dir)
