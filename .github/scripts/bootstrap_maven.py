"""Initialize the pinned Maven distribution, retrying HTTP 429 only."""

import os
import signal
import subprocess
import sys
import time

RETRY_DELAYS = (15, 30, 60)


def run_wrapper() -> subprocess.CompletedProcess[str]:
    command = (
        ["cmd.exe", "/d", "/c", "mvnw.cmd", "-B", "-v"]
        if os.name == "nt"
        else ["./mvnw", "-B", "-v"]
    )
    with subprocess.Popen(
        command,
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
        text=True,
        encoding="utf-8",
        errors="replace",
        start_new_session=os.name != "nt",
    ) as process:
        try:
            output, _ = process.communicate(timeout=180)
        except subprocess.TimeoutExpired:
            # Stop only this wrapper's process tree, including any Maven JVM.
            if os.name == "nt":
                subprocess.run(
                    ["taskkill", "/PID", str(process.pid), "/T", "/F"],
                    capture_output=True,
                    timeout=10,
                    check=False,
                )
            else:
                try:
                    os.killpg(process.pid, signal.SIGKILL)
                except ProcessLookupError:
                    pass
            if process.poll() is None:
                process.kill()
            output, _ = process.communicate(timeout=10)
            print(output, end="", flush=True)
            raise
        return subprocess.CompletedProcess(command, process.returncode, output)


def bootstrap() -> int:
    for attempt in range(len(RETRY_DELAYS) + 1):
        result = run_wrapper()
        print(result.stdout, end="", flush=True)
        if (
            result.returncode == 0
            or "response code: 429" not in result.stdout
            or attempt == len(RETRY_DELAYS)
        ):
            return result.returncode
        delay = RETRY_DELAYS[attempt]
        print(f"Maven download rate limited. Retrying in {delay}s.", flush=True)
        time.sleep(delay)
    raise AssertionError("Retry attempts exhausted")


def main() -> int:
    try:
        return bootstrap()
    except subprocess.TimeoutExpired:
        print("Maven Wrapper initialization timed out.", file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())
