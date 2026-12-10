"""Interface between the refactoring pipeline and the Java verifier.

This file is the only Python in the verifier. It holds no verification logic: it runs the
Java verifier (target/reu-verifier.jar) and maps its JSON report onto the interface the
pipeline uses:

    checkEquivalence(filepath1, filepath2, runtime) -> (result, reason)

    filepath1  path to the original Java file
    filepath2  path to the refactored Java file
    runtime    time budget in seconds
    result     "EQUIVALENT" or "INCONCLUSIVE" (no other value is ever returned)
    reason     short human-readable explanation (str)

The adapter is fail-closed: if Java or the jar is missing, the process crashes or runs out of
time, or its output cannot be read, the result is "INCONCLUSIVE". It never raises.

Configuration (optional environment variables):
    REU_VERIFIER_JAR   path to the verifier jar (default: target/reu-verifier.jar next to this file)
    REU_VERIFIER_JAVA  java executable (default: $JAVA_HOME/bin/java, else "java" on PATH)

Build the jar once with:  ./mvnw -q package -DskipTests
"""

import json
import math
import os
import subprocess
import sys
from pathlib import Path

EQUIVALENT = "EQUIVALENT"
INCONCLUSIVE = "INCONCLUSIVE"

SCHEMA_VERSION = 1  # must match reu.verifier.cli.ReportJson.SCHEMA_VERSION
GRACE_SECONDS = 5  # JVM start-up and shutdown allowance on top of the verification budget

_MODULE_DIR = Path(__file__).resolve().parent
_DEFAULT_JAR = _MODULE_DIR / "target" / "reu-verifier.jar"


def checkEquivalence(filepath1, filepath2, runtime):
    try:
        return _check(filepath1, filepath2, runtime)
    except Exception as error:  # fail closed: the pipeline must never see an exception
        return (INCONCLUSIVE, f"adapter: unexpected {type(error).__name__}: {error}")


def _check(filepath1, filepath2, runtime):
    try:
        budget = float(runtime)
    except (TypeError, ValueError):
        return (INCONCLUSIVE, f"adapter: invalid time budget {runtime!r}")
    if not math.isfinite(budget) or budget <= 0:
        return (INCONCLUSIVE, f"adapter: invalid time budget {runtime!r}")

    jar = Path(os.environ.get("REU_VERIFIER_JAR") or _DEFAULT_JAR)
    if not jar.is_file():
        return (INCONCLUSIVE, f"adapter: verifier jar not found at {jar}; build it with ./mvnw package")

    command = [
        _java_executable(),
        "-jar",
        str(jar),
        "--original",
        str(filepath1),
        "--refactored",
        str(filepath2),
        "--timeout-ms",
        str(max(1, int(budget * 1000))),
    ]
    try:
        completed = subprocess.run(
            command,
            stdin=subprocess.DEVNULL,
            capture_output=True,
            text=True,
            encoding="utf-8",
            errors="replace",
            timeout=budget + GRACE_SECONDS,
        )
    except subprocess.TimeoutExpired:
        return (INCONCLUSIVE, f"adapter: verifier exceeded {budget:g}s and was stopped")
    except OSError as error:
        return (INCONCLUSIVE, f"adapter: cannot run java: {error}")

    if completed.returncode != 0:
        last_error = (completed.stderr or "").strip().splitlines()[-1:] or ["no output"]
        return (INCONCLUSIVE, f"adapter: verifier exited with code {completed.returncode}: {last_error[0]}")

    lines = [line for line in (completed.stdout or "").splitlines() if line.strip()]
    if not lines:
        return (INCONCLUSIVE, "adapter: verifier produced no report")
    try:
        report = json.loads(lines[-1])
    except ValueError:
        return (INCONCLUSIVE, "adapter: verifier report is not valid JSON")
    return _interpret(report)


def _interpret(report):
    if not isinstance(report, dict) or report.get("schemaVersion") != SCHEMA_VERSION:
        return (INCONCLUSIVE, "adapter: unsupported verifier report schema")
    version = report.get("verifierVersion", "unknown")
    if report.get("verdict") == EQUIVALENT and isinstance(report.get("provedBy"), str):
        return (EQUIVALENT, f"{report['provedBy']} [verifier {version}]")
    attempts = report.get("attempts") or []
    summary = "; ".join(_describe(attempt) for attempt in attempts) or "no stage ran"
    return (INCONCLUSIVE, f"{summary} [verifier {version}]")


def _describe(attempt):
    if not isinstance(attempt, dict):
        return "?"
    text = f"{attempt.get('stage', '?')}: {attempt.get('outcome', '?')}"
    detail = attempt.get("detail")
    return f"{text} ({detail})" if detail else text


def _java_executable():
    configured = os.environ.get("REU_VERIFIER_JAVA")
    if configured:
        return configured
    java_home = os.environ.get("JAVA_HOME")
    if java_home:
        candidate = Path(java_home) / "bin" / ("java.exe" if os.name == "nt" else "java")
        if candidate.is_file():
            return str(candidate)
    return "java"


if __name__ == "__main__":
    if len(sys.argv) >= 3:
        file1 = sys.argv[1]
        file2 = sys.argv[2]
        timeout = int(sys.argv[3]) if len(sys.argv) > 3 else 60
        result = checkEquivalence(file1, file2, timeout)
        print(f"{result}")
    else:
        print("Usage: python main.py <file1.java> <file2.java> [timeout in seconds]. Returns (equivalence_result, reason). equivalence_result = 'EQUIVALENT', 'INCONCLUSIVE'")
