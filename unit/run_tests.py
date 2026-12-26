"""OEMUnlocker — (c) Realslow.7 — 7.wolslaeR

PC tests (core.Json, core.Conf, pages.Model, the street filter): compiles the sources + stubs + test with the
JBR javac and runs every *Test class in test/ on the PC JVM. Nothing here ships.

  py -3 run_tests.py
"""
import os, shutil, subprocess, sys, tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
from build_jar import JBR, java_files, src_roots, stub_files  # noqa: E402


def main():
    tmp = tempfile.mkdtemp(prefix='oemu_test_')
    try:
        ext = '.exe' if os.name == 'nt' else ''
        javac, java = os.path.join(JBR, 'javac' + ext), os.path.join(JBR, 'java' + ext)
        opts = ['-nowarn', '-encoding', 'UTF-8', '--release', '8', '-d', tmp]
        sources = [f for root in src_roots() for f in java_files(root)]
        subprocess.run([javac] + opts + sources + stub_files() + java_files(os.path.join(HERE, 'test')), check=True)
        bad = 0
        for f in java_files(os.path.join(HERE, 'test')):
            cls = os.path.splitext(os.path.basename(f))[0]
            if cls.endswith('Test'):
                bad |= subprocess.run([java, '-cp', tmp, cls]).returncode
        sys.exit(bad)
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


if __name__ == '__main__':
    main()
