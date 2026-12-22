#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
SCRIPT_PATH="${SCRIPT_DIR}/fetch-kosmickrisp.sh"
SDK_VERSION="${VULKAN_SDK_VERSION-$(awk -F= '$1 == "vulkan_sdk_version" { print substr($0, index($0, "=") + 1) }' "${SCRIPT_DIR}/../gradle.properties")}"
if [[ ! "${SDK_VERSION}" =~ ^[0-9]+\.[0-9]+\.[0-9]+\.[0-9]+$ ]]; then
    echo "ERROR: Vulkan SDK version must contain four dot-separated numbers." >&2
    exit 1
fi

CHECKSUMS="${SCRIPT_DIR}/vulkan-sdk-macos.sha256"
if ! EXPECTED_SHA256="$(awk -F= -v version="${SDK_VERSION}" '
    $1 == version {
        digest = substr($0, index($0, "=") + 1)
        matches++
    }
    END {
        if (matches != 1) exit 1
        print digest
    }
' "${CHECKSUMS}")" || [[ ! "${EXPECTED_SHA256}" =~ ^[0-9a-f]{64}$ ]]; then
    echo "ERROR: Expected exactly one valid SHA-256 for macOS Vulkan SDK ${SDK_VERSION} in ${CHECKSUMS}." >&2
    exit 1
fi

OUT_ROOT="${1:-core/build/krispmc-natives}"
OUT_ROOT="${OUT_ROOT%/}"
OUT_DIR="${OUT_ROOT}/natives/macos-arm64"
CACHE_METADATA="${OUT_ROOT}.sdk-cache"
NATIVE_FILES=(libvulkan.1.dylib libvulkan_kosmickrisp.dylib libkosmickrisp_icd.json THIRD_PARTY_NOTICES.md)

cache_metadata() {
    printf '%s\n' "${SDK_VERSION}" "${EXPECTED_SHA256}" &&
        shasum -a 256 < "${SCRIPT_PATH}" &&
        shasum -a 256 < "$1/manifest.sha256"
}

if [[ -f "${CACHE_METADATA}" && -f "${OUT_DIR}/manifest.sha256" ]] &&
    metadata="$(cache_metadata "${OUT_DIR}")" &&
    cmp -s "${CACHE_METADATA}" <(printf '%s\n' "${metadata}") &&
    actual_manifest="$(cd "${OUT_DIR}" && shasum -a 256 "${NATIVE_FILES[@]}" 2>/dev/null)" &&
    cmp -s "${OUT_DIR}/manifest.sha256" <(printf '%s\n' "${actual_manifest}"); then
    echo "KosmicKrisp natives (${SDK_VERSION}) already present and verified in ${OUT_DIR}; skipping download."
    exit 0
fi

TMPD="$(mktemp -d)"
STAGING=""
trap 'rm -rf "${TMPD}" "${STAGING}"' EXIT
trap 'exit 1' HUP INT TERM

SDK_URL="https://sdk.lunarg.com/sdk/download/${SDK_VERSION}/mac/vulkansdk-macos-${SDK_VERSION}.zip"
echo "Fetching LunarG macOS Vulkan SDK ${SDK_VERSION} from ${SDK_URL}..."
curl -fsSL -o "${TMPD}/sdk.zip" "${SDK_URL}"

if ! archive_checksum="$(shasum -a 256 < "${TMPD}/sdk.zip")"; then
    echo "ERROR: Could not hash the macOS Vulkan SDK ${SDK_VERSION} archive." >&2
    exit 1
fi
actual_sha256="${archive_checksum%% *}"
if [[ "${actual_sha256}" != "${EXPECTED_SHA256}" ]]; then
    echo "ERROR: SHA-256 mismatch for the macOS Vulkan SDK ${SDK_VERSION} archive." >&2
    echo "  Expected: ${EXPECTED_SHA256}" >&2
    echo "  Actual:   ${actual_sha256}" >&2
    exit 1
fi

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

OUT_PARENT="$(dirname "${OUT_ROOT}")"
mkdir -p "${OUT_PARENT}"
STAGING="$(mktemp -d "${OUT_PARENT}/.krispmc-natives.XXXXXX")"
cp -f "${REAL_VULKAN}" "${STAGING}/libvulkan.1.dylib"
cp -f "${REAL_KOSMIC}" "${STAGING}/libvulkan_kosmickrisp.dylib"
cp -f "${REAL_ICD}" "${STAGING}/libkosmickrisp_icd.json"
chmod 755 "${STAGING}/libvulkan.1.dylib" "${STAGING}/libvulkan_kosmickrisp.dylib"
chmod 644 "${STAGING}/libkosmickrisp_icd.json"

for dylib in "${STAGING}/libvulkan.1.dylib" "${STAGING}/libvulkan_kosmickrisp.dylib"; do
    ARCH_INFO="$(file "${dylib}")"
    if [[ "${ARCH_INFO}" != *"arm64"* ]]; then
        echo "ERROR: ${dylib} is not arm64: ${ARCH_INFO}" >&2
        exit 1
    fi
    codesign -v "${dylib}"
done

cat > "${STAGING}/THIRD_PARTY_NOTICES.md" <<EOF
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
    cd "${STAGING}"
    shasum -a 256 "${NATIVE_FILES[@]}" > manifest.sha256
)

cache_metadata "${STAGING}" > "${STAGING}/sdk-cache"
mkdir -p "${OUT_DIR}"
# Invalidate the old marker before publishing; publish the new marker last.
rm -f "${CACHE_METADATA}"
for native_file in "${NATIVE_FILES[@]}" manifest.sha256; do
    mv -f "${STAGING}/${native_file}" "${OUT_DIR}/${native_file}"
done
mv -f "${STAGING}/sdk-cache" "${CACHE_METADATA}"

echo "KosmicKrisp natives (${SDK_VERSION}) ready in ${OUT_DIR}."
