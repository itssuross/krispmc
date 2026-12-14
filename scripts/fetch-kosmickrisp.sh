#!/usr/bin/env bash
set -euo pipefail

OUT_ROOT="${1:-core/build/krispmc-natives}"
OUT_DIR="${OUT_ROOT}/natives/macos-arm64"
MANIFEST="${OUT_DIR}/manifest.sha256"

if [[ -f "${MANIFEST}" ]] && (cd "${OUT_DIR}" && shasum -a 256 -c manifest.sha256 >/dev/null 2>&1); then
    echo "KosmicKrisp natives already present and verified in ${OUT_DIR}; skipping download."
    exit 0
fi

TMPD="$(mktemp -d)"
trap 'rm -rf "${TMPD}"' EXIT

SDK_VERSION="$(curl -fsSL https://vulkan.lunarg.com/sdk/latest/mac.txt | tr -d '[:space:]')"
if [[ -z "${SDK_VERSION}" ]]; then
    echo "ERROR: Failed to resolve latest LunarG macOS Vulkan SDK version." >&2
    exit 1
fi

SDK_URL="https://sdk.lunarg.com/sdk/download/${SDK_VERSION}/mac/vulkansdk-macos-${SDK_VERSION}.zip"
echo "Fetching LunarG macOS Vulkan SDK ${SDK_VERSION} from ${SDK_URL}..."
curl -fsSL -o "${TMPD}/sdk.zip" "${SDK_URL}"

unzip -q "${TMPD}/sdk.zip" -d "${TMPD}/installer"
INSTALLER_BIN="$(find "${TMPD}/installer" -maxdepth 4 -type f -path "*/Contents/MacOS/vulkansdk-macOS-*" | head -n 1)"
if [[ -z "${INSTALLER_BIN}" ]]; then
    echo "ERROR: LunarG installer binary not found in ${TMPD}/installer" >&2
    exit 1
fi

echo "Extracting SDK ${SDK_VERSION} headlessly..."
"${INSTALLER_BIN}" --root "${TMPD}/sdk" --accept-licenses --default-answer --confirm-command install >/dev/null

SRC_VULKAN="$(find "${TMPD}/sdk" \( -type f -o -type l \) -name "libvulkan.1.dylib" | head -n 1)"
SRC_KOSMIC="$(find "${TMPD}/sdk" \( -type f -o -type l \) -name "libvulkan_kosmickrisp.dylib" | head -n 1)"
SRC_ICD="$(find "${TMPD}/sdk" \( -type f -o -type l \) -name "libkosmickrisp_icd.json" | head -n 1)"

if [[ -z "${SRC_VULKAN}" || -z "${SRC_KOSMIC}" || -z "${SRC_ICD}" ]]; then
    echo "ERROR: Required files missing in extracted SDK ${SDK_VERSION}:" >&2
    echo "  libvulkan.1.dylib=${SRC_VULKAN:-MISSING}" >&2
    echo "  libvulkan_kosmickrisp.dylib=${SRC_KOSMIC:-MISSING}" >&2
    echo "  libkosmickrisp_icd.json=${SRC_ICD:-MISSING}" >&2
    exit 1
fi

REAL_VULKAN="$(realpath "${SRC_VULKAN}")"
REAL_KOSMIC="$(realpath "${SRC_KOSMIC}")"
REAL_ICD="$(realpath "${SRC_ICD}")"

mkdir -p "${OUT_DIR}"
cp -f "${REAL_VULKAN}" "${OUT_DIR}/libvulkan.1.dylib"
cp -f "${REAL_KOSMIC}" "${OUT_DIR}/libvulkan_kosmickrisp.dylib"
cp -f "${REAL_ICD}" "${OUT_DIR}/libkosmickrisp_icd.json"
chmod 755 "${OUT_DIR}/libvulkan.1.dylib" "${OUT_DIR}/libvulkan_kosmickrisp.dylib"
chmod 644 "${OUT_DIR}/libkosmickrisp_icd.json"

for dylib in "${OUT_DIR}/libvulkan.1.dylib" "${OUT_DIR}/libvulkan_kosmickrisp.dylib"; do
    ARCH_INFO="$(file "${dylib}")"
    if [[ "${ARCH_INFO}" != *"arm64"* ]]; then
        echo "ERROR: ${dylib} is not arm64: ${ARCH_INFO}" >&2
        exit 1
    fi
    codesign -v "${dylib}"
done

cat > "${OUT_DIR}/THIRD_PARTY_NOTICES.md" <<EOF
# Third-Party Notices

Bundled macOS \`arm64\` binaries extracted from LunarG Vulkan SDK ${SDK_VERSION}.

## Mesa KosmicKrisp (\`libvulkan_kosmickrisp.dylib\`, \`libkosmickrisp_icd.json\`)
- License: MIT License
- Copyright (c) Mesa 3D Graphics Library Contributors

## Khronos Vulkan Loader (\`libvulkan.1.dylib\`)
- License: Apache License 2.0
- Copyright (c) The Khronos Group Inc.
EOF

(
    cd "${OUT_DIR}"
    shasum -a 256 \
        libvulkan.1.dylib \
        libvulkan_kosmickrisp.dylib \
        libkosmickrisp_icd.json \
        THIRD_PARTY_NOTICES.md > manifest.sha256
)

echo "KosmicKrisp natives (${SDK_VERSION}) ready in ${OUT_DIR}."
