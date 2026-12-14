# KrispMC Status

## Current Milestone
- **M1 — Minecraft 26.3 & 26.4 Multi-Loader Release (`#3`)**: Complete.
  - **Fabric**: Single self-contained `.jar` supporting `>=26.3 <27.0` (`KrispPreLaunch` + `PreferredGraphicsApiMixin`), verified binary-compatible across MC 26.3 & 26.4.
  - **NeoForge**: `neoforge/` module (`KrispMixinPlugin` running during `Entrypoint.startup` before `Main.main()` + `PreferredGraphicsApiMixin` + `META-INF/neoforge.mods.toml`).
  - **Self-Contained JARs & Docs**: Both release `.jar`s bundle `dev/krispmc/core/**`, `natives/macos-arm64/*`, `THIRD_PARTY_NOTICES.md`, and `LICENSE` (verified by `FabricJarContentsTest` and `NeoForgeJarContentsTest`), plus release-ready `README.md`.

## Next Milestones
- **M2 — Interactive Runtime Verification**: End-to-end client smoke test on macOS 26+ `arm64` for both Fabric and NeoForge (`26.3` & `26.4`).
