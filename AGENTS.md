# KrispMC

KrispMC is a client-side Fabric and NeoForge mod that selects Mesa KosmicKrisp (Vulkan-on-Metal) in place of macOS MoltenVK. The supported host target is macOS 26+ on Apple Silicon; the build uses Java 25. The README declares Minecraft 26.3 and 26.4 support; Gradle currently builds against 26.3. Treat declared compatibility as distinct from verified runtime support.

## Architecture and invariants

- `core/` owns platform/config detection, early bootstrap, native extraction and environment setup. Keep it independent of Minecraft, LWJGL and loader APIs; its LWJGL interaction is reflective.
- `fabric/` uses a pre-launch entrypoint; `neoforge/` initializes via a Mixin plugin. Both include graphics-backend Mixins and depend on `core/`. Bootstrap must run before Minecraft/LWJGL binds Vulkan, including `VK.create()`.
- Activate KosmicKrisp only when required platform, configuration and runtime conditions are satisfied. Preserve vanilla behavior on unsupported platforms; if initialization fails before Vulkan binding on macOS, preserve or restore vanilla MoltenVK behavior and prior overrides. Do not promise recovery after native Vulkan initialization.
- Respect explicit graphics backend selections; only change default selection when appropriate. Preserve compatibility with other mods wherever feasible, including their backend choices and existing state.
- Before changing Mixins or reflection, verify relevant Minecraft and LWJGL class and method signatures against the actual resolved version's mapped jars or installed declarations (for example with `javap`). Check initialization order for both loaders.
- The build fetches signed LunarG SDK natives; extraction verifies bundled hashes. Preserve provenance, integrity checks, licenses and reproducibility when changing native dependencies. Do not assume archive verification or version pinning already exists; document any remaining limitations accurately. Do not commit native binaries or build outputs.
- Evaluate future Minecraft support by inspecting whether its native Vulkan rendering infrastructure exists and is compatible, not by version number alone. Document tested versions and conditions separately from declared compatibility.

## Verification

- Choose focused tests for the affected modules, e.g. `./gradlew :core:test` for core changes. Core tests and client runs using FFM need `--enable-native-access=ALL-UNNAMED`; the existing core test and loader client configurations supply it.
- Both-loader build and test verification: `./gradlew :core:test :fabric:build :neoforge:build`. Full Gradle verification: `./gradlew check`. Builds can fetch native SDK artifacts.
- CI runs the both-loader command above on `macos-15` with Java 25. Report CI results separately from local checks.
- Runtime behavior requires physical supported macOS Apple Silicon hardware and appropriate Minecraft/loader versions; record the actual hardware, OS, versions, backend and outcome. Compilation, CI, and declared compatibility do not establish runtime support.

## GitHub workflow

For a feature or milestone, reference or create an appropriate issue, work on a dedicated branch, use Conventional Commits referencing the issue, and open a PR describing verification and known limitations. The mission's explicit authorization governs which Git and GitHub actions may be performed; this workflow alone does not authorize them. Never merge without explicit approval.
