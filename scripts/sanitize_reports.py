"""Create the only uploadable CI directory. Never log source names or report contents."""
from collections import Counter
from html import unescape
import json
from pathlib import Path
import re
import sys

MODULES = ("app", "core/model", "core/domain", "engine/bookkeeping", "engine/memory")
OUTPUT = Path("sanitized-reports")
MASK = "[REDACTED]"
HOME = re.compile(r"""(?i)(?:[a-z]:[\\/]+users|/(?:users|home))[\\/]+[^\\/<>"'\r\n]+""")
TOKEN = re.compile(
    r"(?i)\b(?:basic|bearer)\s+[a-z0-9._~+/=-]+"
    r"|(?<![a-z0-9])(?:gh[pousr]_|github_pat_|sk-)[a-z0-9._-]+"
    r"|\b(?:AKIA|ASIA)[A-Z0-9]{16}|\bAIza[\w-]{35}|\bxox[baprs]-[\w-]{15,}"
    r"|\beyJ[\w-]{10,}\.[\w-]{8,}\.[\w-]{8,}"
)
FIELD = (r"(?:api[ _-]?key|(?:access|auth|refresh)[_-]?token|token|"
         r"(?:client[_-]?)?secret|password|passwd|passphrase|authorization|"
         r"口令|密码|密碼|密钥|密鑰)")
HOSTNAME = re.compile(r"""(?i)(hostname\s*=\s*["'])[^"']*(["'])""")
HOSTNAME_RAW = re.compile(r"""(?i)hostname\s*=\s*["'](?!\[REDACTED\])""")
# Match the original delimiters so XML attributes stay quoted. An ampersand in
# an unquoted password (including &amp;) is part of the value, not a separator.
QUOTE = r"""\\*(?:["']|&(?:amp;)*(?:quot|apos|#0*(?:34|39)|#x0*(?:22|27));)"""
ASSIGNMENT = re.compile(
    rf"(?i)(?P<key>{FIELD}(?:{QUOTE})?(?:\s+value)?\s*[:=]\s*)"
    rf"(?:(?P<quote>{QUOTE})[^\r\n]*?(?<!\\)(?P=quote)|"
    rf"""(?!{QUOTE})(?:basic\s+|bearer\s+)?[^\s"'<>,}}]+)"""
)
# Independent check on decoded output. Unknown quoting or an incomplete match
# must block upload rather than silently copying a remaining value.
RESIDUE = re.compile(
    rf"""(?i){FIELD}["']?(?:\s+value)?\s*[:=]\s*["']?(?!\[REDACTED\](?:$|[\s"'<>;,}}\]]))[^\s"'<>;,}}]"""
)


def redact(text):
    def mask(match):
        quote = match["quote"] or ""
        return match["key"] + quote + MASK + quote

    text = ASSIGNMENT.sub(mask, text)
    text = HOSTNAME.sub(lambda m: m.group(1) + MASK + m.group(2), text)
    return TOKEN.sub(MASK, HOME.sub("[LOCAL_PATH_REDACTED]", text))


def check_output(path):
    text = read_text(path)
    for _ in range(5):
        decoded = re.sub(r"""\\+(?=["'])""", "", unescape(text))
        if decoded == text:
            break
        text = decoded
    else:
        raise ValueError()
    if HOME.search(text) or TOKEN.search(text) or RESIDUE.search(text) or HOSTNAME_RAW.search(text):
        raise ValueError()


def read_text(path):
    if any(p.is_symlink() or p.is_junction() for p in (path, *path.parents)):
        raise ValueError()
    text = path.read_bytes().decode("utf-8")
    if "\0" in text:
        raise ValueError()
    return text


def main():
    OUTPUT.mkdir()  # Reject a pre-existing directory, even if the build failed.
    counts = Counter()
    sources = [(m, Path(m, "build/test-results").rglob("*")) for m in MODULES]
    sources.append(("lint", Path("app/build/reports").glob("lint-results-debug.*")))
    for group, files in sources:
        for path in files:
            suffix = path.suffix.lower()
            if suffix not in (".xml", ".txt", ".html") or not path.is_file():
                continue
            text = redact(read_text(path))
            counts[group] += 1
            target = OUTPUT / group / f"{counts[group]}{suffix}"
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_bytes(text.encode("utf-8"))
    (OUTPUT / "manifest.json").write_text(json.dumps(counts), encoding="utf-8")
    for path in OUTPUT.rglob("*"):
        if path.is_file():
            check_output(path)


if __name__ == "__main__":
    try:
        main()
    except Exception:
        sys.exit("Report sanitization or residual scan failed. Artifact upload blocked.")
