"""HTTP calls to a local or staging backend, with the safety rules of a bounded run.

- Only private-network hosts unless --allow-host names the host (production is never a default).
- HTTP 429: wait Retry-After (capped), retry once, then stop the whole run. No retry storms.
- Every other failure is recorded as an ERROR outcome; the run stops after repeated failures.
"""
import ipaddress
import json
import re
import time
import urllib.error
import urllib.parse
import urllib.request
import uuid

MAX_RETRY_AFTER_SECONDS = 120
DEFAULT_RETRY_AFTER_SECONDS = 30
LLM_SUCCESS = re.compile(r"LLM generation succeeded: operation=([^,\s]+), provider=([^,\s]+), model=([^,\s]+)")
LLM_FAILURE = re.compile(r"All eligible LLM providers failed: operation=([^,\s]+)")
LLM_USAGE = re.compile(r"LLM token usage: provider=([^,\s]+), model=([^,\s]+), inputTokens=(\w+), outputTokens=(\w+)")


class RateLimited(Exception):
    pass


class HostNotAllowed(Exception):
    pass


def check_host(base_url, allowed_hosts=()):
    host = urllib.parse.urlparse(base_url).hostname or ""
    if host in allowed_hosts or host in ("localhost",):
        return host
    try:
        if ipaddress.ip_address(host).is_private or ipaddress.ip_address(host).is_loopback:
            return host
    except ValueError:
        pass
    raise HostNotAllowed(f"{host} is not a private-network host; pass --allow-host {host} only for a "
                         "staging backend that does not serve students")


class Backend:
    def __init__(self, base_url, token, timeout=240, sleep=time.sleep):
        self._base = base_url.rstrip("/")
        self._token = token
        self._timeout = timeout
        self._sleep = sleep

    def post(self, path, body):
        """Returns (status, json_or_none, latency_ms, trace_header). Raises RateLimited after one retry."""
        for attempt in (1, 2):
            started = time.monotonic()
            request = urllib.request.Request(
                self._base + path,
                data=json.dumps(body, ensure_ascii=False).encode("utf-8"),
                headers={"Content-Type": "application/json", "Authorization": "Bearer " + self._token,
                         "X-Trace-Id": str(uuid.uuid4())},
                method="POST")
            try:
                with urllib.request.urlopen(request, timeout=self._timeout) as response:
                    payload = response.read().decode("utf-8")
                    latency = int((time.monotonic() - started) * 1000)
                    return response.status, _json(payload), latency, response.headers.get("X-Trace-Id")
            except urllib.error.HTTPError as error:
                latency = int((time.monotonic() - started) * 1000)
                if error.code == 429:
                    if attempt == 2:
                        raise RateLimited(f"HTTP 429 twice on {path}")
                    self._sleep(_retry_after(error.headers.get("Retry-After")))
                    continue
                return error.code, _json(error.read().decode("utf-8", "replace")), latency, None
            except (urllib.error.URLError, TimeoutError, ConnectionError) as error:
                latency = int((time.monotonic() - started) * 1000)
                return None, {"error": type(error).__name__}, latency, None
        raise AssertionError("unreachable")


class BackendLog:
    """Counts the LLM calls a case made by reading what the backend appended to its log file.
    Valid only when cases run one at a time against a backend nobody else is using."""

    def __init__(self, path):
        self._path = path
        self._offset = None

    def mark(self):
        with open(self._path, "rb") as handle:
            handle.seek(0, 2)
            self._offset = handle.tell()

    def calls_since_mark(self):
        with open(self._path, "rb") as handle:
            handle.seek(self._offset or 0)
            text = handle.read().decode("utf-8", "replace")
        succeeded = [{"operation": m[0], "provider": m[1], "model": m[2]} for m in LLM_SUCCESS.findall(text)]
        failed = [{"operation": m, "provider": None, "model": None, "failed": True} for m in LLM_FAILURE.findall(text)]
        return succeeded + failed

    def usage_since_mark(self):
        """Provider-reported tokens of every attempt since mark(); None when the backend logs none."""
        with open(self._path, "rb") as handle:
            handle.seek(self._offset or 0)
            text = handle.read().decode("utf-8", "replace")
        rows = LLM_USAGE.findall(text)
        if not rows:
            return None
        return {"attempts": len(rows),
                "input_tokens": sum(int(r[2]) for r in rows if r[2].isdigit()),
                "output_tokens": sum(int(r[3]) for r in rows if r[3].isdigit())}


def _retry_after(value):
    try:
        seconds = int(value)
    except (TypeError, ValueError):
        seconds = DEFAULT_RETRY_AFTER_SECONDS
    return max(1, min(seconds, MAX_RETRY_AFTER_SECONDS))


def _json(text):
    try:
        return json.loads(text) if text else None
    except json.JSONDecodeError:
        return {"raw": text[:500]}
