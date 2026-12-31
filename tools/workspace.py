"""Keep regenerated tables and disassembly outside the checked-in reports."""
import os
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
ORIGINAL = ROOT / "firmware/ohos"
if not (ORIGINAL / "system/app/SceneBoard/SceneBoard.hap").is_file():
    raise SystemExit("Run python tools/restore.py --side ohos first.")
for directory in ("reports", "extracted", "decompiled", "assets"):
    (ROOT / "work" / directory).mkdir(parents=True, exist_ok=True)
os.chdir(ROOT / "work")
