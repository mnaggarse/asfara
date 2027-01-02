# Asfar — أسفار

<div align="center">

**A modern Android PDF reader built with Jetpack Compose and Material 3 Expressive on top of OpenReadEra (`erapdf`)**

![Platform](<https://img.shields.io/badge/Platform-Android%207.0%2B%20(API%2024%E2%80%9337)-3DDC84>)
![Kotlin](https://img.shields.io/badge/Kotlin-2.2.10-7F52FF)
![Compose](https://img.shields.io/badge/Material%203%20Expressive-1.5.0-4285F4)
![ABI](https://img.shields.io/badge/ABI-arm64--v8a-orange)
![License](https://img.shields.io/badge/License-AGPL--3.0--or--later-blue)

**[العربية](README.md) | [English](README.en.md)**

</div>

---

## About

**Asfar** is an open-source Android app for reading and managing PDF books with **Material 3 Expressive** design and native support for both Arabic (`RTL`) and English (`LTR`). It focuses on:

- **Reading stability:** Runs the **OpenReadEra (`erapdf`)** engine in an isolated subprocess so crashes from malformed PDF files cannot bring down the app.
- **Portable standard annotations:** Saves highlights, notes, drawings, and text directly inside the PDF file per **ISO 32000-1**, so they render properly in apps like Adobe Acrobat, Xodo, and Chrome.
- **First-class Arabic experience:** Full `RTL` layout, **IBM Plex Sans Arabic** font, Arabic shaping inside `FreeText` PDF annotations (`Type0 / Identity-H`), and diacritic-insensitive Arabic search normalization.

---

## Screenshots

|                                      Library                                      |                                     Reader                                      |                                      Settings                                       |
| :-------------------------------------------------------------------------------: | :-----------------------------------------------------------------------------: | :---------------------------------------------------------------------------------: |
| <img src="docs/screenshots/library.jpg" alt="Asfar library screen" width="240" /> | <img src="docs/screenshots/reader.jpg" alt="Asfar reader screen" width="240" /> | <img src="docs/screenshots/settings.jpg" alt="Asfar settings screen" width="240" /> |

---

## Key Features

- **Library (`:feature:library`):**
  - Three book source modes: manual import (`SAF` or `ACTION_VIEW`), a selected folder with subfolders, or all PDF files on the device — always keeping manually added books when switching modes without duplicates.
  - Multi-select for bulk collection management or removal, plus automatic extraction of cover thumbnail, title, author, and page count.
  - Continue-reading card, collections, grid/list toggle, search, reading-status filters, and sorting.
  - Automatic cleanup of entries whose source files were deleted from device storage (manual removal never deletes the original file).

- **Reader (`:feature:reader`):**
  - Continuous vertical scrolling or horizontal paging (`RTL` / `LTR`), exact sub-page position persistence, side scrubber handle, and zoom up to `4x`.
  - Offline text selection and copy for scanned PDFs powered by **Waraqa INT8** (`ONNX Runtime`) with smart paragraph joining.
  - Precomputed smart margin cropping (`orecrop`), priority render scheduler, page color modes (Day / Warm / Night / OLED / Custom), image inversion, and brightness control.
  - Table of contents, bookmarks, in-book search, `Reflow` mode, and password-protected PDFs _(passwords are never persisted to disk)_.

- **PDF Annotations:**
  - Text selection (kept active on copy), highlight, underline, strikeout, ink pen, freehand highlighter (`Darken` blend mode to prevent darkening on overlap), sticky note, Arabic/English `FreeText`, eraser, and `Undo / Redo`.
  - Copy marked-up text, compact note badge on commented markups, and instant annotation loading when opening a book.
  - Safe incremental saving (`Incremental Save`) with a "Save a copy" fallback for read-only documents.

- **Settings (`:feature:settings`):**
  - Books source switcher (Manual / Folder / All files) with permission handling and rescanning.
  - Theme modes (`System / Light / Dark / OLED`), dynamic color, and multiple color palettes.
  - Instant language switching (`System / Arabic / English`), default reading and annotation preferences, cache clearing, and open-source licenses.

---

## Project Structure

Built as a **Multi-Module** Android project using **Hilt**, **Room**, **DataStore**, and **Navigation Compose**:

```text
Asfar/
├── app/                     # Entry point, navigation, and ACTION_VIEW handling
├── core/
│   ├── model/               # Pure Kotlin JVM domain models
│   ├── designsystem/        # M3 Expressive theme, fonts, icons, and components
│   ├── database/            # Room database and folder/device PDF scanner
│   ├── datastore/           # User preferences (Preferences DataStore)
│   └── reader-engine/       # IPC bridge, erapdf build, C++ extensions, and Waraqa OCR
├── feature/
│   ├── library/             # Library screen
│   ├── reader/              # Reader screen and annotation tools
│   └── settings/            # Settings screen
├── third_party/
│   └── OpenReadEra/         # OpenReadEra source (erapdf active + eraepub and its deps kept for future use)
└── docs/
    └── screenshots/         # App screenshots
```

> [!NOTE]
> `erapdf` runs as an isolated subprocess packaged as `lib/arm64-v8a/liberapdf.so` (`16 KB` page-aligned) and communicates with the app over FIFO pipes and an `AF_UNIX` socket (`SCM_RIGHTS`).
> Modifications inside `third_party/OpenReadEra/` are kept minimal (only 3 files: `StProtocol.h` and `EraPdfBridge.{h,cpp}`); annotation CRUD, Arabic shaping, and NDK build scripts live in `core/reader-engine/src/main/cpp/`.

---

## Requirements & Build

### Requirements

- A recent **Android Studio** compatible with **AGP `9.5.3`** and **Gradle `9.6.0`** (uses `Kotlin 2.2.10` and `Java 11` bytecode target).
- **Android SDK** with **API 37** (`minSdk = 24`, `compileSdk / targetSdk = 37`).
- **Android NDK r27d (`27.3.13750724`)** via `SDK Manager → SDK Tools → NDK (Side by side)`.
- An **`arm64-v8a`** Android device.
  > To run on an `x86_64` emulator, add `"x86_64"` to `abiFilters` in `app/build.gradle.kts`, `core/reader-engine/build.gradle.kts`, and `core/reader-engine/src/main/cpp/Application.mk`.

### Build Commands

```bash
# 1. Clone the repository
git clone https://github.com/mnaggarse/asfar.git
cd asfar

# 2. Run unit tests and build the Debug APK
./gradlew :core:model:test :core:reader-engine:testDebugUnitTest :app:assembleDebug

# 3. Install on a connected device
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

To build a Release APK:

```bash
./gradlew :app:assembleRelease
```

[core/reader-engine/build.gradle.kts](core/reader-engine/build.gradle.kts) automatically resolves the NDK path from `ndk.dir` / `sdk.dir` in `local.properties` or from `ANDROID_NDK_HOME` / `ANDROID_HOME`, and invokes `buildEraPdfExecutable` during the build.

---

## License & Credits

This project is licensed under **`GNU AGPL-3.0-or-later`** — see [LICENSE](LICENSE) for full details.

Third-party open-source components used by Asfar:

- **OpenReadEra** (`erapdf` / `orecrop` / MuPDF / FreeType / libjpeg-turbo / jbig2dec / OpenJPEG) — licensed under **`GNU AGPL-3.0-or-later`**.
  Upstream source: https://readera.org/book-reader/OpenReadEra
- **IBM Plex Sans Arabic** — licensed under **`SIL Open Font License 1.1`**.
- **Waraqa OCR / ONNX Runtime** — licensed under **`Apache License 2.0`**.
- **AndroidX, Jetpack Compose (Material 3 Expressive), Room, DataStore, Hilt** — licensed under **`Apache License 2.0`**.

> When redistributing this app or modified versions of it, please comply with the **`AGPL-3.0-or-later`** terms by providing the complete corresponding source code (including modifications built on `OpenReadEra`).
