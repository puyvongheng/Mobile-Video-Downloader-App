"""Pure progress parsing and error classification helpers for yt-dlp downloads."""

from __future__ import annotations

from dataclasses import dataclass
from typing import Any, Dict, Optional


@dataclass(frozen=True)
class ProgressState:
    status: str
    downloaded_bytes: int
    total_bytes: int
    speed_bytes_per_sec: int
    eta_seconds: int
    percent: float


def _to_int(value: Any, default: int = 0) -> int:
    if value is None:
        return default
    try:
        return max(0, int(round(float(value))))
    except (TypeError, ValueError):
        return default


def _to_float(value: Any, default: float = 0.0) -> float:
    if value is None:
        return default
    try:
        return float(value)
    except (TypeError, ValueError):
        return default


def parse_ytdlp_progress_hook(data: Dict[str, Any]) -> ProgressState:
    """Convert a yt-dlp progress hook dict into a normalized ProgressState."""
    status = str(data.get("status") or "downloading")
    downloaded = _to_int(data.get("downloaded_bytes"), 0)

    total = _to_int(data.get("total_bytes"), 0)
    if total <= 0:
        total = _to_int(data.get("total_bytes_estimate"), 0)

    if status == "finished":
        final_total = max(total, downloaded)
        return ProgressState(
            status="finished",
            downloaded_bytes=final_total,
            total_bytes=final_total,
            speed_bytes_per_sec=0,
            eta_seconds=0,
            percent=100.0,
        )

    speed = _to_int(data.get("speed"), 0)
    eta = _to_int(data.get("eta"), -1) if data.get("eta") is not None else -1

    if total > 0:
        percent = max(0.0, min(100.0, (downloaded / float(total)) * 100.0))
    else:
        frag_index = _to_float(data.get("fragment_index"), 0.0)
        frag_count = _to_float(data.get("fragment_count"), 0.0)
        if frag_count > 0:
            percent = max(0.0, min(100.0, (frag_index / frag_count) * 100.0))
        else:
            percent = 0.0

    return ProgressState(
        status=status,
        downloaded_bytes=downloaded,
        total_bytes=total,
        speed_bytes_per_sec=speed,
        eta_seconds=eta,
        percent=percent,
    )


def combine_stream_progress(
    stream_index: int,
    stream_count: int,
    current_state: ProgressState,
    completed_bytes: int,
    estimated_total_bytes: int,
) -> ProgressState:
    """Combine progress across 1 or 2 adaptive streams monotonically in [0, 100]."""
    if stream_count <= 1:
        total = max(current_state.total_bytes, estimated_total_bytes)
        percent = (
            max(0.0, min(100.0, (current_state.downloaded_bytes / float(total)) * 100.0))
            if total > 0
            else current_state.percent
        )
        return ProgressState(
            status=current_state.status,
            downloaded_bytes=current_state.downloaded_bytes,
            total_bytes=total,
            speed_bytes_per_sec=current_state.speed_bytes_per_sec,
            eta_seconds=current_state.eta_seconds,
            percent=percent,
        )

    combined_downloaded = max(0, completed_bytes + current_state.downloaded_bytes)
    if estimated_total_bytes > 0:
        combined_total = max(estimated_total_bytes, combined_downloaded)
        percent = max(0.0, min(100.0, (combined_downloaded / float(combined_total)) * 100.0))
    else:
        # Weight video (stream 0) as 80% and audio (stream 1) as 20%.
        weights = [0.80, 0.20]
        base = sum(weights[:stream_index]) * 100.0
        cur_weight = weights[stream_index] if stream_index < len(weights) else (1.0 / stream_count)
        percent = max(0.0, min(100.0, base + (current_state.percent * cur_weight)))
        combined_total = 0

    return ProgressState(
        status=current_state.status,
        downloaded_bytes=combined_downloaded,
        total_bytes=combined_total,
        speed_bytes_per_sec=current_state.speed_bytes_per_sec,
        eta_seconds=current_state.eta_seconds,
        percent=percent,
    )


def is_transient_error(message: str) -> bool:
    """Return True if an error message represents a retryable network/server hiccup."""
    if not message:
        return False
    low = message.lower()
    non_retryable = (
        "drm",
        "private video",
        "members-only",
        "sign in",
        "login",
        "not available",
        "has been removed",
        "unsupported url",
        "http error 403",
        "http error 404",
        "http error 401",
        "no space left",
    )
    if any(token in low for token in non_retryable):
        return False

    retryable = (
        "timed out",
        "timeout",
        "temporary failure",
        "connection reset",
        "connection aborted",
        "broken pipe",
        "incomplete read",
        "network is unreachable",
        "name resolution",
        "ssl",
        "eof occurred",
        "http error 429",
        "http error 500",
        "http error 502",
        "http error 503",
        "http error 504",
        "unable to download webpage",
        "retrying",
    )
    return any(token in low for token in retryable)


def strip_ansi(raw: str) -> str:
    clean = ""
    i = 0
    while i < len(raw):
        if raw[i] == "\x1b" and i + 1 < len(raw) and raw[i + 1] == "[":
            i += 2
            while i < len(raw) and raw[i] not in "mK":
                i += 1
            i += 1
            continue
        clean += raw[i]
        i += 1
    return clean.replace("ERROR:", "").strip()


def classify_access_restriction(message: str, had_cookies: bool = False) -> tuple[str, str, str]:
    """Return (access_status, unavailable_title, unavailable_reason)."""
    clean = strip_ansi(message or "")
    low = clean.lower()

    if any(k in low for k in ("drm", "widevine", "fairplay", "playready", "encrypted", "protected stream")):
        return (
            "DRM_PROTECTED",
            "DRM Protected",
            "This media uses DRM copy protection and cannot be downloaded. Koy never bypasses DRM.",
        )
    if any(k in low for k in ("session expired", "cookie expired", "cookies are no longer valid", "token expired")):
        return (
            "SESSION_EXPIRED",
            "Session Expired",
            "Your authorized session has expired. Please re-import cookies in Settings.",
        )
    if any(k in low for k in ("members-only", "channel member", "subscriber_only", "premium_only", "join this channel")):
        return (
            "MEMBERS_ONLY",
            "Members-Only Content",
            "This content requires a paid membership or subscription on the source platform.",
        )
    if "private video" in low or "is private" in low:
        return (
            "SESSION_EXPIRED" if had_cookies else "PRIVATE",
            "Session Expired" if had_cookies else "Private Video",
            (
                "Your imported session could not access this private video. It may be expired or unauthorized."
                if had_cookies
                else "This video is marked private by the uploader and cannot be accessed."
            ),
        )
    if any(k in low for k in ("age-restricted", "confirm your age", "inappropriate for some users")):
        return (
            "AGE_RESTRICTED",
            "Age-Restricted",
            "This video requires age verification on the source platform.",
        )
    if any(k in low for k in ("sign in", "login required", "authentication", "cookies", "needs_auth", "http error 401", "http error 403")):
        if had_cookies:
            return (
                "SESSION_EXPIRED",
                "Session Expired",
                "Your imported session was rejected or expired. Please update your cookies in Settings.",
            )
        return (
            "AUTH_REQUIRED",
            "Login Required",
            "This source requires account sign-in or user-authorized cookies to access the media.",
        )
    if any(k in low for k in ("not available in your country", "geo-restricted", "georestricted", "blocked it in your country")):
        return (
            "GEO_RESTRICTED",
            "Region Restricted",
            "This video is not available in your current country or region.",
        )
    if "unsupported url" in low or "no suitable extractor" in low:
        return (
            "UNSUPPORTED",
            "Unsupported Source",
            "This URL is not supported by the current yt-dlp extractor collection.",
        )
    if any(k in low for k in ("timed out", "timeout", "name resolution", "getaddrinfo", "connection reset", "http error 5", "http error 429")):
        return (
            "NETWORK_ERROR",
            "Network Error",
            translate_error_message(RuntimeError(clean)),
        )
    if "no downloadable" in low or "no video formats" in low or "requested format is not available" in low:
        return (
            "NO_FORMATS",
            "No Media Found",
            "No accessible video or audio formats were found at this URL.",
        )
    return (
        "UNAVAILABLE",
        "Media Unavailable",
        translate_error_message(RuntimeError(clean)),
    )


def translate_error_message(exc: Exception) -> str:
    """Convert raw yt-dlp/network exceptions into concise, user-friendly errors."""
    clean = strip_ansi(str(exc or "").strip())
    low = clean.lower()

    if "drm" in low or "protected" in low:
        return "This video is DRM-protected and cannot be downloaded."
    if "private video" in low:
        return "This video is private and cannot be accessed."
    if "members-only" in low or "sign in to confirm" in low or "login required" in low:
        return "This content requires account sign-in or membership access."
    if "unsupported url" in low:
        return "This URL is not supported by yt-dlp."
    if "video unavailable" in low or "has been removed" in low or "http error 404" in low:
        return "This video is unavailable or has been removed."
    if "http error 403" in low:
        return "Access denied by server (HTTP 403). Try updating the extractor in Settings."
    if "http error 429" in low:
        return "Too many requests (HTTP 429). Please wait a moment and retry."
    if "timed out" in low or "timeout" in low:
        return "Connection timed out. Please check your internet connection and retry."
    if "no space left" in low:
        return "Not enough storage space available to complete the download."
    if "name resolution" in low or "getaddrinfo" in low:
        return "Could not reach the server. Check your internet connection."
    if "requested format is not available" in low:
        return "The selected quality is no longer available. Please re-analyze the URL."
    if "js" in low and ("challenge" in low or "signature" in low or "nsig" in low):
        return "YouTube extraction challenge failed. Try updating the extractor in Settings."

    return clean[:240] if clean else "An unexpected error occurred while processing the video."
