#!/usr/bin/env python3
"""Compare healthy and stalled-audit API requests using only Python's standard library."""

import concurrent.futures
import json
import pathlib
import statistics
import subprocess
import time
import urllib.error
import urllib.request

ROOT = pathlib.Path(__file__).resolve().parent
JAR = ROOT / "target" / "spring-mybatis-dual-pool-test-1.0.0.jar"
BASE = "http://127.0.0.1:18080"
REQUESTS = 32
WORKERS = 8


def request(path, timeout=8):
    started = time.perf_counter()
    try:
        with urllib.request.urlopen(BASE + path, timeout=timeout) as response:
            return response.status, (time.perf_counter() - started) * 1000, response.read()
    except urllib.error.HTTPError as error:
        return error.code, (time.perf_counter() - started) * 1000, error.read()
    except (urllib.error.URLError, TimeoutError) as error:
        return 0, (time.perf_counter() - started) * 1000, str(error).encode()


def json_get(path):
    status, _, body = request(path)
    if status != 200:
        raise RuntimeError("{} returned {}: {}".format(path, status, body[:200]))
    return json.loads(body)


def run(mode, stalled):
    log_file = ROOT / "target" / ("benchmark-{}-{}.log".format(mode, "stall" if stalled else "healthy"))
    with log_file.open("wb") as log:
        process = subprocess.Popen(
            ["java", "-jar", str(JAR), "--spring.profiles.active=" + mode,
             "--server.port=18080", "--logging.level.io.github.parkwoong.dualpool=ERROR",
             "--sample.benchmark.enabled=true"],
            cwd=ROOT, stdout=log, stderr=subprocess.STDOUT,
        )
        try:
            deadline = time.monotonic() + 30
            while time.monotonic() < deadline:
                if process.poll() is not None:
                    raise RuntimeError("server exited; see " + str(log_file))
                try:
                    json_get("/api/pools")
                    break
                except (RuntimeError, urllib.error.URLError):
                    time.sleep(.15)
            else:
                raise RuntimeError("server did not start; see " + str(log_file))

            with concurrent.futures.ThreadPoolExecutor(max_workers=WORKERS + 3) as executor:
                holds = []
                if stalled:
                    holds = [executor.submit(request, "/api/bench/audit-stall?millis=4000")
                             for _ in range(3)]
                    expected = 3 if mode == "shared" else 1
                    deadline = time.monotonic() + 2
                    while time.monotonic() < deadline:
                        if json_get("/api/pools")["audit"]["active"] == expected:
                            break
                        time.sleep(.02)
                    else:
                        raise RuntimeError("audit connection saturation was not reached")

                started = time.perf_counter()
                futures = [executor.submit(request, "/api/items/1") for _ in range(REQUESTS)]
                results = [future.result() for future in futures]
                elapsed = time.perf_counter() - started
                for hold in holds:
                    hold.result()

            metrics = json_get("/api/bench/metrics")
            audit_rows = json_get("/api/audit/count")["count"]
            latencies = sorted(latency for _, latency, _ in results)
            good = sum(code == 200 for code, _, _ in results)
            return {
                "mode": mode, "scenario": "audit-stall" if stalled else "healthy",
                "requests": REQUESTS, "http200": good, "http200RatePercent": round(100 * good / REQUESTS, 1),
                "p50Ms": round(statistics.median(latencies), 1),
                "p95Ms": round(latencies[int(.95 * (REQUESTS - 1))], 1),
                "wallSeconds": round(elapsed, 2), "readSuccess": metrics["readSuccess"],
                "readFailure": metrics["readFailure"], "auditSuccess": metrics["auditSuccess"],
                "auditFailure": metrics["auditFailure"], "auditRows": audit_rows,
                "readElapsedMs": metrics["readElapsedMs"], "auditElapsedMs": metrics["auditElapsedMs"],
                "statusCounts": {str(code): sum(item[0] == code for item in results)
                                 for code in sorted({item[0] for item in results})},
            }
        finally:
            process.terminate()
            try:
                process.wait(timeout=8)
            except subprocess.TimeoutExpired:
                process.kill()
                process.wait()


if __name__ == "__main__":
    if not JAR.is_file():
        raise SystemExit("Build first: mvn -q package")
    results = [run(mode, stalled) for stalled in (False, True)
               for mode in ("shared", "split")]
    print(json.dumps(results, indent=2, ensure_ascii=False))
