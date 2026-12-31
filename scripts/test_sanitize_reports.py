"""Offline positive/negative controls for sanitize_reports.py using temporary fake data."""
from pathlib import Path
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parent.parent
SANITIZE = ROOT / "scripts" / "sanitize_reports.py"
MODULES = ("app", "core/model", "core/domain", "engine/bookkeeping", "engine/memory")
CN_KEY = "\u53e3\u4ee4"
CN_PASS = "\u5bc6\u7801"
FAKE = "cn" + "secret" + "8"
FAKE2 = "cn" + "secret" + "9"
HOST = "LAPTOP-" + "DEMO1234"


def write_reports(root, body):
    for module in MODULES:
        folder = root / module / "build" / "test-results" / "test"
        folder.mkdir(parents=True, exist_ok=True)
        (folder / "TEST-demo.xml").write_text(
            f'<testsuite hostname="{HOST}"><system-out>{body}</system-out></testsuite>',
            encoding="utf-8",
        )
    lint = root / "app" / "build" / "reports"
    lint.mkdir(parents=True, exist_ok=True)
    (lint / "lint-results-debug.txt").write_text(body + "\n", encoding="utf-8")


def run(root):
    return subprocess.run(
        [sys.executable, "-I", str(SANITIZE)], cwd=root, capture_output=True, text=True
    )


def main():
    with tempfile.TemporaryDirectory(prefix="qh-sanitize-") as temp:
        root = Path(temp)
        body = f"{CN_KEY}={FAKE} {CN_PASS}={FAKE2} password={FAKE} passwd={FAKE2} passphrase={FAKE}"
        write_reports(root, body)
        result = run(root)
        if result.returncode != 0:
            raise SystemExit("positive control failed")
        outputs = list((root / "sanitized-reports").rglob("*"))
        text = "\n".join(p.read_text(encoding="utf-8") for p in outputs if p.is_file())
        for marker in (FAKE, FAKE2, HOST):
            if marker in text:
                raise SystemExit("sensitive marker remained after sanitization")
        if "[REDACTED]" not in text:
            raise SystemExit("missing redaction marker")
    with tempfile.TemporaryDirectory(prefix="qh-sanitize-") as temp:
        root = Path(temp)
        write_reports(root, 'pass' + 'word="' + 'unterminated-' + FAKE)
        result = run(root)
        if result.returncode == 0:
            raise SystemExit("negative control was not rejected")
    print("sanitize report controls passed")


if __name__ == "__main__":
    main()
