# Ext4Silicon

**Ext4 partition mounter for macOS on Apple Silicon (M1+)**

Ext4Silicon is a macOS desktop application for Apple Silicon (M1 and later) that detects and mounts Linux **ext4** and **LUKS-encrypted ext4** drives directly in **macOS Finder** — without requiring VMware Fusion, Parallels, or Docker.

It runs a lightweight embedded **Alpine Linux (`aarch64`)** microVM on **QEMU HVF** (`Hypervisor.framework`) with direct block-device access (`virtio-blk`) and a private local `vmnet-shared` network bridge to expose the mounted volume cleanly to Finder over SMB.

---

## Features

- **Native Finder integration**: Browse, read, and write files on ext4 and LUKS-encrypted drives directly in Finder, with a temporary Desktop shortcut and sidebar access.
- **No VMware or Docker required**: Uses `qemu-system-aarch64` with Apple Silicon hardware acceleration (`-accel hvf`) and a minimal ~107 MB `alpine-virt` ISO verified by SHA-256.
- **LUKS & plain ext4 support**: Automatically detects whether a partition is LUKS-encrypted or plain ext4 before mounting; prompts for the passphrase only when encrypted.
- **Internal dual-boot safety**: Recognizes Linux GPT partitions on internal drives (e.g. Asahi Linux) and mounts them **read-only** without touching macOS partitions.
- **Persistent sessions**: Closing the Ext4Silicon window keeps the Alpine microVM and Finder volume alive (0 MB UI RAM). Reopening the app automatically re-attaches to active sessions for safe unmounting.
- **Low-memory footprint**: Uses `virtio-balloon` (`free-page-reporting=on`) so Alpine reclaims temporary Argon2id/boot RAM back to macOS after unlocking LUKS, plus ProGuard-optimized release builds.
- **Native macOS authorization**: Packaged `.app` builds include a Swift **Privileged Helper Daemon** (`io.github.andres04.ext4silicon.helper`) and native **Touch ID / macOS password** authentication (`LocalAuthentication`).
- **Safe unmounting**: Unmounts macOS `/Volumes/<share>` first, then cleanly unmounts ext4, closes LUKS (`cryptsetup luksClose`), and shuts down the microVM. If files or Finder windows are still open, it keeps the VM alive to prevent data loss.
- **9 languages & Light/Dark themes**: English (default), Español, Français, Deutsch, Português, Italiano, 日本語, 한국어, and 中文 (简体), with automatic system locale detection and persisted theme/language preferences.

---

## Architecture

### System & Mounting Pipeline

Instead of fragile macOS USB passthrough (`libusb` conflicts with `IOUSBHost`) or Docker/Virtualization.framework (which cannot attach raw physical USB block devices), Ext4Silicon attaches the raw partition directly to a lightweight Alpine microVM via `virtio-blk`:

```mermaid
flowchart LR
    UI["Ext4Silicon UI\n(Compose Multiplatform Desktop)"]
    Auth["macOS Touch ID / Auth\n(LocalAuthentication)"]
    Helper["Privileged Helper Daemon\n(Swift LaunchDaemon)"]
    QEMU["QEMU HVF (aarch64)\nAlpine Linux microVM"]
    Disk["Physical Drive\n/dev/rdiskXsY (virtio-blk)"]
    SMB["Samba (port 445)\nvmnet-shared local IP"]
    Finder["macOS Finder\n/Volumes/<share>"]

    UI -->|Native Auth| Auth
    UI -->|Unix Socket RPC| Helper
    Helper -->|Launches detached| QEMU
    UI <-->|virtio-serial ctrl.sock\nLUKS & UNMOUNT| QEMU
    QEMU <-->|Raw Block I/O| Disk
    QEMU --> SMB
    SMB <-->|Native SMB2/3| Finder
```

### Codebase Architecture (Clean Architecture + MVI)

The project is organized as a Kotlin Multiplatform (JVM/Desktop) codebase following **Clean Architecture** and **MVI**:

- **`shared/src/commonMain/.../domain/`** — Pure Kotlin domain models (`DiskPartition`, `MountSession`, `AlpineRelease`, `AppPreferences`), repository interfaces, and single-responsibility Use Cases (zero UI, network, or JVM dependencies).
- **`shared/src/commonMain/.../data/` & `shared/src/jvmMain/.../data/`** — Data sources and repository implementations:
  - `MacDiskScanner` & `DiskutilJsonParser`: Unprivileged physical disk discovery via `diskutil list -plist physical` + `plutil`, GPT/MBR classification, and superblock inspection (`0xEF53` / `LUKS\xBA\xBE`).
  - `AlpineApi` & `MacAlpineFileStore`: Fetches the official Alpine `aarch64` manifest, streams the `alpine-virt` ISO, and verifies SHA-256 checksums.
  - `MacQemuManager`: Detects or installs `qemu-system-aarch64` via Homebrew.
  - `ApkovlBuilder` & `MacMountEngine`: Generates an in-memory USTAR `apkovl` overlay, manages persistent daemonized QEMU sessions, runs the `virtio-serial` control protocol, and mounts/unmounts Finder volumes.
  - `PrivilegedHelperClient`: Communicates with the Swift LaunchDaemon over `/var/run/ext4silicon-helper.sock` and invokes native macOS `LocalAuthentication` in packaged `.app` builds.
  - `MacPreferencesStore` & `MacActivityLogStore`: Persists non-sensitive preferences (`~/.ext4silicon/settings.properties`) and rotating logs (`~/.ext4silicon/logs/ext4silicon.log`).
- **`shared/src/commonMain/.../presentation/`** — Unidirectional MVI (`DetectionViewModel`, `DetectionState`, `DetectionEvents`), stateless Compose Multiplatform UI components, Dark/Light theme (`Ext4SiliconTheme`), wireframe vector logo (`Ext4SiliconLogo`), and 9-language typed i18n (`AppStrings`).
- **`desktopApp/`** — macOS desktop entry point (`MainKt`), Gradle DMG/ProGuard packaging, app icon (`Ext4Silicon.icns`), and native Swift sources (`desktopApp/native/macos/ext4silicon-helper.swift`, `ext4silicon-auth.swift`).

---

## Security

- Passphrases and macOS credentials are **never persisted to disk**, **never passed via CLI arguments** (invisible to `ps`), and **redacted from all logs**.
- LUKS passphrases are sent exclusively over a user-owned (`0600`) local `virtio-serial` Unix socket (`ctrl.sock`), and memory buffers (`CharArray` / `ByteArray`) are wiped immediately after use.
- Each mount session generates a unique ephemeral SMB username and 24-character random password.
- The Privileged Helper Daemon verifies the caller UID with `getpeereid`, restricts paths to `<callerHome>/.ext4silicon/`, validates block device paths via strict regex, and only accepts allowlisted actions (`ping`, `probe`, `launch_qemu`, `cleanup_orphan`, `kill_qemu`).

---

## Requirements

- **macOS on Apple Silicon** (M1, M2, M3, M4 or newer, `arm64`)
- **Homebrew** (to install `qemu` automatically from the in-app setup wizard, or an existing `qemu-system-aarch64` binary)
- **Full Disk Access** permission in **System Settings → Privacy & Security → Full Disk Access** enabled for:
  - `Ext4Silicon`
  - `io.github.andres04.ext4silicon.helper` (installed automatically on first mount)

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

Requires **JDK 17+** (JDK 21 recommended) and **Xcode Command Line Tools** (`swiftc` for the macOS helper binaries).

### Run unit tests

```bash
./gradlew :shared:jvmTest
```

### Run in development mode

> Grant Full Disk Access to Terminal when testing raw block-device mounts from development mode.

```bash
./gradlew --no-daemon :desktopApp:run
```

### Build optimized Release DMG (ProGuard + Swift helpers)

```bash
./gradlew :desktopApp:packageReleaseDmg
```

The generated installer will be located at:
```text
desktopApp/build/compose/binaries/main-release/dmg/Ext4Silicon-1.0.0.dmg
```

---

## Author

Created by **Andrés Escobar** — [https://github.com/andres04](https://github.com/andres04)

## License

This project is licensed under the **GNU General Public License v3.0 (GPL-3.0)** — see the [LICENSE](LICENSE) file for details.
