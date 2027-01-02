#!/bin/sh
# Ext4Silicon — Single Shared Alpine Linux Guest Agent (Multi-Slot QMP Hot-Plug)
# Bundled into localhost.apkovl.tar.gz at /etc/local.d/ext4silicon.start
set -u

PKG_CACHE_VERSION="@@PKG_CACHE_VERSION@@"

modprobe virtio_console 2>/dev/null || true
modprobe virtio_scsi 2>/dev/null || true
modprobe sd_mod 2>/dev/null || true
modprobe ext4 2>/dev/null || true
modprobe dm-crypt 2>/dev/null || true
mdev -s

PORT=""
for i in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15; do
  for p in /sys/class/virtio-ports/vport*; do
    if [ -f "$p/name" ] && [ "$(cat "$p/name" 2>/dev/null)" = "ext4silicon.ctrl" ]; then
      CAND="/dev/$(basename "$p")"
      if [ -c "$CAND" ]; then
        PORT="$CAND"
        break 2
      fi
    fi
  done
  sleep 0.2
done

if [ -z "$PORT" ]; then
  poweroff -f
  exit 1
fi

exec 3<>"$PORT"
send() { printf '%s\n' "$1" >&3; }

send "STATE:BOOTED"

VM_IP=""
for i in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15; do
  VM_IP="$(ip -4 -o addr show dev eth0 2>/dev/null | awk '{print $4}' | cut -d/ -f1 | head -n 1)"
  [ -n "$VM_IP" ] && break
  sleep 0.3
done
[ -n "$VM_IP" ] && send "STATE:VM_IP=$VM_IP"

HOST_NAME="Ext4Silicon"
while IFS= read -r line <&3; do
  line="$(printf '%s' "$line" | tr -d '\r')"
  case "$line" in
    INIT_END) break ;;
    HOST_NAME=*) HOST_NAME="${line#HOST_NAME=}" ;;
  esac
done

hostname "$HOST_NAME" 2>/dev/null || true

CORE_PKGS="cryptsetup samba-server samba-common-tools e2fsprogs avahi blkid lvm2"
EXTRA_PKGS="btrfs-progs xfsprogs f2fs-tools ntfs-3g ntfs-3g-progs fuse-exfat"
ALL_PKGS="$CORE_PKGS $EXTRA_PKGS"
# Shared VM virtio-blk layout: vda=ISO, vdb=apkovl, vdc=pkgcache.img
CACHE_DEV="/dev/vdc"
CACHE_MNT="/mnt/pkgcache"
CACHE_INSTALLED=0

for i in 1 2 3 4 5; do
  [ -b "$CACHE_DEV" ] && break
  mdev -s
  sleep 0.1
done

if [ -b "$CACHE_DEV" ]; then
  mkdir -p "$CACHE_MNT"
  if mount -t ext4 -o ro "$CACHE_DEV" "$CACHE_MNT" >/dev/null 2>&1; then
    if [ "$(cat "$CACHE_MNT/.ready" 2>/dev/null || true)" = "$PKG_CACHE_VERSION" ] && ls "$CACHE_MNT/apks/"*.apk >/dev/null 2>&1; then
      send "STATE:INSTALLING_PACKAGES_CACHED"
      if apk add --no-network --cache-dir "$CACHE_MNT/apks" $ALL_PKGS >/tmp/apk.log 2>&1 || \
         apk add --no-network --no-cache --allow-untrusted "$CACHE_MNT/apks/"*.apk >/tmp/apk.log 2>&1; then
        CACHE_INSTALLED=1
        send "STATE:CACHE_HIT"
      else
        send "STATE:CACHE_INVALID"
      fi
    fi
    umount "$CACHE_MNT" >/dev/null 2>&1 || true
  fi
fi

if [ "$CACHE_INSTALLED" != "1" ]; then
  send "STATE:INSTALLING_PACKAGES"
  mkdir -p /tmp/apkcache
  rm -rf /etc/apk/cache
  ln -s /tmp/apkcache /etc/apk/cache
  if ! apk add --cache-dir /tmp/apkcache $ALL_PKGS >/tmp/apk.log 2>&1; then
    if ! apk add --cache-dir /tmp/apkcache $CORE_PKGS >/tmp/apk.log 2>&1; then
      send "ERROR:apk add failed: $(tail -n 2 /tmp/apk.log | tr '\n' ' ')"
      poweroff -f
      exit 1
    fi
    for pkg in $EXTRA_PKGS; do
      apk add --cache-dir /tmp/apkcache "$pkg" >/dev/null 2>&1 || true
    done
  fi

  if [ -b "$CACHE_DEV" ] && [ "$(cat /sys/block/vdc/ro 2>/dev/null || echo 1)" != "1" ]; then
    if ! ls /tmp/apkcache/*.apk >/dev/null 2>&1; then
      apk fetch --recursive -o /tmp/apkcache $CORE_PKGS >/dev/null 2>&1 || true
      for pkg in $EXTRA_PKGS; do
        apk fetch --recursive -o /tmp/apkcache "$pkg" >/dev/null 2>&1 || true
      done
    fi
    if ls /tmp/apkcache/*.apk >/dev/null 2>&1; then
      if mkfs.ext4 -F -q -L EXT4SILICON_PKGS "$CACHE_DEV" >/dev/null 2>&1 && \
         mount -t ext4 "$CACHE_DEV" "$CACHE_MNT" >/dev/null 2>&1; then
        mkdir -p "$CACHE_MNT/apks"
        cp /tmp/apkcache/*.apk "$CACHE_MNT/apks/" 2>/dev/null || true
        cp /tmp/apkcache/APKINDEX* "$CACHE_MNT/apks/" 2>/dev/null || true
        printf '%s\n' "$PKG_CACHE_VERSION" > "$CACHE_MNT/.ready"
        sync
        umount "$CACHE_MNT" >/dev/null 2>&1 || true
        send "STATE:CACHE_SAVED"
      fi
    fi
  fi
  rm -rf /tmp/apkcache
fi
send "STATE:PACKAGES_OK"

mkdir -p /etc/samba/shares /var/log/samba /run/samba /var/lib/samba/private /mnt/shares /run/ext4silicon
cat <<EOF > /etc/samba/global.conf
[global]
  workgroup = WORKGROUP
  netbios name = $HOST_NAME
  server string = $HOST_NAME
  server min protocol = SMB2
  map to guest = never
  vfs objects = fruit streams_xattr
  fruit:metadata = stream
  fruit:posix_rename = yes
  fruit:model = MacPro
  load printers = no
  disable spoolss = yes

EOF
cp /etc/samba/global.conf /etc/samba/smb.conf

mkdir -p /etc/avahi/services /run/avahi-daemon
cat <<EOF > /etc/avahi/avahi-daemon.conf
[server]
host-name=$HOST_NAME
domain-name=local
use-ipv4=yes
use-ipv6=no
allow-interfaces=eth0
enable-dbus=no
ratelimit-interval-usec=1000000
ratelimit-burst=1000

[publish]
publish-addresses=yes
publish-hinfo=no
publish-workstation=no
publish-domain=yes
EOF
cat <<EOF > /etc/avahi/services/smb.service
<?xml version="1.0" standalone='no'?>
<!DOCTYPE service-group SYSTEM "avahi-service.dtd">
<service-group>
  <name>$HOST_NAME</name>
  <service>
    <type>_smb._tcp</type>
    <port>445</port>
  </service>
  <service>
    <type>_device-info._tcp</type>
    <port>0</port>
    <txt-record>model=MacPro7,1@ECOLOR=226,226,224</txt-record>
  </service>
</service-group>
EOF
avahi-daemon --no-drop-root -D 3>&- >/tmp/avahi.log 2>&1 || true

smbd --foreground --no-process-group 3>&- >/tmp/smbd.log 2>&1 &
SMBD_PID=$!
SMB_UP=0
for i in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15; do
  if ! kill -0 "$SMBD_PID" 2>/dev/null; then break; fi
  if nc -z 127.0.0.1 445 >/dev/null 2>&1; then SMB_UP=1; break; fi
  sleep 0.25
done
if [ "$SMB_UP" != "1" ]; then
  send "ERROR:smbd failed to start: $(tail -n 3 /tmp/smbd.log | tr '\n' ' ')"
  poweroff -f
  exit 4
fi

modprobe virtio_balloon 2>/dev/null || true
sync
echo 3 > /proc/sys/vm/drop_caches 2>/dev/null || true
send "STATE:VM_READY"

reload_samba_config() {
  cat /etc/samba/global.conf > /etc/samba/smb.conf.tmp
  for sf in /etc/samba/shares/*.conf; do
    [ -f "$sf" ] && cat "$sf" >> /etc/samba/smb.conf.tmp
  done
  mv /etc/samba/smb.conf.tmp /etc/samba/smb.conf
  smbcontrol all reload-config >/dev/null 2>&1 || kill -HUP "$SMBD_PID" 2>/dev/null || true
}

mount_one_fs() {
  _dev="$1"
  _dir="$2"
  _fs="$3"
  _ro="$4"
  mkdir -p "$_dir"
  _opts=""
  [ "$_ro" = "1" ] && _opts="-o ro"

  case "$_fs" in
    ext2|ext3|ext4)
      modprobe ext4 2>/dev/null || true
      mount -t "$_fs" $_opts "$_dev" "$_dir" >/tmp/mount.log 2>&1 && return 0
      [ "$_ro" = "1" ] && mount -t "$_fs" -o ro,norecovery "$_dev" "$_dir" >/tmp/mount.log 2>&1 && return 0
      mount -t ext4 $_opts "$_dev" "$_dir" >/tmp/mount.log 2>&1 && return 0
      ;;
    btrfs)
      modprobe btrfs 2>/dev/null || true
      btrfs device scan "$_dev" >/dev/null 2>&1 || true
      mount -t btrfs $_opts "$_dev" "$_dir" >/tmp/mount.log 2>&1 && return 0
      [ "$_ro" = "1" ] && mount -t btrfs -o ro,norecovery "$_dev" "$_dir" >/tmp/mount.log 2>&1 && return 0
      ;;
    xfs)
      modprobe xfs 2>/dev/null || true
      mount -t xfs $_opts "$_dev" "$_dir" >/tmp/mount.log 2>&1 && return 0
      [ "$_ro" = "1" ] && mount -t xfs -o ro,norecovery "$_dev" "$_dir" >/tmp/mount.log 2>&1 && return 0
      ;;
    f2fs)
      modprobe f2fs 2>/dev/null || true
      mount -t f2fs $_opts "$_dev" "$_dir" >/tmp/mount.log 2>&1 && return 0
      ;;
    ntfs)
      modprobe fuse 2>/dev/null || true
      modprobe ntfs3 2>/dev/null || true
      if [ "$_ro" = "1" ]; then
        mount -t ntfs-3g -o ro,uid=0,gid=0 "$_dev" "$_dir" 3>&- >/tmp/mount.log 2>&1 && return 0
        mount -t ntfs3 -o ro,uid=0,gid=0,iocharset=utf8 "$_dev" "$_dir" >/tmp/mount.log 2>&1 && return 0
      else
        # Prefer ntfs-3g for R/W: Linux kernel ntfs3 rejects Samba 4.21's internal
        # '.::TMPNAME:D:...' atomic mkdir paths (causing Finder error -43 on new folders).
        mount -t ntfs-3g -o big_writes,uid=0,gid=0 "$_dev" "$_dir" 3>&- >/tmp/mount.log 2>&1 && return 0
        mount -t ntfs-3g -o uid=0,gid=0 "$_dev" "$_dir" 3>&- >/tmp/mount.log 2>&1 && return 0
        # If Windows left the NTFS dirty flag set (without hibernation), clear ONLY the dirty flag safely and retry R/W.
        if command -v ntfsfix >/dev/null 2>&1; then
          ntfsfix -d "$_dev" 3>&- >/tmp/ntfsfix.log 2>&1 || true
          mount -t ntfs-3g -o big_writes,uid=0,gid=0 "$_dev" "$_dir" 3>&- >/tmp/mount.log 2>&1 && return 0
          mount -t ntfs-3g -o uid=0,gid=0 "$_dev" "$_dir" 3>&- >/tmp/mount.log 2>&1 && return 0
        fi
        mount -t ntfs3 -o uid=0,gid=0,iocharset=utf8 "$_dev" "$_dir" >/tmp/mount.log 2>&1 && return 0
        # Safe fallback if Windows Fast Startup / hibernation (hiberfil.sys) locked the volume: mount read-only.
        if mount -t ntfs-3g -o ro,uid=0,gid=0 "$_dev" "$_dir" 3>&- >/tmp/mount.log 2>&1 || \
           mount -t ntfs3 -o ro,uid=0,gid=0,iocharset=utf8 "$_dev" "$_dir" >/tmp/mount.log 2>&1; then
          EFFECTIVE_RO="1"
          return 0
        fi
      fi
      ;;
    exfat)
      modprobe exfat 2>/dev/null || true
      if mount -t exfat $_opts "$_dev" "$_dir" >/tmp/mount.log 2>&1; then
        return 0
      fi
      modprobe fuse 2>/dev/null || true
      mount.exfat-fuse $_opts "$_dev" "$_dir" 3>&- >/tmp/mount.log 2>&1 && return 0
      ;;
    vfat|msdos)
      modprobe vfat 2>/dev/null || true
      mount -t vfat $_opts "$_dev" "$_dir" >/tmp/mount.log 2>&1 && return 0
      ;;
  esac

  modprobe ext4 2>/dev/null || true
  modprobe btrfs 2>/dev/null || true
  modprobe xfs 2>/dev/null || true
  modprobe f2fs 2>/dev/null || true
  mount $_opts "$_dev" "$_dir" >/tmp/mount.log 2>&1 && return 0
  [ "$_ro" = "1" ] && mount -o ro,norecovery "$_dev" "$_dir" >/tmp/mount.log 2>&1 && return 0
  return 1
}

cleanup_slot() {
  _slot="$1"
  _mnt="/mnt/shares/$_slot"
  if [ -f "/etc/samba/shares/$_slot.conf" ]; then
    rm -f "/etc/samba/shares/$_slot.conf"
    reload_samba_config
  fi
  if [ -f "/run/ext4silicon/$_slot.share" ]; then
    _sh="$(cat "/run/ext4silicon/$_slot.share" 2>/dev/null || true)"
    [ -n "$_sh" ] && smbcontrol smbd close-share "$_sh" >/dev/null 2>&1 || true
  fi
  sleep 0.1
  sync
  if [ -d "$_mnt" ]; then
    for _sub in "$_mnt"/*; do
      [ -d "$_sub" ] && umount "$_sub" 2>/dev/null || true
    done
    for _try in 1 2 3 4 5; do
      if ! grep -q " $_mnt " /proc/mounts 2>/dev/null; then break; fi
      umount "$_mnt" 2>/dev/null && break
      sleep 0.1
    done
    if grep -q " $_mnt " /proc/mounts 2>/dev/null; then
      umount -l "$_mnt" 2>/dev/null || true
    fi
    rmdir "$_mnt" 2>/dev/null || true
  fi
  if [ -f "/run/ext4silicon/$_slot.vg" ]; then
    while IFS= read -r _vg; do
      [ -n "$_vg" ] && LVM_SUPPRESS_FD_WARNINGS=1 vgchange -an --config 'activation{udev_sync=0 udev_rules=0}' "$_vg" >/dev/null 2>&1 || true
    done < "/run/ext4silicon/$_slot.vg"
  fi
  if [ -f "/run/ext4silicon/$_slot.crypt" ] || [ -e "/dev/mapper/vol_$_slot" ]; then
    DM_UDEV_DISABLE_SYNC=1 cryptsetup close "vol_$_slot" >/dev/null 2>&1 || true
  fi
  rm -f "/run/ext4silicon/$_slot.share" "/run/ext4silicon/$_slot.vg" "/run/ext4silicon/$_slot.crypt"
  sync
}

handle_mount() {
  SLOT=""
  LUN=""
  MODE="PLAIN"
  RO="0"
  SHARE="Ext4"
  SMB_USER="ext4user"
  SMB_PASS=""

  while IFS= read -r mline <&3; do
    mline="$(printf '%s' "$mline" | tr -d '\r')"
    case "$mline" in
      MOUNT_END) break ;;
      SLOT=*) SLOT="${mline#SLOT=}" ;;
      LUN=*) LUN="${mline#LUN=}" ;;
      MODE=*) MODE="${mline#MODE=}" ;;
      RO=*) RO="${mline#RO=}" ;;
      SHARE=*) SHARE="${mline#SHARE=}" ;;
      SMB_USER=*) SMB_USER="${mline#SMB_USER=}" ;;
      SMB_PASS=*) SMB_PASS="${mline#SMB_PASS=}" ;;
    esac
  done

  if [ -z "$SLOT" ] || [ -z "$LUN" ]; then
    SMB_PASS=""
    send "ERROR:${SLOT:-unknown}:Missing SLOT or LUN."
    return
  fi

  # Discover hot-plugged virtio-scsi block device deterministically by SCSI LUN
  TARGET_DEV=""
  for i in $(seq 1 50); do
    mdev -s 2>/dev/null || true
    for blk in /sys/bus/scsi/devices/*:0:0:${LUN}/block/sd*; do
      if [ -d "$blk" ]; then
        SD_NAME="$(basename "$blk")"
        if [ -b "/dev/$SD_NAME" ]; then
          TARGET_DEV="/dev/$SD_NAME"
          break 2
        fi
      fi
    done
    sleep 0.1
  done

  if [ -z "$TARGET_DEV" ] || [ ! -b "$TARGET_DEV" ]; then
    SMB_PASS=""
    send "ERROR:$SLOT:Hot-plugged SCSI LUN $LUN block device not found inside Alpine."
    return
  fi

  MOUNT_DEV="$TARGET_DEV"
  MAPPER_NAME="vol_$SLOT"

  if [ "$MODE" = "LUKS" ] || [ "$MODE" = "BITLOCKER" ] || [ "$MODE" = "VERACRYPT" ]; then
    modprobe dm-crypt 2>/dev/null || true
    modprobe xts 2>/dev/null || true
    modprobe aes_ce_blk 2>/dev/null || true
    modprobe sha256 2>/dev/null || true
    if [ "$MODE" = "VERACRYPT" ]; then
      modprobe sha512 2>/dev/null || true
      modprobe rmd160 2>/dev/null || true
      modprobe wp512 2>/dev/null || true
      modprobe serpent_generic 2>/dev/null || true
      modprobe twofish_generic 2>/dev/null || true
      modprobe camellia_generic 2>/dev/null || true
    fi

    send "NEED_LUKS:$SLOT"
    LUKS_B64=""
    ABORTED=0
    while IFS= read -r lline <&3; do
      lline="$(printf '%s' "$lline" | tr -d '\r')"
      case "$lline" in
        LUKS_B64=*) LUKS_B64="${lline#LUKS_B64=}"; break ;;
        LUKS_ABORT) ABORTED=1; break ;;
      esac
    done

    if [ "$ABORTED" = "1" ]; then
      SMB_PASS=""
      send "WRONG_PASSPHRASE:$SLOT"
      return
    fi

    LUKS_FLAGS=""
    [ "$RO" = "1" ] && LUKS_FLAGS="--readonly"

    UNLOCK_OK=0
    if [ "$MODE" = "LUKS" ]; then
      if printf '%s' "$LUKS_B64" | base64 -d | DM_UDEV_DISABLE_SYNC=1 cryptsetup luksOpen $LUKS_FLAGS --key-file=- "$TARGET_DEV" "$MAPPER_NAME" >/tmp/luks.log 2>&1; then
        UNLOCK_OK=1
      fi
    elif [ "$MODE" = "BITLOCKER" ]; then
      if printf '%s' "$LUKS_B64" | base64 -d | DM_UDEV_DISABLE_SYNC=1 cryptsetup bitlkOpen $LUKS_FLAGS --key-file=- "$TARGET_DEV" "$MAPPER_NAME" >/tmp/luks.log 2>&1; then
        UNLOCK_OK=1
      fi
    elif [ "$MODE" = "VERACRYPT" ]; then
      if printf '%s' "$LUKS_B64" | base64 -d | DM_UDEV_DISABLE_SYNC=1 cryptsetup tcryptOpen --veracrypt $LUKS_FLAGS --key-file=- "$TARGET_DEV" "$MAPPER_NAME" >/tmp/luks.log 2>&1 || \
         printf '%s' "$LUKS_B64" | base64 -d | DM_UDEV_DISABLE_SYNC=1 cryptsetup tcryptOpen $LUKS_FLAGS --key-file=- "$TARGET_DEV" "$MAPPER_NAME" >/tmp/luks.log 2>&1; then
        UNLOCK_OK=1
      fi
    fi
    LUKS_B64=""

    if [ "$UNLOCK_OK" != "1" ]; then
      SMB_PASS=""
      ERR_TXT="$(cat /tmp/luks.log | tr '\n' ' ' | sed 's/  */ /g')"
      case "$ERR_TXT" in
        *"No key available"*|*"No device header"*|*"Failed to open"*|*"passphrase"*|*"recovery"*|*"Invalid"*|*"cannot be opened"*) send "WRONG_PASSPHRASE:$SLOT" ;;
        *) send "ERROR:$SLOT:cryptsetup ($MODE) failed: $ERR_TXT" ;;
      esac
      return
    fi
    touch "/run/ext4silicon/$SLOT.crypt"
    MOUNT_DEV="/dev/mapper/$MAPPER_NAME"
    send "STATE:LUKS_OPEN:$SLOT"
  fi

  DETECTED_FS="$(blkid -o value -s TYPE "$MOUNT_DEV" 2>/dev/null | head -n 1 | tr '[:upper:]' '[:lower:]')"
  [ -z "$DETECTED_FS" ] && DETECTED_FS="auto"

  SLOT_MNT="/mnt/shares/$SLOT"
  mkdir -p "$SLOT_MNT"

  EFFECTIVE_RO="$RO"
  if [ "$DETECTED_FS" = "lvm2_member" ]; then
    modprobe dm-mod 2>/dev/null || true
    LVM_SUPPRESS_FD_WARNINGS=1 pvscan --cache --config 'activation{udev_sync=0 udev_rules=0}' "$MOUNT_DEV" >/dev/null 2>&1 || true
    LVM_SUPPRESS_FD_WARNINGS=1 vgscan --mknodes --config 'activation{udev_sync=0 udev_rules=0}' >/dev/null 2>&1 || true
    SLOT_VGS="$(LVM_SUPPRESS_FD_WARNINGS=1 pvs --noheadings -o vg_name --config 'activation{udev_sync=0 udev_rules=0}' "$MOUNT_DEV" 2>/dev/null | tr -d ' \t\r' | sort -u)"
    rm -f "/run/ext4silicon/$SLOT.vg"
    for vg in $SLOT_VGS; do
      [ -z "$vg" ] && continue
      printf '%s\n' "$vg" >> "/run/ext4silicon/$SLOT.vg"
      LVM_SUPPRESS_FD_WARNINGS=1 vgchange -ay --config 'activation{udev_sync=0 udev_rules=0}' "$vg" >/dev/null 2>&1 || true
    done
    sleep 0.2
    mdev -s 2>/dev/null || true

    rm -f /tmp/lvm_targets
    if [ -n "$SLOT_VGS" ]; then
      LVM_SUPPRESS_FD_WARNINGS=1 lvs --noheadings --separator '|' -o lv_path,lv_name --config 'activation{udev_sync=0 udev_rules=0}' $SLOT_VGS 2>/dev/null | while IFS='|' read -r lv_p lv_n; do
        lv_p="$(printf '%s' "$lv_p" | tr -d ' \t\r')"
        lv_n="$(printf '%s' "$lv_n" | tr -d ' \t\r')"
        [ -z "$lv_p" ] && continue
        [ -b "$lv_p" ] || continue
        lv_fs="$(blkid -o value -s TYPE "$lv_p" 2>/dev/null | head -n 1 | tr '[:upper:]' '[:lower:]')"
        case "$lv_fs" in
          ""|swap|lvm2_member) continue ;;
        esac
        printf '%s|%s|%s\n' "$lv_p" "$lv_n" "$lv_fs" >> /tmp/lvm_targets
      done
    fi

    LV_COUNT=0
    [ -f /tmp/lvm_targets ] && LV_COUNT="$(wc -l < /tmp/lvm_targets | tr -d ' ')"
    if [ "$LV_COUNT" = "0" ]; then
      SMB_PASS=""
      cleanup_slot "$SLOT"
      send "ERROR:$SLOT:LVM volume group activated, but no mountable filesystem logical volumes were found."
      return
    elif [ "$LV_COUNT" = "1" ]; then
      IFS='|' read -r one_p one_n one_fs < /tmp/lvm_targets
      send "STATE:FS_DETECTED:$SLOT:lvm2+$one_fs"
      if ! mount_one_fs "$one_p" "$SLOT_MNT" "$one_fs" "$RO"; then
        SMB_PASS=""
        ERR_TXT="$(tail -n 2 /tmp/mount.log | tr '\n' ' ')"
        cleanup_slot "$SLOT"
        send "ERROR:$SLOT:mount LVM ($one_n / $one_fs) failed: $ERR_TXT"
        return
      fi
    else
      send "STATE:FS_DETECTED:$SLOT:lvm2"
      MOUNTED_ANY=0
      while IFS='|' read -r lv_p lv_n lv_fs; do
        safe_n="$(printf '%s' "$lv_n" | tr -c 'A-Za-z0-9._-' '_')"
        [ -z "$safe_n" ] && safe_n="lv"
        if mount_one_fs "$lv_p" "$SLOT_MNT/$safe_n" "$lv_fs" "$RO"; then
          MOUNTED_ANY=1
        fi
      done < /tmp/lvm_targets
      if [ "$MOUNTED_ANY" != "1" ]; then
        SMB_PASS=""
        ERR_TXT="$(tail -n 2 /tmp/mount.log | tr '\n' ' ')"
        cleanup_slot "$SLOT"
        send "ERROR:$SLOT:Failed mounting LVM logical volumes: $ERR_TXT"
        return
      fi
    fi
  else
    send "STATE:FS_DETECTED:$SLOT:$DETECTED_FS"
    if ! mount_one_fs "$MOUNT_DEV" "$SLOT_MNT" "$DETECTED_FS" "$RO"; then
      SMB_PASS=""
      ERR_TXT="$(tail -n 2 /tmp/mount.log | tr '\n' ' ')"
      cleanup_slot "$SLOT"
      send "ERROR:$SLOT:mount ($DETECTED_FS) failed: $ERR_TXT"
      return
    fi
    ACTUAL_FS="$(awk -v m="$SLOT_MNT" '$2 == m { print $3; exit }' /proc/mounts 2>/dev/null)"
    [ -n "$ACTUAL_FS" ] && [ "$DETECTED_FS" = "auto" ] && send "STATE:FS_DETECTED:$SLOT:$ACTUAL_FS"
  fi

  if [ "$EFFECTIVE_RO" = "1" ] && [ "$DETECTED_FS" = "ntfs" ]; then
    send "STATE:FS_DETECTED:$SLOT:ntfs (ro)"
  fi
  send "STATE:FS_MOUNTED:$SLOT"

  adduser -D -H -s /sbin/nologin "$SMB_USER" 2>/dev/null || true
  if ! printf '%s\n%s\n' "$SMB_PASS" "$SMB_PASS" | smbpasswd -s -a "$SMB_USER" >/tmp/smbpasswd.log 2>&1; then
    SMB_PASS=""
    cleanup_slot "$SLOT"
    send "ERROR:$SLOT:smbpasswd failed: $(cat /tmp/smbpasswd.log | tr '\n' ' ')"
    return
  fi
  smbpasswd -e "$SMB_USER" >/dev/null 2>&1 || true
  SMB_PASS=""

  printf '%s\n' "$SHARE" > "/run/ext4silicon/$SLOT.share"
  cat <<EOF > "/etc/samba/shares/$SLOT.conf"
[$SHARE]
  path = $SLOT_MNT
  valid users = $SMB_USER
  force user = root
  read only = $( [ "$EFFECTIVE_RO" = "1" ] && echo yes || echo no )
  browseable = yes
  create mask = 0664
  directory mask = 0775
EOF
  case "$DETECTED_FS" in
    ntfs|exfat|vfat|msdos)
      # Override global fruit+streams_xattr on non-POSIX filesystems (NTFS/exFAT/FAT):
      # Samba 4.21 rejects 'fruit' without 'streams_xattr' (-5016), while xattr streams
      # are unsupported on FAT/exFAT and fragile on NTFS. Standard SMB2/3 works natively in Finder.
      cat <<'VFS_EOF' >> "/etc/samba/shares/$SLOT.conf"
  vfs objects =
VFS_EOF
      ;;
  esac
  printf '\n' >> "/etc/samba/shares/$SLOT.conf"
  if ! kill -0 "$SMBD_PID" 2>/dev/null; then
    smbd --foreground --no-process-group 3>&- >/tmp/smbd.log 2>&1 &
    SMBD_PID=$!
    for _si in 1 2 3 4 5 6 7 8 9 10; do
      nc -z 127.0.0.1 445 >/dev/null 2>&1 && break
      sleep 0.2
    done
  fi
  reload_samba_config
  sleep 0.25
  send "STATE:SMB_READY:$SLOT"
}

# Persistent command loop: serves hot-plug MOUNT / UNMOUNT / PING / SHUTDOWN
while true; do
  cmd=""
  if IFS= read -r cmd <&3 2>/dev/null; then
    cmd="$(printf '%s' "$cmd" | tr -d '\r')"
    case "$cmd" in
      PING)
        send "PONG"
        ;;
      MOUNT_BEGIN)
        handle_mount
        ;;
      UNMOUNT:*)
        _uslot="${cmd#UNMOUNT:}"
        cleanup_slot "$_uslot"
        send "STATE:UNMOUNTED:$_uslot" 2>/dev/null || true
        ;;
      SHUTDOWN)
        killall -9 smbd avahi-daemon 2>/dev/null || kill -9 "$SMBD_PID" 2>/dev/null || true
        sleep 0.1
        sync
        for _sf in /run/ext4silicon/*.share; do
          [ -f "$_sf" ] || continue
          _s="$(basename "$_sf" .share)"
          cleanup_slot "$_s"
        done
        sync
        send "STATE:SHUTTING_DOWN" 2>/dev/null || true
        sleep 0.1
        poweroff -f
        exit 0
        ;;
    esac
  else
    # Keep fd 3 open while host is disconnected so virtio_console resumes seamlessly
    # the instant the app reconnects ctrl.sock (avoids EBUSY / PORT_OPEN reset races).
    sleep 0.2
  fi
done
