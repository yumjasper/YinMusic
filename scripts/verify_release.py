#!/usr/bin/env python3
"""Verify a signed official YinMusic release against repo version.properties."""
import argparse
import hashlib
import os
from pathlib import Path
import re
import struct
import subprocess
import zipfile

SIGNER = "92692c6da45e1a38f3c4c53c104303391803539a11b60e55be6139ec74320694"
PACKAGE = "com.ttmusic.app.yin"
ABI = "arm64-v8a"

def command(tool, *args):
    return subprocess.check_output([str(tool), *map(str, args)], text=True, stderr=subprocess.STDOUT)

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("--sdk", type=Path, default=os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT"))
    parser.add_argument("--sha256")
    args = parser.parse_args()
    if not args.sdk:
        parser.error("Set ANDROID_HOME or pass --sdk")
    root = Path(__file__).resolve().parents[1]
    version = dict(line.split("=",1) for line in (root/"version.properties").read_text().splitlines() if "=" in line)
    bt = Path(args.sdk)/"build-tools/36.0.0"
    win = os.name == "nt"
    apk = args.apk
    expected_name = f"YinMusic-{version['versionName']}-code{version['versionCode']}-formal-{ABI}.apk"
    if apk.name != expected_name:
        raise ValueError("Unexpected release filename")
    digest = hashlib.sha256(apk.read_bytes()).hexdigest()
    if args.sha256 and digest != args.sha256.lower():
        raise ValueError("SHA-256 mismatch")
    badging = command(bt/("aapt.exe" if win else "aapt"), "dump", "badging", apk)
    pattern = rf"package: name='{re.escape(PACKAGE)}' versionCode='{version['versionCode']}' versionName='{re.escape(version['versionName'])}'"
    if not re.search(pattern, badging):
        raise ValueError("Android package/version mismatch")
    if not re.search(r"^native-code: 'arm64-v8a'\s*$", badging, re.MULTILINE):
        raise ValueError("Release must contain ARM64-only native libraries")
    # Windows .bat must be invoked through the shell explicitly using a fixed known path.
    signer = bt/("apksigner.bat" if win else "apksigner")
    sig = command(signer, "verify", "--print-certs", apk)
    certs = re.findall(r"certificate SHA-256 digest: ([0-9a-fA-F]+)", sig)
    if [v.lower() for v in certs] != [SIGNER]:
        raise ValueError("Official signing certificate mismatch")
    command(bt/("zipalign.exe" if win else "zipalign"), "-c", "-P", "16", "4", apk)
    with zipfile.ZipFile(apk) as z:
        libs = [entry for entry in z.namelist() if entry.startswith("lib/") and entry.endswith(".so")]
        if not libs or any(not entry.startswith("lib/arm64-v8a/") for entry in libs):
            raise ValueError("Unexpected native library ABI")
        for entry in libs:
            elf = z.read(entry)
            if elf[:6] != b"\x7fELF\x02\x01":
                raise ValueError(f"Not ELF64 {entry}")
            off = struct.unpack_from("<Q", elf, 32)[0]
            size, count = struct.unpack_from("<HH", elf, 54)
            alignments = []
            for i in range(count):
                typ, _, offset, vaddr, _, _, _, align = struct.unpack_from("<IIQQQQQQ", elf, off+i*size)
                if typ == 1:
                    if align < 16384 or (offset-vaddr) % 16384:
                        raise ValueError(f"ELF LOAD 16KB alignment failure: {entry}")
                    alignments.append(align)
            if not alignments:
                raise ValueError(f"Missing ELF LOAD segment {entry}")
    print(f"PASS: {apk.name}, {apk.stat().st_size} bytes, signer {SIGNER}, ARM64, ZIP/ELF 16KB")
    print(f"{digest}  {apk.name}")

if __name__ == "__main__":
    main()
