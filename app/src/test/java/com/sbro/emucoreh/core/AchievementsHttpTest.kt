// SPDX-FileCopyrightText: 2026 SBRO
// SPDX-License-Identifier: GPL-3.0-or-later
package com.sbro.emucoreh.core

import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class AchievementsHttpTest {
    private val local = InetAddress.getLoopbackAddress()

    @Test
    fun withoutAConnectionTheRequestIsWorthRepeating() {
        val port = ServerSocket(0, 1, local).use { it.localPort }
        assertEquals(-2, AchievementsHttp.request("http://127.0.0.1:$port/", "r=awardachievement", null).statusCode)
    }

    @Test
    fun aBrokenAnswerIsWorthRepeating() {
        ServerSocket(0, 1, local).use { server ->
            val worker = thread { server.accept().close() }
            assertEquals(-2, AchievementsHttp.request("http://127.0.0.1:${server.localPort}/", null, null).statusCode)
            worker.join(1000)
        }
    }

    @Test
    fun theAnswerOfTheServerGoesThrough() {
        ServerSocket(0, 1, local).use { server ->
            val worker = thread {
                server.accept().use { socket ->
                    val input = socket.getInputStream().bufferedReader()
                    while (input.readLine().isNotEmpty()) { /* the headers of the request */ }
                    socket.getOutputStream().write("HTTP/1.1 503 Busy\r\nContent-Length: 4\r\nConnection: close\r\n\r\nwait".toByteArray())
                }
            }
            val response = AchievementsHttp.request("http://127.0.0.1:${server.localPort}/", null, null)
            assertEquals(503, response.statusCode)
            assertArrayEquals("wait".toByteArray(), response.body)
            worker.join(1000)
        }
    }
}
