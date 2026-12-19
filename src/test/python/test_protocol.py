"""Exercise the packaged server with standard-library mail clients."""
from contextlib import closing
import poplib
import smtplib
import socket
import subprocess
import tempfile
import time
import unittest
from pathlib import Path


class ProtocolTest(unittest.TestCase):
    def test_preserve_case(self):
        target = Path(__file__).resolve().parents[3] / "target"
        jar, = (p for p in target.glob("test-mail-server-*.jar") if not p.name.endswith("-shaded.jar"))
        with socket.socket() as first, socket.socket() as second:
            first.bind(("127.0.0.1", 0))
            second.bind(("127.0.0.1", 0))
            smtp, pop = first.getsockname()[1], second.getsockname()[1]

        with tempfile.TemporaryDirectory() as mailbox:
            server = subprocess.Popen([
                "java", "-jar", str(jar), "-c", "-s", str(smtp),
                "-p", str(pop), "-m", mailbox,
            ])
            try:
                deadline = time.monotonic() + 15
                while True:
                    try:
                        with closing(poplib.POP3("127.0.0.1", pop, timeout=2)) as probe:
                            probe.quit()
                            break
                    except OSError:
                        if server.poll() is not None or time.monotonic() > deadline:
                            raise
                        time.sleep(0.1)
                user = "MixedCase@example.com"
                with smtplib.SMTP("127.0.0.1", smtp, timeout=5) as client:
                    self.assertEqual(client.docmd("nOoP")[0], 250)
                    client.sendmail("Sender@example.com", user,
                                    "Subject: MiXeD\r\n\r\nqUiT\r\n")
                self.assertIn(user, [p.name for p in Path(mailbox).iterdir()])
                with closing(poplib.POP3("127.0.0.1", pop, timeout=5)) as inbox:
                    inbox._shortcmd("uSeR " + user)
                    inbox._shortcmd("pass Test")
                    self.assertEqual(inbox.stat()[0], 1)
                    lines = inbox.retr(1)[1]
                    self.assertIn(b"Subject: MiXeD", lines)
                    self.assertIn(b"qUiT", lines)
                    inbox.quit()
            finally:
                server.terminate()
                server.wait(timeout=10)


if __name__ == "__main__":
    unittest.main()
