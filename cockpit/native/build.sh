#!/bin/sh
# OEMUnlocker — (c) Realslow.7 — 7.wolslaeR
#
# Builds out/oemu-cluster (QNX 6.5, armle-v7) in the qnx65-armv7-toolchain Docker image
# (github.com/luka-dev/qnx65-armv7-toolchain, "./host-scripts/qnx-run.sh build 15" makes qnx65-armv7-toolchain:15).
# Run where Docker runs (Linux, WSL): sh build.sh
# Links against stubs/ (make_stubs.py), never the SDK's own libKD: that one is QNX's generic build (libKD.so.1, needs
# libiow), not the unit's NVIDIA one. The stubs carry the unit's SONAMEs, so the car loads its own libraries.
set -e
HERE=$(cd "$(dirname "$0")" && pwd)
IMAGE=${QNX_IMAGE:-qnx65-armv7-toolchain:15}
CC=arm-unknown-nto-qnx6.5.0eabi-gcc
mkdir -p "$HERE/out"
docker run --rm -v "$HERE":/src -w /src "$IMAGE" sh -c "
  set -e
  T=\$(mktemp -d)
  for L in KD EGL GLESv2; do $CC -shared -fPIC -w -nostdlib -Wl,-soname,lib\$L.so stubs/lib\$L.c -o \$T/lib\$L.so; done
  $CC -O2 -Wall -Wextra -o out/oemu-cluster oemu-cluster.c \$T/libKD.so \$T/libEGL.so \$T/libGLESv2.so
  arm-unknown-nto-qnx6.5.0eabi-readelf -d out/oemu-cluster | grep NEEDED"
ls -l "$HERE/out/oemu-cluster"
