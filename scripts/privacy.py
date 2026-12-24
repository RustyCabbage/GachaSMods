"""Finds personal details in tracked files, new commits and, with --text FILE, a PR body; --all reads every commit,
--commits SHA... reads those instead of HEAD (the pre-push hook).
Prints where and what kind, never the value. A line that is fine carries: privacy-ok"""
import os, re, subprocess, sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
BASE = "origin/main"
IMAGES = (".png", ".jpg", ".jpeg", ".gif", ".webp", ".bmp", ".heic", ".mp4", ".mov", ".pdf")
ALLOWED = set()  # images and PDFs meant to be public, metadata stripped
RULES = [
    ("session or project link", r"claude\.ai/(code|chat|share|project)/|Claude-Session:|\b(session|chan|cmsg)_0\w{18,}"),  # privacy-ok
    ("requested-by line", r"(?i)_?requested by \*\*"),  # privacy-ok
    ("personal path", r"(?<![A-Za-z])[A-Za-z]:(\\+|/)(?!Program|Windows)[A-Za-z]{2}|(?<![\w.])(?:(?:/mnt)?/[a-z])?/(home|Users)/(?!user\b|runner\b|claude\b)\w+"),
    ("time zone", r"\b(Africa|America|Asia|Atlantic|Australia|Europe|Indian|Pacific)/[A-Z][a-z]+"),
    ("email", r"[\w.+-]+@(?!users\.noreply\.github\.com|anthropic\.com|github\.com|example\.)[\w-]+\.[A-Za-z]{2,}\b"),
]

def git(*args):
    return subprocess.run(["git", *args], cwd=ROOT, capture_output=True, encoding="utf-8", errors="replace", check=True).stdout

def words():
    out = [os.environ.get(k, "") for k in ("COMPUTERNAME", "USERNAME")] if os.name == "nt" else []
    listed = ROOT / ".private-words"
    out += listed.read_text(encoding="utf-8").splitlines() if listed.is_file() else []
    return [w.strip() for w in out if len(w.strip()) >= 3]

def scan(where, text, names):
    out = []
    for n, line in enumerate(text.splitlines(), 1):
        if "privacy-ok" in line:
            continue
        out += [f"{where}:{n}: {what}" for what, rule in RULES if re.search(rule, line)]
        if any(re.search(rf"(?<!\w){re.escape(w)}(?!\w)", line, re.I) for w in names):
            out.append(f"{where}:{n}: a private word")
    return out

def main():
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    names, out = words(), []
    tips = sys.argv[sys.argv.index("--commits") + 1:] if "--commits" in sys.argv else ["HEAD"]
    for text, kind in [("D:" + "\\Work\\x", 1), ("/c/" + "Users/bob", 1), ("Europe" + "/Paris", 1), ("a@" + "mail.net", 1), ("noreply@anthropic.com", 0)]:
        if bool(scan("self-test", text, [])) != bool(kind):
            out.append("self-test failed: a rule is broken")
    if "--text" in sys.argv:
        out += scan("text", Path(sys.argv[sys.argv.index("--text") + 1]).read_text(encoding="utf-8"), names)
    for rel in filter(None, git("ls-files", "-z").split("\0")):
        out += scan("file name " + rel, rel, names)
        if rel.lower().endswith(IMAGES):
            out += [] if rel in ALLOWED else [f"{rel}: image or PDF not on the allowed list"]
        elif (ROOT / rel).is_file():
            out += scan(rel, (ROOT / rel).read_text(encoding="utf-8", errors="replace"), names)
    known = [] if "--all" in sys.argv or not git("branch", "-r", "--list", BASE).strip() else [f"^{BASE}"]
    for sha in git("rev-list", *(["--all"] if "--all" in sys.argv else tips), *known).split():
        mail_a, mail_c, body = git("show", "-s", "--format=%ae%x00%ce%x00%B", sha).split("\0", 2)
        at = f"commit {sha[:8]}"
        out += scan(at, body, names)
        out += scan(at + " diff", "\n".join(x for x in git("show", "--format=", sha).splitlines() if x.startswith("+")), names)
        added = git("show", "--no-renames", "--diff-filter=A", "--name-only", "--format=", sha).splitlines()
        out += [f"{at}: adds {p}" for p in added if p.lower().endswith(IMAGES) and p not in ALLOWED]
        if any("noreply" not in m for m in (mail_a, mail_c)):
            out.append(f"{at}: personal email as author or committer")
    print("\n".join(out) or "privacy: ok")
    return bool(out)

if __name__ == "__main__":
    sys.exit(main())
