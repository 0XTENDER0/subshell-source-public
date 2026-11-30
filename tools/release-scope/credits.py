#!/usr/bin/env python3
"""CREDITS01_THANKS_COME_FROM_ONE_LIST_V1 (owner 2026-11-11, built 2026-11-21).

The people a release thanks live in one place: `credits` in
tools/release-scope/vNNN.json, next to `release`:

    "credits": [{"who": "Dr-Khal", "via": "github#308", "kind": "report"}]

who   GitHub handle, or a Reddit name without u/ (then "reddit": true and "consent": true)
via   "github#<issue or PR>" or a reddit.com permalink
kind  report | idea | fix
Never real names or e-mail. GitHub handles are credited by default ("consent": false opts out).

  credits.py check SPEC                validates the list (exit 1 with FAIL=...)
  credits.py render SPEC --app         the paragraph for the bundled changelog's notes (no @)
  credits.py render SPEC --github      the line for the GitHub release notes (@handle)
  credits.py draft --since-tag vX.Y.Z  closed issues since that tag by someone else than the
                                       owner, as a draft list for the owner to approve (gh, read-only)
"""

from __future__ import annotations

import json
import re
import subprocess
import sys
from pathlib import Path

OWNER = "brealorg"
KINDS = {"report": "reporting", "idea": "the idea for", "fix": "fixing"}
HANDLE = re.compile(r"^[A-Za-z0-9](?:[A-Za-z0-9-]{0,38})$")
REDDIT_NAME = re.compile(r"^[A-Za-z0-9_-]{3,20}$")
VIA = re.compile(r"^(github#[0-9]+|https://www\.reddit\.com/r/[A-Za-z0-9_]+/comments/[A-Za-z0-9_/]+)$")


def fail(reason: str) -> None:
    print(f"FAIL=CREDITS01_{reason}")
    sys.exit(1)


def credits_of(spec_path: str) -> list[dict]:
    spec = json.loads(Path(spec_path).read_text())
    credits = spec.get("credits", [])
    if not isinstance(credits, list):
        fail("NOT_A_LIST")
    return credits


def check(credits: list[dict]) -> list[dict]:
    shown = []
    for index, entry in enumerate(credits):
        if not isinstance(entry, dict):
            fail(f"ENTRY_{index}_NOT_AN_OBJECT")
        unknown = set(entry) - {"who", "via", "kind", "reddit", "consent", "what"}
        if unknown:
            fail(f"ENTRY_{index}_UNKNOWN_FIELD")
        who, via, kind = entry.get("who", ""), entry.get("via", ""), entry.get("kind", "")
        reddit = entry.get("reddit", False) is True
        if kind not in KINDS:
            fail(f"ENTRY_{index}_KIND")
        if not VIA.match(via):
            fail(f"ENTRY_{index}_VIA")
        what = entry.get("what", "")
        if what and (what != what.strip() or len(what) > 80):
            fail(f"ENTRY_{index}_WHAT")
        if reddit:
            if not REDDIT_NAME.match(who):
                fail(f"ENTRY_{index}_REDDIT_NAME")
            if entry.get("consent") is not True:
                fail(f"ENTRY_{index}_REDDIT_NAME_WITHOUT_CONSENT")
        else:
            if not HANDLE.match(who) or who.lower() == OWNER:
                fail(f"ENTRY_{index}_GITHUB_HANDLE")
            if entry.get("consent") is False:
                continue
        shown.append(entry)
    return shown


def phrase(entry: dict, github: bool) -> str:
    who = entry["who"]
    name = f"u/{who}" if entry.get("reddit") else (f"@{who}" if github else who)
    what = entry.get("what", "")
    return f"{name} for {KINDS[entry['kind']]}{(' ' + what) if what else ''}"


def render(credits: list[dict], github: bool) -> str:
    parts = [phrase(entry, github) for entry in check(credits)]
    if not parts:
        return ""
    joined = parts[0] if len(parts) == 1 else ", ".join(parts[:-1]) + " and " + parts[-1]
    return f"Thanks to {joined}."


def draft(since_tag: str) -> None:
    date = subprocess.run(
        ["git", "log", "-1", "--format=%cI", since_tag], check=True, text=True, capture_output=True
    ).stdout.strip()
    issues = json.loads(subprocess.run(
        ["gh", "issue", "list", "-R", f"{OWNER}/subshell", "--state", "closed", "--limit", "200",
         "--search", f"closed:>={date[:10]}", "--json", "number,title,author"],
        check=True, text=True, capture_output=True,
    ).stdout)
    proposal = [
        {"who": issue["author"]["login"], "via": f"github#{issue['number']}", "kind": "report",
         "what": ""}
        for issue in issues if issue["author"]["login"].lower() != OWNER
    ]
    print(json.dumps(proposal, indent=2))
    print("# A draft: pick kind and what with the owner; Reddit names need their consent.", file=sys.stderr)


def main(argv: list[str]) -> None:
    if len(argv) >= 2 and argv[0] == "check":
        check(credits_of(argv[1]))
        print("RESULT=CREDITS01_CHECK_PASS")
    elif len(argv) == 3 and argv[0] == "render" and argv[2] in ("--app", "--github"):
        print(render(credits_of(argv[1]), github=argv[2] == "--github"))
    elif len(argv) == 3 and argv[0] == "draft" and argv[1] == "--since-tag":
        draft(argv[2])
    else:
        print(__doc__)
        sys.exit(2)


if __name__ == "__main__":
    main(sys.argv[1:])
