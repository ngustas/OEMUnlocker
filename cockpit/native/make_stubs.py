"""OEMUnlocker — (c) Realslow.7 — 7.wolslaeR

Link stubs for oemu-cluster: one C file per unit library (libKD, libEGL, libGLESv2) defining every symbol the library
exports, so the linker records the unit's own SONAMEs. The unit's copies come out of the IFS without section headers,
which GNU ld cannot read; the stubs are used at link time only and the real libraries load on the car.

    python make_stubs.py <folder with the unit's libKD.so, libEGL.so, libGLESv2.so>

Writes stubs/<lib>.c next to this file (names only, no code from the libraries).
"""
import os
import struct
import sys

LIBS = ("libKD.so", "libEGL.so", "libGLESv2.so")
PT_LOAD, PT_DYNAMIC = 1, 2
DT_HASH, DT_STRTAB, DT_SYMTAB = 4, 5, 6
STT_OBJECT, STT_FUNC = 1, 2


def exports(data):
    """-> sorted [(name, is_function)] of the defined global/weak functions and objects in an ARM32 ELF's .dynsym"""
    phoff = struct.unpack_from("<I", data, 0x1c)[0]
    phnum = struct.unpack_from("<H", data, 0x2c)[0]
    ph = [struct.unpack_from("<8I", data, phoff + i * 32) for i in range(phnum)]

    def off(va):
        return next(p[1] + va - p[2] for p in ph if p[0] == PT_LOAD and p[2] <= va < p[2] + p[4])

    dyn = {}
    for p in ph:
        if p[0] == PT_DYNAMIC:
            for j in range(p[4] // 8):
                tag, val = struct.unpack_from("<2I", data, p[1] + j * 8)
                dyn.setdefault(tag, val)
    nsym = struct.unpack_from("<I", data, off(dyn[DT_HASH]) + 4)[0]
    strtab, symtab = off(dyn[DT_STRTAB]), off(dyn[DT_SYMTAB])
    out = []
    for i in range(1, nsym):
        name, _, _, info, _, shndx = struct.unpack_from("<IIIBBH", data, symtab + i * 16)
        if shndx and info >> 4 in (1, 2) and info & 15 in (STT_OBJECT, STT_FUNC):
            end = data.index(b"\0", strtab + name)
            out.append((data[strtab + name:end].decode("ascii"), info & 15 == STT_FUNC))
    return sorted(out)


def main(src):
    here = os.path.join(os.path.dirname(os.path.abspath(__file__)), "stubs")
    os.makedirs(here, exist_ok=True)
    for lib in LIBS:
        with open(os.path.join(src, lib), "rb") as f:
            names = exports(f.read())
        with open(os.path.join(here, lib[:-3] + ".c"), "w", newline="\n") as f:
            f.write("/* link stub of the unit's %s: exported names only (make_stubs.py) */\n" % lib)
            f.writelines(("void %s(void) {}\n" if fn else "int %s;\n") % n for n, fn in names)
        print(lib, len(names), "symbols")


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    main(sys.argv[1])
