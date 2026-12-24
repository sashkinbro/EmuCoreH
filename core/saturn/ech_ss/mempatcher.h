#ifndef __ECH_MEMPATCHER_H
#define __ECH_MEMPATCHER_H

#include "mempatcher-driver.h"
#include <vector>

typedef struct __SUBCHEAT
{
	uint32 addr;
	uint8 value;
	int compare; // < 0 on no compare
} SUBCHEAT;

extern std::vector<SUBCHEAT> SubCheats[8];
extern bool SubCheatsOn;

bool ECHMP_Init(uint32 ps, uint32 numpages);
void ECHMP_AddRAM(uint32 size, uint32 address, uint8 *RAM);
void ECHMP_Kill(void);


void ECHMP_InstallReadPatches(void);
void ECHMP_RemoveReadPatches(void);

void ECHMP_ApplyPeriodicCheats(void);
void ECHMP_RegSearchable(uint32 addr, uint32 size);

#endif
