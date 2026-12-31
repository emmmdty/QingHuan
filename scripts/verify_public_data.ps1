# Scan actual index blobs by default. -Path scans an explicit directory, including ignored files.
[CmdletBinding()]
param([switch]$Strict, [string]$Path)

$ErrorActionPreference = 'Stop'
$mode = if ($PSBoundParameters.ContainsKey('Path')) { 'directory' } else { 'index' }
$root = if ($mode -eq 'directory') { $Path } else { (Get-Location).Path }
if ([string]::IsNullOrWhiteSpace($root)) { throw 'Missing scan root' }

# Python handles NUL-separated Git paths and binary blobs without PowerShell transcoding.
# Never run code from the index or the directory under inspection.
@'
from collections import Counter
from hashlib import sha256
import json
import importlib.util
from pathlib import Path
import os
import re
import subprocess
import sys

scripts, mode, target, strict = sys.argv[1:]
strict = strict == "True"
errors = Counter()
total = 0


def reject(rule, path):
    errors[rule] += 1
    safe = re.sub(r"[\x00-\x1f\x7f]", "?", path)
    if re.search(r"(?i)sk-|gh[pousr]_|github_pat_|@|[A-Za-z0-9_-]{36,}", safe):
        safe = "<redacted-path>"
    print(f"{rule} {safe}")


def git(*args):
    return subprocess.check_output(["git", *args], cwd=target, stderr=subprocess.DEVNULL)


def staged():
    entries = []
    for record in git("ls-files", "--stage", "--full-name", "-z", ":/").split(b"\0"):
        if not record:
            continue
        header, path = record.split(b"\t", 1)
        kind, oid, stage = header.split()
        name = path.decode("utf-8", errors="replace")
        if stage != b"0" or kind not in (b"100644", b"100755"):
            reject("index-entry", name)
            continue
        entries.append((name, oid))
    with subprocess.Popen(["git", "cat-file", "--batch"], cwd=target, stdin=subprocess.PIPE,
                          stdout=subprocess.PIPE, stderr=subprocess.DEVNULL) as proc:
        for name, oid in entries:
            proc.stdin.write(oid + b"\n")
            proc.stdin.flush()
            actual, kind, size = proc.stdout.readline().split()
            if actual != oid or kind != b"blob":
                raise ValueError()
            data = proc.stdout.read(int(size))
            if proc.stdout.read(1) != b"\n":
                raise ValueError()
            yield name, data
        proc.stdin.close()
        if proc.wait():
            raise ValueError()


def directory(folder, prefix=""):
    if folder.is_symlink() or getattr(folder, "is_junction", lambda: False)():
        reject("link", prefix or ".")
        return
    for entry in folder.iterdir():
        name = prefix + entry.name
        if entry.is_symlink() or getattr(entry, "is_junction", lambda: False)():
            reject("link", name)
        elif entry.is_dir():
            if entry.name != ".git":
                yield from directory(entry, name + "/")
        elif entry.is_file():
            yield name, entry.read_bytes()
        else:
            reject("special-file", name)


forbidden = re.compile(
    r"(?i)(?:^|/)(?:\.env(?!\.(?:sample|example)$)[^/]*|local\.properties|derive_real_bill_samples\.py)$"
    r"|(?:^|/)(?:(?:[^/]+[-_.])?sign(?:ing)?\.properties|[^/]*(?:key|secret|password|token|credential)[^/]*\.(?:json|properties|txt))$"
    r"|\.(?:jks|keystore|pem|p12|pfx|key|db(?:-.*)?|sqlite.*|wal|shm|tjbak|xls[xm]?|csv|ofx|qif|tar(?:\..*)?|tgz|zip|7z|apk|aab)$"
    r"|(?:^|/)(?:secrets?|credentials?|(?:device[-_])?snapshots?|device-smoke|external-model-eval|eval-reports|reports)/")
# Check short values and punctuation in configuration, without treating source references as secrets.
setting_file = re.compile(r"(?i)(?:^|/)\.env(?:\..*)?$|\.(?:json|jsonl|properties|ini|toml|ya?ml|conf|txt)(?:\.example|\.sample)?$")
credential_key = (
    r"""(?i)\b(?:\w+[_-])?(?:api[_-]?key|(?:access|auth)[_-]?token|(?:client[_-]?)?secret|"""
    r"""(?:key[_-]?|(?:key[_-]?)?store[_-]?)?password)\b["']?""")
settings_key = (
    r"""(?i)(?:\b(?:\w+[_-])?(?:api[_-]?key|(?:access|auth)[_-]?token|(?:client[_-]?)?secret|"""
    r"""(?:key[_-]?|(?:key[_-]?)?store[_-]?)?(?:password|passwd|passphrase))\b|"""
    r"""(?:口令|密码|密碼|密钥|密鑰))["']?""")
# Do not let an empty example assignment consume the next line. JSON values may wrap.
setting = re.compile(settings_key + r"""(?:[ \t]*=[ \t]*|\s*:\s*)(?:["'][ \t]*)?[^\s"',}\]]+""")
# Java properties also accepts horizontal whitespace in place of ':' or '='.
# Consume the entire separator before testing the value, never the next line.
properties_file = re.compile(r"(?i)\.properties(?:\.example|\.sample)?$")
property_line = re.compile(settings_key + r"(?=[ \t\f:=]|$)")


def has_sensitive_property(text):
    for line in re.split(r"\r\n?|\n", text):
        line = line.lstrip(" \t\f")
        if setting.search(line):
            return True
        key = property_line.match(line)
        if key:
            rest = line[key.end():].lstrip(" \t\f")
            if rest.startswith(("=", ":")):
                rest = rest[1:].lstrip(" \t\f")
            if rest:
                return True
    return False


rules = {
    "email": re.compile(r"(?<![\w.])[A-Za-z0-9_.+-]+@[A-Za-z0-9.-]+\.[a-zA-Z]{2,}\b"),
    "phone": re.compile(r"(?<![a-zA-Z0-9])1[3-9][0-9]{9}(?![a-zA-Z0-9])"),
    "home-path": re.compile(r"(?i)(?:[a-z]:[\\/]+users[\\/]+|/(?:home|Users)/)[^/\s\\]+[\\/]+"),
    "private-key": re.compile(r"-----BEGIN (?:[A-Z0-9-]+ )*PRIVATE KEY-----"),
    "token": re.compile(r"\b(?:sk-[A-Za-z0-9_-]{8,}|gh[pousr]_[A-Za-z0-9]{20,}|github_pat_[A-Za-z0-9_]{20,}"
                        r"|(?:AKIA|ASIA)[A-Z0-9]{16}|AIza[\w-]{35}|xox[baprs]-[\w-]{15,}"
                        r"|eyJ[\w-]{10,}\.[\w-]{8,}\.[\w-]{8,})"),
    "credential": re.compile(credential_key + r"""\s*[:=]\s*["']?([a-z0-9_./+=-]{12,})["']?(?=\s|[,;})]|$)"""),
    "bearer": re.compile(r"(?i)\bbearer\s+([a-z0-9_.+=/-]{16,})"),
    "source": re.compile(r"""(?i)["']?source(?:File|Sha256)["']?\s*[:=]\s*["'](?!synthetic:sample_rows\.json["'])[^"'\r\n]+["']|--x[l]sx\b"""),
}
# Literal loopback keys and the substring checked by the redaction test.
mock_keys = {"sk-" + value for value in (
    "boundary", "boundary-secret-987654321", "cap-test-key", "eval-secret",
    "eval-secret-never-in-report-12345", "fake-secret", "fake-secret-123456",
    "harness-secret-never-in-body-98765", "synthetic-test", "test-delete-only")}
test_path = re.compile(r"^app/src/(?:androidTest|test)/java/com/tuanji/bookkeeping/"
                       r"(?:A10FakeServiceTest|A10AiRequestPolicyTest|AiLedgerHarnessEndToEndTest|"
                       r"ExternalModelEvalHarnessTest|V7LayoutTest)\.kt$")


def check():
    global total
    generator = Path(scripts) / "generate_synthetic_fixtures.py"
    spec = importlib.util.spec_from_file_location("fixtures", generator)
    fixtures = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(fixtures)
    expected = fixtures.generate()
    if strict and expected != fixtures.generate():
        reject("not-repeatable", "scripts/generate_synthetic_fixtures.py")
    manifest_path = fixtures.BILLS + "synthetic_manifest.json"
    manifest = json.loads(expected[manifest_path])
    digests = {name: sha256(data).hexdigest() for name, data in expected.items() if name != manifest_path}
    if manifest.get("sha256") != digests or len(digests) != 7:
        reject("invalid-manifest", manifest_path)
    actual = set()
    generator_seen = False
    # A standalone fixture directory can be scanned without the rest of the repository.
    by_basename = {Path(key).name: key for key in expected}
    partial = set()
    for name, data in (staged() if mode == "index" else directory(Path(target))):
        total += 1
        if forbidden.search(name):
            reject("private-path", name)
        if name == "scripts/generate_synthetic_fixtures.py":
            generator_seen = True
            if data.replace(b"\r\n", b"\n") != generator.read_bytes().replace(b"\r\n", b"\n"):
                reject("generator-mismatch", name)
        if name not in expected and Path(name).name in by_basename:
            canonical = by_basename[Path(name).name]
            if mode == "directory" and "/" not in name:
                partial.add(canonical)
            if data.replace(b"\r\n", b"\n") != expected[canonical]:
                reject("fixture-mismatch", name)
            elif canonical == fixtures.BILLS + "dataset_stats.json":
                continue
        if name in expected:
            actual.add(name)
            content = data if mode == "index" else data.replace(b"\r\n", b"\n")
            if content != expected[name]:
                reject("fixture-mismatch", name)
            # The canonical generated stats contain the only approved source digest.
            elif name == fixtures.BILLS + "dataset_stats.json":
                continue
        elif name.startswith((fixtures.BILLS, fixtures.ASSETS + "recent-")):
            reject("unknown-fixture", name)
        if data.startswith((b"\xff\xfe", b"\xfe\xff")):
            text = data.decode("utf-16", errors="replace")
        else:
            text = data.decode("utf-8", errors="replace")
        for rule, pattern in rules.items():
            if rule == "credential" and setting_file.search(name):
                sensitive = has_sensitive_property(text) if properties_file.search(name) else setting.search(text)
                if sensitive:
                    reject("sensitive-setting", name)
                continue
            for match in pattern.finditer(text):
                value = match.group(1) if match.lastindex else match.group()
                if rule == "email" and name.endswith(".kt") and value.startswith("this@"):
                    continue  # Kotlin receiver label
                # Bare identifiers in source are references, not embedded passwords.
                if rule == "credential" and name.endswith((".kt", ".jsx", ".html")) and (
                        not match.group().endswith(('"', "'")) and
                        re.fullmatch(r"[A-Za-z_]\w*(?:\.\w+)*", value)):
                    continue
                if test_path.fullmatch(name) and value in mock_keys:
                    continue
                reject(rule, name)
                break
    if not total:
        reject("empty-scan", ".")
    for prefix in (fixtures.BILLS, fixtures.ASSETS):
        if strict and any(path.startswith(prefix) for path in partial):
            for name in sorted(expected.keys() - partial):
                if name.startswith(prefix):
                    reject("fixture-missing", name)
    if actual or generator_seen or (strict and mode == "index"):
        for name in sorted(expected.keys() - actual):
            reject("fixture-missing", name)
        if strict and mode == "index" and not generator_seen:
            reject("generator-missing", "scripts/generate_synthetic_fixtures.py")


try:
    check()
except Exception:
    print("scan-error count=1")
    sys.exit(2)
print(f"files={total} violations={sum(errors.values())}")
sys.exit(1 if errors else 0)
'@ | python -I -B -X utf8 - $PSScriptRoot $mode $root $Strict.IsPresent
exit $LASTEXITCODE
