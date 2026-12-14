# KrispMC

Minecraft 26.3+ Fabric mod replacing MoltenVK with KosmicKrisp (Mesa Vulkan-on-Metal) on macOS.

## Platform Floor
- OS: macOS 26+ (Tahoe) on Apple Silicon (`arm64` only)
- JDK: Java 25 (LTS) with `--enable-native-access=ALL-UNNAMED`
- Target: Minecraft 26.3 & 26.4 (Fabric Loader 0.20.1, Fabric Loom 1.20.2)

## Module Structure
- `core/`: Pure Java 25 library (no Minecraft/Fabric dependencies, JUnit 5). Holds platform detection, ICD manifest generation, and native library discovery/loading logic.
- `fabric/`: Fabric mod entrypoint, Mixins (when added), and Loom integration depending on `core/`.

## Build & Verification Commands
- Run core tests and compile Fabric mod:
  `./gradlew :core:test :fabric:compileJava --rerun-tasks`
- Run full verification:
  `./gradlew check`
- Launch Fabric client (macOS arm64):
  `./gradlew :fabric:runClient`

## Coding & Architecture Rules
- Keep `core/` free of Minecraft, LWJGL, and Fabric API imports so it remains fast-testable with JUnit 5.
- Pass `--enable-native-access=ALL-UNNAMED` in test and client JVM args for FFM (`java.lang.foreign`) usage.
- Verify real class/method signatures in Loom-mapped jars via `javap` before writing Mixins or reflection.
- Never commit secrets, binaries, or build outputs.

## GitHub Workflow
- Every milestone or feature MUST follow:
  1. Create or reference a GitHub issue (`gh issue create` / `gh issue list`).
  2. Branch from `main` (`git checkout -b feat/<issue>-<slug>`).
  3. Implement, run `./gradlew :core:test :fabric:compileJava --rerun-tasks`, and commit with Conventional Commits referencing `#<issue>`.
  4. Push branch, open a PR (`gh pr create`), verify checks pass, and merge via `gh pr merge`.
