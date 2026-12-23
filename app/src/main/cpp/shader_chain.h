// SPDX-FileCopyrightText: 2026 SBRO
// SPDX-License-Identifier: LicenseRef-EmuCoreH-Proprietary

#pragma once

#include <cstdint>
#include <string>

namespace emucoreh::shader_chain {

// Stores the preset requested by the Kotlin layer. Backends compare the
// generation to know when to rebuild their librashader filter chain.
void SetPreset(std::string path, bool enabled);
bool IsEnabled();
std::string PresetPath();
uint64_t Generation();

/** The presenter could not build or run the chain of this generation and shows the plain picture. */
void MarkFailed(uint64_t generation);
bool HasFailed();

}  // namespace emucoreh::shader_chain
