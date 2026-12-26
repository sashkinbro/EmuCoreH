// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.ui.emulation

import com.sbro.emucoreh.data.PerformanceOverlayMetrics

internal data class PerformanceOverlayLayout(
    val mainLines: List<String>,
    val bottomLines: List<String>
)

private val overlayColonSpacing = Regex(":\\s+")
private val overlayPipeSpacing = Regex("\\s*\\|\\s*")
private val overlaySlashSpacing = Regex("\\s*/\\s*")
private val overlayGroupingSpacing = Regex("\\s+(?=[\\[(])")
private val overlayUnitSpacing = Regex("(?<=\\d)\\s+(?=(?:ms|MB)\\b)")

internal fun performanceOverlayMetricsForCore(metricsMask: Int, coreId: Int): Int =
    if (coreId == 1 || coreId == 2) metricsMask and PerformanceOverlayMetrics.RESOLUTION.inv() else metricsMask

internal fun compactPerformanceOverlayLine(line: String): String {
    return line
        .replace(overlayColonSpacing, ":")
        .replace(overlayPipeSpacing, "|")
        .replace(overlaySlashSpacing, "/")
        .replace(overlayGroupingSpacing, "")
        .replace(overlayUnitSpacing, "")
        .trim()
}

internal fun buildPerformanceOverlayLayout(
    text: String,
    metricsMask: Int,
    fixedHeaderLine: String = ""
): PerformanceOverlayLayout {
    fun isRendererLine(line: String): Boolean {
        return line.endsWith(" HW") ||
            line.endsWith(" SW") ||
            line.endsWith(" Null") ||
            line.contains(" HW |") ||
            line.contains(" SW |") ||
            line.contains(" Null |")
    }

    fun metricForSegment(segment: String): Int = when {
        segment.startsWith("FPS:") -> PerformanceOverlayMetrics.FPS
        segment.startsWith("VPS:") -> PerformanceOverlayMetrics.VPS
        segment.startsWith("Speed:") -> PerformanceOverlayMetrics.SPEED
        segment.startsWith("Target:") -> PerformanceOverlayMetrics.TARGET
        else -> 0
    }

    fun filterLine(line: String): String? {
        if (line.startsWith("FPS:") || line.startsWith("VPS:") ||
            line.startsWith("Speed:") || line.startsWith("Target:")
        ) {
            return line.split(" | ")
                .filter { segment ->
                    val metric = metricForSegment(segment)
                    metric == 0 || PerformanceOverlayMetrics.isEnabled(metricsMask, metric)
                }
                .joinToString(" | ")
                .ifBlank { null }
        }

        val metric = when {
            isRendererLine(line) -> PerformanceOverlayMetrics.RENDERER
            line.startsWith("VRAM:") -> PerformanceOverlayMetrics.VRAM
            line.startsWith("Frame:") -> PerformanceOverlayMetrics.FRAME_TIME
            line.startsWith("Queue:") -> PerformanceOverlayMetrics.QUEUE
            line.startsWith("Res:") -> PerformanceOverlayMetrics.RESOLUTION
            line.startsWith("GPU Core:") -> PerformanceOverlayMetrics.GPU_CORE
            line.startsWith("JIT:") -> PerformanceOverlayMetrics.JIT
            line.startsWith("CD-ROM:") -> PerformanceOverlayMetrics.CDROM
            line.startsWith("CPU:") -> PerformanceOverlayMetrics.HOST_CPU
            line.startsWith("GPU:") -> PerformanceOverlayMetrics.HOST_GPU
            line.startsWith("Audio:") -> PerformanceOverlayMetrics.AUDIO
            else -> 0
        }
        if (metric != 0 && metric != PerformanceOverlayMetrics.HOST_GPU &&
            !PerformanceOverlayMetrics.isEnabled(metricsMask, metric)
        ) {
            return null
        }
        // The host GPU is shown alongside the host CPU: selecting CPU also
        // enables the GPU line so the pair is never split.
        if (metric == PerformanceOverlayMetrics.HOST_GPU &&
            !PerformanceOverlayMetrics.isEnabled(metricsMask, PerformanceOverlayMetrics.HOST_CPU)
        ) {
            return null
        }
        return if (line.startsWith("Queue:")) {
            line.replaceFirst("Queue:", "GS Queue:")
        } else {
            line
        }
    }

    val filtered = text.lineSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .mapNotNull(::filterLine)
        .toList()

    val topLines = filtered.filter { line ->
        line.startsWith("FPS:") || line.startsWith("VPS:") ||
            line.startsWith("Speed:") || line.startsWith("Target:")
    }
    val processorLines = filtered.filter { line ->
        line.startsWith("GPU Core:") || line.startsWith("JIT:") || line.startsWith("CD-ROM:")
    }
    val hardwareLines = filtered.filter { line ->
        line.startsWith("CPU:") || line.startsWith("GPU:")
    }
    val audioLines = filtered.filter { line -> line.startsWith("Audio:") }
    val rendererLine = filtered.firstOrNull(::isRendererLine)
    val vramLine = filtered.firstOrNull { it.startsWith("VRAM:") }
    val bottomLines = buildList {
        when {
            rendererLine != null && vramLine != null -> add("$rendererLine | $vramLine")
            rendererLine != null -> add(rendererLine)
            vramLine != null -> add(vramLine)
        }
        addAll(filtered.filter { line ->
            line.startsWith("Frame:") || line.startsWith("GS Queue:") || line.startsWith("Res:")
        })
    }
    val knownLines = (topLines + processorLines + hardwareLines + audioLines + bottomLines).toSet()
    val unknownLines = filtered.filterNot { line ->
        line in knownLines || line == rendererLine || line == vramLine
    }

    return PerformanceOverlayLayout(
        mainLines = (
            listOf(fixedHeaderLine).filter {
                it.isNotBlank() && PerformanceOverlayMetrics.isEnabled(metricsMask, PerformanceOverlayMetrics.VERSION)
            } +
                topLines + processorLines + hardwareLines + audioLines + unknownLines
            ).map(::compactPerformanceOverlayLine),
        bottomLines = bottomLines.map(::compactPerformanceOverlayLine)
    )
}
