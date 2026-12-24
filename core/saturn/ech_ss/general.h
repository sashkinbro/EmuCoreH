#ifndef _GENERAL_H
#define _GENERAL_H

#include <string>

// File-inclusion for-read-only path, for PSF and CUE/TOC sheet usage.
bool ECH_IsFIROPSafe(const std::string &path);

void ECH_ltrim(std::string &string);
void ECH_rtrim(std::string &string);
void ECH_trim(std::string &string);

typedef enum
{
 ECHMKF_STATE = 0,
 ECHMKF_SNAP,
 ECHMKF_SAV,
 ECHMKF_CART,
 ECHMKF_CHEAT,
 ECHMKF_PALETTE,
 ECHMKF_IPS,
 ECHMKF_MOVIE,
 ECHMKF_AUX,
 ECHMKF_SNAP_DAT,
 ECHMKF_CHEAT_TMP,
 ECHMKF_FIRMWARE
} MakeFName_Type;

const char *ECH_MakeFName(MakeFName_Type type, int id1, const char *cd1);

void ECH_GetFilePathComponents(const std::string &file_path, std::string *dir_path_out, std::string *file_base_out = NULL, std::string *file_ext_out = NULL);
std::string ECH_EvalFIP(const std::string &dir_path, const std::string &rel_path, bool skip_safety_check = false);
#endif
