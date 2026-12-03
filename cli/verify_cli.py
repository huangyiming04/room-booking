"""Check the installed CLI in fresh JVMs against a loopback HTTP fixture.

Run ./gradlew :cli:installDist first, then python cli/verify_cli.py.
The fixture verifies the client contract; it is not the PostgreSQL service.
"""
import hashlib
import json
import os
from pathlib import Path
import shutil
import socket
import subprocess
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

ROOT = Path(__file__).resolve().parents[1]
LIB = ROOT / "cli/build/install/room-booking/lib"
OUTPUT = ROOT / "out/verification"
ID = "6f0f0f0f-1111-2222-3333-444455556666"
RESERVATION = dict(id=ID, resourceId="room-a", owner="alice", purpose="Planning",
                   startsAt="2026-12-10T09:00:00Z", endsAt="2026-12-10T10:00:00Z",
                   status="ACTIVE", createdAt="2026-12-03T12:00:00Z")
STATE = {"status": 200, "body": RESERVATION, "delay": 0, "requests": []}


class Handler(BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass

    def respond(self):
        length = int(self.headers.get("Content-Length", "0"))
        request = {"method": self.command, "path": self.path,
                   "body": self.rfile.read(length).decode("utf-8")}
        STATE["requests"].append(request)
        status, body, delay = STATE["status"], STATE["body"], STATE["delay"]
        if delay:
            time.sleep(delay)
        data = (body if isinstance(body, str) else json.dumps(body)).encode("utf-8")
        try:
            self.send_response(status)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(0 if status == 204 else len(data)))
            self.end_headers()
            if status != 204:
                self.wfile.write(data)
        except (BrokenPipeError, ConnectionResetError, ConnectionAbortedError):
            pass

    do_GET = do_POST = do_DELETE = respond


def main():
    assert LIB.is_dir(), "Build the installed distribution with :cli:installDist first"
    java = str(Path(os.environ["JAVA_HOME"]) / "bin" / ("java.exe" if os.name == "nt" else "java")) if "JAVA_HOME" in os.environ else shutil.which("java")
    assert java, "Java 25 is required"
    OUTPUT.mkdir(parents=True, exist_ok=True)
    server = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
    threading.Thread(target=server.serve_forever, daemon=True).start()
    url = f"http://127.0.0.1:{server.server_port}"
    base = [java, "-Dfile.encoding=UTF-8", "-cp", str(LIB / "*"), "roombooking.cli.MainKt"]
    env = {k: v for k, v in os.environ.items() if k not in {"ROOM_BOOKING_TOKEN", "ROOM_BOOKING_URL", "ROOM_BOOKING_BASE_URL"}}
    records = []

    def run(args, expected, contains=None, stdout_empty=False, target=url, authenticated=True):
        full = base + args + ["--base-url", target] + (["--token", "test-token"] if authenticated else [])
        before = len(STATE["requests"])
        started = time.monotonic()
        result = subprocess.run(full, capture_output=True, encoding="utf-8", errors="replace", env=env, timeout=15)
        entry = {"command": full, "stdin": None, "stdout": result.stdout, "stderr": result.stderr,
                 "exit_code": result.returncode, "expected_exit": expected,
                 "elapsed_seconds": round(time.monotonic() - started, 3),
                 "requests": STATE["requests"][before:]}
        records.append(entry)
        assert result.returncode == expected, entry
        if contains:
            assert contains in result.stdout + result.stderr, entry
        if stdout_empty:
            assert not result.stdout, entry
        return entry

    try:
        STATE.update(status=200, body={"status": "ok"})
        run(["health"], 0, "status: ok", authenticated=False)
        # Help must ignore service configuration and never make a request.
        result = subprocess.run(base + ["--help"], capture_output=True, encoding="utf-8", env=env, timeout=15)
        records.append({"command": base + ["--help"], "stdin": None, "stdout": result.stdout,
                        "stderr": result.stderr, "exit_code": result.returncode, "expected_exit": 0})
        assert result.returncode == 0 and "Usage:" in result.stdout
        create = ["add", "--resource-id", "room-a", "--owner", "alice", "--purpose", "Planning",
                  "--starts-at", "2026-12-10T09:00:00Z", "--ends-at", "2026-12-10T10:00:00Z"]
        STATE.update(status=201, body=RESERVATION)
        entry = run(create, 0, ID)
        assert entry["requests"][0]["method"] == "POST"
        assert json.loads(entry["requests"][0]["body"])["resourceId"] == "room-a"
        STATE.update(status=200, body=RESERVATION)
        run(["show", "--id", ID], 0, "ACTIVE")
        STATE["body"] = dict(items=[RESERVATION], limit=2, offset=1)
        run(["list", "--resource-id", "room-a", "--date", "2026-12-10", "--limit", "2", "--offset", "1"], 0, "limit: 2 | offset: 1 | count: 1")
        STATE["body"] = dict(items=[], limit=20, offset=0)
        run(["list", "--resource-id", "room-a", "--date", "2026-12-10"], 0, "No reservations.")
        STATE.update(status=204, body="")
        run(["cancel", "--id", ID], 0, "Cancelled")
        entry = run(["show", "--id", "invalid"], 1, "UUID", stdout_empty=True)
        assert not entry["requests"]
        for status, code in [(400, 2), (422, 2), (401, 2), (403, 2), (404, 2), (409, 2), (500, 2), (501, 2), (503, 2)]:
            STATE.update(status=status, body={"error": {"code": "rejected", "message": "Request rejected", "details": []}})
            run(["show", "--id", ID], code, f"HTTP {status}", stdout_empty=True)
        STATE.update(status=502, body="upstream error")
        run(["show", "--id", ID], 2, "http_502", stdout_empty=True)
        STATE.update(status=200, body="invalid JSON")
        run(["show", "--id", ID], 4, "invalid_response", stdout_empty=True)
        with socket.socket() as sock:
            sock.bind(("127.0.0.1", 0))
            port = sock.getsockname()[1]
        run(["show", "--id", ID], 3, "service_unavailable", stdout_empty=True, target=f"http://127.0.0.1:{port}")
        STATE.update(status=201, body=RESERVATION, delay=7)
        entry = run(create, 3, "No result is confirmed", stdout_empty=True)
        assert len(entry["requests"]) == 1, "A mutation must not be retried automatically"
        report = {"passed": True, "cases": len(records), "fixture": "Loopback HTTP, not the PostgreSQL service",
                  "distribution_sha256": {p.name: hashlib.sha256(p.read_bytes()).hexdigest() for p in LIB.glob("*.jar")},
                  "records": records}
        (OUTPUT / "cli-process-results.json").write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
        print(json.dumps({"passed": True, "cases": len(records)}, indent=2))
    finally:
        server.shutdown()
        server.server_close()


if __name__ == "__main__":
    main()
