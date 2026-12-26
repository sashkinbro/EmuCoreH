// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.core

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** ECH-DC keeps its v1 format; additional cores carry an explicit identity. */
internal object CoreSaveState {
    private const val MAGIC = 0x54534345

    fun header(coreId: Int): ByteArray =
        ByteBuffer.allocate(if (coreId == 0) 8 else 12)
            .order(ByteOrder.LITTLE_ENDIAN).apply {
                putInt(MAGIC)
                putInt(if (coreId == 0) 1 else 2)
                if (coreId != 0) putInt(coreId)
            }.array()

    fun wrap(payload: ByteArray, coreId: Int): ByteArray = header(coreId) + payload

    fun unwrap(bytes: ByteArray, coreId: Int, expectedModel3Set: String? = null): ByteArray? =
        payloadOffset(bytes, coreId, expectedModel3Set)?.let { if (it == 0) bytes else bytes.copyOfRange(it, bytes.size) }

    /** Where the core's own state starts in a file of ours, or null if it is not a state of this core. */
    fun payloadOffset(bytes: ByteArray, coreId: Int, expectedModel3Set: String? = null): Int? {
        if (bytes.size < 4 || ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).int != MAGIC) {
            return 0.takeIf { coreId == 0 && !bytes.take(3).toByteArray().contentEquals("YSS".toByteArray(Charsets.US_ASCII)) && !Model3SaveStatePayload.hasMagic(bytes) &&
                !bytes.take(8).toByteArray().contentEquals("MDFNSVST".toByteArray(Charsets.US_ASCII)) &&
                !bytes.take(8).toByteArray().contentEquals("JGLRSTA1".toByteArray(Charsets.US_ASCII)) }
        }
        if (bytes.size <= 8) return null
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        buffer.int
        val offset = when (buffer.int) {
            1 -> if (coreId == 0) 8 else return null
            2 -> if (bytes.size > 12 && buffer.int == coreId) 12 else return null
            else -> return null
        }
        if (coreId == 2 && Model3SaveStatePayload.read(bytes.inputStream(offset, bytes.size - offset), expectedModel3Set) == null) return null
        return offset
    }
}
