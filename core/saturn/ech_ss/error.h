#ifndef __ECH_ERROR_H
#define __ECH_ERROR_H

#include <string.h>

#ifdef __cplusplus

class ECH_Error
{
 public:

 ECH_Error();

 ECH_Error(int errno_code_new, const char *format, ...);

 ~ECH_Error();

 private:
 char *error_message;
};

#endif

#endif
