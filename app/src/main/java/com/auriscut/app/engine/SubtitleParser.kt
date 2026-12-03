package com.auriscut.app.engine

import com.auriscut.app.data.model.Clip
import com.auriscut.app.data.model.ClipType
import com.auriscut.app.data.model.TextAlignment
import com.auriscut.app.data.model.TextAnimation
import com.auriscut.app.data.model.TextClipData
import java.util.Locale
import java.util.UUID

enum class SubtitleExportFormat(val label: String, val extension: String, val mimeType: String) {
    SRT("SRT Subtitles (.srt)", "srt", "application/x-subrip"),
    ASS("Advanced SubStation Alpha (.ass)", "ass", "text/x-ssa"),
    TXT("Plain Text Transcript (.txt)", "txt", "text/plain"),
    VTT("WebVTT (.vtt)", "vtt", "text/vtt")
}

/**
 * Multi-format Subtitle Parser & Serializer supporting SRT, ASS (Advanced SubStation Alpha), WebVTT, and TXT.
 * Preserves Khmer and English Unicode, speaker labels, and multi-speaker colors.
 */
object SubtitleParser {

    private val TIME_REGEX = Regex(
        """(\d{1,2}:)?(\d{2}):(\d{2})[,.](\d{2,3})\s*-->\s*(\d{1,2}:)?(\d{2}):(\d{2})[,.](\d{2,3})"""
    )

    private val ASS_TIME_REGEX = Regex(
        """(\d+):(\d{2}):(\d{2})\.(\d{2,3})"""
    )

    private val SPEAKER_COLOR_PALETTE = listOf(
        0xFFFFFFFFL, // Speaker 1: Pure White
        0xFF2EEEDBL, // Speaker 2: Neon Cyan
        0xFFFFD56BL, // Speaker 3: Warm Gold
        0xFFFF6EC7L  // Speaker 4: Rose Magenta
    )

    fun speakerColorForId(speakerId: Int): Long =
        SPEAKER_COLOR_PALETTE[(speakerId - 1).coerceAtLeast(0) % SPEAKER_COLOR_PALETTE.size]

    fun parse(content: String, defaultClipDurationMs: Long = 2_000L): List<Clip> {
        val normalized = content.replace("\r\n", "\n").replace("\r", "\n").trim()
        if (normalized.isEmpty()) return emptyList()

        // 1. Detect ASS / SSA format ([Script Info] or Dialogue: lines)
        if (normalized.contains("[Script Info]", ignoreCase = true) ||
            normalized.contains("[Events]", ignoreCase = true) ||
            normalized.lines().any { it.trimStart().startsWith("Dialogue:", ignoreCase = true) }
        ) {
            val assClips = parseAss(normalized)
            if (assClips.isNotEmpty()) return assClips
        }

        // 2. Detect SRT or WebVTT format (--> timestamps)
        if (TIME_REGEX.containsMatchIn(normalized)) {
            val srtClips = parseSrtOrVtt(normalized)
            if (srtClips.isNotEmpty()) return srtClips
        }

        // 3. Fallback: Plain TXT format (one caption phrase per non-empty line)
        return parsePlainTxt(normalized, defaultClipDurationMs)
    }

    private fun parseSrtOrVtt(normalized: String): List<Clip> {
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
            val rawText = lines.drop(timeLineIndex + 1).joinToString("\n")
                .replace(Regex("<[^>]+>"), "")
                .replace(Regex("\\{\\\\[^}]+\\}"), "")
                .trim()
            if (rawText.isEmpty()) continue

            val (speakerId, speakerLabel, cleanText) = extractSpeakerTag(rawText)
            val isKhmer = containsKhmerScript(cleanText)

            clips.add(
                Clip(
                    id = UUID.randomUUID().toString(),
                    label = cleanText.take(20),
                    type = ClipType.TEXT,
                    startTimeMs = startMs,
                    durationMs = durationMs,
                    sourceDurationMs = durationMs,
                    textData = TextClipData(
                        text = cleanText,
                        fontFamily = if (isKhmer) "noto_sans_khmer" else "outfit",
                        fontSize = 22f,
                        fontWeight = 700,
                        color = speakerColorForId(speakerId),
                        backgroundColor = 0x99000000,
                        alignment = TextAlignment.CENTER,
                        animation = TextAnimation.WORD_SYNC,
                        speakerId = speakerId,
                        speakerLabel = speakerLabel
                    )
                )
            )
        }
        return clips.sortedBy { it.startTimeMs }
    }

    private fun parseAss(normalized: String): List<Clip> {
        val clips = mutableListOf<Clip>()
        val speakerIndexMap = mutableMapOf<String, Int>()

        for (rawLine in normalized.lines()) {
            val line = rawLine.trim()
            if (!line.startsWith("Dialogue:", ignoreCase = true)) continue
            val payload = line.substringAfter(":", "").trim()
            // Standard ASS Dialogue format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            val parts = payload.split(",", limit = 10)
            if (parts.size < 10) continue

            val startMs = parseAssTimeMs(parts[1].trim())
            val endMs = parseAssTimeMs(parts[2].trim())
            val actorName = parts[4].trim()
            val rawText = parts[9]
                .replace("\\N", "\n")
                .replace("\\n", "\n")
                .replace(Regex("\\{\\\\[^}]+\\}"), "")
                .trim()
            if (rawText.isEmpty()) continue

            val durationMs = (endMs - startMs).coerceAtLeast(300L)
            val (parsedSpeakerId, parsedSpeakerLabel, cleanText) = if (actorName.isNotBlank() && !actorName.equals("Default", true)) {
                val id = speakerIndexMap.getOrPut(actorName) { speakerIndexMap.size + 1 }
                Triple(id, actorName, rawText)
            } else {
                extractSpeakerTag(rawText)
            }
            val isKhmer = containsKhmerScript(cleanText)

            clips.add(
                Clip(
                    id = UUID.randomUUID().toString(),
                    label = cleanText.take(20),
                    type = ClipType.TEXT,
                    startTimeMs = startMs,
                    durationMs = durationMs,
                    sourceDurationMs = durationMs,
                    textData = TextClipData(
                        text = cleanText,
                        fontFamily = if (isKhmer) "noto_sans_khmer" else "outfit",
                        fontSize = 22f,
                        fontWeight = 700,
                        color = speakerColorForId(parsedSpeakerId),
                        backgroundColor = 0x99000000,
                        alignment = TextAlignment.CENTER,
                        animation = TextAnimation.WORD_SYNC,
                        speakerId = parsedSpeakerId,
                        speakerLabel = parsedSpeakerLabel
                    )
                )
            )
        }
        return clips.sortedBy { it.startTimeMs }
    }

    private fun parsePlainTxt(normalized: String, defaultDurationMs: Long): List<Clip> {
        val lines = normalized.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (lines.isEmpty()) return emptyList()

        var cursorMs = 0L
        return lines.map { rawLine ->
            val (speakerId, speakerLabel, cleanText) = extractSpeakerTag(rawLine)
            val wordCount = cleanText.split(Regex("\\s+")).size.coerceAtLeast(1)
            val durationMs = (wordCount * 420L).coerceIn(1_100L, defaultDurationMs.coerceAtLeast(2_500L))
            val startMs = cursorMs
            cursorMs += durationMs
            val isKhmer = containsKhmerScript(cleanText)

            Clip(
                id = UUID.randomUUID().toString(),
                label = cleanText.take(20),
                type = ClipType.TEXT,
                startTimeMs = startMs,
                durationMs = durationMs,
                sourceDurationMs = durationMs,
                textData = TextClipData(
                    text = cleanText,
                    fontFamily = if (isKhmer) "noto_sans_khmer" else "outfit",
                    fontSize = 22f,
                    fontWeight = 700,
                    color = speakerColorForId(speakerId),
                    backgroundColor = 0x99000000,
                    alignment = TextAlignment.CENTER,
                    animation = TextAnimation.WORD_SYNC,
                    speakerId = speakerId,
                    speakerLabel = speakerLabel
                )
            )
        }
    }

    private fun extractSpeakerTag(rawText: String): Triple<Int, String, String> {
        // Matches "[Speaker 2]: Hello" or "Speaker 1: សួស្តី"
        val regex = Regex("""^\[?(Speaker\s*(\d+)|អ្នកនិយាយទី\s*(\d+))\]?\s*:\s*(.+)$""", RegexOption.IGNORE_CASE)
        val match = regex.find(rawText)
        if (match != null) {
            val label = match.groupValues[1].trim()
            val num = (match.groupValues[2].ifBlank { match.groupValues[3] }).toIntOrNull() ?: 1
            val rest = match.groupValues[4].trim()
            return Triple(num.coerceIn(1, 8), label, rest)
        }
        return Triple(1, "", rawText)
    }

    fun containsKhmerScript(text: String): Boolean =
        text.any { ch -> ch.code in 0x1780..0x17FF || ch.code in 0x19E0..0x19FF }

    fun toSrt(clips: List<Clip>): String {
        val sorted = clips.filter { it.textData != null }.sortedBy { it.startTimeMs }
        val sb = StringBuilder()
        sorted.forEachIndexed { index, clip ->
            val td = clip.textData ?: return@forEachIndexed
            val prefix = if (td.speakerLabel.isNotBlank()) "[${td.speakerLabel}]: " else ""
            sb.append(index + 1).append('\n')
            sb.append(formatTimestamp(clip.startTimeMs, ','))
            sb.append(" --> ")
            sb.append(formatTimestamp(clip.startTimeMs + clip.durationMs, ','))
            sb.append('\n')
            sb.append(prefix).append(td.text).append("\n\n")
        }
        return sb.toString().trimEnd() + "\n"
    }

    fun toAss(clips: List<Clip>): String {
        val sorted = clips.filter { it.textData != null }.sortedBy { it.startTimeMs }
        val sb = StringBuilder()
        sb.appendLine("[Script Info]")
        sb.appendLine("; Script generated by AURIScut Pro Text & AI Captions Studio")
        sb.appendLine("Title: AURIScut AI Captions")
        sb.appendLine("ScriptType: v4.00+")
        sb.appendLine("PlayResX: 1080")
        sb.appendLine("PlayResY: 1920")
        sb.appendLine("WrapStyle: 0")
        sb.appendLine("ScaledBorderAndShadow: yes")
        sb.appendLine()
        sb.appendLine("[V4+ Styles]")
        sb.appendLine("Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding")
        sb.appendLine("Style: Default,Noto Sans Khmer,64,&H00FFFFFF,&H002EEEDB,&H00000000,&H80000000,-1,0,0,0,100,100,0,0,1,3,2,2,40,40,140,1")
        sb.appendLine("Style: Speaker2,Noto Sans Khmer,64,&H00DBEE2E,&H00FFFFFF,&H00000000,&H80000000,-1,0,0,0,100,100,0,0,1,3,2,2,40,40,140,1")
        sb.appendLine("Style: Speaker3,Noto Sans Khmer,64,&H006BD5FF,&H00FFFFFF,&H00000000,&H80000000,-1,0,0,0,100,100,0,0,1,3,2,2,40,40,140,1")
        sb.appendLine()
        sb.appendLine("[Events]")
        sb.appendLine("Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text")
        sorted.forEach { clip ->
            val td = clip.textData ?: return@forEach
            val styleName = when (td.speakerId) {
                2 -> "Speaker2"
                3 -> "Speaker3"
                else -> "Default"
            }
            val actor = td.speakerLabel.ifBlank { "Speaker ${td.speakerId}" }.replace(",", " ")
            val escapedText = td.text.replace("\n", "\\N")
            sb.append("Dialogue: 0,")
            sb.append(formatAssTimestamp(clip.startTimeMs)).append(',')
            sb.append(formatAssTimestamp(clip.startTimeMs + clip.durationMs)).append(',')
            sb.append(styleName).append(',')
            sb.append(actor).append(",0,0,0,,")
            sb.append(escapedText).append('\n')
        }
        return sb.toString().trimEnd() + "\n"
    }

    fun toTxt(clips: List<Clip>): String {
        val sorted = clips.filter { it.textData != null }.sortedBy { it.startTimeMs }
        val sb = StringBuilder()
        sorted.forEach { clip ->
            val td = clip.textData ?: return@forEach
            val prefix = if (td.speakerLabel.isNotBlank()) "[${td.speakerLabel}]: " else ""
            sb.append(prefix).append(td.text.replace("\n", " ")).append('\n')
        }
        return sb.toString().trimEnd() + "\n"
    }

    fun toVtt(clips: List<Clip>): String {
        val sorted = clips.filter { it.textData != null }.sortedBy { it.startTimeMs }
        val sb = StringBuilder("WEBVTT\n\n")
        sorted.forEach { clip ->
            val td = clip.textData ?: return@forEach
            val prefix = if (td.speakerLabel.isNotBlank()) "[${td.speakerLabel}]: " else ""
            sb.append(formatTimestamp(clip.startTimeMs, '.'))
            sb.append(" --> ")
            sb.append(formatTimestamp(clip.startTimeMs + clip.durationMs, '.'))
            sb.append('\n')
            sb.append(prefix).append(td.text).append("\n\n")
        }
        return sb.toString().trimEnd() + "\n"
    }

    fun serialize(clips: List<Clip>, format: SubtitleExportFormat): String = when (format) {
        SubtitleExportFormat.SRT -> toSrt(clips)
        SubtitleExportFormat.ASS -> toAss(clips)
        SubtitleExportFormat.TXT -> toTxt(clips)
        SubtitleExportFormat.VTT -> toVtt(clips)
    }

    private fun parseTimestampMs(hGroup: String, mGroup: String, sGroup: String, msGroup: String): Long {
        val hours = hGroup.removeSuffix(":").toLongOrNull() ?: 0L
        val mins = mGroup.toLongOrNull() ?: 0L
        val secs = sGroup.toLongOrNull() ?: 0L
        val msRaw = msGroup.toLongOrNull() ?: 0L
        val ms = if (msGroup.length == 2) msRaw * 10L else msRaw
        return ((hours * 3600L) + (mins * 60L) + secs) * 1000L + ms
    }

    private fun parseAssTimeMs(raw: String): Long {
        val match = ASS_TIME_REGEX.find(raw) ?: return 0L
        val hours = match.groupValues[1].toLongOrNull() ?: 0L
        val mins = match.groupValues[2].toLongOrNull() ?: 0L
        val secs = match.groupValues[3].toLongOrNull() ?: 0L
        val fracStr = match.groupValues[4]
        val ms = if (fracStr.length == 2) {
            (fracStr.toLongOrNull() ?: 0L) * 10L
        } else {
            fracStr.take(3).toLongOrNull() ?: 0L
        }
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

    private fun formatAssTimestamp(totalMs: Long): String {
        val clamped = totalMs.coerceAtLeast(0L)
        val hours = clamped / 3_600_000L
        val mins = (clamped % 3_600_000L) / 60_000L
        val secs = (clamped % 60_000L) / 1000L
        val cs = (clamped % 1000L) / 10L
        return String.format(Locale.US, "%d:%02d:%02d.%02d", hours, mins, secs, cs)
    }
}
