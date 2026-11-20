"""Real engine/API integration check; standard library only, runtime-generated credentials."""
import hashlib
import json
import os
import secrets
import subprocess
import time
import urllib.error
import urllib.request


def main():
    tokens = {name: secrets.token_hex(32) for name in ("alice", "bob")}
    environment = os.environ.copy()
    environment["HERMES_AUTH_TOKENS"] = ";".join(
        f"{name}:USER:{hashlib.sha256(token.encode()).hexdigest()}"
        for name, token in tokens.items())
    name = "hermes-smoke-" + secrets.token_hex(4)
    container = None
    try:
        container = subprocess.check_output([
            "docker", "run", "-d", "--rm", "--name", name, "--init",
            "--read-only", "--tmpfs", "/tmp:size=67108864,mode=1777",
            "--cap-drop=ALL", "--security-opt=no-new-privileges:true",
            "--memory=1536m", "--cpus=2", "--pids-limit=128",
            "-p", "127.0.0.1::8080", "-e", "HERMES_AUTH_TOKENS",
            "hermes-chess-coach:local"], env=environment, text=True).strip()
        port = subprocess.check_output(["docker", "port", name, "8080/tcp"], text=True).strip().split(":")[-1]
        base = f"http://127.0.0.1:{port}"

        def request(path, user=None, body=None, method=None, expected=200):
            headers = {}
            if user:
                headers["Authorization"] = "Bearer " + tokens[user]
            if body is not None:
                headers["Content-Type"] = "application/json"
            req = urllib.request.Request(base + path, headers=headers, method=method,
                                         data=None if body is None else json.dumps(body).encode())
            try:
                response = urllib.request.urlopen(req, timeout=135)
            except urllib.error.HTTPError as error:
                response = error
            with response:
                data = json.load(response)
                assert response.code == expected, (path, response.code, data)
                return data

        deadline = time.monotonic() + 90
        while True:
            try:
                request("/actuator/health/readiness")
                break
            except (OSError, AssertionError):
                if time.monotonic() >= deadline:
                    raise
                time.sleep(1)
        request("/actuator/health/liveness")
        request("/api/reviews/jobs", body={"pgn": "*"}, expected=401)
        body = {"pgn": '[Result "*"]\n\n1. e4 e5 *', "depth": 8}
        result = request("/api/reviews/analyze", "alice", body)
        assert result["moveCount"] == 2 and len(result["moves"]) == 2, result.keys()
        job = request("/api/reviews/jobs", "alice", body, expected=202)
        path = "/api/reviews/jobs/" + job["id"]
        request(path, "bob", expected=403)
        request(path + "/result", "bob", expected=403)
        request(path, "bob", method="DELETE", expected=403)
        deadline = time.monotonic() + 130
        while request(path, "alice")["state"] in ("QUEUED", "RUNNING"):
            assert time.monotonic() < deadline, "Async review did not finish"
            time.sleep(1)
        async_result = request(path + "/result", "alice")
        assert result == async_result, "Sync/async payloads differ"
        request(path, "alice", method="DELETE")
        user = subprocess.check_output(["docker", "exec", name, "id", "-u"], text=True).strip()
        assert user == "10001", user
        print("PASS: readiness/liveness, real PGN sync/async parity, authentication, ownership, non-root/read-only runtime")
    finally:
        if container:
            subprocess.run(["docker", "stop", "-t", "30", name], check=True, stdout=subprocess.DEVNULL)


if __name__ == "__main__":
    main()
