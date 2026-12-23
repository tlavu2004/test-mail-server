"""Initialize the pinned Maven distribution, retrying HTTP 429 only."""

import os
import subprocess
import sys
import time


def bootstrap():
    command = ["cmd.exe", "/d", "/c", "mvnw.cmd", "-B", "-v"] if os.name == "nt" else [
        "./mvnw", "-B", "-v"]
    delays = (15, 30, 60)
    for attempt in range(len(delays) + 1):
        result = subprocess.run(command, stdout=subprocess.PIPE,
                                stderr=subprocess.STDOUT, text=True,
                                encoding="utf-8", errors="replace", timeout=180)
        print(result.stdout, end="", flush=True)
        if result.returncode == 0:
            return 0
        if "response code: 429" not in result.stdout or attempt == len(delays):
            return result.returncode
        delay = delays[attempt]
        print(f"Maven download rate limited. Retrying in {delay}s.", flush=True)
        time.sleep(delay)


if __name__ == "__main__":
    sys.exit(bootstrap())
