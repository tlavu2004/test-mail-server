"""Exercise a Maven launch profile on a POSIX GitHub Actions runner."""

import argparse
import os
from pathlib import Path
import poplib
import signal
import smtplib
import socket
import subprocess
import tempfile
import time
from email import policy
from email.message import EmailMessage
from email.parser import BytesParser

MAIN_CLASS = "io.github.tlavu2004.testmailserver.MailServer"
ENCODINGS = ("7bit", "8bit", "base64", "quoted-printable")


def wait_for(predicate, description, timeout=60):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        result = predicate()
        if result:
            return result
        time.sleep(0.25)
    raise AssertionError(f"Timed out waiting for {description}")


def available_ports():
    with socket.socket() as smtp, socket.socket() as pop:
        smtp.bind(("127.0.0.1", 0))
        pop.bind(("127.0.0.1", 0))
        return smtp.getsockname()[1], pop.getsockname()[1]


def listening(port):
    with socket.socket() as client:
        client.settimeout(0.5)
        return client.connect_ex(("127.0.0.1", port)) == 0


def server_pid(mail_dir):
    listing = subprocess.check_output(["jcmd", "-l"], text=True, timeout=10)
    for line in listing.splitlines():
        if MAIN_CLASS in line and str(mail_dir) in line:
            return int(line.split()[0])
    return None


def process_alive(pid):
    try:
        os.kill(pid, 0)
        return True
    except ProcessLookupError:
        return False


def round_trip(mail_dir, smtp_port, pop_port, encoding):
    recipient = f"{encoding}@example.com"
    msg = EmailMessage(policy=policy.SMTP)
    msg["From"] = "sender@example.com"
    msg["To"] = recipient
    msg["Subject"] = "MIME round trip"
    body = ("Hello" if encoding == "7bit" else "Hello, Xin chào, Привет 👋")
    body += "\n.\n.more\n..last\n"
    msg.set_content(body, cte=encoding)
    raw = msg.as_bytes()
    # Use a deterministic EHLO identity without a reverse DNS lookup on the runner.
    with smtplib.SMTP("127.0.0.1", smtp_port, local_hostname="localhost", timeout=10) as smtp:
        smtp.send_message(msg)
    files = list((mail_dir / recipient).glob("*.msg"))
    assert len(files) == 1 and files[0].read_bytes() == raw
    pop = poplib.POP3("127.0.0.1", pop_port, timeout=10)
    try:
        pop.user(recipient)
        pop.pass_("test")
        assert pop.stat() == (1, len(raw))
        lines = pop.retr(1)[1]
        header_end = lines.index(b"")
        assert pop.top(1, 0)[1] == lines[:header_end + 1]
        assert pop.top(1, 3)[1] == lines[:header_end + 4]
        retrieved = b"\r\n".join(lines) + b"\r\n"
        assert retrieved == raw
        decoded = BytesParser(policy=policy.default).parsebytes(retrieved)
        assert decoded.get_content().replace("\r\n", "\n") == body
    finally:
        pop.quit()


def exercise(mode, language, ports, root):
    smtp_port, pop_port = ports
    mail_dir = root / language
    log_path = root / f"{language}.log"
    suffix = "" if language == "en" else f"_{language}"
    bundle = Path(f"src/main/resources/i18n/messages{suffix}.properties")
    title = next(line.split("=", 1)[1] for line in bundle.read_text(encoding="utf-8").splitlines()
                 if line.startswith("app.title="))
    args = ["./mvnw", "-B", "-P" + mode, f"-Dserver.language={language}",
            f"-Dsmtp.port={smtp_port}", f"-Dpop3.port={pop_port}",
            f"-Dmail.dir={mail_dir}"]
    with log_path.open("wb") as log:
        maven = subprocess.Popen(args, stdout=log, stderr=subprocess.STDOUT,
                                 start_new_session=True)
        pid = None
        try:
            def ready():
                output = log_path.read_text(encoding="utf-8", errors="replace")
                if maven.poll() is not None:
                    raise AssertionError(f"Maven exited early: {maven.returncode}")
                return (f"SMTP server started on port {smtp_port}" in output
                        and f"POP3 server started on port {pop_port}" in output
                        and (mode == "console" or f"Desktop window opened: {title}" in output))

            wait_for(ready, "server startup", timeout=180)
            pid = wait_for(lambda: server_pid(mail_dir), "server JVM")
            if mode == "console":
                assert "Desktop window opened:" not in log_path.read_text(encoding="utf-8")
            for encoding in ENCODINGS:
                round_trip(mail_dir, smtp_port, pop_port, encoding)
            # Interrupt Maven alone, exercising the parent-exit handling from PR #10.
            maven.send_signal(signal.SIGINT)
            maven.wait(timeout=30)
            wait_for(lambda: not process_alive(pid), "server JVM exit")
            wait_for(lambda: not listening(smtp_port) and not listening(pop_port),
                     "both ports released")
            print(f"{mode}/{language}: all four encodings passed; ports released", flush=True)
        except BaseException:
            print(log_path.read_text(encoding="utf-8", errors="replace"), flush=True)
            raise
        finally:
            # Kill only this launch's process group if an assertion failed.
            try:
                os.killpg(maven.pid, signal.SIGKILL)
            except ProcessLookupError:
                pass
            maven.wait(timeout=10)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("mode", choices=["gui", "console"])
    mode = parser.parse_args().mode
    ports = available_ports()
    with tempfile.TemporaryDirectory(prefix="test-mail-server-") as temp:
        for language in ("en", "vi", "ru"):
            exercise(mode, language, ports, Path(temp).resolve())


if __name__ == "__main__":
    main()
