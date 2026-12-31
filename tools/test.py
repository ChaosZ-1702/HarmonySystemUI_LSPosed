"""Run deterministic Java scenarios and handoff checks. Requires JDK 17, no network/device/SDK."""
from build import ROOT, WORK, java_home, compile_java, exe, run
import shutil
import uuid
import sys

CORE = ROOT / 'app/src/main/java/io/github/chaosz/harmonysystemui/core'
TESTS = ROOT / 'tests'
if __name__ == '__main__':
    staging = WORK / 'tests' / uuid.uuid4().hex
    staging.mkdir(parents=True)
    try:
        run(sys.executable, TESTS / 'test_delivery.py')
        classes = staging / 'classes'
        compile_java(staging, [*CORE.glob('*.java'), *TESTS.glob('*.java')], [], classes)
        for test in sorted(TESTS.glob('*Test.java')):
            run(exe(java_home(), 'java'), '-ea', '-cp', classes, test.stem)
    finally:
        if staging.resolve().parent == (ROOT / 'work/tests').resolve() and not staging.is_symlink():
            shutil.rmtree(staging)
