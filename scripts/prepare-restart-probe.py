#!/usr/bin/env python3
"""Stage a synthetic TRS GameTest player file for the opt-in restart test."""
import gzip
import shutil
from pathlib import Path

run = Path(__file__).resolve().parents[1] / "run-gametest"
matches = []
for file in (run / "world" / "playerdata").glob("*.dat"):
    if b"test_marker" in gzip.decompress(file.read_bytes()):
        matches.append(file)
if not matches:
    raise SystemExit("Run the five ordinary Forge GameTests successfully first.")
source = max(matches, key=lambda p: p.stat().st_mtime_ns)
shutil.copyfile(source, run / "restart-fixture.dat")
print("Staged the synthetic playerdata fixture for -PtrsRestartProbe.")
