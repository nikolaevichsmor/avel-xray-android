#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
OUT_DIR="${ROOT_DIR}/app/libs"
HOST_XRAY_OUT="${1:-${ROOT_DIR}/.tmp_build/xray-host}"
WORK_DIR="$(mktemp -d)"
trap 'rm -rf "${WORK_DIR}"' EXIT

ALX_REPO="https://github.com/2dust/AndroidLibXrayLite.git"
ALX_TAG="v26.12.11"
ALX_COMMIT="2588aa7d8eb8879a05ba98f263d13faf4facdaf1"

if [[ -z "${ANDROID_NDK_HOME:-}" || ! -d "${ANDROID_NDK_HOME}" ]]; then
  echo "ERROR: ANDROID_NDK_HOME is not set or missing" >&2
  exit 1
fi

READELF="$(find "${ANDROID_NDK_HOME}/toolchains/llvm/prebuilt" -name llvm-readelf | head -n 1)"
if [[ -z "${READELF}" ]]; then
  echo "ERROR: llvm-readelf not found in ANDROID_NDK_HOME" >&2
  exit 1
fi

mkdir -p "${OUT_DIR}" "$(dirname "${HOST_XRAY_OUT}")"

echo "==> Cloning AndroidLibXrayLite ${ALX_TAG}"
git clone --depth 1 --branch "${ALX_TAG}" "${ALX_REPO}" "${WORK_DIR}/alx"
ACTUAL_COMMIT="$(git -C "${WORK_DIR}/alx" rev-parse HEAD)"
if [[ "${ACTUAL_COMMIT}" != "${ALX_COMMIT}" ]]; then
  echo "ERROR: Unexpected AndroidLibXrayLite commit: got ${ACTUAL_COMMIT}, expected ${ALX_COMMIT}" >&2
  exit 1
fi

cd "${WORK_DIR}/alx"
echo "==> Go version and pinned xray-core module:"
go version
go list -m github.com/xtls/xray-core

echo "==> Installing gomobile matching go.mod"
MOB_VER="$(go list -m -f '{{.Version}}' golang.org/x/mobile)"
go install "golang.org/x/mobile/cmd/gomobile@${MOB_VER}"
go install "golang.org/x/mobile/cmd/gobind@${MOB_VER}"
export PATH="$(go env GOPATH)/bin:${PATH}"
gomobile init

echo "==> Building libv2ray.aar with -tags http2legacy (fix for XTLS/Xray-core#6797)"
export CGO_LDFLAGS="-Wl,-z,max-page-size=16384 -Wl,-z,common-page-size=16384"
gomobile bind -v \
  -androidapi 24 \
  -target=android/arm64,android/arm \
  -tags http2legacy \
  -trimpath \
  -ldflags='-s -w -buildid= -checklinkname=0' \
  -o "${OUT_DIR}/libv2ray.aar" \
  ./

echo "==> Verifying 16 KB ELF LOAD alignment inside libv2ray.aar"
mkdir -p "${WORK_DIR}/aar_check"
unzip -q "${OUT_DIR}/libv2ray.aar" "jni/*.so" -d "${WORK_DIR}/aar_check"
python3 - "${READELF}" "${WORK_DIR}/aar_check" <<'PY'
import glob, os, re, subprocess, sys
readelf, root = sys.argv[1], sys.argv[2]
sos = sorted(glob.glob(os.path.join(root, "**", "*.so"), recursive=True))
if not sos:
    sys.exit("ERROR: No .so files found inside libv2ray.aar")
for so in sos:
    out = subprocess.check_output([readelf, "-lW", so], text=True)
    loads = [line for line in out.splitlines() if line.strip().startswith("LOAD")]
    if not loads:
        sys.exit(f"ERROR: No PT_LOAD segments in {so}")
    for line in loads:
        m = re.search(r"0x([0-9a-fA-F]+)\s*$", line)
        if not m:
            sys.exit(f"ERROR: Cannot parse align in {so}: {line}")
        align = int(m.group(1), 16)
        if align < 16384:
            sys.exit(f"ERROR: {so} has PT_LOAD align 0x{align:x} (< 0x4000 / 16KB)")
    print(f"OK 16KB aligned: {os.path.relpath(so, root)} ({len(loads)} LOAD segments)")
PY

echo "==> Building host xray binary with -tags http2legacy for #6797 regression test"
unset CGO_LDFLAGS
CGO_ENABLED=0 go build \
  -tags http2legacy \
  -trimpath \
  -ldflags='-s -w -buildid=' \
  -o "${HOST_XRAY_OUT}" \
  github.com/xtls/xray-core/main

echo "==> Built ${OUT_DIR}/libv2ray.aar ($(du -h "${OUT_DIR}/libv2ray.aar" | cut -f1))"
echo "==> Built ${HOST_XRAY_OUT} ($("${HOST_XRAY_OUT}" version | head -n 1))"
