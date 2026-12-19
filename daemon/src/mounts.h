/*
 * What is mounted where (all of /proc/self/mountinfo), and which partition holds the running install:
 * pc-init loop-mounts system.img from it (or binds system/), so the device of / leads there; with patches
 * or add-ons / is an overlay without a disk, and /data, which lives in the same install folder, tells it. The live
 * session with add-ons from its stick has /data in RAM: the loop device of its system.img tells it then.
 */
#pragma once
#include <stddef.h>

#include "sysops.h"

#define MOUNT_MAX 1024

struct mount {
	unsigned major, minor;
	char point[256];
	char fs[24];
	char source[128];
};

struct mount_table {
	int count;
	struct mount items[MOUNT_MAX];
};

int read_mounts(const struct sys_env *env, struct mount_table *t);
/* mountinfo writes space, tab, newline and backslash as \ooo. */
void decode_mount_path(const char *in, char *out, size_t cap);
/* The partition (kernel name) behind the running system, or -1 (a host trial, say). */
int find_install_partition(const struct sys_env *env, const struct sys_ops *ops, const struct mount_table *t,
			   char *out, size_t cap);
/* Android's own mount points: /, /data, /metadata, /system, /vendor... */
int is_system_point(const char *point);
/* The kernel name of the block device major:minor (sysfs /dev/block/M:m). */
int read_device_name(const struct sys_env *env, unsigned major, unsigned minor, char *out, size_t cap);
