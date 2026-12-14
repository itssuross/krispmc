# Vulkan & MoltenVK Load Map (Minecraft 26.3 / LWJGL 3.4.3 / macOS arm64)

Verified via `javap -c -p` and `jar tf` against Loom-resolved `minecraft-merged-deobf-26.3.jar`, `lwjgl-3.4.3.jar`, `lwjgl-vulkan-3.4.3.jar`, `lwjgl-vulkan-3.4.3-natives-macos-arm64.jar`, and `lwjgl-sdl-3.4.3-natives-macos-arm64.jar`.

---

## 1. How RenderPearl & LWJGL Load `libvulkan` / MoltenVK on macOS

### Native Bundling in LWJGL 3.4.3
- **`lwjgl-vulkan-3.4.3-natives-macos-arm64.jar`** bundles MoltenVK directly at:
  `macos/arm64/org/lwjgl/vulkan/libMoltenVK.dylib`
- **`lwjgl-sdl-3.4.3-natives-macos-arm64.jar`** bundles only `macos/arm64/org/lwjgl/sdl/libSDL3.dylib` (no MoltenVK or Vulkan loader).

### Call Chain from `Main.main` to `VK.create()` and `VulkanBackend.loadLibrary()`
1. **`net.minecraft.client.main.Main.main(String[])`** (offset `596`) calls:
   `com.mojang.blaze3d.platform.NativeLibrariesBootstrap.loadLibraries()`
2. **`NativeLibrariesBootstrap.loadLibraries()`** (offset `103`) calls:
   `NativeLibrariesBootstrap.tryLoadingVulkan()` -> stores result in `vulkanLoaderAvailable` (`boolean`).
3. **`NativeLibrariesBootstrap.tryLoadingVulkan()`**:
   - Sets `org.lwjgl.system.Configuration.VULKAN_EXPLICIT_INIT` to `Boolean.TRUE` if currently `null`.
   - Calls `org.lwjgl.vulkan.VK.create()`.
4. **`org.lwjgl.vulkan.VK.create()`** (`Platform.MACOSX`, switch case `4`):
   - Reads `Configuration.VULKAN_LIBRARY_NAME.get()` (property `"org.lwjgl.vulkan.libname"`).
   - If non-null: calls `Library.loadNative(VK.class, "org.lwjgl.vulkan", libName)`.
   - If `null` (default): calls `Library.loadNative(VK.class, "org.lwjgl.vulkan", "MoltenVK", true)` — loading the bundled `libMoltenVK.dylib` directly and bypassing the Khronos Vulkan Loader (`libvulkan.1.dylib`) and ICD discovery (`VK_ICD_FILENAMES` / `VK_DRIVER_FILES`).
   - Only if loading `"MoltenVK"` throws does `VK.create()` fall back to `Library.loadNative(VK.class, "org.lwjgl.vulkan", "libvulkan.1.dylib")`.
5. **`com.mojang.renderpearl.backend.vulkan.VulkanBackend.loadLibrary()`**:
   - Checks `NativeLibrariesBootstrap.isVulkanLoaderAvailable()`.
   - Queries `((SharedLibrary) VK.getFunctionProvider()).getPath()` and passes that exact library path to `org.lwjgl.sdl.SDLVulkan.SDL_Vulkan_LoadLibrary(CharSequence)`.
   - Resolves `vkGetInstanceProcAddr` from `VK.getFunctionProvider()`.

### Why `VK_ICD_FILENAMES` / `VK_DRIVER_FILES` Alone Is Not Enough
Because `VK.create()` defaults to loading `libMoltenVK.dylib` directly (not `libvulkan.1.dylib`), setting `VK_ICD_FILENAMES` or `VK_DRIVER_FILES` alone is ignored unless `Configuration.VULKAN_LIBRARY_NAME` (`org.lwjgl.vulkan.libname`) is also pointed at `libvulkan.1.dylib` (the Khronos Vulkan Loader) **before** `VK.create()` runs.

---

## 2. Hook Points: `PreLaunchEntrypoint` vs. `PreferredGraphicsApi` Mixin

| Concern | Hook Point | Timing & Role |
|---|---|---|
| **Swap Vulkan Loader + ICD to KosmicKrisp** | Fabric `PreLaunchEntrypoint` (`preLaunch`) | Runs **before** `Main.main()` and `NativeLibrariesBootstrap.loadLibraries()`. Sets `org.lwjgl.vulkan.libname` (`Configuration.VULKAN_LIBRARY_NAME`) to `libvulkan.1.dylib` and sets `VK_ICD_FILENAMES` / `VK_DRIVER_FILES` in the process environment via FFM `setenv()` before `VK.create()` executes. |
| **Select Vulkan Backend by Default** | `net.minecraft.client.PreferredGraphicsApi` Mixin (or `--graphicsBackend vulkan`) | `PreferredGraphicsApi.getBackendsToTry()` returns `[GlBackend, VulkanBackend]` for `DEFAULT` and `OPENGL`, and `[VulkanBackend, GlBackend]` only for `VULKAN`. A Mixin on `PreferredGraphicsApi` (or `DEFAULT` handling) is only needed if KrispMC should force Vulkan when `DEFAULT` is selected; it does **not** control which ICD/loader `VK.create()` loads. |

---

## 3. Local Vulkan SDK Status & Binary Sources (macOS `arm64`)

### Local Machine Check
- Host: macOS `26.7.3` (`BuildVersion: 25G342`), `arm64`.
- `$VULKAN_SDK`: unset.
- `/usr/local/lib/libvulkan*`, `/usr/local/share/vulkan`, `/opt/homebrew/share/vulkan`, `~/VulkanSDK`: not present.
- `vulkaninfo`: not found.
- **Conclusion:** No LunarG Vulkan SDK or system `libvulkan.1.dylib` is currently installed on this Mac.

### Official Signed `arm64` Binary Sources
- **Khronos Vulkan Loader (`libvulkan.1.dylib`)**:
  - Homebrew `vulkan-loader` formula (bottle for `arm64_tahoe` / `arm64_sequoia`) or LunarG Vulkan SDK for macOS (`vulkansdk-macos-*.dmg` / `InstallVulkan.app`).
- **KosmicKrisp ICD (`libvulkan_kosmickrisp.dylib` + `kosmickrisp_icd.aarch64.json`)**:
  - Mesa upstream `kosmickrisp` Vulkan-on-Metal driver (introduced in Mesa 26.x / Homebrew `mesa` or LunarG Vulkan SDK macOS distributions bundling Mesa/KosmicKrisp).
