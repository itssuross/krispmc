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

On any unsupported host or initialization error, KrispMC logs a warning, clears its overrides, and falls back cleanly to vanilla MoltenVK.

## Configuration & JVM Overrides

You can override behavior via JVM arguments or `config/krispmc.properties`:

| Property | Config Key | Description |
|---|---|---|
| `-Dkrispmc.disabled=true` | `disabled=true` | Disable KrispMC and use vanilla MoltenVK / default backend selection. |
| `-Dkrispmc.sdk=true` | `sdk=true` | Load `libvulkan.1.dylib` and `libkosmickrisp_icd.json` from `$VULKAN_SDK` instead of bundled binaries. |
| `-Dkrispmc.sdk.path=/path/to/sdk` | `sdk.path=/path/to/sdk` | Load from an explicit LunarG Vulkan SDK directory. |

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

The fetch script reuses natives only if its build-local cache metadata matches
the selected SDK and fetch script, and the packaged file checksums still match.
Changing versions or using a cache without matching metadata triggers a fresh
fetch. The metadata is not packaged in either mod JAR.

## Third-Party Credits & Licenses

- **KrispMC**: [MIT License](LICENSE)
- **Mesa KosmicKrisp** (`libvulkan_kosmickrisp.dylib`, `libkosmickrisp_icd.json`): MIT License — Mesa 3D Graphics Library Contributors
- **Khronos Vulkan Loader** (`libvulkan.1.dylib`): Apache License 2.0 — The Khronos Group Inc.

Official signed `arm64` binaries are fetched at build time from the LunarG macOS Vulkan SDK and packaged into the release `.jar`s alongside `THIRD_PARTY_NOTICES.md` and `LICENSE`.
