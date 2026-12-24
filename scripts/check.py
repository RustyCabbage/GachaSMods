"""Runs every check that needs no game files: python scripts/check.py

JSON and CSV files parse, versions agree on a release, CLAUDE.md stays small and names real files,
and no personal details are present. Compiling and in-game tests run separately, on a computer with the game.
"""
import csv, json, re, subprocess, sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
LIVE = ["gsmods.version", "data/config/settings.json", "data/config/greylistedHullmods.json",
        "src/data/GachaSMods_customWeights.json"]
# Broken on main before this check existed. Remove a line when its file is fixed.
KNOWN_BROKEN = {"src/data/GachaSMods_customWeights.json"}
CLAUDE_CAP = 6000


def git(*args):
    return subprocess.run(["git", *args], cwd=ROOT, capture_output=True, encoding="utf-8", errors="replace").stdout


# The released mod cuts each line of these at the first '#', even inside a string
ONLINE = LIVE[1:]
TOKEN = re.compile(r'"(?:[^"\\]|\\.)*"|#[^\n]*|[^"#]+|"', re.S)


def load(text):
    """Starsector's JSON: '#' comments and trailing commas are allowed."""
    parts = [t for t in TOKEN.findall(text) if not t.startswith("#")]
    bare = "".join(parts)
    out = [t if t.startswith('"') else re.sub(r",(\s*[}\]])", r"\1", t) for t in TOKEN.findall(bare)]
    return json.loads("".join(out), strict=False)


def read(rel):
    return (ROOT / rel).read_text(encoding="utf-8-sig")


def self_test():
    assert load('{"a": "x#y", # note\n "b": [1, 2, # note\n ],}') == {"a": "x#y", "b": [1, 2]}
    try:
        load('{"a": 1 "b": 2}')
    except ValueError:
        return []
    return ["self-test: a missing comma was accepted"]


def data_files():
    out = []
    for rel in filter(None, git("ls-files", "-z").split("\0")):
        if not (ROOT / rel).is_file():
            continue
        try:
            if rel.endswith((".json", ".version")):
                text = read(rel)
                if rel in ONLINE:
                    text = "\n".join(line.split("#")[0] for line in text.split("\n"))
                load(text)
            elif rel.endswith(".csv"):
                rows = [r for r in csv.reader(read(rel).splitlines(True), strict=True) if r]
                out += [f"{rel}: row {n} has {len(r)} columns, the header has {len(rows[0])}"
                        for n, r in enumerate(rows, 1) if len(r) != len(rows[0])]
            else:
                continue
        except (ValueError, csv.Error) as e:
            if rel in KNOWN_BROKEN:
                print(f"note: {rel} does not parse, a known problem ({e})")
            else:
                out.append(f"{rel}: {e}")
            continue
        if rel in KNOWN_BROKEN:
            out.append(f"{rel}: parses now, so take it off KNOWN_BROKEN in scripts/check.py")
    return out


def versions():
    """mod_info.json may run ahead of gsmods.version until the release that changes the latter."""
    changed = (git("diff", "--name-only", "-z", "origin/main...HEAD") + git("diff", "--name-only", "-z", "HEAD")).split("\0")
    for rel in LIVE:
        if rel in changed:
            print(f"note: {rel} is read live by players; the owner approves this change before it merges")
    try:
        info, online = load(read("mod_info.json")), load(read("gsmods.version"))
    except ValueError:
        return ["skipped: a version file does not parse"]
    want = ".".join(str(online["modVersion"][k]) for k in ("major", "minor", "patch"))
    problems = []
    if str(info["version"]) != want:
        problems.append(f"mod_info.json says {info['version']}, gsmods.version says {want}")
    if want not in online["directDownloadURL"]:
        problems.append(f"the download link in gsmods.version does not name {want}")
    if "gsmods.version" in changed:
        return problems
    for p in problems:
        print("note: " + p)
    return []


def docs():
    text = read("CLAUDE.md")
    size = len(text.encode())
    out = [f"CLAUDE.md is {size} bytes, over its cap of {CLAUDE_CAP}"] if size > CLAUDE_CAP else []
    for rel in re.findall(r"`([\w./-]+\.(?:md|py|json|version|jar))`", text):
        if not (ROOT / rel).exists():
            out.append(f"CLAUDE.md names {rel}, which does not exist")
    return out


def privacy():
    done = subprocess.run([sys.executable, "scripts/privacy.py"], cwd=ROOT, capture_output=True, encoding="utf-8", errors="replace")
    return [] if done.returncode == 0 else ["privacy: " + x for x in (done.stdout + done.stderr).splitlines()]


def main():
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    git("config", "core.hooksPath", ".githooks")
    failed = 0
    for step in (self_test, data_files, versions, docs, privacy):
        problems = step()
        failed += len(problems)
        print(f"{step.__name__}: {'ok' if not problems else 'FAILED'}")
        for p in problems:
            print("  " + p)
    return bool(failed)


if __name__ == "__main__":
    sys.exit(main())
