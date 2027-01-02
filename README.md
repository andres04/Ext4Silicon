# Ext4Silicon

[![GitHub Sponsors](https://img.shields.io/github/sponsors/andres04?label=Sponsor&logo=githubsponsors&color=ea4aaa)](https://github.com/sponsors/andres04)
[![Ko-fi](https://img.shields.io/badge/Ko--fi-Support-FF5E5B?logo=ko-fi&logoColor=white)](https://ko-fi.com/andres04)
[![PayPal](https://img.shields.io/badge/PayPal-Donate-00457C?logo=paypal&logoColor=white)](https://paypal.me/andresdev04)
[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)

**Linux (ext2/3/4, Btrfs, XFS, F2FS, LVM2), Encrypted (LUKS, BitLocker, VeraCrypt) & NTFS Read/Write drive mounter for macOS on Apple Silicon (M1+)**

Ext4Silicon is a native macOS Apple Silicon (M1 and later) application that detects and mounts Linux **ext2, ext3, ext4, Btrfs, XFS, F2FS**, **LVM2**, **NTFS (Read/Write)**, and **LUKS / BitLocker / VeraCrypt** encrypted drives directly in **macOS Finder** — without requiring VMware Fusion, Parallels, Docker, or kernel extensions.

It pairs a lightweight **SwiftUI** native macOS presentation layer with a statically linked **Kotlin/Native (`macosArm64`)** core (`Ext4SiliconCore.framework`), running a **single shared Alpine Linux (`aarch64`) microVM** on **QEMU HVF** (`Hypervisor.framework`) with **QMP `virtio-scsi` hot-plug** and a private local `vmnet-shared` network bridge exposed cleanly to Finder over SMB (`Ext4Silicon.local`).

---

## Features

- **Single shared Alpine microVM with QMP hot-plug**:
  - The first mount boots one lightweight Alpine microVM (`Ext4Silicon.local`) with a `virtio-scsi-pci` controller.
  - Every additional partition hot-plugs directly into the **same running microVM** via QMP (`blockdev-add` / `device_add scsi-hd`, LUNs `1..250`) in ~1–2 seconds — zero extra VMs, zero extra RAM, and **one unified `Ext4Silicon` server** in Finder's sidebar.
  - Unmounting detaches only that partition (SMB share, filesystem/LVM/cryptsetup, and QMP `device_del` / `blockdev-del`); the microVM powers off automatically once the **last** active partition is unmounted.
- **Multi-filesystem Linux support**: Automatically detects and mounts **ext2, ext3, ext4, Btrfs, XFS, and F2FS** partitions via superblock probing and `blkid`.
- **Instant partition & volume label identification**: When the privileged helper has Full Disk Access, disk scans inspect the first 68 KiB superblock directly in milliseconds (without booting Alpine) to display exact filesystem badges (`EXT4`, `XFS`, `BTRFS`, `F2FS`, `LVM2`, `LUKS`, `BitLocker`, `NTFS`) and real volume labels.
- **NTFS Read/Write on macOS**: Detects external Windows NTFS drives (which macOS mounts read-only), cleanly releases the macOS read-only mount, and remounts them with full **Read/Write** access in Finder via `ntfs-3g` (supporting file & folder creation natively without Finder `-43` errors). Automatically clears safe Windows dirty flags via `ntfsfix -d`, and falls back safely to **read-only** if Windows Fast Startup (`hiberfil.sys`) left the volume hibernated.
- **Containers & encryption (LUKS, LVM2, BitLocker, VeraCrypt)**:
  - **LUKS v1/v2** and **LUKS + LVM2** (standard Ubuntu/Debian/Fedora/Proxmox encrypted installations, with per-slot VG isolation and multi-LV volume groups mounted cleanly as subfolders in Finder).
  - **Windows BitLocker** (`cryptsetup bitlkOpen` — supports both password and 48-digit recovery key, with NTFS/exFAT/FAT mounting).
  - **VeraCrypt / TrueCrypt** (`cryptsetup tcryptOpen --veracrypt`, with a "Mount without password" fallback on unrecognized external partitions).
- **Native Finder integration (`Ext4Silicon.local`)**: Browse, read, and write files directly in Finder, advertised via Bonjour/mDNS with a clean hostname, temporary Desktop shortcuts, and exact `/Volumes/...` path resolution.
- **Pure native Apple Silicon footprint**: Built with SwiftUI + Kotlin/Native (`macosArm64`) — ~12 MB `.app`, ~4.3 MB `.dmg`, and ~55–65 MB idle UI memory (zero JVM / zero Electron).
- **No VMware or Docker required**: Uses `qemu-system-aarch64` with Apple Silicon hardware acceleration (`-accel hvf`) and a minimal ~107 MB `alpine-virt` ISO verified by SHA-256.
- **Offline persistent package cache**: Caches Alpine's `cryptsetup`, `lvm2`, `e2fsprogs`, `btrfs-progs`, `xfsprogs`, `f2fs-tools`, `ntfs-3g`, `ntfs-3g-progs`, `fuse-exfat`, `blkid`, `samba`, and `avahi` packages in a local sparse ext4 image (`/dev/vdc`), making subsequent VM boots fast and 100% offline.
- **Internal dual-boot safety**: Recognizes Linux GPT partitions on internal drives (e.g. Asahi Linux) without touching macOS APFS/EFI partitions or internal Windows partitions.
- **Persistent sessions across app restarts**: Closing Ext4Silicon keeps the shared microVM and Finder volumes alive. Reopening the app automatically recovers all mounted partitions and reconnects cleanly to the running microVM.
- **Low-memory VM**: Uses `virtio-balloon` (`free-page-reporting=on`) so Alpine reclaims temporary Argon2id/boot RAM back to macOS after unlocking encrypted volumes.
- **Native macOS authorization & unified permissions**: Includes a Swift **Privileged Helper Daemon** (`io.github.andres04.ext4silicon.helper`) and native **Touch ID / macOS password** authentication (`LocalAuthentication`), unified under a single **Ext4Silicon** entry in Full Disk Access.
- **9 languages & Light/Dark themes**: English (default), Español, Français, Deutsch, Português, Italiano, 日本語, 한국어, and 中文 (简体), with automatic system locale detection and persisted preferences.

---

## Architecture

### System & Mounting Pipeline

Instead of fragile macOS USB passthrough (`libusb` conflicts with `IOUSBHost`) or Docker/Virtualization.framework (which cannot attach raw physical USB block devices), Ext4Silicon runs **one shared Alpine microVM** and hot-plugs each physical partition via QMP `virtio-scsi`:

```mermaid
flowchart LR
    UI["Ext4Silicon UI\n(Native SwiftUI + AppKit)"]
    Core["Ext4SiliconCore.framework\n(Kotlin/Native macosArm64)"]
    Auth["macOS Touch ID / Auth\n(LocalAuthentication)"]
    Helper["Privileged Helper Daemon\n(Swift LaunchDaemon)"]
    QEMU["Single Shared QEMU HVF (aarch64)\nAlpine Linux microVM"]
    Disks["Physical Partitions\n/dev/rdiskXsY (virtio-scsi LUN 1..N)"]
    SMB["Samba + Avahi (mDNS)\nExt4Silicon.local"]
    Finder["macOS Finder\n/Volumes/<share>"]

    UI -->|In-Process Bridge| Core
    Core -->|Native Auth| Auth
    Core -->|Unix Socket RPC| Helper
    Helper -->|Launches & QMP Hot-Plug\nqmp.sock root 0600| QEMU
    Core <-->|virtio-serial ctrl.sock\nMOUNT / LUKS / UNMOUNT / SHUTDOWN| QEMU
    QEMU <-->|Raw Block I/O| Disks
    QEMU --> SMB
    SMB <-->|Native SMB2/3| Finder
```

### Codebase Architecture (Clean Architecture + MVI)

The repository is cleanly split into two layers following strict Clean Architecture boundaries:

- **`:core` (Kotlin/Native `macosArm64` static framework — `Ext4SiliconCore.framework`)**:
  - `core/src/commonMain/.../domain/` — Pure, platform-agnostic Kotlin domain layer (zero UI strings):
    - `model/`: `DiskModels` (`DiskPartition`, `KnownFilesystem`, `PartitionClassificationReason`), `DiskMetadataModels` (`DiskMetadataSnapshot`, `DiscoveredDisk`, `SuperblockSignature`, `SuperblockProbe`), `PartitionClassificationSpec`, `MountModels` (`MountSession`, `MountProgress`, `EncryptionMode`, typed `MountErrorCode`), `AlpineModels`, `QemuModels`, `AppPreferencesModels`.
    - `repository/`: Domain repository interfaces (`DiskRepository`, `MountRepository`, `AlpineRepository`, `QemuRepository`, `ActivityLogRepository`, `PreferencesRepository`).
    - `usecase/`: Single-responsibility Use Cases (`ClassifyPartitionUseCase`, `DetectExt4DisksUseCase`, `ProbePartitionEncryptionUseCase`, `MountPartitionUseCase`, `UnmountPartitionUseCase`, `DownloadAlpineImageUseCase`, etc.).
    - `di/`: Koin `domainModule`.
  - `core/src/commonMain/.../data/` — Pure data-access repositories, atomic DataSource contracts (`DiskDiscoveryDataSource`, `PartitionProbeDataSource`, `MountEngine`), DTO/binary parsers (`DiskutilJsonParser`, `SuperblockHeaderParser`, `AlpineReleaseParser`), Ktor `AlpineApi`, and Koin `dataModule`.
  - `core/src/macosArm64Main/.../data/` — Native macOS adapters using Foundation/POSIX/Ktor Darwin:
    - `NativeDiskutilDataSource` & `NativePartitionProbeDataSource`: Atomic OS disk discovery (`diskutil` + `plutil`) and read-only superblock/label probing via the privileged helper.
    - `NativeMountEngine` + modular `datasource/mount/` components:
      - `MountEngineModels`: Shared VM & slot models and constants.
      - `VirtioControlChannel`: Low-level Unix domain socket I/O for `ctrl.sock` with automatic wire-buffer wiping.
      - `MountSessionStore`: Persistence of shared VM & mounted slot metadata (never persists secrets) and Desktop symlinks.
      - `SmbFinderMounter`: mDNS resolution (`Ext4Silicon.local`), AppleScript Finder mounting (`POSIX path of`), and fast `/sbin/umount`.
      - `AlpineVmLifecycleManager`: Kernel/initramfs extraction, offline `/dev/vdc` package cache, `apkovl` generation, shared VM boot/reconnection, and clean shutdown.
      - `AlpineGuestScriptLoader`: Loads the bundled POSIX shell agent `alpine-guest-agent.sh`.
    - `NativePrivilegedHelperClient`, `NativeApkovlBuilder`, `NativeAlpineFileStore`, `NativeQemuManager`, `NativePreferencesAndLogStore`.
  - `core/src/macosArm64Main/.../core/CoreSwiftBridge.kt` — In-process JSON command/event bridge exported to SwiftUI.
- **`macosApp/` (Native SwiftUI Presentation Layer + macOS Helpers + Guest Agent)**:
  - `Sources/App/` — SwiftUI app entry point (`Ext4SiliconApp`), native macOS menu bar commands, and `NativeWindowManager` for secondary native `NSWindow` dialogs.
  - `Sources/CoreBridge/` — `KotlinCoreClient` adapter binding SwiftUI directly to `Ext4SiliconCore.framework`.
  - `Sources/Presentation/` — Feature-organized presentation layer (`Detection/DetectionScreen`, `DetectionState`, `DetectionViewModel`, `Detection/Components/*`, `I18n/AppStrings`, `Theme/Ext4SiliconTheme`).
  - `Helpers/` — Native Swift helper binaries (`ext4silicon-helper.swift`, `ext4silicon-helper-Info.plist`, `ext4silicon-auth.swift`).
  - `Resources/` — Apple HIG squircle icon (`Ext4Silicon.icns`), Full Disk Access setup illustration (`macos_fda_permission.png`), and the external POSIX Alpine guest agent (`guest/alpine-guest-agent.sh`).

---

## Security

- Passphrases, BitLocker recovery keys, and SMB credentials are **never persisted to disk**, **never passed via CLI arguments** (invisible to `ps`), and **redacted from all logs**.
- Decryption secrets are sent exclusively over a user-owned (`0600`) local `virtio-serial` Unix socket (`ctrl.sock`), and memory buffers (`CharArray` / `ByteArray`) are wiped immediately after use.
- Each shared VM lifecycle generates ephemeral in-memory SMB credentials (never written to disk) shared cleanly across active Finder mounts.
- The QEMU QMP socket (`qmp.sock`) is restricted to **`root` only (`0600`)**, so only the Privileged Helper Daemon can attach or detach block devices.
- The Privileged Helper Daemon verifies the caller UID with `getpeereid`, restricts paths to `<callerHome>/.ext4silicon/`, validates device nodes and slot IDs via strict regex, and only accepts allowlisted actions (`ping`, `probe`, `launch_qemu`, `attach_disk`, `detach_disk`, `cleanup_orphan`, `kill_qemu`).

---

## Requirements

- **macOS 14+ on Apple Silicon** (M1, M2, M3, M4 or newer, `arm64`)
- **Homebrew** (to install `qemu` automatically from the in-app setup wizard, or an existing `qemu-system-aarch64` binary)
- **Full Disk Access** permission in **System Settings → Privacy & Security → Full Disk Access** enabled for **`Ext4Silicon`**

---

## Installation

### From GitHub Releases (`.dmg`)

1. Download `Ext4Silicon-1.1.0.dmg` from [Releases](https://github.com/andres04/Ext4Silicon/releases).
2. Drag **Ext4Silicon.app** into **Applications**.
3. If macOS Gatekeeper warns that the build is not notarized, run once in Terminal:
   ```bash
   xattr -cr /Applications/Ext4Silicon.app
   ```
4. Open **Ext4Silicon** from Applications, complete the one-time environment wizard (Alpine Linux ISO + QEMU), and plug in your Linux or NTFS drive.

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
./macosApp/build-macos-app.sh 1.1.0
```

The generated bundle and installer will be located at:
```text
macosApp/build/Ext4Silicon.app
macosApp/build/Ext4Silicon-1.1.0.dmg
macosApp/build/Ext4Silicon-1.1.0.dmg.sha256
```

---

## Support

If **Ext4Silicon** saves you time, you can support its ongoing development via [GitHub Sponsors](https://github.com/sponsors/andres04), [Ko-fi](https://ko-fi.com/andres04), or [PayPal](https://paypal.me/andresdev04).

## Author

Created by **Andrés Escobar** — [https://github.com/andres04](https://github.com/andres04)

## License

This project is licensed under the **GNU General Public License v3.0 (GPL-3.0)** — see the [LICENSE](LICENSE) file for details.
