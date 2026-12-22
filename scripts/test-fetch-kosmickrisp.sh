#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
TEST_ROOT="$(mktemp -d)"
trap 'rm -rf "${TEST_ROOT}"' EXIT
export DOWNLOAD_LOG="${TEST_ROOT}/downloads"
export REAL_MV="$(command -v mv)"
export PATH="${TEST_ROOT}/bin:${PATH}"
mkdir "${TEST_ROOT}/bin"
touch "${DOWNLOAD_LOG}"

cat > "${TEST_ROOT}/bin/curl" <<'MOCK'
#!/usr/bin/env bash
set -eu
[[ $# == 4 && "$1" == -fsSL && "$2" == -o ]]
printf '%s\n' "$4" >> "${DOWNLOAD_LOG}"
printf '%s\n' "$4" > "$3"
MOCK

cat > "${TEST_ROOT}/bin/unzip" <<'MOCK'
#!/usr/bin/env bash
set -eu
installer_dir="$4/Fake.app/Contents/MacOS"
mkdir -p "${installer_dir}"
cp "$2" "${installer_dir}/url"
cat > "${installer_dir}/vulkansdk-macOS-fixture" <<'INSTALLER'
#!/usr/bin/env bash
set -eu
[[ "$1" == --root ]]
mkdir -p "$2"
cp "$(dirname "$0")/url" "$2/libvulkan.1.dylib"
cp "$(dirname "$0")/url" "$2/libvulkan_kosmickrisp.dylib"
printf '{}\n' > "$2/libkosmickrisp_icd.json"
INSTALLER
chmod +x "${installer_dir}/vulkansdk-macOS-fixture"
MOCK

cat > "${TEST_ROOT}/bin/file" <<'MOCK'
#!/usr/bin/env bash
echo 'Mach-O 64-bit dynamically linked shared library arm64'
MOCK

cat > "${TEST_ROOT}/bin/codesign" <<'MOCK'
#!/usr/bin/env bash
[[ "${FAIL_SIGNATURE:-0}" == 0 ]]
MOCK

cat > "${TEST_ROOT}/bin/mv" <<'MOCK'
#!/usr/bin/env bash
set -eu
if [[ "${FAIL_PUBLISH:-0}" == 1 && "$3" == *.sdk-cache ]]; then
    exit 1
fi
exec "${REAL_MV}" "$@"
MOCK

chmod +x "${TEST_ROOT}/bin/"*

OUT_ROOT="${TEST_ROOT}/output"
OUT_DIR="${OUT_ROOT}/natives/macos-arm64"
METADATA="${OUT_ROOT}.sdk-cache"
PIN="$(sed -n 's/^vulkan_sdk_version=//p' "${SCRIPT_DIR}/../gradle.properties")"
OVERRIDE=9.8.7.6
OTHER_VERSION=9.8.7.5
cd "${TEST_ROOT}"
unset VULKAN_SDK_VERSION

fetch() {
    bash "${SCRIPT_DIR}/fetch-kosmickrisp.sh" "${OUT_ROOT}"
}

expect_failure() {
    if "$@"; then
        echo "Expected failure: $*" >&2
        exit 1
    fi
}

assert_downloads() {
    local count
    count="$(wc -l < "${DOWNLOAD_LOG}")"
    if [[ "${count}" -ne "$1" ]]; then
        echo "Expected $1 downloads; found ${count}." >&2
        cat "${DOWNLOAD_LOG}" >&2
        exit 1
    fi
}

assert_version() {
    local url="https://sdk.lunarg.com/sdk/download/$1/mac/vulkansdk-macos-$1.zip"
    test "$(tail -n 1 "${DOWNLOAD_LOG}")" = "${url}"
    test "$(cat "${OUT_DIR}/libvulkan.1.dylib")" = "${url}"
    test "$(cat "${OUT_DIR}/libvulkan_kosmickrisp.dylib")" = "${url}"
    test "$(head -n 1 "${METADATA}")" = "$1"
    (cd "${OUT_DIR}" && shasum -a 256 -c manifest.sha256 >/dev/null)
}

fetch
assert_downloads 1
assert_version "${PIN}"
fetch
assert_downloads 1

VULKAN_SDK_VERSION="${OVERRIDE}" fetch
assert_downloads 2
assert_version "${OVERRIDE}"
VULKAN_SDK_VERSION="${OVERRIDE}" fetch
assert_downloads 2

VULKAN_SDK_VERSION="" expect_failure fetch
VULKAN_SDK_VERSION="../../invalid" expect_failure fetch
assert_downloads 2

# A checksum-valid legacy output without SDK metadata must be fetched again.
rm "${METADATA}"
(cd "${OUT_DIR}" && shasum -a 256 -c manifest.sha256 >/dev/null)
VULKAN_SDK_VERSION="${OVERRIDE}" fetch
assert_downloads 3
assert_version "${OVERRIDE}"

# A version line alone is not valid metadata, even when it matches the request.
printf '%s\n' "${OVERRIDE}" > "${METADATA}"
VULKAN_SDK_VERSION="${OVERRIDE}" fetch
assert_downloads 4

# Failed verification leaves the previous complete version reusable, not the requested one.
FAIL_SIGNATURE=1 VULKAN_SDK_VERSION="${OTHER_VERSION}" expect_failure fetch
assert_downloads 5
VULKAN_SDK_VERSION="${OVERRIDE}" fetch
assert_downloads 5

# Simulate interruption after files were published but before the cache marker was committed.
FAIL_PUBLISH=1 VULKAN_SDK_VERSION="${OTHER_VERSION}" expect_failure fetch
assert_downloads 6
test ! -e "${METADATA}"
(cd "${OUT_DIR}" && shasum -a 256 -c manifest.sha256 >/dev/null)
VULKAN_SDK_VERSION="${OTHER_VERSION}" fetch
assert_downloads 7
assert_version "${OTHER_VERSION}"

# Matching metadata doesn't hide corruption of a packaged file.
printf 'corrupt\n' > "${OUT_DIR}/libvulkan.1.dylib"
VULKAN_SDK_VERSION="${OTHER_VERSION}" fetch
assert_downloads 8
assert_version "${OTHER_VERSION}"
echo "Native fetch regression tests passed."
