#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
TEST_ROOT="$(mktemp -d)"
trap 'rm -rf "${TEST_ROOT}"' EXIT
export DOWNLOAD_LOG="${TEST_ROOT}/downloads"
export UNZIP_LOG="${TEST_ROOT}/unzips"
export INSTALL_LOG="${TEST_ROOT}/installs"
export REAL_MV="$(command -v mv)"
export PATH="${TEST_ROOT}/bin:${PATH}"
mkdir "${TEST_ROOT}/bin"
touch "${DOWNLOAD_LOG}" "${UNZIP_LOG}" "${INSTALL_LOG}"

cat > "${TEST_ROOT}/bin/curl" <<'MOCK'
#!/usr/bin/env bash
set -eu
[[ $# == 4 && "$1" == -fsSL && "$2" == -o ]]
printf '%s\n' "$4" >> "${DOWNLOAD_LOG}"
printf '%s\n' "$4" > "$3"
if [[ "${MODIFY_ARCHIVE:-0}" == 1 ]]; then
    printf '\n' >> "$3"
fi
MOCK

cat > "${TEST_ROOT}/bin/unzip" <<'MOCK'
#!/usr/bin/env bash
set -eu
printf 'unzip\n' >> "${UNZIP_LOG}"
installer_dir="$4/Fake.app/Contents/MacOS"
mkdir -p "${installer_dir}"
cp "$2" "${installer_dir}/url"
cat > "${installer_dir}/vulkansdk-macOS-fixture" <<'INSTALLER'
#!/usr/bin/env bash
set -eu
printf 'install\n' >> "${INSTALL_LOG}"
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
FIXTURE_SCRIPT="${TEST_ROOT}/scripts/fetch-kosmickrisp.sh"
CHECKSUMS="${TEST_ROOT}/scripts/vulkan-sdk-macos.sha256"
PIN="$(sed -n 's/^vulkan_sdk_version=//p' "${SCRIPT_DIR}/../gradle.properties")"
OVERRIDE=9.8.7.6
OTHER_VERSION=9.8.7.5
mkdir "${TEST_ROOT}/scripts"
cp "${SCRIPT_DIR}/fetch-kosmickrisp.sh" "${FIXTURE_SCRIPT}"
cp "${SCRIPT_DIR}/../gradle.properties" "${TEST_ROOT}/gradle.properties"
cd "${TEST_ROOT}"
unset VULKAN_SDK_VERSION MODIFY_ARCHIVE

archive_url() {
    printf 'https://sdk.lunarg.com/sdk/download/%s/mac/vulkansdk-macos-%s.zip\n' "$1" "$1"
}

write_checksum() {
    local checksum
    checksum="$(archive_url "$1" | shasum -a 256)"
    printf '%s=%s\n' "$1" "${checksum%% *}" >> "${CHECKSUMS}"
}

write_checksum "${PIN}"
write_checksum "${OVERRIDE}"
write_checksum "${OTHER_VERSION}"

fetch() {
    bash "${FIXTURE_SCRIPT}" "${OUT_ROOT}"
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
    local url
    url="$(archive_url "$1")"
    test "$(tail -n 1 "${DOWNLOAD_LOG}")" = "${url}"
    test "$(cat "${OUT_DIR}/libvulkan.1.dylib")" = "${url}"
    test "$(cat "${OUT_DIR}/libvulkan_kosmickrisp.dylib")" = "${url}"
    test "$(head -n 1 "${METADATA}")" = "$1"
    (cd "${OUT_DIR}" && shasum -a 256 -c manifest.sha256 >/dev/null)
}

assert_rejected_before_extraction() {
    local message="$1" unzips installs
    unzips="$(wc -l < "${UNZIP_LOG}")"
    installs="$(wc -l < "${INSTALL_LOG}")"
    expect_failure fetch > "${TEST_ROOT}/failure.log" 2>&1
    if ! grep -Fq "${message}" "${TEST_ROOT}/failure.log"; then
        cat "${TEST_ROOT}/failure.log" >&2
        echo "Expected rejection: ${message}" >&2
        exit 1
    fi
    if [[ "$(wc -l < "${UNZIP_LOG}")" != "${unzips}" ||
        "$(wc -l < "${INSTALL_LOG}")" != "${installs}" ]]; then
        echo "Archive rejection must not invoke unzip or the installer." >&2
        exit 1
    fi
}

# The matching fixture digest allows extraction and installer execution.
fetch
assert_downloads 1
assert_version "${PIN}"
test "$(cat "${UNZIP_LOG}")" = unzip
test "$(cat "${INSTALL_LOG}")" = install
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

# Even a populated cache requires a valid, unambiguous entry before any download.
mv "${CHECKSUMS}" "${CHECKSUMS}.original"
VULKAN_SDK_VERSION="${OTHER_VERSION}" assert_rejected_before_extraction "Expected exactly one valid SHA-256"
printf '%s=not-a-sha256\n' "${OTHER_VERSION}" > "${CHECKSUMS}"
VULKAN_SDK_VERSION="${OTHER_VERSION}" assert_rejected_before_extraction "Expected exactly one valid SHA-256"
cp "${CHECKSUMS}.original" "${CHECKSUMS}"
write_checksum "${OTHER_VERSION}"
VULKAN_SDK_VERSION="${OTHER_VERSION}" assert_rejected_before_extraction "Expected exactly one valid SHA-256"
mv "${CHECKSUMS}.original" "${CHECKSUMS}"
VULKAN_SDK_VERSION=9.8.7.4 assert_rejected_before_extraction "Expected exactly one valid SHA-256"
assert_downloads 8

# A different (well-formed) expected digest invalidates the warm cache.
cp "${METADATA}" "${METADATA}.original"
modified_checksum="$({ archive_url "${OTHER_VERSION}"; printf '\n'; } | shasum -a 256)"
printf '%s=%s\n' "${OTHER_VERSION}" "${modified_checksum%% *}" > "${CHECKSUMS}"
VULKAN_SDK_VERSION="${OTHER_VERSION}" assert_rejected_before_extraction "SHA-256 mismatch"
assert_downloads 9
cmp "${METADATA}.original" "${METADATA}"
assert_version "${OTHER_VERSION}"
MODIFY_ARCHIVE=1 VULKAN_SDK_VERSION="${OTHER_VERSION}" fetch
assert_downloads 10
assert_version "${OTHER_VERSION}"
VULKAN_SDK_VERSION="${OTHER_VERSION}" fetch
assert_downloads 10

# Old metadata cannot vouch for the archive, even with a matching script hash
# and a valid native manifest. The altered download must not reach extraction.
: > "${CHECKSUMS}"
write_checksum "${OTHER_VERSION}"
{
    printf '%s\n' "${OTHER_VERSION}"
    shasum -a 256 < "${FIXTURE_SCRIPT}"
    shasum -a 256 < "${OUT_DIR}/manifest.sha256"
} > "${METADATA}"
MODIFY_ARCHIVE=1 VULKAN_SDK_VERSION="${OTHER_VERSION}" assert_rejected_before_extraction "SHA-256 mismatch"
assert_downloads 11
VULKAN_SDK_VERSION="${OTHER_VERSION}" fetch
assert_downloads 12
assert_version "${OTHER_VERSION}"

# A consistent old-format manifest/marker still cannot vouch for the new
# payload. Only the three native files belong in the current manifest.
printf 'obsolete notice\n' > "${OUT_DIR}/THIRD_PARTY_NOTICES.md"
(cd "${OUT_DIR}" && shasum -a 256 THIRD_PARTY_NOTICES.md >> manifest.sha256)
{
    head -n 3 "${METADATA}"
    shasum -a 256 < "${OUT_DIR}/manifest.sha256"
} > "${METADATA}.legacy"
mv "${METADATA}.legacy" "${METADATA}"
VULKAN_SDK_VERSION="${OTHER_VERSION}" fetch
assert_downloads 13
assert_version "${OTHER_VERSION}"
test "$(wc -l < "${OUT_DIR}/manifest.sha256")" -eq 3
VULKAN_SDK_VERSION="${OTHER_VERSION}" fetch
assert_downloads 13
echo "Native fetch regression tests passed."
