# Small-console emulator integration notices

This module ports the multi-console emulator integration from the user-supplied `/root/nokia` project. The core sources, JNI wrappers and staged native libraries are preserved under `console-core/`; original component notices are in `console-core/src/main/assets/legal/`.

Included systems: FCEUX FC/FDS; Snes9x SFC; mGBA GB/GBC/GBA; Genesis Plus GX MD/SMS/Game Gear; Geargrafx PCE. The Genesis Plus GX / Geargrafx staged binary builds are provided by the Nokia source tree; their exact source revisions are not identified there. The integration keeps the upstream licensing notes. Snes9x and Genesis Plus GX notices restrict commercial use. Review all component terms before redistribution or commercial use.

The FDS `disksys.rom` image is included under `app/src/main/assets/portable-bios/` and copied to private storage on first emulator initialization. It is an 8,192-byte image copied byte-for-byte from the user-provided `/root/nes/app/src/main/assets/disksys.rom`, SHA-256 `99c18490ed9002d9c6d999b9d8d15be5c051bdfa7cc7e73318053c9a994b0178`; see `NOTICE-disksys.md`. No separate license or written permission to redistribute this BIOS image has been identified, so distributors must establish applicable rights before redistribution. No retail ROMs or other console BIOS images are bundled. Import only games and BIOS images you have the right to use; additional Mega-CD and PCE-CD BIOS setup is not yet exposed in this port.

The console presentation renderer now uses the Nokia/JLmod GLES2 presentation sources in `app/src/main/java/com/ansui/launcher/presentation/` (Apache-2.0 notices are retained in each source file). `PresentationShaders.java` includes HQX shader/LUT material under LGPL-2.1-or-later attribution and xBR-lv2 shader material under its MIT notice; review those embedded notices and preserve them in redistributions. The renderer uses GLES2 shaders and a bounded intermediate framebuffer; it does not run per-pixel Java Bitmap filters.

The source archive must include the selected native runtime `.so` files as executable inputs because the application build packages them; general compiled build outputs remain excluded.
