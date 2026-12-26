// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.core

/** Generated from core/dreamcast/core/hw/naomi/naomi_roms.cpp BIOS metadata; no firmware bytes.
 * Regenerate: python core/android/dreamcast/tools/generate_bios_fingerprints.py
 * Archive aliases follow BIOS_t.filename, exactly as the core loader does.
 */
internal object ArcadeBiosFingerprints {
    data class Rom(val archive: String, val name: String, val size: Int, val crc: Long)
    val roms = listOf(
        Rom("airlbios", "epr-21802.ic27", 2097152, 0xa77c6b1cL),
        Rom("airlbios", "epr-21801.ic27", 2097152, 0xa21bef24L),
        Rom("awbios", "bios0.ic23", 65536, 0x719b2b0bL),
        Rom("f355bios", "epr-22851.ic27", 2097152, 0x62483677L),
        Rom("f355bios", "epr-22850.ic27", 2097152, 0x28aa539dL),
        Rom("f355bios", "epr-22849.ic27", 2097152, 0x121e009cL),
        Rom("f355dlx", "epr-21864.ic27", 2097152, 0x12ed7c66L),
        Rom("f355dlx", "epr-21863.ic27", 2097152, 0x0615a4d1L),
        Rom("f355dlx", "epr-21862.ic27", 2097152, 0x1f630716L),
        Rom("hod2bios", "epr-21331.ic27", 2097152, 0x065f8500L),
        Rom("hod2bios", "epr-21330.ic27", 2097152, 0x9e3bfa1bL),
        Rom("hod2bios", "epr-21329.ic27", 2097152, 0xd99e5b9bL),
        Rom("naomi", "epr-21576h.ic27", 2097152, 0xd4895685L),
        Rom("naomi", "epr-21576g.ic27", 2097152, 0xd2a1c6bfL),
        Rom("naomi", "epr-21578h.ic27", 2097152, 0x7b452946L),
        Rom("naomi", "epr-21578g.ic27", 2097152, 0x55413214L),
        Rom("naomi", "epr-21577h.ic27", 2097152, 0xfdf17452L),
        Rom("naomi", "epr-21577g.ic27", 2097152, 0x25f64af7L),
        Rom("naomi", "epr-21579d.ic27", 2097152, 0x33513691L),
        Rom("naomi", "epr-21576h_multi.ic27", 2097152, 0xcce01f1fL),
        Rom("naomi", "develop110.ic27", 2097152, 0xde7cfdb0L),
        Rom("naomigd", "epr-21576h.ic27", 2097152, 0xd4895685L),
        Rom("naomigd", "epr-21576g.ic27", 2097152, 0xd2a1c6bfL),
        Rom("naomigd", "epr-21576e.ic27", 2097152, 0x08c0add7L),
        Rom("naomigd", "epr-21578h.ic27", 2097152, 0x7b452946L),
        Rom("naomigd", "epr-21578g.ic27", 2097152, 0x55413214L),
        Rom("naomigd", "epr-21578e.ic27", 2097152, 0x087f09a3L),
        Rom("naomigd", "epr-21577h.ic27", 2097152, 0xfdf17452L),
        Rom("naomigd", "epr-21577g.ic27", 2097152, 0x25f64af7L),
        Rom("naomigd", "epr-21577e.ic27", 2097152, 0xcf36e97bL),
        Rom("naomi2", "epr-23605c.ic27", 2097152, 0x297ea6edL),
        Rom("naomi2", "epr-23605b.ic27", 2097152, 0x3a3242d4L),
        Rom("naomi2", "epr-23607c.ic27", 2097152, 0x750e254bL),
        Rom("naomi2", "epr-23607b.ic27", 2097152, 0xf308c5e9L),
        Rom("naomi2", "epr-23608c.ic27", 2097152, 0x6ef1dd8eL),
        Rom("naomi2", "epr-23608b.ic27", 2097152, 0xa554b1e3L),
        Rom("naomi2", "epr-23609b.ic27", 2097152, 0x99e3751fL),
        Rom("naomi2", "epr-23605c_multi.ic27", 2097152, 0x353fdbcdL),
        Rom("segasp", "epr-24328a.ic50", 2097152, 0x03ec3805L),
        Rom("segasp", "mb_eeprom_us.ic54s", 128, 0x4186d7abL),
        Rom("segasp", "mb_eeprom_exp.ic54s", 128, 0x947ddfadL),
        Rom("naomi", "epr-21576d.ic27", 2097152, 0x3b2afa7bL),
        Rom("awbios", "bios0.ic23", 131072, 0x719b2b0bL),
        Rom("awbios", "bios0.ic23", 131072, 0xd3e80a9fL),
        Rom("awbios", "bios0.ic23", 131072, 0x82a105f0L),
    )
}
