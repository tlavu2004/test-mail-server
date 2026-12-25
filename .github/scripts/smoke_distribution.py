"""Smoke-test a packaged server over SMTP and POP3."""

import argparse
from email import policy
from email.message import EmailMessage
from pathlib import Path
import poplib
import smtplib
import socket
import subprocess
import tempfile
import time
import uuid


def available_ports():
    with socket.socket() as smtp, socket.socket() as pop:
        smtp.bind(("127.0.0.1", 0))
        pop.bind(("127.0.0.1", 0))
        return smtp.getsockname()[1], pop.getsockname()[1]


def round_trip(smtp_port, pop_port, process=None):
    deadline = time.monotonic() + 30
    while True:
        if process is not None and process.poll() is not None:
            raise RuntimeError(f"Desktop launcher exited with code {process.returncode}")
        try:
            smtp = smtplib.SMTP("127.0.0.1", smtp_port, local_hostname="localhost", timeout=3)
            break
        except OSError:
            if time.monotonic() >= deadline:
                raise
            time.sleep(0.25)

    recipient = f"smoke-{uuid.uuid4().hex}@example.test"
    message = EmailMessage(policy=policy.SMTP)
    message["From"] = "sender@example.test"
    message["To"] = recipient
    message["Subject"] = "Distribution smoke test"
    message.set_content("Xin chào! Привет!", cte="8bit")
    with smtp:
        smtp.send_message(message)
    pop = poplib.POP3("127.0.0.1", pop_port, timeout=5)
    try:
        pop.user(recipient)
        pop.pass_("smoke")
        received = b"\r\n".join(pop.retr(1)[1]) + b"\r\n"
        if received != message.as_bytes():
            raise RuntimeError("Retrieved message differs from the original MIME bytes")
    finally:
        pop.quit()
    print("SMTP/POP3 UTF-8 round trip passed")


def check_image(image, smtp_port, pop_port):
    name = f"test-mail-smoke-{uuid.uuid4().hex}"
    subprocess.run(
        ["docker", "run", "--rm", "-d", "--name", name,
         "-p", f"127.0.0.1:{smtp_port}:2225", "-p", f"127.0.0.1:{pop_port}:3335", image],
        check=True, timeout=30,
    )
    try:
        round_trip(smtp_port, pop_port)
    except Exception:
        subprocess.run(["docker", "logs", name], check=False, timeout=10)
        raise
    finally:
        subprocess.run(["docker", "stop", name], check=True, timeout=20)


def check_desktop(executable, smtp_port, pop_port):
    with tempfile.TemporaryDirectory() as mailbox:
        with subprocess.Popen(
            [str(executable.resolve(strict=True)), "-s", str(smtp_port), "-p", str(pop_port),
             "-m", mailbox, "-l", "en"],
        ) as process:
            try:
                round_trip(smtp_port, pop_port, process)
            finally:
                if process.poll() is None:
                    process.terminate()
                    process.wait(timeout=10)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("--image")
    mode.add_argument("--desktop", type=Path)
    args = parser.parse_args()
    ports = available_ports()
    if args.image:
        check_image(args.image, *ports)
    else:
        check_desktop(args.desktop, *ports)


if __name__ == "__main__":
    main()
