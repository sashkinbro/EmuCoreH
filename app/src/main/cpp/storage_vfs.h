#pragma once
#include <jni.h>
#include <libretro.h>

bool InitializeStorageVfs(JavaVM *vm, JNIEnv *env);
// For cores without a VFS: a descriptor the caller owns, or -1 if the path is an ordinary one.
extern "C" int OpenContentDescriptor(const char *path);
bool GetStorageVfs(retro_vfs_interface_info *info);
