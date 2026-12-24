/*
	Skips the time a game spends waiting for the next event.
	EmuCoreH, 2026-12-24
*/
#pragma once
#include "types.h"

struct Sh4Context;

namespace idleskip
{

// Called at a block entry, right after a time slice that did not change the program flow.
// ctx->pc is the address of the block and ctx->cycle_counter is not negative.
void run(Sh4Context *ctx);
void reset();

}
