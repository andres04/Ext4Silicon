# Ext4Silicon

**Ext4 partition mounter for macOS on Apple Silicon (M1+)**

Ext4Silicon is a native macOS Apple Silicon (M1 and later) application that detects and mounts Linux **ext4** and **LUKS-encrypted ext4** drives directly in **macOS Finder** — without requiring VMware Fusion, Parallels, or Docker.

It pairs a lightweight **SwiftUI** native macOS presentation layer with a statically linked **Kotlin/Native (`macosArm64`)** core (`Ext4SiliconCore.framework`), running an embedded **Alpine Linux (`aarch64`)** microVM on **QEMU HVF** (`Hypervisor.framework`) with direct block-device access (`virtio-blk`) and a private local `vmnet-shared` network bridge exposed cleanly to Finder over SMB (`Ext4Silicon.local`).

---

## Features

- **Native Finder integration (`Ext4Silicon.local`)**: Browse, read, and write files on ext4 and LUKS-encrypted drives directly in Finder, advertised via Bonjour/mDNS with a clean hostname, temporary Desktop shortcut, and sidebar access.
- **Pure native Apple Silicon footprint**: Built with SwiftUI + Kotlin/Native (`macosArm64`) — ~12 MB `.app`, ~4.2 MB `.dmg`, and ~55–65 MB idle UI memory.
- **No VMware or Docker required**: Uses `qemu-system-aarch64` with Apple Silicon hardware acceleration (`-accel hvf`) and a minimal ~107 MB `alpine-virt` ISO verified by SHA-256.
- **Offline persistent package cache**: Caches Alpine's `cryptsetup`, `e2fsprogs`, `samba`, and `avahi` packages in a local sparse ext4 image (`/dev/vdd`), making subsequent mounts fast and 100% offline.
- **LUKS & plain ext4 support**: Automatically detects whether a partition is LUKS-encrypted or plain ext4 before mounting; opens a native macOS password window only when encrypted.
- **Internal dual-boot safety**: Recognizes Linux GPT partitions on internal drives (e.g. Asahi Linux) and mounts them **read-only** without touching macOS partitions.
- **Persistent sessions**: Closing Ext4Silicon keeps the Alpine microVM and Finder volume alive. Reopening the app automatically re-attaches to active sessions for safe unmounting.
- **Low-memory VM**: Uses `virtio-balloon` (`free-page-reporting=on`) so Alpine reclaims temporary Argon2id/boot RAM back to macOS after unlocking LUKS.
- **Native macOS authorization & unified permissions**: Includes a Swift **Privileged Helper Daemon** (`io.github.andres04.ext4silicon.helper`) and native **Touch ID / macOS password** authentication (`LocalAuthentication`), unified under a single **Ext4Silicon** entry in Full Disk Access.
- **Safe unmounting**: Unmounts macOS `/Volumes/<share>` first, then cleanly unmounts ext4, closes LUKS (`cryptsetup luksClose`), and shuts down the microVM. If files or Finder windows are still open, it keeps the VM alive to prevent data loss.
- **9 languages & Light/Dark themes**: English (default), Español, Français, Deutsch, Português, Italiano, 日本語, 한국어, and 中文 (简体), with automatic system locale detection and persisted preferences.

---

## Architecture

### System & Mounting Pipeline

Instead of fragile macOS USB passthrough (`libusb` conflicts with `IOUSBHost`) or Docker/Virtualization.framework (which cannot attach raw physical USB block devices), Ext4Silicon attaches the raw partition directly to a lightweight Alpine microVM via `virtio-blk`:

```mermaid
flowchart LR
    UI["Ext4Silicon UI\n(Native SwiftUI + AppKit)"]
    Core["Ext4SiliconCore.framework\n(Kotlin/Native macosArm64)"]
    Auth["macOS Touch ID / Auth\n(LocalAuthentication)"]
    Helper["Privileged Helper Daemon\n(Swift LaunchDaemon)"]
    QEMU["QEMU HVF (aarch64)\nAlpine Linux microVM"]
    Disk["Physical Drive\n/dev/rdiskXsY (virtio-blk)"]
    SMB["Samba + Avahi (mDNS)\nExt4Silicon.local"]
    Finder["macOS Finder\n/Volumes/<share>"]

    UI -->|In-Process Bridge| Core
    Core -->|Native Auth| Auth
    Core -->|Unix Socket RPC| Helper
    Helper -->|Launches detached| QEMU
    Core <-->|virtio-serial ctrl.sock\nLUKS & UNMOUNT| QEMU
    QEMU <-->|Raw Block I/O| Disk
    QEMU --> SMB
    SMB <-->|Native SMB2/3| Finder
```

### Codebase Architecture (Clean Architecture + MVI)

The repository is cleanly split into two layers:

- **`:core` (Kotlin/Native `macosArm64` static framework — `Ext4SiliconCore.framework`)**:
  - `core/src/commonMain/.../domain/` — Pure Kotlin domain models (`DiskPartition`, `MountSession`, `AlpineRelease`, `AppPreferences`), repository interfaces, Koin `domainModule`, and single-responsibility Use Cases.
  - `core/src/commonMain/.../data/` — Platform-agnostic repositories, `DiskutilJsonParser`, `AlpineReleaseParser`, `AlpineApi` (Ktor), and Koin `dataModule`.
  - `core/src/macosArm64Main/.../data/` — Native macOS implementations using Foundation/POSIX/Ktor Darwin:
    - `NativeDiskScanner`: Unprivileged physical disk discovery via `diskutil list -plist physical` + `plutil` and GPT/MBR classification.
    - `NativeAlpineFileStore`: Streams the `alpine-virt` ISO and verifies SHA-256 checksums via CommonCrypto.
    - `NativeQemuManager`: Detects or installs `qemu-system-aarch64` via Homebrew.
    - `NativeApkovlBuilder` & `NativeMountEngine`: Generates the USTAR `apkovl` overlay, manages persistent daemonized QEMU sessions with offline `/dev/vdd` package caching, drives the `virtio-serial` control protocol, and mounts/unmounts Finder volumes over `Ext4Silicon.local`.
    - `NativePrivilegedHelperClient`: Communicates with the Swift LaunchDaemon over `/var/run/ext4silicon-helper.sock` and invokes native macOS `LocalAuthentication`.
    - `NativePreferencesAndLogStore`: Persists non-sensitive preferences (`~/.ext4silicon/settings.properties`) and logs (`~/.ext4silicon/logs/`).
  - `core/src/macosArm64Main/.../core/CoreSwiftBridge.kt` — In-process JSON command/event bridge exported to SwiftUI.
- **`macosApp/` (Native SwiftUI Presentation Layer + macOS Helpers)**:
  - `Sources/App/` — SwiftUI app entry point (`Ext4SiliconApp`), native macOS menu bar commands, and `NativeWindowManager` for secondary native `NSWindow` dialogs.
  - `Sources/CoreBridge/` — `KotlinCoreClient` adapter binding SwiftUI directly to `Ext4SiliconCore.framework`.
  - `Sources/Presentation/` — Feature-organized presentation layer (`Detection/DetectionScreen`, `DetectionState`, `DetectionViewModel`, `Detection/Components/*`, `I18n/AppStrings`, `Theme/Ext4SiliconTheme`).
  - `Helpers/` — Native Swift helper binaries (`ext4silicon-helper.swift`, `ext4silicon-helper-Info.plist`, `ext4silicon-auth.swift`).
  - `Resources/` — Apple HIG squircle icon (`Ext4Silicon.icns`) and Full Disk Access setup illustration (`macos_fda_permission.png`).

---

## Security

- Passphrases and macOS credentials are **never persisted to disk**, **never passed via CLI arguments** (invisible to `ps`), and **redacted from all logs**.
- LUKS passphrases are sent exclusively over a user-owned (`0600`) local `virtio-serial` Unix socket (`ctrl.sock`), and memory buffers (`CharArray` / `ByteArray`) are wiped immediately after use.
- Each mount session generates a unique ephemeral SMB username and 24-character random password.
- The Privileged Helper Daemon verifies the caller UID with `getpeereid`, restricts paths to `<callerHome>/.ext4silicon/`, validates block device paths via strict regex, and only accepts allowlisted actions (`ping`, `probe`, `launch_qemu`, `cleanup_orphan`, `kill_qemu`).

---

## Requirements

- **macOS 14+ on Apple Silicon** (M1, M2, M3, M4 or newer, `arm64`)
- **Homebrew** (to install `qemu` automatically from the in-app setup wizard, or an existing `qemu-system-aarch64` binary)
- **Full Disk Access** permission in **System Settings → Privacy & Security → Full Disk Access** enabled for **`Ext4Silicon`**

---

## Installation

### From GitHub Releases (`.dmg`)

1. Download `Ext4Silicon-1.0.0.dmg` from [Releases](https://github.com/andres04/Ext4Silicon/releases).
2. Drag **Ext4Silicon.app** into **Applications**.
3. If macOS Gatekeeper warns that the build is not notarized, run once in Terminal:
   ```bash
   xattr -cr /Applications/Ext4Silicon.app
   ```
4. Open **Ext4Silicon** from Applications, complete the one-time environment wizard (Alpine Linux ISO + QEMU), and plug in your ext4 drive.

---

## Building from Source

Requires **macOS on Apple Silicon**, **Xcode** (for SwiftUI & Kotlin/Native `macosArm64` linking), and **JDK 21** (for running Gradle).

### Run unit tests

```bash
./gradlew :core:macosArm64Test
```

### Build native `.app` and `.dmg`

```bash
chmod +x macosApp/build-macos-app.sh
./macosApp/build-macos-app.sh 1.0.0
```

The generated bundle and installer will be located at:
```text
macosApp/build/Ext4Silicon.app
macosApp/build/Ext4Silicon-1.0.0.dmg
```

---

## Author

Created by **Andrés Escobar** — [https://github.com/andres04](https://github.com/andres04)

## License

This project is licensed under the **GNU General Public License v3.0 (GPL-3.0)** — see the [LICENSE](LICENSE) file for details.
