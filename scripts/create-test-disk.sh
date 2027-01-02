#!/usr/bin/env bash
# Internal QA helper: creates a sparse multi-partition virtual disk image containing
# ext4, ext3, ext2, Btrfs, XFS, F2FS, NTFS, and LUKS+LVM2 (with 2 LVs: ext4 + Btrfs),
# formats it inside our cached Alpine microVM (no sudo required), and attaches it to macOS
# via `hdiutil attach -nomount` for testing Ext4Silicon without touching any physical drive.
#
# Usage:
#   ./scripts/create-test-disk.sh [output_img_path]
#   Default output: /tmp/ext4silicon-test-disk.img
#   LUKS passphrase for partition 8 (LUKS+LVM2): test1234
set -euo pipefail

IMG_PATH="${1:-/tmp/ext4silicon-test-disk.img}"
QEMU_BIN="$(command -v qemu-system-aarch64 || echo /opt/homebrew/bin/qemu-system-aarch64)"
ISO_PATH="$(ls -1 "$HOME/.ext4silicon/alpine"/alpine-virt-*-aarch64.iso 2>/dev/null | head -n 1 || true)"
CACHE_IMG="$(ls -1 "$HOME/.ext4silicon/vm/cache"/*-pkgcache.img 2>/dev/null | head -n 1 || true)"

if [[ ! -x "$QEMU_BIN" ]]; then
    echo "ERROR: qemu-system-aarch64 not found at $QEMU_BIN"
    exit 1
fi
if [[ -z "$ISO_PATH" || ! -f "$ISO_PATH" ]]; then
    echo "ERROR: Cached Alpine ISO not found in ~/.ext4silicon/alpine/. Download Alpine in Ext4Silicon first."
    exit 1
fi

WORK_DIR="$(mktemp -d /tmp/ext4silicon-mkdisk.XXXXXX)"
trap 'rm -rf "$WORK_DIR"' EXIT

echo "==> 1/4 Extracting Alpine kernel & initramfs..."
BOOT_DIR="$WORK_DIR/boot"
mkdir -p "$BOOT_DIR"
bsdtar -xf "$ISO_PATH" -C "$BOOT_DIR" boot/vmlinuz-virt boot/initramfs-virt

echo "==> 2/4 Creating 1.6 GB sparse raw disk image at $IMG_PATH..."
# Detach if previously attached
EXISTING_DEV="$(hdiutil info | awk -v p="$IMG_PATH" '$0 ~ p {found=1} found && /^\/dev\/disk[0-9]+/ {print $1; exit}')"
if [[ -n "${EXISTING_DEV:-}" ]]; then
    hdiutil detach -force "$EXISTING_DEV" >/dev/null 2>&1 || true
fi
rm -f "$IMG_PATH"
truncate -s 1600M "$IMG_PATH"

echo "==> 3/4 Building Alpine formatting overlay & formatting 8 partitions inside QEMU HVF..."
OVL_ROOT="$WORK_DIR/ovl_root"
OVL_DIR="$WORK_DIR/ovl"
mkdir -p "$OVL_ROOT/etc/network" "$OVL_ROOT/etc/apk" "$OVL_ROOT/etc/runlevels/sysinit" "$OVL_ROOT/etc/runlevels/default" "$OVL_ROOT/etc/local.d" "$OVL_DIR"

printf 'ext4silicon-mkdisk\n' > "$OVL_ROOT/etc/hostname"
cat <<'EOF' > "$OVL_ROOT/etc/network/interfaces"
auto lo
iface lo inet loopback

auto eth0
iface eth0 inet dhcp
EOF
cat <<'EOF' > "$OVL_ROOT/etc/apk/repositories"
https://dl-cdn.alpinelinux.org/alpine/latest-stable/main
https://dl-cdn.alpinelinux.org/alpine/latest-stable/community
EOF
ln -s /etc/init.d/modloop "$OVL_ROOT/etc/runlevels/sysinit/modloop"
ln -s /etc/init.d/networking "$OVL_ROOT/etc/runlevels/default/networking"
ln -s /etc/init.d/local "$OVL_ROOT/etc/runlevels/default/local"

cat <<'GUEST_EOF' > "$OVL_ROOT/etc/local.d/mktestdisk.start"
#!/bin/sh
set -u
exec >/dev/ttyAMA0 2>&1

echo "[mkdisk] Installing formatting tools..."
apk add --no-cache sfdisk e2fsprogs btrfs-progs xfsprogs f2fs-tools ntfs-3g-progs ntfs-3g cryptsetup lvm2 blkid >/tmp/apk.log 2>&1 || {
  echo "[mkdisk] ERROR: apk add failed:"
  cat /tmp/apk.log
  poweroff -f
  exit 1
}

modprobe ext4 btrfs xfs f2fs dm-crypt dm_mod fuse 2>/dev/null || true
mdev -s

DEV="/dev/vdc"
if [ ! -b "$DEV" ]; then
  echo "[mkdisk] ERROR: $DEV not found"
  poweroff -f
  exit 1
fi

echo "[mkdisk] Creating GPT partition table (8 partitions)..."
# Partitions:
#  1: 120M ext4      (Linux filesystem)
#  2: 120M ext3      (Linux filesystem)
#  3: 100M ext2      (Linux filesystem)
#  4: 180M Btrfs     (Linux filesystem)
#  5: 320M XFS       (Linux filesystem, XFS requires >= 300M)
#  6: 120M F2FS      (Linux filesystem)
#  7: 120M NTFS      (Microsoft Basic Data)
#  8: rest LUKS+LVM2 (Linux LUKS, passphrase: test1234 -> lv_root ext4 + lv_home btrfs)
sfdisk "$DEV" <<'SFDISK'
label: gpt
size=120M, type=0FC63DAF-8483-4772-8E79-3D69D8477DE4, name="TEST_EXT4"
size=120M, type=0FC63DAF-8483-4772-8E79-3D69D8477DE4, name="TEST_EXT3"
size=100M, type=0FC63DAF-8483-4772-8E79-3D69D8477DE4, name="TEST_EXT2"
size=180M, type=0FC63DAF-8483-4772-8E79-3D69D8477DE4, name="TEST_BTRFS"
size=320M, type=0FC63DAF-8483-4772-8E79-3D69D8477DE4, name="TEST_XFS"
size=120M, type=0FC63DAF-8483-4772-8E79-3D69D8477DE4, name="TEST_F2FS"
size=120M, type=EBD0A0A2-B9E5-4433-87C0-68B6B72699C7, name="TEST_NTFS"
type=CA7D7CCB-63ED-4C53-861C-1742536059CC, name="TEST_LUKS_LVM"
SFDISK

sleep 1
mdev -s

seed_file() {
  _dev="$1"
  _fs="$2"
  _name="$3"
  mkdir -p /mnt/seed
  if [ "$_fs" = "ntfs" ]; then
    mount -t ntfs-3g "$_dev" /mnt/seed
  else
    mount -t "$_fs" "$_dev" /mnt/seed
  fi
  printf 'Ext4Silicon v1.1.0 QA test volume (%s)\n' "$_name" > "/mnt/seed/hello-${_name}.txt"
  sync
  umount /mnt/seed
}

echo "[mkdisk] Formatting vdc1 (ext4)..."
mkfs.ext4 -q -F -L TEST_EXT4 /dev/vdc1
seed_file /dev/vdc1 ext4 ext4

echo "[mkdisk] Formatting vdc2 (ext3)..."
mkfs.ext3 -q -F -L TEST_EXT3 /dev/vdc2
seed_file /dev/vdc2 ext3 ext3

echo "[mkdisk] Formatting vdc3 (ext2)..."
mkfs.ext2 -q -F -L TEST_EXT2 /dev/vdc3
seed_file /dev/vdc3 ext2 ext2

echo "[mkdisk] Formatting vdc4 (btrfs)..."
mkfs.btrfs -q -f -L TEST_BTRFS /dev/vdc4
seed_file /dev/vdc4 btrfs btrfs

echo "[mkdisk] Formatting vdc5 (xfs)..."
mkfs.xfs -q -f -L TEST_XFS /dev/vdc5
seed_file /dev/vdc5 xfs xfs

echo "[mkdisk] Formatting vdc6 (f2fs)..."
mkfs.f2fs -q -f -l TEST_F2FS /dev/vdc6
seed_file /dev/vdc6 f2fs f2fs

echo "[mkdisk] Formatting vdc7 (ntfs)..."
mkfs.ntfs -Q -F -L TEST_NTFS /dev/vdc7 >/dev/null
seed_file /dev/vdc7 ntfs ntfs

echo "[mkdisk] Formatting vdc8 (LUKS2 + LVM2 with lv_root ext4 & lv_home btrfs, passphrase=test1234)..."
printf '%s' 'test1234' | DM_UDEV_DISABLE_SYNC=1 cryptsetup luksFormat --type luks2 --pbkdf pbkdf2 --batch-mode --key-file=- /dev/vdc8
printf '%s' 'test1234' | DM_UDEV_DISABLE_SYNC=1 cryptsetup luksOpen --key-file=- /dev/vdc8 qa_luks
LVM_SUPPRESS_FD_WARNINGS=1 pvcreate -q -f --config 'activation{udev_sync=0 udev_rules=0}' /dev/mapper/qa_luks
LVM_SUPPRESS_FD_WARNINGS=1 vgcreate -q --config 'activation{udev_sync=0 udev_rules=0}' qa_vg /dev/mapper/qa_luks
LVM_SUPPRESS_FD_WARNINGS=1 lvcreate -q -L 160M -n lv_root --config 'activation{udev_sync=0 udev_rules=0}' qa_vg
LVM_SUPPRESS_FD_WARNINGS=1 lvcreate -q -l 100%FREE -n lv_home --config 'activation{udev_sync=0 udev_rules=0}' qa_vg
mkfs.ext4 -q -F -L QA_LVM_ROOT /dev/qa_vg/lv_root
seed_file /dev/qa_vg/lv_root ext4 lvm-root-ext4
mkfs.btrfs -q -f -L QA_LVM_HOME /dev/qa_vg/lv_home
seed_file /dev/qa_vg/lv_home btrfs lvm-home-btrfs
LVM_SUPPRESS_FD_WARNINGS=1 vgchange -an --config 'activation{udev_sync=0 udev_rules=0}' qa_vg
DM_UDEV_DISABLE_SYNC=1 cryptsetup close qa_luks

sync
echo "[mkdisk] Summary (blkid):"
blkid /dev/vdc*
echo "[mkdisk] DONE_OK"
poweroff -f
GUEST_EOF
chmod 755 "$OVL_ROOT/etc/local.d/mktestdisk.start"

(cd "$OVL_ROOT" && COPYFILE_DISABLE=1 tar -czf "$OVL_DIR/ext4silicon.apkovl.tar.gz" etc)

"$QEMU_BIN" \
    -M virt,highmem=on \
    -accel hvf \
    -cpu host \
    -smp 2 \
    -m 1024 \
    -kernel "$BOOT_DIR/boot/vmlinuz-virt" \
    -initrd "$BOOT_DIR/boot/initramfs-virt" \
    -append "console=ttyAMA0 alpine_dev=vda:iso9660 modloop=/boot/modloop-virt modules=loop,squashfs,iso9660,virtio_blk,virtio_net,af_packet,ext4,dm_crypt" \
    -drive "file=$ISO_PATH,format=raw,readonly=on,if=virtio" \
    -drive "file=fat:ro:$OVL_DIR,format=raw,if=virtio,readonly=on" \
    -drive "file=$IMG_PATH,format=raw,if=virtio" \
    -netdev user,id=net0 \
    -device virtio-net-pci,netdev=net0 \
    -display none \
    -nographic \
    -no-reboot | tee "$WORK_DIR/mkdisk.log" | grep -E '^\[mkdisk\]|^/dev/vdc'

if ! grep -q "DONE_OK" "$WORK_DIR/mkdisk.log"; then
    echo "ERROR: Virtual test disk formatting did not complete cleanly. Full log:"
    tail -n 40 "$WORK_DIR/mkdisk.log"
    exit 1
fi

echo ""
echo "==> 4/4 Attaching virtual disk image in macOS via hdiutil..."
ATTACHED_DEV="$(hdiutil attach -imagekey diskimage-class=CRawDiskImage -nomount "$IMG_PATH" | awk 'NR==1 {print $1}')"
echo "Attached virtual test disk at: $ATTACHED_DEV"
diskutil list "$ATTACHED_DEV"

echo ""
echo "=================================================================="
echo "READY FOR INTERNAL QA TESTING!"
echo "  Virtual disk: $ATTACHED_DEV ($IMG_PATH)"
echo "  Partitions:   s1=ext4, s2=ext3, s3=ext2, s4=Btrfs, s5=XFS,"
echo "                s6=F2FS, s7=NTFS, s8=LUKS+LVM2 (passphrase: test1234)"
echo ""
echo "Launch Ext4Silicon with virtual disks visible (internal QA mode):"
echo "  EXT4SILICON_INCLUDE_VIRTUAL_DISKS=1 /Applications/Ext4Silicon.app/Contents/MacOS/Ext4Silicon"
echo ""
echo "When finished testing, detach and remove the virtual disk:"
echo "  hdiutil detach $ATTACHED_DEV && rm -f $IMG_PATH"
echo "=================================================================="
