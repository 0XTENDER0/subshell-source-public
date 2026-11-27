#!/usr/bin/env python3
"""SIGNPASS01 selftest: a wrong keystore or key password is named, never printed.

Uses a throwaway JKS made here with keytool; the release keystore is never read.
"""

from __future__ import annotations

import importlib.util
import secrets
from pathlib import Path
import subprocess
import sys
import tempfile

TOOL = Path(__file__).resolve().parent / "verify-auth05d2-release-signing.py"
spec = importlib.util.spec_from_file_location("auth05d2", TOOL)
verifier = importlib.util.module_from_spec(spec)
assert spec.loader is not None
spec.loader.exec_module(verifier)

# Made fresh per run, so no fixed secret-looking value sits in the source.
STORE = secrets.token_hex(16)
KEY = secrets.token_hex(16)


def expect(reason: str, command: list[str]) -> None:
    try:
        verifier.run(command)
    except verifier.SigningError as error:
        if str(error) != reason:
            sys.exit(f"FAIL=SIGNPASS01_{reason}_GOT_{error}")
        if STORE in str(error) or KEY in str(error):
            sys.exit("FAIL=SIGNPASS01_PASSWORD_IN_REASON")
        return
    sys.exit(f"FAIL=SIGNPASS01_{reason}_NOT_RAISED")


with tempfile.TemporaryDirectory(prefix="signpass01-") as name:
    root = Path(name)
    keystore = root / "throwaway.jks"
    subprocess.run(
        ["keytool", "-genkeypair", "-alias", "t", "-keyalg", "RSA", "-keysize", "2048",
         "-dname", "CN=selftest", "-validity", "1", "-storetype", "JKS",
         "-keystore", str(keystore), "-storepass", STORE, "-keypass", KEY],
        check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
    )
    good_store = root / "store.pass"
    good_store.write_text(STORE)
    bad = root / "bad.pass"
    bad.write_text(secrets.token_hex(16))
    base = ["keytool", "-keystore", str(keystore), "-storetype", "JKS", "-alias", "t"]
    expect("KEYSTORE_PASSWORD_REJECTED", base[:1] + ["-list"] + base[1:] + ["-storepass:file", str(bad)])
    expect(
        "KEY_PASSWORD_REJECTED",
        base[:1] + ["-certreq"] + base[1:]
        + ["-storepass:file", str(good_store), "-keypass:file", str(bad), "-file", str(root / "c.csr")],
    )
    expect("COMMAND_FAILED_KEYTOOL", ["keytool", "-list", "-keystore", str(root / "missing.jks"),
                                       "-storepass:file", str(good_store)])
print("RESULT=SIGNPASS01_SELFTEST_PASS")
