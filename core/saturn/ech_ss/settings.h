#ifndef ECH_SETTINGS_H
#define ECH_SETTINGS_H

#include <string.h>

#include <boolean.h>

#include "ech-ss-types.h"

#ifdef __cplusplus
extern "C" {
#endif

extern bool DoHBlend;

// This should assert() or something if the setting isn't found, since it would
// be a totally tubular error!
uint64 ECH_GetSettingUI(const char *name);
int64 ECH_GetSettingI(const char *name);
bool ECH_GetSettingB(const char *name);
const char *ECH_GetSettingS(const char *name);

#ifdef __cplusplus
}
#endif

#endif
