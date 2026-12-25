# KrispMC

**KrispMC** is a client-side Minecraft 26.3 & 26.4 mod for **Fabric** and **NeoForge** that swaps macOS's bundled MoltenVK driver for **KosmicKrisp** (Mesa's Vulkan-on-Metal driver) via the Khronos Vulkan Loader (`libvulkan.1.dylib`) before `VK.create()` runs.

## Requirements

- **Hardware**: Apple Silicon (`arm64` only)
- **OS**: macOS 26+ (Tahoe)
- **Java**: Java 25 (LTS)
- **Minecraft**: `26.3` or `26.4`
- **Mod Loader**: Fabric Loader `0.20.1+` or NeoForge `26.3+`

## Installation

1. Download the release `.jar` for your loader (`krispmc-fabric-*.jar` or `krispmc-neoforge-*.jar`).
2. Drop it into your Minecraft `mods/` folder.
3. Launch Minecraft. On macOS 26+ `arm64`, KrispMC extracts the bundled signed `libvulkan.1.dylib`, `libvulkan_kosmickrisp.dylib`, and `libkosmickrisp_icd.json` into `~/.cache/krispmc/<sha256>/`, verifies SHA-256 checksums, updates `VK_DRIVER_FILES` / `VK_ICD_FILENAMES` via Java 25 FFM `setenv()`, points LWJGL's `org.lwjgl.vulkan.libname` at `libvulkan.1.dylib`, and promotes `VulkanBackend` on `DEFAULT` graphics API.

On unsupported hosts or when disabled, KrispMC leaves Vulkan overrides and graphics backend selection alone. If pre-binding setup fails, it reports the failure and restores any overrides it attempted to change. If restoration is incomplete, KrispMC leaves backend promotion disabled, reports the affected overrides, and will not retry in that JVM. Restart the game in that case. A successful setup message does not identify the renderer or driver Minecraft ultimately uses.

Java 25 normally permits ungranted native access with a warning. With
`--illegal-native-access=deny`, KrispMC needs a grant that applies to its
module. Fabric runs it in an unnamed module (`--enable-native-access=ALL-UNNAMED`).
NeoForge 26.3's FancyModLoader puts the installed mod in a named `krispmc`
module in a child layer. `ALL-UNNAMED` does not cover it, and the Java launcher
cannot grant that late-created module access by name. With this loader under
strict denial, KrispMC stays inactive; this does not grant native access to
other dependencies.

## Configuration & JVM Overrides

You can override behavior via JVM arguments or `config/krispmc.properties`:

| Property | Config Key | Description |
|---|---|---|
| `-Dkrispmc.disabled=true` | `disabled=true` | Disable KrispMC without changing Vulkan overrides or backend selection. |
| `-Dkrispmc.sdk=true` | `sdk=true` | Load `libvulkan.1.dylib` and `libkosmickrisp_icd.json` from `$VULKAN_SDK` instead of bundled binaries. |
| `-Dkrispmc.sdk.path=/path/to/sdk` | `sdk.path=/path/to/sdk` | Load from an explicit LunarG Vulkan SDK directory. |

The file is optional and is read only from the loader's selected instance.
JVM arguments take precedence; an explicit JVM disable skips the file entirely.
Boolean settings accept `true` or `false` (case-insensitive, ignoring surrounding
space). An unreadable or malformed file, or an invalid effective boolean,
leaves KrispMC inactive rather than guessing.

## Building from Source

```bash
./gradlew :core:fetchNatives :core:test :fabric:build :neoforge:build
```

Gradle and CI use the `vulkan_sdk_version` pin in [gradle.properties](gradle.properties).
To override it for a Gradle build, pass `-Pvulkan_sdk_version=<version>`; Gradle
passes its selected version to the fetch script, replacing any inherited
`VULKAN_SDK_VERSION`. When running `bash scripts/fetch-kosmickrisp.sh` directly,
set `VULKAN_SDK_VERSION` to override the repository pin. Versions must have four
dot-separated numeric components.

Each selected version must have exactly one reviewed `version=sha256` entry in
[`scripts/vulkan-sdk-macos.sha256`](scripts/vulkan-sdk-macos.sha256), including
local overrides. The fetch script requires a 64-character lowercase hex digest
before checking the cache or making a download. It hashes the downloaded ZIP
and aborts on a mismatch before unzipping or running the installer.

To update the SDK pin or add a locally trusted override:

1. Get the expected SHA-256 from [LunarG's Vulkan SDK downloads](https://vulkan.lunarg.com/sdk/home/)
   or the [version-specific checksum API](https://vulkan.lunarg.com/content/view/latest-sdk-version-api).
   Check the API response's version, platform (`mac`), and exact archive filename.
   For example, see the [checksum record for 1.4.363.1](https://sdk.lunarg.com/sdk/sha/1.4.363.1/mac/vulkansdk-macos-1.4.363.1.zip.json).
   Do not use a digest calculated only from the downloaded archive as the expected value.
2. Add the reviewed digest to the checksum file. For a pin update, also change
   `vulkan_sdk_version` in `gradle.properties` and submit both changes for review.
3. Run `bash scripts/fetch-kosmickrisp.sh <new-output-dir>` on macOS to verify a
   fresh download. For an override, set `VULKAN_SDK_VERSION` for that command.
4. Before building distributable JARs with that version, review its native
   payload and check in its notice and license texts under
   `licenses/vulkan-sdk/<version>/`. Update the reviewed JAR-entry hashes in
   `common/src/test/resources/krispmc-vulkan-sdk-licenses.sha256` to match the
   reviewed materials. The JAR tasks require that version's license directory.

Gradle tracks the checksum file as a task input. The fetch script only reuses
natives if the local cache records the selected version, expected archive digest,
and fetch-script hash, and the packaged files still match their manifest.
Changing the expected digest or using legacy cache metadata forces a fresh fetch.
The cache metadata is not packaged in either mod JAR.

The pinned digest checks that the ZIP matches the reviewed bytes. It does not
authenticate LunarG as the publisher, protect against compromise of the archive
and checksum before review, or independently authenticate a writable local cache.
The existing native architecture, code-signature and file integrity checks still apply.

## Third-Party Credits & Licenses

Both loader JARs include [KrispMC's MIT license](LICENSE) at the root.
The signed LunarG binaries and ICD manifest have separate
[third-party notices and source provenance](licenses/vulkan-sdk/1.4.363.1/THIRD_PARTY_NOTICES.md).
Each JAR includes that notice at the root and the reviewed SDK license texts
and attributions under `META-INF/licenses/vulkan-sdk/`. The text is checked
in for the pinned SDK and is not fetched at build or run time.
