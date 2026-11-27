#!/usr/bin/env python3
"""CREDITS01 selftest: validation and the rendered thanks, no network."""

from __future__ import annotations

import json
from pathlib import Path
import subprocess
import sys
import tempfile

TOOL = Path(__file__).resolve().parent / "credits.py"


def run(spec: dict, *args: str) -> tuple[int, str]:
    with tempfile.TemporaryDirectory() as name:
        path = Path(name) / "v.json"
        path.write_text(json.dumps(spec))
        done = subprocess.run([sys.executable, "-I", str(TOOL), args[0], str(path), *args[1:]],
                              text=True, capture_output=True)
        return done.returncode, done.stdout.strip()


def expect(condition: bool, case: str) -> None:
    if not condition:
        sys.exit(f"FAIL=CREDITS01_SELFTEST_{case}")


three = {"credits": [
    {"who": "Dr-Khal", "via": "github#308", "kind": "report", "what": "the poll problem"},
    {"who": "Punk-Tum", "reddit": True, "consent": True,
     "via": "https://www.reddit.com/r/subshell/comments/abc123/x/", "kind": "report", "what": "the chat menu problem"},
    {"who": "vpsj", "reddit": True, "consent": True,
     "via": "https://www.reddit.com/r/subshell/comments/def456/y/", "kind": "idea", "what": "the mod queue card"},
]}
code, app = run(three, "render", "--app")
expect(code == 0 and app == "Thanks to Dr-Khal for reporting the poll problem, u/Punk-Tum for reporting the chat menu problem and u/vpsj for the idea for the mod queue card.", "APP_TEXT")
code, gh = run(three, "render", "--github")
expect(code == 0 and gh.startswith("Thanks to @Dr-Khal for reporting"), "GITHUB_TEXT")
code, out = run({"credits": [{"who": "someone", "reddit": True, "via": "https://www.reddit.com/r/subshell/comments/a/b/", "kind": "idea"}]}, "check")
expect(code == 1 and "WITHOUT_CONSENT" in out, "REDDIT_NEEDS_CONSENT")
code, out = run({"credits": [{"who": "brealorg", "via": "github#1", "kind": "report"}]}, "check")
expect(code == 1 and "GITHUB_HANDLE" in out, "OWNER_NOT_THANKED")
code, out = run({"credits": [{"who": "a", "via": "github#1", "kind": "report", "email": "x"}]}, "check")
expect(code == 1 and "UNKNOWN_FIELD" in out, "NO_EXTRA_FIELDS")
code, out = run({"credits": [{"who": "optout", "via": "github#2", "kind": "fix", "consent": False}]}, "render", "--app")
expect(code == 0 and out == "", "OPT_OUT_HIDDEN")
code, out = run({}, "render", "--app")
expect(code == 0 and out == "", "NO_CREDITS_NO_TEXT")
print("RESULT=CREDITS01_SELFTEST_PASS")
