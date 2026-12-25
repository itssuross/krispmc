# KrispMC contributor guide

KrispMC is a client-side Fabric and NeoForge mod that prepares Mesa KosmicKrisp (Vulkan-on-Metal) on supported Apple Silicon macOS clients. Derive current Java, Minecraft and loader targets from Gradle and loader metadata rather than copying version lists here.

## Initialization and runtime

- `core/` owns platform detection, configuration, bootstrap, native extraction and environment setup; keep it independent of compile-time Minecraft, LWJGL and loader APIs. Shared graphics-backend integration is in `common/`.
- Fabric calls `KrispPreLaunch.onPreLaunch` from its pre-launch entry point; NeoForge calls `KrispMixinPlugin.onLoad` from its Mixin configuration plugin. Bootstrap must precede Minecraft or LWJGL binding a Vulkan provider, including `VK.create()`; never try to replace an already-bound provider. Before changing loader integration, Mixins or reflection, verify resolved mapped signatures, module boundaries and initialization order for both loaders.
- On unsupported hosts or explicit disable, avoid unnecessary configuration and native initialization. Resolve configuration from the loader-selected instance's absolute config directory, not the working directory; preserve JVM property precedence and treat malformed or unreadable configuration conservatively.
- Respect explicit graphics-backend choices; promote Vulkan only when appropriate for the default selection. Preserve successful-bootstrap idempotency. Snapshot original overrides before mutation; on recoverable pre-binding failure, restore potentially modified overrides independently, report incomplete restoration and prevent retries in that JVM. Do not suppress fatal JVM errors or unexpected defects.
- Inactive setup preserves vanilla/user choices where possible; it does not guarantee MoltenVK. Successful bootstrap only prepares overrides: it does not prove a renderer or driver was selected, and cannot promise recovery after binding.

## Native resources

- Preserve SDK version pinning, independently trusted archive digests before extraction or installation, reproducible packaging, bundled integrity checks and reviewed licensing. Review provenance and licenses when the payload changes; do not commit generated native binaries, build outputs or fixtures.
- Require exactly one valid SHA-256 record under each exact bundled filename: the two dylibs and the ICD JSON. Verify the original bundled ICD bytes before rewriting `library_path` or publishing the rewritten ICD. A bundled manifest checks consistency, not publisher authenticity.

## Verification and compatibility

- Reproduce defects where practical and add deterministic coverage for changed behavior and failure paths. Use isolated JVM subprocesses for process-wide state, native access and class initialization. Run focused tests, such as `./gradlew :core:test` for core changes; it depends on `testFetchNatives`, which runs `scripts/test-fetch-kosmickrisp.sh`, so a separate fixture run is unnecessary when that task has run.
- Use `./gradlew :core:test :fabric:build :neoforge:build` for changes affecting both loaders or packaging, and `./gradlew check` for full verification. Builds may fetch SDK artifacts.
- Core tests and Gradle client configurations grant native access to unnamed modules. Installed NeoForge may load the mod in a named module; check the actual module and launch restrictions rather than prescribing `ALL-UNNAMED` as a universal fix.
- Runtime claims require physical supported Apple Silicon hardware. Use isolated disposable client instances, including their actual run directories, without touching personal profiles or worlds. Record hardware, OS, loader and Minecraft versions, configuration and outcomes. Distinguish bootstrap, observed renderer/driver, gameplay, intentional termination and clean shutdown; compare drivers under equivalent Vulkan workloads.
- Separate metadata-declared compatibility and successful compilation from verified startup and gameplay. Evaluate Minecraft changes against actual Vulkan infrastructure and integration signatures; keep compatibility documentation aligned with evidence.
- Local checks and CI are separate evidence. Respect required repository protections; distinguish queued or cancelled jobs and infrastructure failures from executed test failures, and investigate the latter.

## Release and workflow

- For release verification, build from a clean verified commit; complete full regression and packaging checks, inspect and test the exact distributable runtime JARs for each supported loader/version combination, not source archives. Inspect metadata, native integrity, licensing and unintended files; verify configuration, actual renderer/driver, gameplay and clean shutdown, and report limitations.
- Reference an appropriate issue for material changes, use a dedicated branch and Conventional Commits, and describe verification and limitations in a focused PR. Preserve user work and repository protections. The current mission's explicit authorization governs Git and GitHub actions; this guide does not authorize mutations, merging, tagging or publishing.
