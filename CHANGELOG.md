# Changelog

All notable changes to KrispMC will be documented in this file.

## [Unreleased]

### Changed
- Pin Vulkan SDK version for reproducible builds (#13)
- Verify downloaded SDK archive checksum against LunarG (#14)

### Fixed
- Make `KrispBootstrap.init()` idempotent (#21)
- Add macOS version detection fallback for JDKs below 25 (#22)
- Reorder GPU backends in mixin instead of replacing the array (#15)

### Documentation
- Correct cache path placeholder and document native cache behavior (#19)

## [v0.1.0] - 2026-12-14

### Added
- Initial release for Fabric and NeoForge on macOS 26+ arm64
- KosmicKrisp integration via Khronos Vulkan Loader and FFM `setenv()`
- SHA-256 verification of bundled native libraries
- Clean fallback to vanilla MoltenVK on unsupported hosts or errors
