package com.auriscut.app.engine

import com.auriscut.app.data.model.Clip
import com.auriscut.app.data.model.ClipType
import com.auriscut.app.data.model.TextAlignment
import com.auriscut.app.data.model.TextAnimation
import com.auriscut.app.data.model.TextClipData
import java.util.Locale
import java.util.UUID

/**
 * Real SRT & WebVTT subtitle parser and serializer.
 */
object SubtitleParser {

    private val TIME_REGEX = Regex(
        """(\d{1,2}:)?(\d{2}):(\d{2})[,.](\d{3})\s*-->\s*(\d{1,2}:)?(\d{2}):(\d{2})[,.](\d{3})"""
    )

    fun parse(content: String): List<Clip> {
        val normalized = content.replace("\r\n", "\n").replace("\r", "\n").trim()
        if (normalized.isEmpty()) return emptyList()

        val blocks = normalized.split(Regex("\n\\s*\n"))
        val clips = mutableListOf<Clip>()

        for (block in blocks) {
            val lines = block.lines().map { it.trim() }.filter { it.isNotEmpty() }
            if (lines.isEmpty()) continue
            if (lines[0].startsWith("WEBVTT", ignoreCase = true) ||
                lines[0].startsWith("NOTE", ignoreCase = true)
            ) continue

            val timeLineIndex = lines.indexOfFirst { TIME_REGEX.containsMatchIn(it) }
            if (timeLineIndex == -1) continue

            val match = TIME_REGEX.find(lines[timeLineIndex]) ?: continue
            val startMs = parseTimestampMs(
                match.groupValues[1],
                match.groupValues[2],
                match.groupValues[3],
                match.groupValues[4]
            )
            val endMs = parseTimestampMs(
                match.groupValues[5],
                match.groupValues[6],
                match.groupValues[7],
                match.groupValues[8]
            )
            val durationMs = (endMs - startMs).coerceAtLeast(300L)
            val text = lines.drop(timeLineIndex + 1).joinToString("\n")
                .replace(Regex("<[^>]+>"), "") // strip basic VTT/HTML tags
                .trim()
            if (text.isEmpty()) continue

            clips.add(
                Clip(
                    id = UUID.randomUUID().toString(),
                    label = text.take(20),
                    type = ClipType.TEXT,
                    startTimeMs = startMs,
                    durationMs = durationMs,
                    sourceDurationMs = durationMs,
                    textData = TextClipData(
                        text = text,
                        fontSize = 20f,
                        fontWeight = 600,
                        color = 0xFFFFFFFF,
                        backgroundColor = 0x99000000,
                        alignment = TextAlignment.CENTER,
                        animation = TextAnimation.FADE_IN
                    )
                )
            )
        }
        return clips.sortedBy { it.startTimeMs }
    }

    fun toSrt(clips: List<Clip>): String {
        val sorted = clips.filter { it.textData != null }.sortedBy { it.startTimeMs }
        val sb = StringBuilder()
        sorted.forEachIndexed { index, clip ->
            val text = clip.textData?.text.orEmpty()
            sb.append(index + 1).append('\n')
            sb.append(formatTimestamp(clip.startTimeMs, ','))
            sb.append(" --> ")
            sb.append(formatTimestamp(clip.startTimeMs + clip.durationMs, ','))
            sb.append('\n')
            sb.append(text).append("\n\n")
        }
        return sb.toString().trimEnd() + "\n"
    }

    fun toVtt(clips: List<Clip>): String {
        val sorted = clips.filter { it.textData != null }.sortedBy { it.startTimeMs }
        val sb = StringBuilder("WEBVTT\n\n")
        sorted.forEach { clip ->
            val text = clip.textData?.text.orEmpty()
            sb.append(formatTimestamp(clip.startTimeMs, '.'))
            sb.append(" --> ")
            sb.append(formatTimestamp(clip.startTimeMs + clip.durationMs, '.'))
            sb.append('\n')
            sb.append(text).append("\n\n")
        }
        return sb.toString().trimEnd() + "\n"
    }

    private fun parseTimestampMs(hGroup: String, mGroup: String, sGroup: String, msGroup: String): Long {
        val hours = hGroup.removeSuffix(":").toLongOrNull() ?: 0L
        val mins = mGroup.toLongOrNull() ?: 0L
        val secs = sGroup.toLongOrNull() ?: 0L
        val ms = msGroup.toLongOrNull() ?: 0L
        return ((hours * 3600L) + (mins * 60L) + secs) * 1000L + ms
    }

    private fun formatTimestamp(totalMs: Long, msSep: Char): String {
        val clamped = totalMs.coerceAtLeast(0L)
        val hours = clamped / 3_600_000L
        val mins = (clamped % 3_600_000L) / 60_000L
        val secs = (clamped % 60_000L) / 1000L
        val ms = clamped % 1000L
        return String.format(Locale.US, "%02d:%02d:%02d%c%03d", hours, mins, secs, msSep, ms)
    }
}
