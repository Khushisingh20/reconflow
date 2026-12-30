"""Exercise the CI-only Compose stack through the public NGINX endpoint."""
import http.cookiejar
import json
import os
from pathlib import Path
import secrets
import subprocess
from urllib import error, parse, request

ORIGIN = "http://127.0.0.1:" + os.getenv("RECONFLOW_PORT", "8180")
REPORTS = "/reconciliations"
CASES = "/exceptions"


class Client:
    def __init__(self):
        self.cookies = http.cookiejar.CookieJar()
        self.client = request.build_opener(request.HTTPCookieProcessor(self.cookies))
        self.token = self.call("/auth/session")["csrf"]

    def call(self, path, data=None, *, content_type="application/json", expected=200):
        headers = {}
        if data is not None:
            headers = {"Content-Type": content_type, "X-CSRF-TOKEN": self.token}
            if isinstance(data, dict):
                data = json.dumps(data).encode()
        req = request.Request(ORIGIN + "/api/v1" + path, data, headers)
        try:
            response = self.client.open(req, timeout=20)
        except error.HTTPError as exc:
            response = exc
        with response:
            assert response.status == expected, (path, response.status, expected)
            if expected == 200:
                return json.load(response)

    def login(self, credentials):
        self.call("/auth/login", parse.urlencode(credentials).encode(),
                  content_type="application/x-www-form-urlencoded", expected=204)
        session = self.call("/auth/session")
        self.token = session["csrf"]
        assert session["username"] == credentials["username"]
        assert any(c.name == "RECONFLOW_DOCKER_SESSION" and c.has_nonstandard_attr("HttpOnly")
                   for c in self.cookies)
        return session["role"]

    def upload(self):
        boundary = secrets.token_hex(16)
        parts = []
        for name in ("ledger", "settlement"):
            parts.append((f'--{boundary}\r\nContent-Disposition: form-data; name="{name}"; '
                          f'filename="{name}.csv"\r\nContent-Type: text/csv\r\n\r\n').encode())
            parts.append(Path(f"samples/{name}.csv").read_bytes() + b"\r\n")
        parts.append(f"--{boundary}--\r\n".encode())
        return self.call(REPORTS, b"".join(parts), content_type="multipart/form-data; boundary=" + boundary)


def exercise(promote, restart):
    maker = {"username": "maker" + secrets.token_hex(6), "password": secrets.token_hex(24)}
    checker = {"username": "checker" + secrets.token_hex(6), "password": secrets.token_hex(24)}
    analyst, reviewer = Client(), Client()
    analyst.call(REPORTS, expected=401)
    analyst.call("/auth/register", maker, expected=201)
    reviewer.call("/auth/register", checker, expected=201)
    promote(checker["username"])
    assert analyst.login(maker) == "ANALYST"
    assert reviewer.login(checker) == "REVIEWER"
    report = analyst.upload()
    report_path = REPORTS + "/" + report["id"]
    assert report["matchedCount"] == 1 and len(report["results"]) == 6
    reviewer.call(report_path, expected=404)
    case = analyst.call(CASES + "?q=P4")["content"][0]
    path = CASES + "/" + case["id"]
    reviewer.call(path, expected=404)
    for version in (0, 2):
        analyst.call(path + "/submit", {"version": version, "reviewer": checker["username"],
                                        "comments": "Review duplicate" if not version else "Verified reference 17"})
        action = "REJECT" if not version else "APPROVE"
        reviewer.call(path + "/decision", {"version": version + 1, "decision": action,
                                           "comments": "Supply reference" if not version else "Verified"})
    analyst.call("/auth/logout", {}, expected=204)
    analyst.call(REPORTS, expected=401)
    restart()
    fresh = Client()
    assert fresh.login(maker) == "ANALYST"
    assert fresh.call(report_path) == report
    saved = fresh.call(path)
    assert [event["newStatus"] for event in saved["events"]] == [
        "OPEN", "PENDING_REVIEW", "REJECTED", "PENDING_REVIEW", "RESOLVED"]
    print("Verified sessions, ownership, reconciliation, workflow, audit and unchanged report after restart.")


def compose(*args):
    subprocess.run(["docker", "compose", *args], check=True)


def assign_reviewer(name):
    compose("exec", "-T", "postgres", "psql", "-U", "postgres", "-d", "reconflow",
            "-v", "ON_ERROR_STOP=1", "-c", f"UPDATE app_account SET role='REVIEWER' WHERE username='{name}'")


def restart_stack():
    compose("stop")
    compose("up", "-d", "--wait", "--wait-timeout", "180")


if __name__ == "__main__":
    if not os.getenv("COMPOSE_PROJECT_NAME", "").startswith("reconflow-ci-"):
        raise SystemExit("Run only in an isolated CI Compose project.")
    with request.urlopen(ORIGIN, timeout=10) as response:
        assert b"ReconFlow" in response.read()
    exercise(assign_reviewer, restart_stack)
