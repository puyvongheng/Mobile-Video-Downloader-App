"""Runtime configuration and safe extractor update management for Koy Video Downloader."""

from __future__ import annotations

import hashlib
import importlib
import json
import os
import re
import shutil
import sys
import tempfile
import threading
import urllib.request
import zipfile
from typing import Any, Dict, Optional, Tuple

_CONFIG_LOCK = threading.RLock()
_ACTIVE_UPDATES_DIR: Optional[str] = None
_ACTIVE_JS_RUNTIME_PATH: Optional[str] = None
_ACTIVE_JS_RUNTIME_NAME: Optional[str] = None

DEFAULT_USER_AGENT = (
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
    "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
)
DEFAULT_SOCKET_TIMEOUT = 30
DEFAULT_RETRIES = 3
MAX_UPDATE_DOWNLOAD_BYTES = 32 * 1024 * 1024


class _SilentLogger:
    """Logger that drops sensitive cookie/header lines and prevents stdout noise."""

    _SENSITIVE_MARKERS = ("cookie", "authorization", "set-cookie", "x-auth", "bearer")

    def debug(self, msg: str) -> None:
        return

    def info(self, msg: str) -> None:
        return

    def warning(self, msg: str) -> None:
        return

    def error(self, msg: str) -> None:
        if msg and any(marker in msg.lower() for marker in self._SENSITIVE_MARKERS):
            return


def _configure_ssl_certs() -> None:
    """Ensure Python HTTPS calls use certifi's CA bundle on Android."""
    try:
        import certifi

        ca_bundle = certifi.where()
        if ca_bundle and os.path.isfile(ca_bundle):
            os.environ.setdefault("SSL_CERT_FILE", ca_bundle)
            os.environ.setdefault("REQUESTS_CA_BUNDLE", ca_bundle)
    except Exception:
        pass


def _infer_js_runtime_name(path: Optional[str]) -> Optional[str]:
    if not path:
        return None
    name = os.path.basename(path).lower()
    if "quickjs" in name or "qjs" in name:
        return "quickjs"
    if "deno" in name:
        return "deno"
    if "node" in name:
        return "node"
    if "bun" in name:
        return "bun"
    return "quickjs"


def _has_executable_js_runtime(path: Optional[str]) -> bool:
    return bool(path and os.path.isfile(path) and os.access(path, os.X_OK))


def configure_runtime(
    updates_dir: Optional[str] = None,
    js_runtime_path: Optional[str] = None,
) -> None:
    """Initialize SSL certs, optional yt-dlp overlay path, and optional JS runtime."""
    global _ACTIVE_UPDATES_DIR, _ACTIVE_JS_RUNTIME_PATH, _ACTIVE_JS_RUNTIME_NAME
    with _CONFIG_LOCK:
        _configure_ssl_certs()

        if updates_dir:
            site_packages = os.path.join(updates_dir, "site-packages")
            if os.path.isdir(os.path.join(site_packages, "yt_dlp")):
                if site_packages in sys.path:
                    sys.path.remove(site_packages)
                sys.path.insert(0, site_packages)
                _ACTIVE_UPDATES_DIR = site_packages
                # Clear cached modules if we're activating a newer overlay.
                for mod_name in list(sys.modules.keys()):
                    if mod_name == "yt_dlp" or mod_name.startswith("yt_dlp."):
                        del sys.modules[mod_name]

        if _has_executable_js_runtime(js_runtime_path):
            _ACTIVE_JS_RUNTIME_PATH = js_runtime_path
            _ACTIVE_JS_RUNTIME_NAME = _infer_js_runtime_name(js_runtime_path)
        else:
            _ACTIVE_JS_RUNTIME_PATH = None
            _ACTIVE_JS_RUNTIME_NAME = None


def get_js_runtime_config() -> Tuple[Optional[Dict[str, Dict[str, str]]], str]:
    """Return yt-dlp `js_runtimes` option dict and human-readable status."""
    with _CONFIG_LOCK:
        if _has_executable_js_runtime(_ACTIVE_JS_RUNTIME_PATH) and _ACTIVE_JS_RUNTIME_NAME:
            return (
                {_ACTIVE_JS_RUNTIME_NAME: {"path": _ACTIVE_JS_RUNTIME_PATH or ""}},
                f"{_ACTIVE_JS_RUNTIME_NAME} ({os.path.basename(_ACTIVE_JS_RUNTIME_PATH or '')})",
            )
    return (
        None,
        "No external JS runtime bundled (yt-dlp-ejs active; YouTube fallback clients enabled)",
    )


def build_base_ytdlp_opts(
    extra: Optional[Dict[str, Any]] = None,
    cookie_file: Optional[str] = None,
) -> Dict[str, Any]:
    """Build safe, standardized yt-dlp options without requiring system FFmpeg."""
    _configure_ssl_certs()
    js_runtimes, _ = get_js_runtime_config()

    opts: Dict[str, Any] = {
        "quiet": True,
        "no_warnings": True,
        "noprogress": True,
        "nocolor": True,
        "logger": _SilentLogger(),
        "noplaylist": True,
        "geo_bypass": True,
        "socket_timeout": DEFAULT_SOCKET_TIMEOUT,
        "retries": DEFAULT_RETRIES,
        "fragment_retries": DEFAULT_RETRIES,
        "file_access_retries": 3,
        "continuedl": True,
        "nopart": False,
        "cachedir": False,
        "concurrent_fragment_downloads": 1,
        # Do NOT force a mobile User-Agent globally: yt-dlp's youtube:tab extractor
        # requires desktop HTML (mobile HTML fails with 'Unable to recognize tab page').
        # Never bypass DRM or access controls.
        "allow_unplayable_formats": False,
    }

    if cookie_file and os.path.isfile(cookie_file) and os.path.getsize(cookie_file) > 0:
        opts["cookiefile"] = cookie_file

    if js_runtimes:
        opts["js_runtimes"] = js_runtimes

    if extra:
        opts.update(extra)

    return opts


def get_engine_info() -> str:
    """Return JSON metadata about the embedded Python, yt-dlp, and EJS engine."""
    _configure_ssl_certs()
    yt_dlp_version = "unavailable"
    ejs_version = "unavailable"
    try:
        yt_dlp = importlib.import_module("yt_dlp")
        yt_dlp_version = getattr(yt_dlp.version, "__version__", "unknown")
    except Exception as exc:
        yt_dlp_version = f"error: {exc}"

    try:
        yt_dlp_ejs = importlib.import_module("yt_dlp_ejs")
        ejs_version = getattr(yt_dlp_ejs, "__version__", "installed")
    except Exception:
        try:
            import importlib.metadata

            ejs_version = importlib.metadata.version("yt-dlp-ejs")
        except Exception:
            ejs_version = "not installed"

    _, js_status = get_js_runtime_config()
    with _CONFIG_LOCK:
        overlay_active = _ACTIVE_UPDATES_DIR is not None

    payload = {
        "ytDlpVersion": yt_dlp_version,
        "ytDlpEjsVersion": ejs_version,
        "pythonVersion": sys.version.split()[0],
        "jsRuntimeStatus": js_status,
        "overlayActive": overlay_active,
    }
    return json.dumps(payload)


def _parse_version_tuple(version_str: str) -> Tuple[int, ...]:
    parts = re.findall(r"\d+", version_str or "")
    return tuple(int(p) for p in parts) if parts else (0,)


def _is_safe_zip_member(member_name: str, target_dir: str) -> bool:
    if member_name.startswith("/") or member_name.startswith("\\"):
        return False
    normalized = os.path.normpath(os.path.join(target_dir, member_name))
    return os.path.commonpath([os.path.abspath(target_dir), os.path.abspath(normalized)]) == os.path.abspath(target_dir)


def check_and_update_extractor(updates_dir: str) -> str:
    """Check PyPI for a newer yt-dlp pure-Python wheel and safely install to overlay dir."""
    _configure_ssl_certs()
    current_version = "0.0.0"
    try:
        yt_dlp = importlib.import_module("yt_dlp")
        current_version = getattr(yt_dlp.version, "__version__", "0.0.0")
    except Exception:
        pass

    try:
        req = urllib.request.Request(
            "https://pypi.org/pypi/yt-dlp/json",
            headers={"User-Agent": "KoyVideoDownloader/1.0"},
        )
        with urllib.request.urlopen(req, timeout=20) as resp:
            data = json.loads(resp.read().decode("utf-8"))
    except Exception as exc:
        return json.dumps(
            {
                "success": False,
                "updated": False,
                "previousVersion": current_version,
                "newVersion": current_version,
                "message": f"Failed to check for updates: {exc}",
            }
        )

    latest_version = str(data.get("info", {}).get("version", current_version))
    if _parse_version_tuple(latest_version) <= _parse_version_tuple(current_version):
        return json.dumps(
            {
                "success": True,
                "updated": False,
                "previousVersion": current_version,
                "newVersion": current_version,
                "message": f"yt-dlp is already up to date ({current_version}).",
            }
        )

    urls = data.get("urls", [])
    wheel_info = None
    for entry in urls:
        filename = str(entry.get("filename", ""))
        if entry.get("packagetype") == "bdist_wheel" and filename.endswith("py3-none-any.whl"):
            wheel_info = entry
            break

    if not wheel_info:
        return json.dumps(
            {
                "success": False,
                "updated": False,
                "previousVersion": current_version,
                "newVersion": current_version,
                "message": f"Version {latest_version} found, but no compatible wheel was published.",
            }
        )

    wheel_url = wheel_info.get("url", "")
    expected_sha256 = (wheel_info.get("digests") or {}).get("sha256", "").lower()
    if not wheel_url.startswith("https://"):
        return json.dumps(
            {
                "success": False,
                "updated": False,
                "previousVersion": current_version,
                "newVersion": current_version,
                "message": "Refused non-HTTPS update URL.",
            }
        )

    os.makedirs(updates_dir, exist_ok=True)
    tmp_dir = tempfile.mkdtemp(prefix="ytdlp_upd_", dir=updates_dir)
    wheel_path = os.path.join(tmp_dir, "yt_dlp.whl")
    staging_site = os.path.join(tmp_dir, "site-packages")
    os.makedirs(staging_site, exist_ok=True)

    try:
        sha256 = hashlib.sha256()
        total_read = 0
        dl_req = urllib.request.Request(
            wheel_url,
            headers={"User-Agent": "KoyVideoDownloader/1.0"},
        )
        with urllib.request.urlopen(dl_req, timeout=60) as resp, open(wheel_path, "wb") as out:
            while True:
                chunk = resp.read(65536)
                if not chunk:
                    break
                total_read += len(chunk)
                if total_read > MAX_UPDATE_DOWNLOAD_BYTES:
                    raise ValueError("Update wheel exceeded maximum allowed size.")
                sha256.update(chunk)
                out.write(chunk)

        actual_sha256 = sha256.hexdigest().lower()
        if expected_sha256 and actual_sha256 != expected_sha256:
            raise ValueError("SHA-256 checksum verification failed for downloaded wheel.")

        with zipfile.ZipFile(wheel_path, "r") as zf:
            for member in zf.infolist():
                if not _is_safe_zip_member(member.filename, staging_site):
                    raise ValueError(f"Unsafe path in wheel archive: {member.filename}")
                zf.extract(member, staging_site)

        if not os.path.isdir(os.path.join(staging_site, "yt_dlp")):
            raise ValueError("Downloaded wheel does not contain yt_dlp package.")

        final_site = os.path.join(updates_dir, "site-packages")
        backup_site = os.path.join(updates_dir, "site-packages.bak")

        with _CONFIG_LOCK:
            if os.path.exists(backup_site):
                shutil.rmtree(backup_site, ignore_errors=True)
            if os.path.exists(final_site):
                os.replace(final_site, backup_site)
            os.replace(staging_site, final_site)
            if os.path.exists(backup_site):
                shutil.rmtree(backup_site, ignore_errors=True)

        configure_runtime(updates_dir=updates_dir, js_runtime_path=_ACTIVE_JS_RUNTIME_PATH)
        reloaded = importlib.import_module("yt_dlp")
        verified_version = getattr(reloaded.version, "__version__", latest_version)

        return json.dumps(
            {
                "success": True,
                "updated": True,
                "previousVersion": current_version,
                "newVersion": verified_version,
                "message": f"Updated yt-dlp from {current_version} to {verified_version}.",
            }
        )
    except Exception as exc:
        return json.dumps(
            {
                "success": False,
                "updated": False,
                "previousVersion": current_version,
                "newVersion": current_version,
                "message": f"Extractor update failed: {exc}",
            }
        )
    finally:
        shutil.rmtree(tmp_dir, ignore_errors=True)
