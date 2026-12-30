"""Check a local cloud image without sending requests to any external host."""
import json
import sys
from http.client import HTTPConnection

port = int(sys.argv[1]) if len(sys.argv) > 1 else 10000
headers = {}


def call(path, method="GET", expected=200):
    client = HTTPConnection("127.0.0.1", port, timeout=20)
    try:
        client.request(method, path, headers=headers)
        response = client.getresponse()
        body = response.read()
        assert response.status == expected, (method, path, response.status)
        return body, response.headers
    finally:
        client.close()


def read(path):
    return json.loads(call("/api/v1/" + path)[0])


assert call("/healthz")[0] == b"ok"
assert b"/assets/" in call("/")[0]
body, response_headers = call("/api/v1/auth/session")
session = json.loads(body)
assert session["role"] == "DEMO"
cookie = response_headers["Set-Cookie"]
assert all(attr in cookie for attr in ("Secure", "HttpOnly", "SameSite=Strict"))
# Explicitly replay the secure cookie over loopback for this test only.
headers["Cookie"] = cookie.split(";")[0]
headers["X-CSRF-TOKEN"] = session["csrf"]
assert "Set-Cookie" not in call("/api/v1/auth/session")[1]
history = read("reconciliations")
assert history["page"]["totalElements"] == 1
report = read("reconciliations/" + history["content"][0]["id"])
assert len(report["results"]) == 1000 and report["matchedCount"] == 950
queue = read("exceptions")
assert queue["totalElements"] == 50 and read("exceptions/stats")["open"] == 50
case = "exceptions/" + queue["content"][0]["id"]
assert read(case)["events"][0]["newStatus"] == "OPEN"
for path in ("admin/accounts", "exceptions/reviewers"):
    call("/api/v1/" + path, expected=403)
for path in ("auth/register", "auth/login", "auth/logout", "reconciliations",
             case + "/submit", case + "/decision"):
    call("/api/v1/" + path, "POST", 403)
print("Synthetic dashboard, report, audit history, cookie flags and access restrictions passed.")
