# PcDisks ("Disks")

Disks and partitions for LineageOS for PCs (`lineage_pc_x86_64`): every disk with its partitions, mount and
unmount so the files show in Files, format, change labels, create and delete partitions, new partition tables,
and disk health (SMART and NVMe). Kotlin + Jetpack Compose + Material 3 (wallpaper colors), package
`org.lineageos.pcdisks`, a privileged platform-signed app in `system_ext` running as `android.uid.system`.
The privileged work is done by its own root service, `pc-disksd`.

![Disks with an NVMe disk: its partitions as a map, with the free space.](docs/screenshots/01-disks.png)
![An MBR disk: the extended partition holds the logical one and its free space.](docs/screenshots/02-disks-mbr.png)

| Part | Where | What |
|---|---|---|
| `PcDisks` | `src/`, `res/`, `etc/` | the Compose app (`android_app`, `platform_apis`, `certificate: "platform"`, `privileged`) |
| `PcDisksCore` | `core/` | the app's logic in plain Kotlin (no Android): protocol client, model, rules, partition map, shortcuts |
| `pc-disksd` | `daemon/` | the root service (C), its init `.rc` and SELinux policy |

GNOME Disks was the reference for behavior and layout. No code, icons or other assets were taken from it; the
launcher icon is our own vector and the UI icons come from the Material icons library in the tree.

## What it does

GNOME Disks is the reference for features and layout (behavior only, no code or assets).

- **Sidebar**: every disk with an icon by type (NVMe, SSD, hard disk by `rotational`, USB, card reader, CD/DVD,
  attached image), its model and size ("No media" for empty CD/DVD drives and card readers, which are listed
  too), a dot with its health and a lock on the disk that holds the running system. The app menu (⋮ by the title)
  attaches a disk image and shows the shortcuts.
- **Look**: the Files family. Partitions and Health are a segmented switch over a rounded panel; the disk header
  has its icon in a large tonal square and pill chips; details, self-tests and SMART sit on rounded cards; the
  health verdict is a card in the theme's tone for its status (primary when good, tertiary for attention, error
  when failing), the same tone as the sidebar dot.
- **Header**: model, size, bus, partition table, serial, device and a health chip (opens Health), with the disk
  menu (⋮): Format disk (quick, or overwrite with zeros, then GPT, MBR or no table), Create and Restore disk image,
  SMART data and self-tests, Drive settings (standby timer, APM), Benchmark, Eject (CD/DVD), Power off (USB),
  Detach image.
- **Volume map**: the disk's band, each partition as wide as its share (small ones still clickable), colored by
  family (Linux, Windows, other), free gaps striped; under an extended partition the band of its logical ones, under
  an open LUKS partition (or one with LVM volumes) the band of what it holds. Click selects, double click opens (or
  creates a partition in free space), right click opens the menu.
- **Details** of the selected volume: size, contents, file system, label, partition type (by name), GPT name,
  UUID, device, start, mount options, the mount point as a link that opens Files, and a usage bar. The action bar:
  Mount/Unmount (Unlock/Lock for LUKS), Open in Files, the gear menu and Delete. The gear menu: Format partition
  (ext4, exFAT, NTFS, FAT32, F2FS, Btrfs when `mkfs.btrfs` exists, LUKS with ext4), Edit partition (type, GPT name,
  required, legacy BIOS bootable, hidden, no automount; MBR bootable), Edit file system (label), Change passphrase,
  Resize, Check and Repair (the result in plain words), Take ownership, Mount options (mount at startup, read only,
  folder name), Create and Restore partition image, Benchmark partition, Delete. Free space: Create partition.
- **Images**: the file is picked with the system file picker (`CREATE_DOCUMENT`/`OPEN_DOCUMENT`) and its
  descriptor goes to pc-disksd with the request (`SCM_RIGHTS`, as pc-installd's `PACKAGE_INFO`); progress with a
  Stop button (pc-disksd stops when the app closes the connection). Restoring refuses the install's disk and
  anything mounted. Attached images are loop devices (`LOOP_CONFIGURE`, partition scan) tagged `pcdisks:<name>`.
- **Benchmark**: `O_DIRECT` reads of 8 MiB at evenly spaced offsets (and the same bytes written back, only on a
  disk or partition with nothing mounted and not the system's), then 100 random 4 KiB reads for the access time;
  drawn as a chart with the averages.
- **LUKS**: LUKS1 unlock, lock, format (aes-xts-plain64, 512-bit key, sha256) and passphrase change, written from
  the public LUKS1 specification with BoringSSL's libcrypto (PBKDF2, hashes, AES; XTS is built on AES-ECB because
  libcrypto has no XTS) and dm-crypt through the device-mapper ioctls. Checked on the host against cryptsetup: it
  derives the same master key from cryptsetup's volumes, and cryptsetup opens Disks' volumes and changed
  passphrases. LUKS2 volumes are listed (with their UUID) but not opened.
- **Mount options** are kept in `/data/misc/pcdisks/pcdisks.conf` by file system UUID (and power settings by disk
  model and serial); init starts pc-disksd when the boot completes, and every start mounts what is set to mount at
  startup (for the user who set it) and applies the power settings.
- **Health**: overall status (healthy, needs attention, failing, unknown) with one line of advice, tiles for
  temperature, hours on, life used, spare, reallocated, pending and unreadable sectors, cable errors, media and
  logged errors, unsafe shutdowns, power cycles, data read and written, the model, serial and firmware, and the
  SMART attribute table (failing rows in red).
- **Confirmations**: Format, Delete and New partition table open a dialog that names the partition (label, device,
  size) and the disk (model, device) and says what will be erased, with extra lines for an EFI partition, the
  system's disk and a mounted partition; the confirm button is red.
- **Progress** of a running change in a bar over the pane (writing the table, clearing old data, creating the
  file system, finishing); every other change waits. Errors are short texts by error code.
- **Refresh**: on F5, on USB attach and detach, on vold volume changes, and every 10 s while the window is in
  front.

### The running system is protected

pc-disksd reads all of `/proc/self/mountinfo` and finds the partition the system starts from the way
pc-installd does (`find_install_partition`): the device of `/`; when `/` is an overlay (patches, add-ons), the
device of `/data`, which lives in the same install folder; in a live session with add-ons from its stick (`/` an
overlay, `/data` in RAM) the loop device whose `loop/backing_file` ends in `/system.img`; through a loop device to its
backing partition (`LOOP_GET_STATUS64`). That partition, and every partition mounted at one of Android's own mount points (`/`,
`/data`, `/metadata`, `/system*`, `/vendor`, `/product`, `/odm`, `/apex`, `/mnt/vendor`...), is never
formatted, relabeled, deleted or unmounted: the daemon answers `protected` whatever the app asks, and the app
greys those actions out with a lock. A new table is refused on the disk that holds the system; new partitions
in its free space are allowed.

### Mounts and Files

- Partitions **vold** manages (USB sticks and drives, memory cards: vold's `public:MAJ,MIN` volumes) are mounted
  and unmounted through `StorageManager` (`VolumeInfo`), so vold stays consistent and Files lists them as
  usual. Before a change on such a partition Disks unmounts it through vold, and mounts it again after a format
  or a label change.
- Every other partition (internal SATA and NVMe disks) is mounted by pc-disksd at `/mnt/pcdisks/<label>` (the
  partition's name when it has no label; ` 2`, ` 3` when taken), `nosuid,nodev,noatime`, read-only on read-only
  disks. ext4, F2FS, Btrfs, NTFS (ntfs3), exFAT and FAT are mounted.
  - FAT, exFAT and NTFS have no owners: the files belong to Files' uid of the caller's user (`uid=,gid=` from
    `/data/system/packages.list`); Files writes, every other app can read them (`fmask=0133,dmask=0022`), so
    players that browse `/mnt/pcdisks` by path can open the files. Android gives no storage gid for paths outside
    `/storage`, and the media library only scans volumes vold manages, so apps that list by media library do not
    see these partitions.
  - ext4, F2FS and Btrfs keep their owners. pc-disksd mounts them on a staging folder and moves an **id-mapped**
    copy (`open_tree`, `mount_setattr(MOUNT_ATTR_IDMAP)`, `move_mount`) to the final folder: the disk's owner
    (the owner of its root folder, else uid 1000, the first user of a Linux system) shows as Files' uid. Without
    kernel support it falls back to a plain mount. ext4 formatted by Disks gets its root folder owned by 1000.
  - pc-disksd tries the SELinux `context=u:object_r:pc_disks_media_file:s0` option first and mounts without it
    when the kernel or the policy refuses.
- **Files** (PcFiles) reads its own `/proc/self/mountinfo`: mounts under `/mnt/pcdisks/` reach the app's mount
  namespace by propagation and show as volumes in its sidebar (a thread polls the file for mount changes).
  Their eject button sends `org.lineageos.pcdisks.action.UNMOUNT` (extra `path`) to Disks' `UnmountReceiver`,
  which only senders holding `MOUNT_UNMOUNT_FILESYSTEMS` can reach; pc-disksd then unmounts only its own mount
  points. "Open in Files" starts Files with `org.lineageos.pcfiles.extra.PATH`.

### Formatting and labels

pc-disksd uses the tools the system already ships (`/system/bin`), with the flags checked in their sources:

| File system | Tool | Arguments |
|---|---|---|
| ext4 | `mke2fs` (e2fsprogs) | `-F -q -t ext4 -E root_owner=1000:1000 [-L label]` |
| exFAT | `mkfs.exfat` (exfatprogs) | `[-L label]` |
| NTFS | `mkfs.ntfs` (ntfs-3g's mkntfs) | `-Q -F [-L label]` (quick format) |
| FAT32 | `newfs_msdos` | `-F 32 -A -O android [-L LABEL]` (FAT16 below 64 MiB) |

Before formatting it opens the partition with `O_EXCL` (nothing may hold it), zeroes its first and last MiB so no
old signature is seen, and after it sets the partition's table type to match: Linux data (GPT `0FC63DAF-...`,
MBR `0x83`) or Microsoft basic data (GPT `EBD0A0A2-...`, MBR `0x07`, FAT32 `0x0c`); an ESP formatted as FAT stays
an ESP.

Labels need the partition unmounted (the app unmounts and mounts it again): ext4 with `tune2fs -L`; Btrfs and
F2FS on a private mount with `FS_IOC_SETFSLABEL`; exFAT with `FS_IOC_SETFSLABEL`, else by writing the volume
label entry (0x83) in the root directory; FAT by writing the boot sector (and its FAT32 backup) and the root
directory's volume label entry; NTFS on a private ntfs3 mount through `/proc/fs/ntfs3/<dev>/label`. Limits:
ext4 16 bytes, FAT 11 ASCII characters without `"*+,./:;<=>?[\]|`, exFAT 11 characters, NTFS 128, Btrfs 255
bytes, F2FS 255 characters (the app checks the same in `core/Rules.kt`).

The listing reads labels itself: superblock fields, the exFAT label entry, NTFS's `$VOLUME_NAME` attribute of
MFT record 3.

### Partition tables

pc-disksd reads and writes GPT and MBR itself (`daemon/src/parttable.c`): both GPT copies with their CRC32s, a
protective MBR for a new GPT, primary MBR entries with LBA-only CHS. New partitions start and end on whole MiB,
in a gap of at least 4 MiB. After a change the kernel learns about just that partition with `BLKPG` add or
delete, which works while other partitions of the disk are mounted; when that is refused and nothing of the disk
is in use, `BLKRRPART`. If the kernel cannot learn of a new partition, the table is put back as it was
(`kernel_busy`). Creating a partition waits for its `/dev/block` node, then formats it. A new table opens the
disk with `O_EXCL`, zeroes its first and last MiB and writes the table.

### Health

- SATA (and USB bridges that pass ATA commands) through `SG_IO` with ATA PASS-THROUGH (16): IDENTIFY DEVICE
  (model, serial, firmware, SMART support), SMART READ DATA and READ THRESHOLDS, SMART RETURN STATUS (from the ATA
  status sense descriptor). Temperature from attribute 194 or 190, hours from 9, reallocated 5, pending 197,
  unreadable 198, cable errors 199, life used from the normalized value of 231, 233, 177, 202 or 169. Failing:
  RETURN STATUS says so or an attribute is at or below its threshold; needs attention: bad sectors or 90% of the
  life used.
- NVMe through `NVME_IOCTL_ADMIN_CMD`: the SMART / health log page (0x02) and IDENTIFY CONTROLLER. Failing:
  critical warning bits for spare, reliability, read only or backup memory, or spare below its threshold; needs
  attention: temperature warning, 90% used or media errors.
- Other disks (memory cards, virtual disks) and bridges that refuse: "Health not available".
- Self-tests: SATA with SMART EXECUTE OFF-LINE IMMEDIATE (short 1, extended 2, abort 127), its progress from byte
  363 of SMART READ DATA and the self-test log (SMART READ LOG, address 6); NVMe with Device Self-test (0x14) and
  log page 0x06. The Health pane reads again every 5 s while a test runs.
- Drive settings (SATA only, when IDENTIFY says so): standby timer with IDLE (0xE3) and APM with SET FEATURES
  (0x05, 0x85 to turn it off).

## Protocol (version 1)

Unix stream socket `/dev/socket/pc_disksd` (`socket pc_disksd stream 0666 root system`); only uid 0 and the
system uid of any user (`uid % 100000 == 1000`) are served (`SO_PEERCRED`), each connection in its own process so
a long format never holds up a listing. The app starts the service with `ctl.start pc_disksd` and opens one
connection per task. A change on a disk takes an exclusive `flock` on it (`busy` while another runs).

Every line is `WORD key=value key=value...\n`. Values are percent-encoded UTF-8: every byte outside
`[A-Za-z0-9._/:+,-]` is written as `%XX`. A request gets zero or more data lines, then `OK` (some with fields) or
`ERR code=<error> [detail=<last output of the tool>]`.

| Request | Data lines | Meaning |
|---|---|---|
| `HELLO` | none: `OK version=1` | |
| `LIST` | `DISK ... optical= loop= media= image=`, `PART ... parent= mapping= luks= unlocked= attrs= boot=`, `OK formats=`; `DISK name= model= vendor= serial= transport=nvme/sata/usb/mmc/virtio/scsi/other size= lbs= rotational= removable= read_only= table=gpt/mbr/none install=`, then `PART name= disk= number= dev=MAJ:MIN start= size= fs= label= uuid= type= part_name= mount= mounts= ours= vold= system= install= logical= extended= esp= [used= avail=]`, then `FREE disk= start= size= extended=` | sizes and offsets in bytes; `number=0` is a disk formatted as a whole; `mount` is ours first, then vold's, then any |
| `MOUNT part= [read_only=1]` | none: `OK path=` | mounts under `/mnt/pcdisks` (already ours: its path) |
| `UNMOUNT part=` or `UNMOUNT path=` | | only our own mounts (`not_ours` otherwise) |
| `FORMAT part= fs=ext4/exfat/ntfs/vfat label=` | `STEP step=wipe/format/type` | |
| `LABEL part= label=` | | the partition must be unmounted |
| `NEW_TABLE disk= type=gpt/mbr` | | erases the disk; nothing of it may be in use |
| `CREATE disk= start= size= fs= label=` | `STEP step=table/wipe/format/type`, then `OK part=` | in a free gap, then formatted |
| `DELETE part=` | | primary and GPT partitions |
| `EDIT_PART part= [type=] [name=] [attrs=] [boot=]` | | GPT type GUID, name and attribute bits; MBR type 0xNN and active flag |
| `RESIZE_INFO part=` | none: `OK min= max=` | ext4 (`resize2fs -P`), Btrfs (used space plus room), F2FS (grow only) |
| `RESIZE part= size=` | `STEP step=filesystem/table` | shrink: file system then partition; grow: the other way |
| `CHECK part= repair=0/1` | none: `OK result=clean/fixed/errors/errors_left/failed` | unmounted only |
| `OWN part= recursive=0/1` | | root folder (and below) to uid and gid 1000 |
| `SET_OPTIONS part= auto= read_only= name=` | | by file system UUID; LIST shows them as `auto= read_only_option= mount_name=` |
| `IMAGE_SAVE disk=`/`part=` (+fd) | `PROGRESS done= total=` | |
| `IMAGE_RESTORE disk=`/`part=` (+fd) | `PROGRESS done= total=` | refuses the install's disk and anything mounted |
| `ERASE disk= mode=quick/zeros table=gpt/mbr/none` | `PROGRESS` (zeros) | |
| `BENCH disk=`/`part= samples= write=0/1` | `SAMPLE kind=read/write/access offset= value=`, then `OK read= write= access=` | MB/s and ms |
| `SELF_TEST disk= kind=short/extended/abort` | | |
| `POWER disk=` | none: `OK has_standby= has_apm= apm_level= standby= apm=` | saved values, -1 when not set |
| `SET_POWER disk= standby= apm=` | | applied now and at every start |
| `EJECT disk=` / `POWER_OFF disk=` | | CD/DVD; USB (SCSI delete, then the port's remove) |
| `UNLOCK part= pass=` / `LOCK part=` / `CHANGE_PASS part= old= new=` | | LUKS1 |
| `ATTACH name= read_only=` (+fd) | none: `OK disk=loopN` | `DETACH disk=` |
| `HEALTH disk=` | `HEALTH kind=ata/nvme status=good/warning/failing/unknown test_running= test_remaining= model= serial= firmware= [temperature= power_on_hours= life_used= reallocated= pending= uncorrectable= crc_errors= media_errors= error_entries= unsafe_shutdowns= power_cycles= available_spare= spare_threshold= critical_warning= bytes_read= bytes_written=]`, then `ATTR id= value= worst= threshold= raw= prefail=`, then `TEST kind= result= hours=` | fields the disk does not report are left out |

### Errors

`bad_request`, `not_found`, `protected`, `mounted`, `busy`, `unsupported_fs`, `mount_failed`, `unmount_failed`,
`not_ours`, `not_mounted`, `format_failed`, `label_failed`, `label_too_long`, `label_invalid`, `table_failed`,
`no_table`, `no_space`, `kernel_busy`, `node_missing`, `read_only_entry`, `io_error`, `not_available`,
`cancelled`, `resize_unsupported`, `resize_failed`, `bad_size`, `check_failed`, `no_uuid`, `image_too_big`,
`read_failed`, `write_failed`, `too_small`, `power_failed`, `eject_failed`, `power_off_failed`,
`wrong_passphrase`, `not_luks`, `luks2_unsupported`, `luks_cipher_unsupported`, `unlock_failed`, `no_free_slot`,
`attach_failed`. The app adds `unreachable` and `file_unreadable`. A request with a file has its descriptor on the
same `sendmsg` (`SCM_RIGHTS`); long jobs stop when sending a `PROGRESS` or `SAMPLE` line fails. Each has a one or two sentence text in `res/values*/strings.xml` (`src/.../Errors.kt`).

## Keyboard

| Keys | Action |
|---|---|
| F5, Ctrl+R | Refresh (and read the health again) |
| Enter, Ctrl+O | Open in Files (create a partition on free space) |
| Ctrl+M / Ctrl+E | Mount / Unmount |
| F2 | Change label |
| Ctrl+Shift+F | Format |
| Delete | Delete partition |
| Ctrl+N | Create partition |
| Ctrl+Shift+T | Format disk (new partition table) |
| Left / Right | Previous / next partition |
| Up / Down | Previous / next disk |
| Ctrl+1 / Ctrl+2 | Partitions / Health |
| F1, Ctrl+/ | Keyboard shortcuts |

## Code

- `core/`: `LineCodec` (the wire format), `DisksClient` (requests and replies), `Model` (disks, partitions, free
  space, health), `Rules` (what each action needs, label limits, confirmation warnings), `PartitionMap` (segments,
  bar widths, sizes, type names), `Shortcuts`.
- `src/`: `DaemonConnection` (LocalSocket, `ctl.start`), `VoldVolumes` (vold's volumes by device number),
  `DisksViewModel` (state, commands table, the job runner), `UnmountReceiver`, `FilesBridge`, `ui/` (sidebar,
  partition pane, health pane, dialogs and menus by class, theme).
- `daemon/src/`: `server.c` (handler table), `disks.c` (listing), `mounts.c` (mountinfo, the install),
  `mounting.c`, `formatting.c` (tools and label writers by file system), `fslabels.c` (exFAT, NTFS, FAT label
  readers and writers), `fsprobe.c` (signatures), `parttable.c` (GPT and MBR), `editing.c` (table changes),
  `health.c` (SMART, NVMe), `sysops.h` and `sysops_linux.c` (every privileged call, so host trials can point the
  paths at a temporary tree).

## How to test

The project has no automated tests (on purpose). Before a build:

```sh
tools/typecheck.sh                        # core alone (no Android), then core + UI against framework.jar
python3 -m unittest tools/check_strings.py  # both languages, placeholders, no em dash, every id exists
make -C daemon                            # host build of pc-disksd with -Wall -Wextra -Werror
```

A host trial of the daemon against a fake machine: make a tree with `sys/class/block/<disk>` (symlinks into a
`sys/devices/...` folder with `size`, `dev`, `queue/logical_block_size` and one folder per partition with
`partition`, `start`, `size`, `dev`), `sys/dev/block/MAJ:MIN` symlinks, image files under `dev/block/`, a
`mountinfo` and a `packages.list`, then:

```sh
daemon/build/pc-disksd --socket $XDG_RUNTIME_DIR/pcd.sock --root /path/to/tree &
```

and send lines (`LIST`, `LABEL part=sda1 label=Data`, `NEW_TABLE disk=sdb type=gpt`...) to the socket. Kernel
calls fail on a host (mounts, BLKPG, SG_IO), so those requests answer with their error code; labels, tables and
probes work on the image files.

On the device: open Disks from the launcher; plug a USB stick; check the system disk's lock; mount an internal
partition and open it in Files; format a USB stick as exFAT and FAT32; create, label and delete a partition on
a spare disk; read the Health pane of a SATA and an NVMe disk.

## Build integration

- `device.mk`: `PRODUCT_PACKAGES += PcDisks` (it requires `pc-disksd` and `privapp-permissions-pcdisks.xml`).
- `BoardConfig.mk`: `SYSTEM_EXT_PRIVATE_SEPOLICY_DIRS += packages/apps/PcDisks/daemon/sepolicy/private`.
- `local_manifest.xml`: `<project path="packages/apps/PcDisks" name="android_packages_apps_PcDisks" remote="pc" revision="lineage-24.0" />`.
- `daemon/pc-disksd.rc` (installed by `init_rc`) makes `/mnt/pcdisks` on `post-fs` and `/data/misc/pcdisks` on
  `post-fs-data`, starts the service on `sys.boot_completed=1` (the automount pass), and the app starts it with
  `ctl.start` when it is not running. pc-disksd links `libcrypto` (BoringSSL).

## SELinux

`daemon/sepolicy/private`: the `pc_disksd` domain (permissive, like the rest of the device for now), its exec
and socket types, `pc_disks_mnt_file` for `/mnt/pcdisks` and `pc_disks_media_file` for the `context=` mounts;
`system_app` may start the service and connect. `pc_disksd.te` lists what an enforcing build still needs.

## Limits

- Tools that are not in the build, so those cases are disabled in the app:
  - **Btrfs format**: `mkfs.btrfs` (btrfs-progs is not in the tree). Disks offers Btrfs as soon as
    `/system/bin/mkfs.btrfs` exists. Btrfs resize needs no tool (`BTRFS_IOC_RESIZE`).
  - **NTFS resize**: `ntfsresize` is in `external/ntfs-3g/ntfsprogs/ntfsresize.c`, but
    `external/ntfs-3g/Android.bp` builds only `mkfs.ntfs`, `fsck.ntfs` (ntfsfix) and `mount.ntfs`; it needs a
    `cc_binary` for `ntfsresize` (with `libntfs-3g`) there.
  - **FAT resize**: neither `fatresize` nor dosfstools is in the tree (`newfs_msdos` and `fsck_msdos` cannot
    resize); it needs a new project.
  - **exFAT resize**: exfatprogs has no resize tool.
  - **F2FS shrink**: only growing is offered (`resize.f2fs` with no target fills the partition).
- LUKS2 is not opened (listed only); LUKS1 with aes-xts-plain64 only (no cbc-essiv, no other ciphers).
- LVM volumes show when the system activated them; Disks does not activate LVM.
- Internal SD card slots (SDHCI) without a card have no block device, so they cannot be listed; USB card readers are.

- MBR: only primary partitions are created and deleted. Logical partitions inside an extended one are listed,
  mounted, formatted and relabeled, but their entries (the EBR chain) are not changed.
- LUKS, BitLocker, LVM and RAID are recognized and shown, not opened.
- Partitions are not resized or moved.
- Health needs ATA pass-through: USB bridges that do not pass ATA commands, memory cards and virtual disks show
  "Health not available".

## License

Apache License 2.0, see [LICENSE](LICENSE). Copyright 2026 Mateus Seiboth. Third-party code keeps its own
license (see Credits).

## Credits

This app is part of LineageOS for PCs and builds on:

- [LineageOS](https://lineageos.org) ([GitHub](https://github.com/LineageOS)): the platform and build tree.
- [The Android Open Source Project](https://source.android.com): the framework (StorageManager, vold), init, the
  Kotlin compiler and the Jetpack Compose and AndroidX prebuilts it is built with.
- The formatting tools the platform ships and Disks runs: [e2fsprogs](https://e2fsprogs.sourceforge.net)
  (`mke2fs`, `tune2fs`), [exfatprogs](https://github.com/exfatprogs/exfatprogs) (`mkfs.exfat`),
  [NTFS-3G](https://github.com/tuxera/ntfs-3g) (`mkfs.ntfs`) and `newfs_msdos` (from FreeBSD, in AOSP).
- [GNOME Disks](https://apps.gnome.org/DiskUtility/): the behavior and layout reference; no code or assets were
  taken from it.
- The UEFI specification (GPT), the ATA/ATAPI command set and SAT (SMART), the NVM Express specification (health
  log) and Microsoft's exFAT and FAT specifications: the on-disk formats pc-disksd reads and writes.

Thanks to everyone behind these projects. Files taken from them keep their original licenses and copyright notices.
