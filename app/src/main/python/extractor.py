"""URL validation, metadata extraction, playlist detection, and real-format mapping using yt-dlp."""

from __future__ import annotations

import ipaddress
import json
import os
import re
import socket
import threading
import time
import urllib.error
import urllib.request
from typing import Any, Dict, List, Optional, Tuple
from urllib.parse import urljoin, urlparse

import config
import progress

_CONTROL_CHAR_RE = re.compile(r"[\x00-\x1f\x7f]")
_STANDARD_HEIGHTS = [2160, 1440, 1080, 720, 480, 360, 240, 144]
_MP3_BITRATES = [320, 192, 128]
_MAX_PLAYLIST_ENTRIES = 100
_MAX_SUBTITLE_LANGUAGES = 60

_INFO_CACHE_LOCK = threading.Lock()
_INFO_CACHE: Dict[str, Tuple[float, Dict[str, Any]]] = {}
_INFO_CACHE_TTL_SECONDS = 600.0
_INFO_CACHE_MAX_ENTRIES = 40


def _cache_get_info(url: str) -> Optional[Dict[str, Any]]:
    now = time.monotonic()
    with _INFO_CACHE_LOCK:
        entry = _INFO_CACHE.get(url)
        if not entry:
            return None
        ts, info = entry
        if (now - ts) > _INFO_CACHE_TTL_SECONDS:
            _INFO_CACHE.pop(url, None)
            return None
        return info


def _cache_evict_info(url: str) -> None:
    with _INFO_CACHE_LOCK:
        _INFO_CACHE.pop(url, None)


def _cache_put_info(url: str, info: Dict[str, Any]) -> None:
    if not info:
        return
    now = time.monotonic()
    with _INFO_CACHE_LOCK:
        if len(_INFO_CACHE) >= _INFO_CACHE_MAX_ENTRIES:
            oldest_key = min(_INFO_CACHE.items(), key=lambda kv: kv[1][0])[0]
            _INFO_CACHE.pop(oldest_key, None)
        _INFO_CACHE[url] = (now, info)

_SUBTITLE_LANG_NAMES: Dict[str, str] = {
    "km": "Khmer (ខ្មែរ)",
    "km-kh": "Khmer (ខ្មែរ)",
    "kh": "Khmer (ខ្មែរ)",
    "zh": "Chinese (中文)",
    "zh-hans": "Chinese Simplified (中文)",
    "zh-cn": "Chinese Simplified (中文)",
    "zh-sg": "Chinese Simplified (中文)",
    "zh-hant": "Chinese Traditional (繁體中文)",
    "zh-tw": "Chinese Traditional (繁體中文)",
    "zh-hk": "Chinese Traditional (繁體中文)",
    "en": "English",
    "en-us": "English (US)",
    "en-gb": "English (UK)",
    "en-orig": "English (Original)",
    "th": "Thai (ไทย)",
    "vi": "Vietnamese (Tiếng Việt)",
    "ja": "Japanese (日本語)",
    "ko": "Korean (한국어)",
    "fr": "French (Français)",
    "es": "Spanish (Español)",
    "de": "German (Deutsch)",
    "pt": "Portuguese (Português)",
    "ru": "Russian (Русский)",
    "ar": "Arabic (العربية)",
    "id": "Indonesian",
    "ms": "Malay",
    "lo": "Lao (ລາວ)",
    "my": "Burmese (မြန်မာ)",
    "hi": "Hindi (हिन्दी)",
}


def _subtitle_label(code: str, tracks: Any) -> str:
    low = code.lower()
    if low in _SUBTITLE_LANG_NAMES:
        return _SUBTITLE_LANG_NAMES[low]
    base = low.split("-", 1)[0]
    if base in _SUBTITLE_LANG_NAMES:
        return f"{_SUBTITLE_LANG_NAMES[base]} ({code})"
    if isinstance(tracks, list):
        for item in tracks:
            if isinstance(item, dict) and item.get("name"):
                return str(item["name"]).strip()
    return code.upper()


def _subtitle_priority_key(code: str, is_auto: bool, label: str) -> tuple:
    low = code.lower()
    if low in ("km", "kh") or low.startswith("km-"):
        bucket = 0
    elif low == "zh" or low.startswith("zh-"):
        bucket = 1
    elif low == "en" or low.startswith("en-"):
        bucket = 2
    else:
        bucket = 3
    return (bucket, 1 if is_auto else 0, label.lower(), low)


def _pick_subtitle_ext(tracks: Any) -> str:
    if not isinstance(tracks, list):
        return "vtt"
    exts = [
        str(t.get("ext") or "").lower()
        for t in tracks
        if isinstance(t, dict) and t.get("ext")
    ]
    for preferred in ("srt", "vtt", "ass"):
        if preferred in exts:
            return preferred
    return exts[0] if exts else "vtt"


def _pick_subtitle_url(tracks: Any) -> str:
    if not isinstance(tracks, list):
        return ""
    preferred_map: Dict[str, str] = {}
    fallback_url = ""
    for t in tracks:
        if not isinstance(t, dict):
            continue
        url = str(t.get("url") or "").strip()
        if not url.startswith(("http://", "https://")):
            continue
        ext = str(t.get("ext") or "").lower()
        if not fallback_url:
            fallback_url = url
        if ext in ("vtt", "srt") and ext not in preferred_map:
            preferred_map[ext] = url
    return preferred_map.get("vtt") or preferred_map.get("srt") or fallback_url


def build_subtitle_options(info: Dict[str, Any]) -> List[Dict[str, Any]]:
    """Build real available CC/subtitle options strictly from yt-dlp metadata."""
    seen: Dict[str, Dict[str, Any]] = {}

    def _collect(source_map: Any, is_auto: bool) -> None:
        if not isinstance(source_map, dict):
            return
        for raw_code, tracks in source_map.items():
            if not raw_code or not isinstance(raw_code, str):
                continue
            code = raw_code.strip()
            low = code.lower()
            if not code or low == "live_chat":
                continue
            if not isinstance(tracks, list) or not tracks:
                continue
            if code in seen:
                continue
            seen[code] = {
                "code": code,
                "label": _subtitle_label(code, tracks),
                "isAuto": is_auto,
                "ext": _pick_subtitle_ext(tracks),
                "url": _pick_subtitle_url(tracks),
            }

    # Manual captions take precedence over auto-generated captions for the same code.
    _collect(info.get("subtitles"), is_auto=False)
    _collect(info.get("automatic_captions"), is_auto=True)

    sorted_items = sorted(
        seen.values(),
        key=lambda item: _subtitle_priority_key(item["code"], item["isAuto"], item["label"]),
    )
    return sorted_items[:_MAX_SUBTITLE_LANGUAGES]


def validate_and_sanitize_url(url: str) -> str:
    """Validate that url is a well-formed HTTP/HTTPS URL and strip control chars."""
    if not url or not isinstance(url, str):
        raise ValueError("Please enter a video URL.")
    cleaned = _CONTROL_CHAR_RE.sub("", url).strip()
    if len(cleaned) > 2048:
        raise ValueError("URL is too long.")
    parsed = urlparse(cleaned)
    if parsed.scheme.lower() not in ("http", "https"):
        raise ValueError("Only HTTP and HTTPS URLs are supported.")
    if not parsed.netloc or ("." not in parsed.netloc and parsed.netloc.lower() != "localhost"):
        raise ValueError("Please enter a valid URL with a domain name.")
    return cleaned


def _format_height_label(height: int) -> str:
    if height >= 2160:
        return "4K (2160p)"
    return f"{height}p"


def friendly_vcodec(vcodec: Optional[str]) -> Optional[str]:
    """Normalize raw yt-dlp vcodec strings into concise display labels."""
    if not vcodec or vcodec == "none":
        return None
    low = vcodec.lower()
    if "avc" in low or "h264" in low or "x264" in low:
        return "H.264"
    if "hev" in low or "hvc" in low or "h265" in low or "hevc" in low:
        return "HEVC"
    if "av01" in low or "av1" in low:
        return "AV1"
    if "vp09" in low or "vp9" in low:
        return "VP9"
    if "vp08" in low or "vp8" in low:
        return "VP8"
    return vcodec.split(".")[0].upper()


def _estimate_size_with_flag(fmt: Dict[str, Any], duration: Optional[float]) -> Tuple[Optional[int], bool]:
    """Return (size_bytes, is_estimated). Never fabricate a size if metadata is missing."""
    exact = fmt.get("filesize")
    if exact and exact > 0:
        return int(exact), False
    approx = fmt.get("filesize_approx")
    if approx and approx > 0:
        return int(approx), True
    tbr = fmt.get("tbr") or fmt.get("vbr") or fmt.get("abr")
    if tbr and duration and duration > 0:
        return int((float(tbr) * 1000.0 / 8.0) * float(duration)), True
    return None, False


def _is_video_stream(fmt: Dict[str, Any]) -> bool:
    vcodec = fmt.get("vcodec")
    if vcodec is None:
        return bool(fmt.get("height"))
    return vcodec != "none"


def _is_audio_stream(fmt: Dict[str, Any]) -> bool:
    acodec = fmt.get("acodec")
    if acodec is None:
        return not _is_video_stream(fmt) and bool(fmt.get("abr") or fmt.get("asr"))
    return acodec != "none"


def _score_video_format(fmt: Dict[str, Any], has_audio_bonus: bool = False) -> tuple:
    ext = (fmt.get("ext") or "").lower()
    vcodec = (fmt.get("vcodec") or "").lower()
    proto = (fmt.get("protocol") or "").lower()
    is_https = 1 if proto in ("https", "http", "") else 0
    ext_score = 3 if ext == "mp4" else (2 if ext == "webm" else 1)
    codec_score = 3 if ("avc" in vcodec or "h264" in vcodec) else (2 if "vp9" in vcodec else (1 if "av01" in vcodec else 0))
    audio_score = 1 if (has_audio_bonus and _is_audio_stream(fmt)) else 0
    return (
        int(fmt.get("height") or 0),
        is_https,
        audio_score,
        ext_score,
        codec_score,
        float(fmt.get("fps") or 0.0),
        float(fmt.get("tbr") or fmt.get("vbr") or 0.0),
    )


def _score_audio_format(fmt: Dict[str, Any]) -> tuple:
    ext = (fmt.get("ext") or "").lower()
    ext_score = 2 if ext in ("m4a", "mp4") else (1 if ext in ("webm", "opus") else 0)
    return (
        float(fmt.get("abr") or fmt.get("tbr") or 0.0),
        ext_score,
    )


def _pick_best_audio(audio_formats: List[Dict[str, Any]]) -> Optional[Dict[str, Any]]:
    if not audio_formats:
        return None
    return max(audio_formats, key=_score_audio_format)


def _detect_protocol_label(fmt: Dict[str, Any]) -> str:
    proto = str(fmt.get("protocol") or "").lower()
    ext = str(fmt.get("ext") or "").lower()
    url = str(fmt.get("url") or "").lower()
    if "m3u8" in proto or ".m3u8" in url or ext == "m3u8":
        return "HLS"
    if "dash" in proto or "mpd" in proto or ".mpd" in url or ext == "mpd":
        return "DASH"
    if ext == "webm":
        return "WEBM"
    if ext == "mp4":
        return "MP4"
    return ext.upper() if ext else "STREAM"


def _detect_stream_type(url: str, info: Dict[str, Any]) -> str:
    low_url = (url or "").lower()
    if ".m3u8" in low_url:
        return "HLS (M3U8)"
    if ".mpd" in low_url:
        return "DASH (MPD)"
    protocols = {str(f.get("protocol") or "").lower() for f in (info.get("formats") or []) if isinstance(f, dict)}
    if any("m3u8" in p for p in protocols):
        return "HLS (M3U8)"
    if any("dash" in p or "mpd" in p for p in protocols):
        return "DASH (MPD)"
    ext = str(info.get("ext") or "").lower()
    if ext == "webm" or ".webm" in low_url:
        return "WebM"
    if ext == "mp4" or ".mp4" in low_url:
        return "MP4"
    return "Stream"


def _normalize_output_ext(video_fmt: Dict[str, Any], audio_fmt: Optional[Dict[str, Any]]) -> str:
    v_ext = (video_fmt.get("ext") or "mp4").lower()
    if audio_fmt is None:
        return v_ext if v_ext in ("mp4", "mkv", "webm", "mov", "flv") else "mp4"
    a_ext = (audio_fmt.get("ext") or "").lower()
    if v_ext == "mp4" and a_ext in ("m4a", "mp4", "aac", ""):
        return "mp4"
    if v_ext == "webm" and a_ext in ("webm", "opus"):
        return "webm"
    return "mkv"


def _raw_format_candidates(info: Dict[str, Any]) -> List[Dict[str, Any]]:
    return [
        f for f in (info.get("formats") or [])
        if isinstance(f, dict) and f.get("format_id") and (f.get("protocol") or "").lower() != "mhtml"
    ]


def _filtered_raw_formats(info: Dict[str, Any]) -> List[Dict[str, Any]]:
    # Exclude DRM-protected streams so protected formats are never offered as downloadable.
    return [f for f in _raw_format_candidates(info) if not bool(f.get("has_drm"))]


def _availability_restriction(info: Dict[str, Any]) -> Optional[Tuple[str, str, str]]:
    """Inspect yt-dlp metadata fields for DRM or authentication restrictions."""
    if bool(info.get("has_drm")):
        return (
            "DRM_PROTECTED",
            "DRM Protected",
            "This media uses DRM copy protection and cannot be downloaded. Koy never bypasses DRM.",
        )

    candidates = _raw_format_candidates(info)
    accessible = _filtered_raw_formats(info)
    if candidates and not accessible:
        return (
            "DRM_PROTECTED",
            "DRM Protected",
            "All detected streams for this video are DRM-protected and cannot be downloaded.",
        )

    availability = str(info.get("availability") or "").lower()
    if availability == "private" and not accessible:
        return (
            "PRIVATE",
            "Private Video",
            "This video is marked private by the uploader and cannot be accessed.",
        )
    if availability in ("premium_only", "subscriber_only") and not accessible:
        return (
            "MEMBERS_ONLY",
            "Members-Only Content",
            "This content requires a paid membership or subscription on the source platform.",
        )
    if availability == "needs_auth" and not accessible:
        return (
            "AUTH_REQUIRED",
            "Authentication Required",
            "This source requires account sign-in or authorization to access the media.",
        )
    return None


def build_video_format_options(info: Dict[str, Any]) -> List[Dict[str, Any]]:
    """Build video-only UI format options strictly from real yt-dlp formats."""
    raw_formats = _filtered_raw_formats(info)
    duration = info.get("duration")

    video_formats = [f for f in raw_formats if _is_video_stream(f) and int(f.get("height") or 0) > 0]
    progressive_formats = [f for f in video_formats if _is_audio_stream(f)]
    audio_only_formats = [f for f in raw_formats if _is_audio_stream(f) and not _is_video_stream(f)]

    # Fallback for direct single-file URLs that omit vcodec/height metadata.
    if not video_formats and not audio_only_formats and raw_formats:
        direct = raw_formats[-1]
        est_size, is_est = _estimate_size_with_flag(direct, duration)
        ext = (direct.get("ext") or "mp4").lower()
        return [
            {
                "id": "best_video",
                "label": "Best Available",
                "quality": "Best Available",
                "height": direct.get("height"),
                "ext": ext,
                "isAudioOnly": False,
                "requiresMerge": False,
                "videoFormatId": str(direct["format_id"]),
                "audioFormatId": None,
                "fileSizeBytes": est_size,
                "isEstimatedSize": is_est,
                "targetBitrateKbps": None,
                "fps": int(round(float(direct["fps"]))) if direct.get("fps") else None,
                "vcodec": friendly_vcodec(direct.get("vcodec")),
                "acodec": direct.get("acodec"),
                "abr": direct.get("abr"),
                "streamProtocol": _detect_protocol_label(direct),
                "streamUrl": str(direct.get("url") or ""),
                "note": "Direct stream",
            }
        ]

    best_audio = _pick_best_audio(audio_only_formats)
    best_audio_size, best_audio_est = (
        _estimate_size_with_flag(best_audio, duration) if best_audio else (None, False)
    )

    def _make_video_option(
        option_id: str,
        label: str,
        quality: str,
        candidate: Dict[str, Any],
        is_best_entry: bool = False,
    ) -> Dict[str, Any]:
        is_progressive = _is_audio_stream(candidate)
        audio_pair = None if is_progressive else best_audio
        requires_merge = audio_pair is not None

        v_size, v_est = _estimate_size_with_flag(candidate, duration)
        if requires_merge:
            if v_size is not None and best_audio_size is not None:
                total_size: Optional[int] = v_size + best_audio_size
                is_estimated = v_est or best_audio_est
            else:
                total_size = v_size
                is_estimated = True if v_size is not None else False
        else:
            total_size = v_size
            is_estimated = v_est

        out_ext = _normalize_output_ext(candidate, audio_pair)
        vcodec_label = friendly_vcodec(candidate.get("vcodec"))
        note_parts = []
        if is_best_entry and candidate.get("height"):
            note_parts.append(f"{int(candidate['height'])}p")
        if vcodec_label:
            note_parts.append(vcodec_label)
        if candidate.get("fps") and float(candidate["fps"]) >= 50:
            note_parts.append(f"{int(round(float(candidate['fps'])))}fps")
        note_parts.append(out_ext.upper())
        if requires_merge:
            note_parts.append("Merged")

        return {
            "id": option_id,
            "label": label,
            "quality": quality,
            "height": int(candidate.get("height") or 0) or None,
            "ext": out_ext,
            "isAudioOnly": False,
            "requiresMerge": requires_merge,
            "videoFormatId": str(candidate["format_id"]),
            "audioFormatId": str(audio_pair["format_id"]) if audio_pair else None,
            "fileSizeBytes": total_size,
            "isEstimatedSize": is_estimated,
            "targetBitrateKbps": None,
            "fps": int(round(float(candidate["fps"]))) if candidate.get("fps") else None,
            "vcodec": vcodec_label,
            "acodec": (audio_pair or candidate).get("acodec"),
            "abr": (audio_pair or candidate).get("abr"),
            "streamProtocol": _detect_protocol_label(candidate),
            "streamUrl": str(candidate.get("url") or ""),
            "note": " · ".join(note_parts),
        }

    usable_videos = video_formats if (best_audio is not None) else (progressive_formats or video_formats)
    if not usable_videos:
        return []

    options: List[Dict[str, Any]] = []
    best_video = max(usable_videos, key=lambda f: _score_video_format(f, has_audio_bonus=True))
    options.append(
        _make_video_option(
            option_id="best_video",
            label="Best Available",
            quality="Best Available",
            candidate=best_video,
            is_best_entry=True,
        )
    )

    height_buckets: Dict[int, List[Dict[str, Any]]] = {}
    for fmt in usable_videos:
        h = int(fmt.get("height") or 0)
        if h > 0:
            height_buckets.setdefault(h, []).append(fmt)

    emitted_heights = set()
    for target_h in _STANDARD_HEIGHTS:
        if target_h in height_buckets:
            best_for_h = max(
                height_buckets[target_h],
                key=lambda f: _score_video_format(f, has_audio_bonus=True),
            )
            label = _format_height_label(target_h)
            options.append(
                _make_video_option(
                    option_id=f"video_{target_h}",
                    label=label,
                    quality=label,
                    candidate=best_for_h,
                )
            )
            emitted_heights.add(target_h)

    if len(emitted_heights) == 0:
        for actual_h in sorted(height_buckets.keys(), reverse=True)[:4]:
            best_for_h = max(
                height_buckets[actual_h],
                key=lambda f: _score_video_format(f, has_audio_bonus=True),
            )
            label = _format_height_label(actual_h)
            options.append(
                _make_video_option(
                    option_id=f"video_{actual_h}",
                    label=label,
                    quality=label,
                    candidate=best_for_h,
                )
            )

    return options


def build_audio_format_options(info: Dict[str, Any]) -> List[Dict[str, Any]]:
    """Build audio-only format options (MP3 320/192/128 kbps + Best Available Audio)."""
    raw_formats = _filtered_raw_formats(info)
    duration = info.get("duration")

    video_formats = [f for f in raw_formats if _is_video_stream(f) and int(f.get("height") or 0) > 0]
    progressive_formats = [f for f in video_formats if _is_audio_stream(f)]
    audio_only_formats = [f for f in raw_formats if _is_audio_stream(f) and not _is_video_stream(f)]

    audio_source = _pick_best_audio(audio_only_formats) or (progressive_formats[-1] if progressive_formats else None)
    if not audio_source:
        return []

    options: List[Dict[str, Any]] = []
    for kbps in _MP3_BITRATES:
        est_mp3_size = int((kbps * 1000.0 / 8.0) * float(duration)) if duration and duration > 0 else None
        options.append(
            {
                "id": f"audio_mp3_{kbps}",
                "label": f"MP3 {kbps} kbps",
                "quality": f"MP3 {kbps} kbps",
                "height": None,
                "ext": "mp3",
                "isAudioOnly": True,
                "requiresMerge": False,
                "videoFormatId": str(audio_source["format_id"]),
                "audioFormatId": None,
                "fileSizeBytes": est_mp3_size,
                "isEstimatedSize": est_mp3_size is not None,
                "targetBitrateKbps": kbps,
                "fps": None,
                "vcodec": None,
                "acodec": "MP3",
                "abr": float(kbps),
                "streamProtocol": _detect_protocol_label(audio_source),
                "streamUrl": str(audio_source.get("url") or ""),
                "note": "Converted via FFmpeg",
            }
        )

    src_ext = (audio_source.get("ext") or "m4a").lower()
    orig_ext = src_ext if src_ext in ("m4a", "webm", "opus", "ogg", "mp3", "aac") else "m4a"
    abr_val = int(round(float(audio_source.get("abr") or 0))) or None
    raw_audio_size, raw_is_est = _estimate_size_with_flag(audio_source, duration)
    note_str = f"{abr_val} kbps · Direct stream" if abr_val else "Direct original audio"

    options.append(
        {
            "id": "audio_best",
            "label": "Best Available Audio",
            "quality": f"Best Audio ({orig_ext.upper()})",
            "height": None,
            "ext": orig_ext,
            "isAudioOnly": True,
            "requiresMerge": False,
            "videoFormatId": str(audio_source["format_id"]),
            "audioFormatId": None,
            "fileSizeBytes": raw_audio_size,
            "isEstimatedSize": raw_is_est,
            "targetBitrateKbps": None,
            "fps": None,
            "vcodec": None,
            "acodec": (audio_source.get("acodec") or orig_ext).upper(),
            "abr": float(abr_val) if abr_val else None,
            "streamProtocol": _detect_protocol_label(audio_source),
            "streamUrl": str(audio_source.get("url") or ""),
            "note": note_str,
        }
    )

    return options


def build_format_options(info: Dict[str, Any]) -> List[Dict[str, Any]]:
    """Build combined video + audio format options strictly from real yt-dlp formats."""
    return build_video_format_options(info) + build_audio_format_options(info)


def _pick_thumbnail(info: Dict[str, Any]) -> str:
    thumb = info.get("thumbnail")
    if isinstance(thumb, str) and thumb.startswith("http"):
        return thumb
    thumbnails = info.get("thumbnails") or []
    for item in reversed(thumbnails):
        url = item.get("url") if isinstance(item, dict) else None
        if isinstance(url, str) and url.startswith("http"):
            return url
    return ""


def _build_playlist_entries(info: Dict[str, Any]) -> List[Dict[str, Any]]:
    raw_entries = info.get("entries")
    if not raw_entries:
        return []
    entries: List[Dict[str, Any]] = []
    for idx, item in enumerate(raw_entries):
        if len(entries) >= _MAX_PLAYLIST_ENTRIES:
            break
        if not isinstance(item, dict):
            continue
        entry_url = item.get("webpage_url") or item.get("url") or ""
        if not entry_url.startswith(("http://", "https://")):
            ie_key = (item.get("ie_key") or info.get("extractor_key") or "").lower()
            if "youtube" in ie_key and item.get("id"):
                entry_url = f"https://www.youtube.com/watch?v={item['id']}"
        if not entry_url.startswith(("http://", "https://")):
            continue
        dur = item.get("duration")
        entries.append(
            {
                "index": idx + 1,
                "id": str(item.get("id") or f"entry_{idx + 1}"),
                "title": str(item.get("title") or f"Video {idx + 1}").strip(),
                "url": entry_url,
                "durationSeconds": int(round(float(dur))) if dur else 0,
                "thumbnailUrl": _pick_thumbnail(item),
                "uploader": str(item.get("uploader") or item.get("channel") or ""),
            }
        )
    return entries


def _is_safe_remote_host(url: str) -> bool:
    parsed = urlparse(url)
    host = (parsed.hostname or "").lower()
    if not host or host in ("localhost", "localhost.localdomain"):
        return False
    try:
        ip = ipaddress.ip_address(host)
        return not (ip.is_private or ip.is_loopback or ip.is_link_local or ip.is_reserved)
    except ValueError:
        return True


def resolve_redirect_and_headers(url: str, max_redirects: int = 5) -> str:
    """Safely follow up to max_redirects HTTP(S) redirects and inspect Content-Type."""
    try:
        current = validate_and_sanitize_url(url)
        if not _is_safe_remote_host(current):
            raise ValueError("Unsafe or private network host is not allowed.")

        config._configure_ssl_certs()
        visited = {current}

        class _NoRedirect(urllib.request.HTTPRedirectHandler):
            def redirect_request(self, req, fp, code, msg, headers, newurl):
                return None

        opener = urllib.request.build_opener(_NoRedirect())
        for _ in range(max_redirects + 1):
            req = urllib.request.Request(
                current,
                method="HEAD",
                headers={"User-Agent": config.DEFAULT_USER_AGENT},
            )
            try:
                with opener.open(req, timeout=12) as resp:
                    status = int(getattr(resp, "status", 200))
                    if status in (301, 302, 303, 307, 308):
                        loc = resp.headers.get("Location")
                        if not loc:
                            break
                        nxt = validate_and_sanitize_url(urljoin(current, loc))
                        if not _is_safe_remote_host(nxt) or nxt in visited:
                            break
                        visited.add(nxt)
                        current = nxt
                        continue
                    ct = str(resp.headers.get("Content-Type") or "").split(";")[0].strip().lower()
                    cl_raw = resp.headers.get("Content-Length")
                    cl = int(cl_raw) if cl_raw and str(cl_raw).isdigit() else -1
                    return json.dumps(
                        {
                            "success": True,
                            "finalUrl": current,
                            "contentType": ct,
                            "contentLength": cl,
                            "statusCode": status,
                        }
                    )
            except urllib.error.HTTPError as http_err:
                if http_err.code in (301, 302, 303, 307, 308):
                    loc = http_err.headers.get("Location")
                    if not loc:
                        break
                    nxt = validate_and_sanitize_url(urljoin(current, loc))
                    if not _is_safe_remote_host(nxt) or nxt in visited:
                        break
                    visited.add(nxt)
                    current = nxt
                    continue
                ct = str(http_err.headers.get("Content-Type") or "").split(";")[0].strip().lower() if http_err.headers else ""
                return json.dumps(
                    {
                        "success": True,
                        "finalUrl": current,
                        "contentType": ct,
                        "contentLength": -1,
                        "statusCode": int(http_err.code),
                    }
                )
        return json.dumps({"success": True, "finalUrl": current, "contentType": "", "contentLength": -1, "statusCode": 0})
    except Exception as exc:
        return json.dumps({"success": False, "finalUrl": url, "contentType": "", "contentLength": -1, "statusCode": 0, "error": str(exc)})


def _extract_info_with_fallback(
    url: str,
    extra_opts: Optional[Dict[str, Any]] = None,
    cookie_path: Optional[str] = None,
) -> Dict[str, Any]:
    import yt_dlp

    host = (urlparse(url).netloc or "").lower()
    is_youtube = "youtube.com" in host or "youtu.be" in host
    js_runtime, _ = config.get_js_runtime_config()

    def _run_extract(opts_extra: Optional[Dict[str, Any]] = None) -> Dict[str, Any]:
        merged: Dict[str, Any] = {"skip_download": True}
        if opts_extra:
            merged.update(opts_extra)
        if extra_opts:
            merged.update(extra_opts)
        opts = config.build_base_ytdlp_opts(merged, cookie_file=cookie_path)
        with yt_dlp.YoutubeDL(opts) as ydl:
            info = ydl.extract_info(url, download=False)
            if not info:
                raise ValueError("No media information was returned for this URL.")
            return info

    # Always try yt-dlp's default client first: forcing android_vr/ios first produces
    # HTTP 403 Forbidden stream URLs on YouTube. Fall back to android_vr/ios only if
    # default extraction raises an exception (e.g., JS challenge failure on Android).
    try:
        return _run_extract(None)
    except Exception as first_exc:
        if js_runtime is None and is_youtube and not cookie_path and not (extra_opts and "extractor_args" in extra_opts):
            try:
                return _run_extract({"extractor_args": {"youtube": {"player_client": ["android_vr", "ios"]}}})
            except Exception:
                pass
        raise first_exc


def get_playlist_entries(url: str) -> str:
    """Detect whether url is a playlist and return up to 50 flat entries as JSON."""
    try:
        clean_url = validate_and_sanitize_url(url)
        info = _extract_info_with_fallback(
            clean_url,
            extra_opts={
                "noplaylist": False,
                "extract_flat": "in_playlist",
                "playlistend": _MAX_PLAYLIST_ENTRIES,
            },
        )
        is_playlist = info.get("_type") == "playlist" and bool(info.get("entries"))
        entries = _build_playlist_entries(info) if is_playlist else []
        total_count = int(info.get("playlist_count") or len(entries)) if is_playlist else 0
        pl_thumb = _pick_thumbnail(info) or (entries[0]["thumbnailUrl"] if entries else "")
        return json.dumps(
            {
                "success": True,
                "isPlaylist": len(entries) > 1,
                "playlistTitle": str(info.get("title") or "") if is_playlist else "",
                "playlistThumbnailUrl": pl_thumb if is_playlist else "",
                "totalCount": total_count,
                "entries": entries,
            }
        )
    except Exception as exc:
        return json.dumps(
            {
                "success": False,
                "isPlaylist": False,
                "playlistTitle": "",
                "playlistThumbnailUrl": "",
                "totalCount": 0,
                "entries": [],
                "error": progress.translate_error_message(exc),
            }
        )


def get_video_formats(url: str) -> str:
    """Extract only real available video format options for url as JSON."""
    try:
        clean_url = validate_and_sanitize_url(url)
        info = _extract_info_with_fallback(clean_url)
        if info.get("_type") == "playlist" and info.get("entries"):
            first_entry = next((e for e in info["entries"] if isinstance(e, dict)), None)
            if first_entry:
                info = first_entry
        return json.dumps(
            {
                "success": True,
                "url": info.get("webpage_url") or clean_url,
                "formats": build_video_format_options(info),
            }
        )
    except Exception as exc:
        return json.dumps({"success": False, "formats": [], "error": progress.translate_error_message(exc)})


def get_audio_formats(url: str) -> str:
    """Extract only real available audio format options for url as JSON."""
    try:
        clean_url = validate_and_sanitize_url(url)
        info = _extract_info_with_fallback(clean_url)
        if info.get("_type") == "playlist" and info.get("entries"):
            first_entry = next((e for e in info["entries"] if isinstance(e, dict)), None)
            if first_entry:
                info = first_entry
        return json.dumps(
            {
                "success": True,
                "url": info.get("webpage_url") or clean_url,
                "formats": build_audio_format_options(info),
            }
        )
    except Exception as exc:
        return json.dumps({"success": False, "formats": [], "error": progress.translate_error_message(exc)})


def _normalize_youtube_collection_url(url: str) -> str:
    """Normalize YouTube playlist & bare channel URLs for yt-dlp's tab extractor.

    Also unwraps YouTube Mix/Radio playlists (list=RD...) to their playable watch?v=<id>
    URL because YouTube rejects direct /playlist?list=RD... requests with
    'This playlist type is unviewable.'
    """
    parsed = urlparse(url)
    host = (parsed.hostname or "").lower()
    if host not in ("youtube.com", "www.youtube.com", "m.youtube.com"):
        return url
    path = (parsed.path or "").rstrip("/")
    low_path = path.lower()

    # Unwrap YouTube Mix / Radio URLs: /playlist?list=RD<11-char-id> -> /watch?v=<id>
    mix_match = re.search(r"(?:[?&])list=RD(?:MM|AMVM|EM)?([A-Za-z0-9_-]{11})(?:&|$)", parsed.query and f"?{parsed.query}" or "")
    if mix_match and "/playlist" in low_path:
        return f"https://www.youtube.com/watch?v={mix_match.group(1)}"

    # Bare channel handle / ID / user / c URL -> append /videos so entries are flat video items.
    is_bare_channel = (
        (low_path.startswith("/@") and low_path.count("/") == 1)
        or (low_path.startswith("/channel/") and low_path.count("/") == 2)
        or (low_path.startswith("/c/") and low_path.count("/") == 2)
        or (low_path.startswith("/user/") and low_path.count("/") == 2)
    )
    if is_bare_channel:
        return f"https://www.youtube.com{path}/videos"
    if host in ("youtube.com", "m.youtube.com"):
        query = f"?{parsed.query}" if parsed.query else ""
        return f"https://www.youtube.com{parsed.path}{query}"
    return url


def _looks_like_playlist_url(url: str) -> bool:
    low = url.lower()
    path = (urlparse(url).path or "").lower()
    return (
        ("list=" in low)
        or ("/playlist" in path)
        or ("/album/" in path)
        or ("/sets/" in path)
        or path.startswith("/@")
        or path.startswith("/channel/")
        or path.startswith("/c/")
        or path.startswith("/user/")
        or path.endswith(("/videos", "/shorts", "/streams"))
    )


def analyze_url(
    url: str,
    cookie_path: Optional[str] = None,
    skip_playlist: bool = False,
    force_refresh: bool = False,
) -> str:
    """Analyze a media URL (and detect playlist entries) returning structured JSON."""
    had_cookies = bool(cookie_path and os.path.isfile(cookie_path) and os.path.getsize(cookie_path) > 0)
    try:
        clean_url = _normalize_youtube_collection_url(validate_and_sanitize_url(url))
        if force_refresh:
            _cache_evict_info(clean_url)
        playlist_info: Dict[str, Any] = {
            "isPlaylist": False,
            "playlistTitle": "",
            "totalCount": 0,
            "entries": [],
        }
        target_url = clean_url

        if not skip_playlist and _looks_like_playlist_url(clean_url):
            try:
                pl_data = json.loads(get_playlist_entries(clean_url))
                if pl_data.get("success") and pl_data.get("isPlaylist"):
                    playlist_info = pl_data
                    parsed = urlparse(clean_url)
                    low_path = (parsed.path or "").lower()
                    is_collection_page = (
                        "/playlist" in low_path
                        or low_path.startswith(("/@", "/channel/", "/c/", "/user/"))
                        or low_path.endswith(("/videos", "/shorts", "/streams"))
                    )
                    if is_collection_page and pl_data.get("entries"):
                        target_url = pl_data["entries"][0]["url"]
            except Exception:
                pass

        info = None if (cookie_path or force_refresh) else _cache_get_info(target_url)
        if info is None:
            if force_refresh:
                _cache_evict_info(target_url)
            info = _extract_info_with_fallback(target_url, cookie_path=cookie_path)
            if not cookie_path:
                _cache_put_info(target_url, info)

        if info.get("_type") == "playlist" and info.get("entries"):
            entries = _build_playlist_entries(info)
            if len(entries) > 1 and not playlist_info.get("isPlaylist"):
                playlist_info = {
                    "isPlaylist": True,
                    "playlistTitle": str(info.get("title") or ""),
                    "playlistThumbnailUrl": _pick_thumbnail(info) or (entries[0]["thumbnailUrl"] if entries else ""),
                    "totalCount": int(info.get("playlist_count") or len(entries)),
                    "entries": entries,
                }
            first_entry = next((e for e in info["entries"] if isinstance(e, dict)), None)
            if first_entry:
                info = first_entry

        platform = (
            info.get("extractor_key")
            or info.get("extractor")
            or urlparse(target_url).netloc
            or "Web"
        )
        duration_val = info.get("duration")
        duration_seconds = int(round(float(duration_val))) if duration_val else 0
        pl_thumb = str(playlist_info.get("playlistThumbnailUrl") or "")
        artist_val = str(
            info.get("artist")
            or info.get("creator")
            or info.get("uploader")
            or info.get("channel")
            or ""
        ).strip()
        album_val = str(
            info.get("album")
            or playlist_info.get("playlistTitle")
            or ""
        ).strip()
        pb_video, pb_audio, pb_fallback, pb_ua = _pick_playback_streams(info)
        base_meta = {
            "url": info.get("webpage_url") or target_url,
            "title": str(info.get("title") or "Untitled Video").strip(),
            "thumbnailUrl": _pick_thumbnail(info),
            "durationSeconds": max(0, duration_seconds),
            "websiteName": str(platform),
            "uploader": str(info.get("uploader") or info.get("channel") or ""),
            "channelUrl": str(info.get("channel_url") or info.get("uploader_url") or ""),
            "channelAvatarUrl": str(info.get("channel_thumbnail") or ""),
            "channelSubscriberCount": int(info.get("channel_follower_count") or 0),
            "viewCount": max(0, int(info.get("view_count") or 0)),
            "likeCount": max(0, int(info.get("like_count") or 0)),
            "commentCount": max(0, int(info.get("comment_count") or 0)),
            "uploadDate": str(info.get("upload_date") or ""),
            "description": str(info.get("description") or "")[:1200],
            "artist": artist_val,
            "album": album_val,
            "isLive": bool(info.get("is_live", False)),
            "streamType": _detect_stream_type(target_url, info),
            "playbackVideoUrl": pb_video,
            "playbackAudioUrl": pb_audio,
            "playbackFallbackUrl": pb_fallback,
            "playbackUserAgent": pb_ua,
            "isPlaylist": bool(playlist_info.get("isPlaylist", False)),
            "playlistTitle": str(playlist_info.get("playlistTitle") or ""),
            "playlistThumbnailUrl": pl_thumb,
            "playlistCount": int(playlist_info.get("totalCount") or 0),
            "playlistEntries": playlist_info.get("entries") or [],
            "subtitles": build_subtitle_options(info),
        }

        restriction = _availability_restriction(info)
        if restriction is not None:
            status_code, title_msg, reason_msg = restriction
            return json.dumps(
                {
                    "success": True,
                    **base_meta,
                    "mediaDetected": True,
                    "authChecked": True,
                    "formatsChecked": True,
                    "canDownload": False,
                    "accessStatus": status_code,
                    "unavailableTitle": title_msg,
                    "unavailableReason": reason_msg,
                    "error": reason_msg,
                    "formats": [],
                }
            )

        formats = build_format_options(info)
        if not formats:
            reason_msg = "Media was detected, but no accessible video or audio formats were returned."
            return json.dumps(
                {
                    "success": True,
                    **base_meta,
                    "mediaDetected": True,
                    "authChecked": True,
                    "formatsChecked": True,
                    "canDownload": False,
                    "accessStatus": "NO_FORMATS",
                    "unavailableTitle": "No Downloadable Formats",
                    "unavailableReason": reason_msg,
                    "error": reason_msg,
                    "formats": [],
                }
            )

        payload = {
            "success": True,
            **base_meta,
            "mediaDetected": True,
            "authChecked": True,
            "formatsChecked": True,
            "canDownload": True,
            "accessStatus": "ACCESSIBLE",
            "unavailableTitle": "",
            "unavailableReason": "",
            "formats": formats,
        }
        return json.dumps(payload)
    except Exception as exc:
        status_code, title_msg, reason_msg = progress.classify_access_restriction(str(exc), had_cookies=had_cookies)
        media_found = status_code in (
            "DRM_PROTECTED",
            "MEMBERS_ONLY",
            "PRIVATE",
            "AGE_RESTRICTED",
            "AUTH_REQUIRED",
            "SESSION_EXPIRED",
            "GEO_RESTRICTED",
            "NO_FORMATS",
        )
        return json.dumps(
            {
                "success": False,
                "url": url if isinstance(url, str) else "",
                "mediaDetected": media_found,
                "authChecked": status_code not in ("UNSUPPORTED", "NETWORK_ERROR"),
                "formatsChecked": False,
                "canDownload": False,
                "accessStatus": status_code,
                "unavailableTitle": title_msg,
                "unavailableReason": reason_msg,
                "error": reason_msg,
                "formats": [],
                "subtitles": [],
            }
        )


def inspect_media(
    url: str,
    cookie_path: Optional[str] = None,
    skip_playlist: bool = False,
    force_refresh: bool = False,
) -> str:
    """Explicit alias for the full Detect -> Auth -> Format -> Can Download? pipeline."""
    return analyze_url(
        url,
        cookie_path=cookie_path,
        skip_playlist=skip_playlist,
        force_refresh=force_refresh,
    )


_FEED_CATEGORY_QUERIES: Dict[str, str] = {
    "Trending": "trending music video 2026",
    "Khmer Music": "Khmer song official music video",
    "Music": "official music video new 2026",
    "Gaming": "gaming highlights walkthrough",
    "Movies": "movie trailer official HD",
    "Tech": "tech review smartphone 2026",
    "Education": "programming tutorial learn",
    "Podcasts": "podcast interview full episode",
}


def _is_hls_fmt(fmt: Dict[str, Any]) -> bool:
    proto = str(fmt.get("protocol") or "").lower()
    url = str(fmt.get("url") or "").lower()
    return "m3u8" in proto or ".m3u8" in url


def _pick_playback_streams(info: Dict[str, Any]) -> Tuple[str, str, str, str]:
    """Select protocol-matched non-DRM stream URLs for ExoPlayer.

    Returns (video_url, audio_url, fallback_url, user_agent).
    NEVER mixes an HLS video URL with an HTTPS audio URL (causes 00:05 stalls).
    """
    candidates = [
        f for f in _filtered_raw_formats(info)
        if str(f.get("url") or "").startswith(("http://", "https://"))
    ]
    if not candidates:
        return "", "", "", ""

    def _playable_proto(fmt: Dict[str, Any]) -> bool:
        p = str(fmt.get("protocol") or "").lower()
        return p in ("https", "http", "m3u8_native", "m3u8", "")

    playable = [f for f in candidates if _playable_proto(f)] or candidates
    global_ua = str((info.get("http_headers") or {}).get("User-Agent") or "").strip()

    def _ua_for(fmt: Dict[str, Any]) -> str:
        return str((fmt.get("http_headers") or {}).get("User-Agent") or global_ua).strip()

    progressive = [
        f for f in playable
        if _is_video_stream(f) and _is_audio_stream(f)
    ]
    video_only = [f for f in playable if _is_video_stream(f) and not _is_audio_stream(f)]
    audio_only = [f for f in playable if _is_audio_stream(f) and not _is_video_stream(f)]

    def _vid_key(fmt: Dict[str, Any]) -> tuple:
        h = int(fmt.get("height") or 0)
        h_pref = h if (0 < h <= 1080) else (1080 - (h - 1080) if h > 1080 else 0)
        vc = (fmt.get("vcodec") or "").lower()
        is_h264 = 1 if ("avc" in vc or "h264" in vc) else 0
        is_mp4 = 1 if (fmt.get("ext") or "").lower() == "mp4" else 0
        is_https = 1 if not _is_hls_fmt(fmt) else 0
        return (is_https, is_h264, is_mp4, h_pref, float(fmt.get("tbr") or 0.0))

    def _aud_key(fmt: Dict[str, Any]) -> tuple:
        ext = (fmt.get("ext") or "").lower()
        is_m4a = 2 if ext in ("m4a", "mp4", "aac") else (1 if ext in ("webm", "opus") else 0)
        return (is_m4a, float(fmt.get("abr") or fmt.get("tbr") or 0.0))

    if progressive:
        def _prog_key(fmt: Dict[str, Any]) -> tuple:
            h = int(fmt.get("height") or 0)
            h_pref = h if h <= 1080 else 1080 - (h - 1080)
            is_mp4 = 1 if (fmt.get("ext") or "").lower() == "mp4" else 0
            return (is_mp4, h_pref, float(fmt.get("tbr") or 0.0))

        best_prog = max(progressive, key=_prog_key)
        p_url = str(best_prog.get("url") or "")
        alt_hls = [f for f in video_only if _is_hls_fmt(f)]
        fallback_url = str(max(alt_hls, key=_vid_key).get("url") or "") if alt_hls else ""
        if fallback_url == p_url:
            fallback_url = ""
        return p_url, "", fallback_url, _ua_for(best_prog)

    if not video_only:
        if audio_only:
            best_a = max(audio_only, key=_aud_key)
            return "", str(best_a.get("url") or ""), "", _ua_for(best_a)
        return "", "", "", ""

    best_v = max(video_only, key=_vid_key)
    v_is_hls = _is_hls_fmt(best_v)
    same_proto_audio = [a for a in audio_only if _is_hls_fmt(a) == v_is_hls]
    best_a = max(same_proto_audio, key=_aud_key) if same_proto_audio else (max(audio_only, key=_aud_key) if audio_only else None)
    # Do not return mismatched protocol audio for MergingMediaSource.
    if best_a is not None and _is_hls_fmt(best_a) != v_is_hls:
        best_a = None

    alt_proto_videos = [f for f in video_only if _is_hls_fmt(f) != v_is_hls]
    fallback_url = str(max(alt_proto_videos, key=_vid_key).get("url") or "") if alt_proto_videos else ""

    return (
        str(best_v.get("url") or ""),
        str(best_a.get("url") or "") if best_a else "",
        fallback_url,
        _ua_for(best_v),
    )


def _pick_channel_avatar(info: Dict[str, Any]) -> str:
    """Pick the best square YouTube channel avatar (avoiding banners and huge =s0 raw images)."""
    thumbnails = info.get("thumbnails") or []
    best_square = ""
    best_any = ""
    for item in thumbnails:
        if not isinstance(item, dict):
            continue
        url = str(item.get("url") or "").strip()
        if not url.startswith("http"):
            continue
        tid = str(item.get("id") or "").lower()
        if "banner" in tid or "uncropped" in tid or url.endswith("=s0"):
            if not best_any:
                best_any = url
            continue
        w = int(item.get("width") or 0)
        h = int(item.get("height") or 0)
        if w > 0 and h > 0 and abs(w - h) <= 4:
            best_square = url
        elif not best_any:
            best_any = url
    return best_square or best_any or _pick_thumbnail(info)


def _pick_channel_banner(info: Dict[str, Any]) -> str:
    """Pick a wide YouTube channel cover/banner image URL, or empty string if none exists."""
    thumbnails = info.get("thumbnails") or []
    best_banner = ""
    best_banner_w = 0
    best_wide = ""
    best_wide_w = 0
    for item in thumbnails:
        if not isinstance(item, dict):
            continue
        url = str(item.get("url") or "").strip()
        if not url.startswith("http"):
            continue
        tid = str(item.get("id") or "").lower()
        w = int(item.get("width") or 0)
        h = int(item.get("height") or 0)
        if "banner" in tid:
            # Prefer a reasonably sized banner (~1060-1707px) for fast mobile loading.
            if w > best_banner_w and w <= 2120:
                best_banner = url
                best_banner_w = w
            elif not best_banner:
                best_banner = url
                best_banner_w = w
        elif w > 0 and h > 0 and (w / float(h)) >= 2.2:
            if w > best_wide_w and w <= 2120:
                best_wide = url
                best_wide_w = w
    return best_banner or best_wide


def _build_feed_items(
    raw_entries: Any,
    fallback_channel: str = "",
    fallback_channel_url: str = "",
    fallback_channel_avatar: str = "",
    max_items: int = 30,
) -> List[Dict[str, Any]]:
    if not raw_entries:
        return []
    items: List[Dict[str, Any]] = []
    seen_urls = set()
    for entry in raw_entries:
        if len(items) >= max_items:
            break
        if not isinstance(entry, dict):
            continue
        vid_id = str(entry.get("id") or "").strip()
        url = str(entry.get("webpage_url") or entry.get("url") or "").strip()
        if not url.startswith(("http://", "https://")) and vid_id:
            url = f"https://www.youtube.com/watch?v={vid_id}"
        if not url.startswith(("http://", "https://")) or url in seen_urls:
            continue
        seen_urls.add(url)
        thumb = _pick_thumbnail(entry)
        if not thumb and vid_id and re.match(r"^[A-Za-z0-9_-]{11}$", vid_id):
            thumb = f"https://i.ytimg.com/vi/{vid_id}/hqdefault.jpg"
        dur = entry.get("duration")
        items.append(
            {
                "id": vid_id or url,
                "title": str(entry.get("title") or "Untitled Video").strip(),
                "url": url,
                "thumbnailUrl": thumb,
                "channelName": str(entry.get("channel") or entry.get("uploader") or fallback_channel).strip(),
                "channelUrl": str(entry.get("channel_url") or entry.get("uploader_url") or fallback_channel_url).strip(),
                "channelAvatarUrl": str(entry.get("channel_thumbnail") or fallback_channel_avatar).strip(),
                "viewCount": max(0, int(entry.get("view_count") or 0)),
                "durationSeconds": int(round(float(dur))) if dur else 0,
                "uploadDate": str(entry.get("upload_date") or ""),
                "isLive": bool(entry.get("live_status") == "is_live" or entry.get("is_live", False)),
            }
        )
    return items


def get_search_suggestions(query: str, max_items: int = 8) -> str:
    """Fetch live YouTube search autocomplete suggestions (supports 1-char Khmer queries)."""
    cleaned = _CONTROL_CHAR_RE.sub("", str(query or "")).strip()
    if len(cleaned) < 1:
        return json.dumps([])
    try:
        from urllib.parse import quote

        suggest_url = (
            f"https://suggestqueries.google.com/complete/search"
            f"?client=firefox&ds=yt&hl=km&gl=KH&q={quote(cleaned)}"
        )
        req = urllib.request.Request(
            suggest_url,
            headers={"User-Agent": config.DEFAULT_USER_AGENT},
        )
        with urllib.request.urlopen(req, timeout=2.5) as resp:
            data = json.loads(resp.read().decode("utf-8", errors="ignore"))
        if isinstance(data, list) and len(data) >= 2 and isinstance(data[1], list):
            items = [str(s).strip() for s in data[1] if str(s).strip()][: max(1, int(max_items or 8))]
            return json.dumps(items)
    except Exception:
        pass
    return json.dumps([])


def search_youtube(query: str, max_results: int = 16, offset: int = 0) -> str:
    """Live YouTube search via yt-dlp flat extraction with offset pagination."""
    cleaned = _CONTROL_CHAR_RE.sub("", str(query or "")).strip()
    if not cleaned:
        return json.dumps({"success": False, "query": "", "items": [], "hasMore": False, "nextOffset": 0, "error": "Enter a search keyword."})
    count = max(1, min(40, int(max_results or 16)))
    start = max(1, int(offset or 0) + 1)
    end = start + count - 1
    try:
        info = _extract_info_with_fallback(
            f"ytsearch{end}:{cleaned}",
            extra_opts={
                "noplaylist": False,
                "extract_flat": "in_playlist",
                "playliststart": start,
                "playlistend": end,
            },
        )
        items = _build_feed_items(info.get("entries"), max_items=count)
        return json.dumps(
            {
                "success": True,
                "query": cleaned,
                "items": items,
                "hasMore": len(items) >= max(1, count // 2),
                "nextOffset": end,
                "error": "",
            }
        )
    except Exception as exc:
        return json.dumps(
            {
                "success": False,
                "query": cleaned,
                "items": [],
                "hasMore": False,
                "nextOffset": int(offset or 0),
                "error": progress.translate_error_message(exc),
            }
        )


def _normalize_youtube_playlists_url(url: str) -> str:
    """Normalize a YouTube channel URL to its /playlists tab URL."""
    parsed = urlparse(url)
    host = (parsed.hostname or "").lower()
    if host not in ("youtube.com", "www.youtube.com", "m.youtube.com"):
        return url
    path = (parsed.path or "").rstrip("/")
    for suffix in ("/videos", "/shorts", "/streams", "/playlists", "/featured", "/community"):
        if path.lower().endswith(suffix):
            path = path[: -len(suffix)]
            break
    if not path:
        return url
    return f"https://www.youtube.com{path}/playlists"


def fetch_youtube_feed(
    category: str = "Trending",
    max_results: int = 16,
    offset: int = 0,
    cookie_path: Optional[str] = None,
) -> str:
    """Fetch a YouTube feed page via yt-dlp.

    When a synced YouTube cookie file is supplied for Trending / For You / Subscriptions,
    attempts the user's personalized YouTube feed first and falls back cleanly to public
    category search if cookies are missing, expired, or blocked.
    """
    cat = str(category or "Trending").strip() or "Trending"
    has_cookie = bool(cookie_path and os.path.isfile(cookie_path) and os.path.getsize(cookie_path) > 0)
    count = max(1, min(40, int(max_results or 16)))
    start = max(1, int(offset or 0) + 1)
    end = start + count - 1

    if has_cookie and cat in ("Trending", "For You", "Subscriptions", "History"):
        if cat == "Subscriptions":
            target_feed_url = "https://www.youtube.com/feed/subscriptions"
        elif cat == "History":
            target_feed_url = "https://www.youtube.com/feed/history"
        else:
            target_feed_url = "https://www.youtube.com/"
        try:
            info = _extract_info_with_fallback(
                target_feed_url,
                extra_opts={
                    "noplaylist": False,
                    "extract_flat": "in_playlist",
                    "playliststart": start,
                    "playlistend": end,
                },
                cookie_path=cookie_path,
            )
            items = _build_feed_items(info.get("entries"), max_items=count)
            if items:
                return json.dumps(
                    {
                        "success": True,
                        "query": "",
                        "category": cat,
                        "personalized": True,
                        "items": items,
                        "hasMore": len(items) >= max(1, count // 2),
                        "nextOffset": end,
                        "error": "",
                    }
                )
        except Exception:
            pass

    if cat in ("Subscriptions", "History"):
        label = "Subscriptions feed" if cat == "Subscriptions" else "watch history"
        return json.dumps(
            {
                "success": False,
                "query": "",
                "category": cat,
                "personalized": False,
                "items": [],
                "hasMore": False,
                "nextOffset": 0,
                "error": (
                    f"Could not load your YouTube {label} with the current session. "
                    "Please open Koy Browser, make sure you're signed in, and tap Sync Session."
                    if has_cookie
                    else f"Sign in to Google/YouTube in Koy Browser and tap Sync Session to load your YouTube {label}."
                ),
            }
        )

    query = _FEED_CATEGORY_QUERIES.get(cat, cat)
    raw = json.loads(search_youtube(query, max_results=max_results, offset=offset))
    raw["category"] = cat
    raw["personalized"] = False
    return json.dumps(raw)


def fetch_channel_playlists(channel_url: str, max_results: int = 24, offset: int = 0) -> str:
    """Fetch public playlists tab for a YouTube channel via yt-dlp flat extraction."""
    try:
        clean_url = _normalize_youtube_playlists_url(validate_and_sanitize_url(channel_url))
        count = max(1, min(60, int(max_results or 24)))
        start = max(1, int(offset or 0) + 1)
        end = start + count - 1
        info = _extract_info_with_fallback(
            clean_url,
            extra_opts={
                "noplaylist": False,
                "extract_flat": "in_playlist",
                "playliststart": start,
                "playlistend": end,
            },
        )
        entries = info.get("entries") or []
        playlists: List[Dict[str, Any]] = []
        seen = set()
        for entry in entries:
            if len(playlists) >= count:
                break
            if not isinstance(entry, dict):
                continue
            pl_id = str(entry.get("id") or "").strip()
            pl_url = str(entry.get("url") or entry.get("webpage_url") or "").strip()
            if not pl_url.startswith(("http://", "https://")) and pl_id:
                pl_url = f"https://www.youtube.com/playlist?list={pl_id}"
            if not pl_url.startswith(("http://", "https://")) or pl_url in seen:
                continue
            seen.add(pl_url)
            raw_count = (
                entry.get("playlist_count")
                or entry.get("entry_count")
                or entry.get("n_entries")
                or entry.get("video_count")
                or (len(entry["entries"]) if isinstance(entry.get("entries"), list) else 0)
                or 0
            )
            playlists.append(
                {
                    "id": pl_id or pl_url,
                    "title": str(entry.get("title") or "Untitled Playlist").strip(),
                    "url": pl_url,
                    "thumbnailUrl": _pick_thumbnail(entry),
                    "itemCount": max(0, int(raw_count)),
                }
            )
        return json.dumps(
            {
                "success": True,
                "channelUrl": clean_url,
                "playlists": playlists,
                "hasMore": len(playlists) >= max(1, count // 2),
                "nextOffset": end,
                "error": "",
            }
        )
    except Exception as exc:
        return json.dumps(
            {
                "success": False,
                "channelUrl": channel_url,
                "playlists": [],
                "hasMore": False,
                "nextOffset": int(offset or 0),
                "error": progress.translate_error_message(exc),
            }
        )


def fetch_channel_videos(channel_url: str, max_results: int = 24, offset: int = 0) -> str:
    """Fetch a page of live videos for a YouTube channel URL via yt-dlp flat extraction."""
    try:
        clean_url = _normalize_youtube_collection_url(validate_and_sanitize_url(channel_url))
        count = max(1, min(60, int(max_results or 24)))
        start = max(1, int(offset or 0) + 1)
        end = start + count - 1
        info = _extract_info_with_fallback(
            clean_url,
            extra_opts={
                "noplaylist": False,
                "extract_flat": "in_playlist",
                "playliststart": start,
                "playlistend": end,
            },
        )
        channel_name = str(
            info.get("channel")
            or info.get("uploader")
            or info.get("title")
            or "Channel"
        ).replace(" - Videos", "").strip()
        resolved_channel_url = str(info.get("channel_url") or info.get("uploader_url") or clean_url)
        avatar_url = _pick_channel_avatar(info)
        banner_url = _pick_channel_banner(info)
        items = _build_feed_items(
            info.get("entries"),
            fallback_channel=channel_name,
            fallback_channel_url=resolved_channel_url,
            fallback_channel_avatar=avatar_url,
            max_items=count,
        )
        return json.dumps(
            {
                "success": True,
                "channelName": channel_name,
                "channelUrl": resolved_channel_url,
                "avatarUrl": avatar_url,
                "bannerUrl": banner_url,
                "subscriberCount": int(info.get("channel_follower_count") or 0),
                "items": items,
                "hasMore": len(items) >= max(1, count // 2),
                "nextOffset": end,
                "error": "",
            }
        )
    except Exception as exc:
        return json.dumps(
            {
                "success": False,
                "channelName": "",
                "channelUrl": str(channel_url or ""),
                "avatarUrl": "",
                "bannerUrl": "",
                "subscriberCount": 0,
                "items": [],
                "hasMore": False,
                "nextOffset": int(offset or 0),
                "error": progress.translate_error_message(exc),
            }
        )


def fetch_video_comments(
    url: str,
    max_comments: int = 25,
    cookie_path: Optional[str] = None,
) -> str:
    """Fetch top YouTube comments for a video via yt-dlp (lazy-loaded on demand)."""
    try:
        clean_url = validate_and_sanitize_url(url)
        count = max(1, min(50, int(max_comments or 25)))
        info = _extract_info_with_fallback(
            clean_url,
            extra_opts={
                "getcomments": True,
                "extractor_args": {
                    "youtube": {
                        "max_comments": [str(count), "all", "0", "0"],
                    }
                },
            },
            cookie_path=cookie_path,
        )
        raw_comments = info.get("comments") or []
        comments: List[Dict[str, Any]] = []
        for idx, c in enumerate(raw_comments):
            if len(comments) >= count:
                break
            if not isinstance(c, dict):
                continue
            comments.append(
                {
                    "id": str(c.get("id") or f"c_{idx}"),
                    "author": str(c.get("author") or "Viewer").strip(),
                    "authorThumbnail": str(c.get("author_thumbnail") or "").strip(),
                    "text": str(c.get("text") or "").strip(),
                    "likeCount": max(0, int(c.get("like_count") or 0)),
                    "timeText": str(c.get("_time_text") or "").strip(),
                    "isPinned": bool(c.get("is_pinned", False)),
                    "isUploader": bool(c.get("author_is_uploader", False)),
                }
            )
        return json.dumps(
            {
                "success": True,
                "totalCount": max(len(comments), int(info.get("comment_count") or 0)),
                "comments": comments,
                "error": "",
            }
        )
    except Exception as exc:
        return json.dumps(
            {
                "success": False,
                "totalCount": 0,
                "comments": [],
                "error": progress.translate_error_message(exc),
            }
        )


def _pick_preview_video_url(info: Dict[str, Any]) -> str:
    """Pick a lightweight non-DRM stream URL (<= 480p preferred) for muted Home feed autoplay."""
    candidates = [
        f for f in _filtered_raw_formats(info)
        if str(f.get("url") or "").startswith(("http://", "https://"))
        and _is_video_stream(f)
    ]
    if not candidates:
        return ""

    def _preview_score(fmt: Dict[str, Any]) -> tuple:
        proto = str(fmt.get("protocol") or "").lower()
        is_https = 1 if proto in ("https", "http") else 0
        is_hls = 1 if "m3u8" in proto else 0
        h = int(fmt.get("height") or 0)
        h_pref = h if (0 < h <= 360) else (480 if h <= 480 else (100 if h > 480 else 0))
        is_prog = 1 if _is_audio_stream(fmt) else 0
        vc = (fmt.get("vcodec") or "").lower()
        is_h264 = 1 if ("avc" in vc or "h264" in vc) else 0
        return (is_prog, is_https, is_h264, is_hls, h_pref)

    best = max(candidates, key=_preview_score)
    return str(best.get("url") or "")


def get_preview_stream(url: str) -> str:
    """Extract a lightweight video-only preview URL for muted inline Home feed autoplay."""
    try:
        clean_url = validate_and_sanitize_url(url)
        info = _cache_get_info(clean_url)
        if info is None:
            info = _extract_info_with_fallback(clean_url)
            _cache_put_info(clean_url, info)
        preview_url = _pick_preview_video_url(info)
        has_subs = bool(info.get("subtitles") or info.get("automatic_captions"))
        dur = int(round(float(info.get("duration") or 0)))
        return json.dumps(
            {
                "success": bool(preview_url),
                "videoUrl": preview_url,
                "hasSubtitles": has_subs,
                "durationSeconds": max(0, dur),
            }
        )
    except Exception:
        return json.dumps({"success": False, "videoUrl": "", "hasSubtitles": False, "durationSeconds": 0})
