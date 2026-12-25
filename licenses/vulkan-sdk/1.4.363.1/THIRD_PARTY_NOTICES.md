# Third-party notices — LunarG Vulkan SDK 1.4.363.1 (macOS)

The root `LICENSE` is KrispMC's own MIT license. It does not license the
Vulkan SDK components below. The referenced license files are in
`META-INF/licenses/vulkan-sdk/` in this JAR.

## Distributed payload and provenance

The three native files under `natives/macos-arm64/` are copied byte for byte
from LunarG's macOS SDK 1.4.363.1. The ZIP and its digest can be found in
[LunarXchange](https://vulkan.lunarg.com/sdk/home). [LunarG's version-specific
release notes](https://vulkan.lunarg.com/doc/view/1.4.363.1/mac/release_notes.html)
list the `vulkan-sdk-1.4.363.0` component tags; the .1 notes describe a
Validation Layers fix, and those layers are not shipped here.

| JAR file | Installed SDK source | SHA-256 |
| --- | --- | --- |
| `libvulkan.1.dylib` (arm64 and x86_64) | `macOS/lib/libvulkan.1.dylib` → `libvulkan.1.4.363.dylib` | `0bcd62c6b3bcba4ef7c82344da3eb058892bb00b56b75ac6a6e7c8765a208c85` |
| `libvulkan_kosmickrisp.dylib` (arm64) | `macOS/lib/libvulkan_kosmickrisp.dylib` | `45fd5cb16d4f5e77bbb6eb232ec141e6e6a77876e7bad3fb90615f6c92e34504` |
| `libkosmickrisp_icd.json` | `macOS/share/vulkan/icd.d/libkosmickrisp_icd.json` | `f6dced3fc889099bd155fdd8bca28c3465698962f1ceee71ba1c875b467715b7` |

`LunarG-SDK-NOTICE.txt` is the installed SDK's `Licenses/LICENSE.txt`, an
SDK-wide licensing statement, not a substitute for component grants.

## Vulkan Loader and embedded cJSON

- `Vulkan-Loader-Apache-2.0.txt` is the complete [Khronos Loader
  LICENSE.txt](https://github.com/KhronosGroup/Vulkan-Loader/blob/fa218055ff4948b159f31d43f800c808a13d51df/LICENSE.txt).
  `Vulkan-Loader-COPYRIGHT.txt` collects applicable source attributions.
- `cJSON-MIT.txt` preserves Dave Gamble and the cJSON contributors' grant
  from the vendored [loader/cJSON.c](https://github.com/KhronosGroup/Vulkan-Loader/blob/fa218055ff4948b159f31d43f800c808a13d51df/loader/cJSON.c).
  The macOS CMake target and both slices' object/symbol records identify cJSON.
- `Vulkan-Headers-NOTICE.md` is the [tagged Vulkan-Headers
  LICENSE.md](https://github.com/KhronosGroup/Vulkan-Headers/blob/6802bb4733b63ed5efd3adb308a6c885ef180ea1/LICENSE.md).
  The Loader uses Vulkan-Headers and generated code; the applicable dual-licensed
  Vulkan material can use the Apache 2.0 option. No separate Loader NOTICE file
  was found in the tagged source; Windows-only dirent code and source
  documentation are not part of the macOS dylib.

## Mesa KosmicKrisp and its ICD manifest

The driver reports `vulkan-sdk-1.4.363 (git-269a955c89)`, matching
[LunarG's tagged Mesa source](https://gitlab.freedesktop.org/aitor/mesa/-/tree/269a955c898df283fc36f4827643769068cf3d29).
Mesa's [component licensing guidance](https://gitlab.freedesktop.org/aitor/mesa/-/blob/269a955c898df283fc36f4827643769068cf3d29/docs/license.rst)
directs readers to the individual files. The driver build definitions use
Mesa's Vulkan runtime, utilities, Metal/WSI code, NIR and shader translation
code, and generate code and the ICD descriptor from the Vulkan registry.

- `mesa/MIT.txt` and `mesa/COPYRIGHTS.txt` contain the Mesa MIT text and
  attributions scoped to the driver and relevant shared code and inputs.
- `mesa/BSL-1.0.txt`, `mesa/OTHER-NOTICES.txt`, and `mesa/BLAKE3-NOTICE.txt`
  preserve terms and attributions for Mesa's C11 emulation, in-tree xxHash,
  Berkeley SoftFloat, BLAKE3, and other file-specific notices. The complete
  Apache 2.0 text for BLAKE3's selected license option is included above.
- `SPIRV-Tools-COPYRIGHT.txt` records attributions from
  [Khronos SPIRV-Tools](https://github.com/KhronosGroup/SPIRV-Tools/tree/ef96ed763b43b59b33b31b362f09a02b729fa1c9).
  The driver contains SPIRV-Tools disassembly symbols. The complete Apache
  2.0 text for SPIRV-Tools is included above.
- `SPIRV-Headers-LICENSE.txt` preserves the header and registry terms from
  [the revision pinned by SPIRV-Tools](https://github.com/KhronosGroup/SPIRV-Headers/blob/496543121ce6419f23d6fa5d7194ba66c36212d2/LICENSE);
  it omits notices for the header generation tool's JsonCpp, repository
  documentation and infrastructure files.

## Evidence and limits

The inventory uses the checksum-verified installer payload, Mach-O architectures
and linkage (`file`, `otool -L`), symbols (`nm`), and the identified sources'
build definitions, license files and source headers. Dynamic dependencies are
macOS system libraries/frameworks (including system zlib, expat, and libc++ for
the driver), not extra copies distributed by KrispMC. No SDK tools, layers,
installer, frameworks, or development headers ship in the JAR.

The driver does contain compiled-in libc++ template code (e.g. the
`__murmur2_or_cityhash` symbol). The corresponding Apple SDK header carries
`Apache-2.0 WITH LLVM-exception`; [LLVM's licensing policy](https://releases.llvm.org/22.1.0/docs/DeveloperPolicy.html#new-llvm-project-license-framework)
specifically addresses code embedded by compilation. The exact Apple libc++
source revision used by LunarG was not established.

LunarG's public materials do not provide an exact per-object build manifest,
link map, or dependency SBOM for this driver. Static-component attributions
are therefore conservative; the SDK identifies the SPIRV-Tools tag but no
separate record independently proves the exact embedded SPIRV-Tools or
generated SPIRV-Headers revision. The notices reflect the evidence above,
not an exhaustive static-link or legal compliance audit. If the SDK pin is
changed, re-review the actual payload and check in its version-specific
materials and reviewed content hashes before distributing it.
