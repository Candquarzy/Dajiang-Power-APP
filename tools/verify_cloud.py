"""Exercise the Android cloud library against a disposable loopback HTTPS service."""
import argparse
import base64
import hashlib
import json
import pathlib
import secrets
import ssl
import subprocess
import tempfile
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlencode, urlsplit


def require(condition, diagnostic):
    if not condition:
        raise RuntimeError(diagnostic)


class Fixture(BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass  # No request URLs or headers in logs.

    def respond(self, data, status=200, location=None):
        raw = json.dumps(data).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(raw)))
        if location:
            self.send_header("Location", location)
        self.end_headers()
        self.wfile.write(raw)

    def handle_request(self):
        s = self.server
        u = urlsplit(self.path)
        method = self.command
        path = u.path
        length = int(self.headers.get("Content-Length", "0"))
        if not 0 <= length <= 4096:
            return self.respond({}, 400)
        body = self.rfile.read(length).decode()
        if method == "GET" and path == "/authorize" and not s.challenge:
            q = parse_qs(u.query, strict_parsing=True)
            if (q["client_id"] != ["power-lite-lab"] or q["response_type"] != ["code"]
                    or q["redirect_uri"] != ["https://test.invalid/return"]
                    or q["scope"] != ["virtual-device"] or q["code_challenge_method"] != ["S256"]):
                return self.respond({}, 400)
            s.challenge = q["code_challenge"][0]
            reply = urlencode(dict(code=s.code, state=q["state"][0]))
            return self.respond({}, 302, "https://test.invalid/return?" + reply)
        if method == "POST" and path == "/token" and not s.issued:
            q = parse_qs(body, strict_parsing=True)
            digest = hashlib.sha256(q["code_verifier"][0].encode("ascii")).digest()
            proof = base64.urlsafe_b64encode(digest).rstrip(b"=").decode()
            if (proof != s.challenge or q["code"] != [s.code] or q["client_id"] != ["power-lite-lab"]
                    or q["redirect_uri"] != ["https://test.invalid/return"]
                    or q["grant_type"] != ["authorization_code"] or "client_secret" in q):
                return self.respond(dict(error="invalid_grant"), 400)
            s.issued = True
            return self.respond(dict(access_token=s.bearer, expires_in=3600, token_type="Bearer"))
        if not s.issued or self.headers.get("Authorization") != "Bearer " + s.bearer:
            return self.respond({}, 401)
        if method == "GET" and path == "/devices":
            return self.respond(dict(items=[
                dict(id="other", model="Other", write=True),
                dict(id="virtual", model="DJI Power 1000 V2", write=True)]))
        if method == "GET" and path == "/status":
            s.reads += 1
            if s.scenario == "delayed" and s.writes and s.reads >= 4:
                s.on = True
            return self.respond(dict(id="virtual", seq=s.reads, online=True, ac=s.on,
                time=int(time.time()*1000) + s.offset_ms - 1000,
                host=dict(battery=dict(charge_pct=6250), power_info=dict(input=200, output=150))))
        if method == "POST" and path == "/ac":
            s.writes += 1
            data = json.loads(body)
            if data["id"] != "virtual" or data["on"] is not True or not data["key"] or s.writes != 1:
                return self.respond({}, 400)
            if s.scenario == "lost-reply":
                self.close_connection = True
                return
            if s.scenario == "wrong-device":
                return self.respond(dict(id="other", key=data["key"], accepted=True))
            s.on = s.scenario == "normal"
            return self.respond(dict(id="virtual", key=data["key"], accepted=s.scenario != "refused"))
        self.respond({}, 404)

    def do_GET(self):
        try:
            self.handle_request()
        except (KeyError, IndexError, ValueError, TypeError):
            self.respond({}, 400)

    do_POST = do_GET


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--serial", required=True)
    p.add_argument("--openssl", default="openssl")
    options = p.parse_args()

    def adb(*args):
        return subprocess.check_output(["adb", "-s", options.serial, *args],
                                       timeout=40, text=True, encoding="utf-8", errors="replace").strip()

    with tempfile.TemporaryDirectory() as tmp, ThreadingHTTPServer(("127.0.0.1", 0), Fixture) as server:
        cert = pathlib.Path(tmp) / "test.pem"
        key = pathlib.Path(tmp) / "test.key"
        subprocess.run([options.openssl, "req", "-x509", "-newkey", "rsa:2048", "-nodes",
                        "-days", "1", "-subj", "/CN=127.0.0.1", "-addext", "subjectAltName=IP:127.0.0.1",
                        "-keyout", key, "-out", cert], check=True, stderr=subprocess.PIPE)
        tls = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
        tls.load_cert_chain(cert, key)
        public_cert = base64.b64encode(ssl.PEM_cert_to_DER_cert(cert.read_text())).decode()
        server.socket = tls.wrap_socket(server.socket, server_side=True)
        threading.Thread(target=server.serve_forever, daemon=True).start()
        port = adb("reverse", "tcp:0", "tcp:" + str(server.server_port))
        require(port.isdigit(), "ADB did not allocate a test port")
        try:
            # The Android argument selects the expected outcome, not the server behavior.
            cases = [
                ("normal", "normal", "CONFIRMED", 2),
                ("refused", "refused", "REFUSED", 1),
                ("nochange", "nochange", "UNKNOWN", 9),
                ("delayed", "normal", "CONFIRMED", 4),
                ("wrong-device", "nochange", "UNKNOWN", 1),
                ("lost-reply", "nochange", "UNKNOWN", 1),
            ]
            for scenario, branch, expected, reads in cases:
                server.offset_ms = int(adb("shell", "date", "+%s%3N")) - int(time.time()*1000)
                server.scenario, server.on, server.issued = scenario, False, False
                server.challenge, server.code, server.bearer = "", secrets.token_urlsafe(24), secrets.token_urlsafe(24)
                server.reads, server.writes = 0, 0
                result = adb("shell", "am", "instrument", "-w", "-e", "port", port,
                             "-e", "cert", public_cert, "-e", "scenario", branch,
                             "io.github.powerlite.cloud.test/io.github.powerlite.cloud.LoopbackCheck")
                print(scenario, result, "reads", server.reads, "writes", server.writes, flush=True)
                require("check=PASS" in result and "outcome=" + expected in result
                        and server.issued and server.writes == 1 and server.reads == reads,
                        "Unexpected result in " + scenario)
        finally:
            server.shutdown()
            adb("reverse", "--remove", "tcp:" + port)


if __name__ == "__main__":
    main()
