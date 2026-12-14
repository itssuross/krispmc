# KrispMC Status

## Current Milestone
- **M0 — KosmicKrisp + Vulkan Loader Swap (`#1`)**: Complete.
  - `scripts/fetch-kosmickrisp.sh` + `:core:fetchNatives` fetch and verify signed `arm64` `libvulkan.1.dylib`, `libvulkan_kosmickrisp.dylib`, and `libkosmickrisp_icd.json` from the latest LunarG macOS Vulkan SDK (gitignored, packaged into JAR resources).
  - `core/`: `KrispConfig`, `KrispNativeEnv` (Java 25 FFM `setenv`/`unsetenv`/`getenv`), `KrispExtractor` (SHA-256 verification + absolute `library_path` ICD rewrite), and `KrispBootstrap` with clean fallback to MoltenVK.
  - `fabric/`: `KrispPreLaunch` (`PreLaunchEntrypoint`) + `PreferredGraphicsApiMixin` (promotes `VulkanBackend` on `DEFAULT` when active).

## Next Milestones
- **M1 — Runtime Verification & Diagnostics**: Interactive client launch on macOS 26+ `arm64`, Vulkan device/renderer verification, and shader/pipeline compatibility notes.
