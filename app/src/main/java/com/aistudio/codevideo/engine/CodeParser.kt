package com.aistudio.codevideo.engine

import com.aistudio.codevideo.data.*
import kotlinx.serialization.json.*

object CodeParser {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val PROP_TYPES = setOf("text", "color", "range", "number", "checkbox", "image")
    private val CFG_KEYS = setOf("durasi", "rasio", "resolusi", "kualitas", "fps", "loopAudio", "volUtama", "volEfek")
    private val VALID_RATIOS = setOf("1:1", "16:9", "9:16", "4:5")
    private val VALID_SIZES = setOf(480, 720, 1080, 1440, 2160)
    private val VALID_QUALITIES = setOf("low", "medium", "high", "ultra")

    data class BlockMatch(val jsonText: String, val startIndex: Int, val line: Int)

    private fun lineOf(src: String, index: Int): Int {
        if (index <= 0) return 1
        val end = index.coerceAtMost(src.length)
        var lines = 1
        for (i in 0 until end) {
            if (src[i] == '\n') lines++
        }
        return lines
    }

    fun findBlock(code: String, name: String, needSpace: Boolean = false): BlockMatch? {
        val pattern = if (needSpace) {
            Regex("/\\*\\s*$name(?=[\\s{\\[])([\\s\\S]*?)\\*/")
        } else {
            Regex("/\\*\\s*$name([\\s\\S]*?)\\*/")
        }
        val m = pattern.find(code) ?: return null
        val content = m.groupValues[1]
        val contentStart = m.range.first + m.value.indexOf(content)
        return BlockMatch(content.trim(), contentStart, lineOf(code, m.range.first))
    }

    fun parseProps(code: String): List<PropDef> {
        val blk = findBlock(code, "props", needSpace = false) ?: return emptyList()
        return runCatching {
            val arr = json.parseToJsonElement(blk.jsonText).jsonArray
            arr.mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                val key = obj["key"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val label = obj["label"]?.jsonPrimitive?.contentOrNull ?: key
                val type = obj["type"]?.jsonPrimitive?.contentOrNull?.lowercase() ?: "text"
                val v = obj["value"]
                PropDef(
                    key = key,
                    label = label,
                    type = type,
                    defaultString = when {
                        v is JsonPrimitive && v.isString -> v.content
                        v is JsonPrimitive -> v.content
                        type == "color" -> "#d0bcff"
                        else -> ""
                    },
                    defaultNumber = (v as? JsonPrimitive)?.doubleOrNull ?: 0.0,
                    defaultBoolean = (v as? JsonPrimitive)?.booleanOrNull ?: false,
                    min = (obj["min"] as? JsonPrimitive)?.doubleOrNull,
                    max = (obj["max"] as? JsonPrimitive)?.doubleOrNull,
                    step = (obj["step"] as? JsonPrimitive)?.doubleOrNull
                )
            }
        }.getOrDefault(emptyList())
    }

    fun defaultPropValues(defs: List<PropDef>, existing: Map<String, PropValue> = emptyMap()): Map<String, PropValue> {
        val out = linkedMapOf<String, PropValue>()
        for (d in defs) {
            val prev = existing[d.key]
            val matches = when (d.type) {
                "color" -> prev is PropValue.ColorVal
                "range", "number" -> prev is PropValue.NumberVal
                "checkbox" -> prev is PropValue.BoolVal
                "image" -> prev is PropValue.ImageVal
                else -> prev is PropValue.TextVal
            }
            out[d.key] = if (prev != null && matches) {
                prev
            } else {
                when (d.type) {
                    "color" -> PropValue.ColorVal(d.defaultString.ifBlank { "#d0bcff" })
                    "range", "number" -> PropValue.NumberVal(d.defaultNumber)
                    "checkbox" -> PropValue.BoolVal(d.defaultBoolean)
                    "image" -> PropValue.ImageVal(d.defaultString)
                    else -> PropValue.TextVal(d.defaultString)
                }
            }
        }
        return out
    }

    fun parseConfig(code: String): Pair<CodeConfig?, String?> {
        val blk = findBlock(code, "config", needSpace = true) ?: return null to null
        return try {
            val obj = json.parseToJsonElement(blk.jsonText).jsonObject
            val cfg = CodeConfig(
                durasi = (obj["durasi"] as? JsonPrimitive)?.floatOrNull?.takeIf { it > 0f },
                rasio = obj["rasio"]?.jsonPrimitive?.contentOrNull?.takeIf { it in VALID_RATIOS },
                resolusi = (obj["resolusi"] as? JsonPrimitive)?.intOrNull?.takeIf { it in VALID_SIZES },
                kualitas = obj["kualitas"]?.jsonPrimitive?.contentOrNull?.lowercase()?.takeIf { it in VALID_QUALITIES },
                fps = (obj["fps"] as? JsonPrimitive)?.intOrNull?.takeIf { it in 1..120 },
                loopAudio = (obj["loopAudio"] as? JsonPrimitive)?.booleanOrNull,
                volUtama = (obj["volUtama"] as? JsonPrimitive)?.floatOrNull?.coerceIn(0f, 2f),
                volEfek = (obj["volEfek"] as? JsonPrimitive)?.floatOrNull?.coerceIn(0f, 2f)
            )
            cfg to null
        } catch (e: Exception) {
            null to "Blok config baris ${blk.line}: ${e.message}"
        }
    }

    fun parseTimeline(code: String): Pair<List<TimelineEvent>, String?> {
        val blk = findBlock(code, "timeline", needSpace = true) ?: return emptyList<TimelineEvent>() to null
        return try {
            val arr = json.parseToJsonElement(blk.jsonText).jsonArray
            val events = arr.mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                val t = (obj["t"] as? JsonPrimitive)?.doubleOrNull ?: return@mapNotNull null
                val n = obj["n"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val v = (obj["v"] as? JsonPrimitive)?.doubleOrNull?.coerceIn(0.0, 2.0) ?: 1.0
                TimelineEvent(t, n, v)
            }.sortedBy { it.t }
            events to null
        } catch (e: Exception) {
            emptyList<TimelineEvent>() to "Blok timeline baris ${blk.line}: ${e.message}"
        }
    }

    fun propsToJsonObject(props: Map<String, PropValue>): JsonObject = buildJsonObject {
        for ((k, v) in props) {
            when (v) {
                is PropValue.TextVal -> put(k, v.value)
                is PropValue.ColorVal -> put(k, v.hex)
                is PropValue.NumberVal -> put(k, v.value)
                is PropValue.BoolVal -> put(k, v.value)
                is PropValue.ImageVal -> put(k, v.dataUrl.ifBlank { "" })
            }
        }
    }

    fun stripCode(src: String): String {
        val out = StringBuilder(src.length)
        var i = 0
        var state = 0 // 0=code, 1=line comment, 2=block comment, 3=string
        var quote = ' '
        val n = src.length
        while (i < n) {
            val c = src[i]
            val d = if (i + 1 < n) src[i + 1] else '\u0000'
            when (state) {
                0 -> {
                    when {
                        c == '/' && d == '/' -> { state = 1; out.append("  "); i += 2 }
                        c == '/' && d == '*' -> { state = 2; out.append("  "); i += 2 }
                        c == '"' || c == '\'' || c == '`' -> { state = 3; quote = c; out.append(c); i++ }
                        else -> { out.append(c); i++ }
                    }
                }
                1 -> {
                    if (c == '\n') { state = 0; out.append('\n') } else out.append(' ')
                    i++
                }
                2 -> {
                    if (c == '*' && d == '/') { state = 0; out.append("  "); i += 2 }
                    else { out.append(if (c == '\n') '\n' else ' '); i++ }
                }
                else -> {
                    if (c == '\\') { out.append(' ').append(if (d == '\n') '\n' else ' '); i += 2 }
                    else if (c == quote) { state = 0; out.append(c); i++ }
                    else if (c == '\n') { if (quote != '`') state = 0; out.append('\n'); i++ }
                    else { out.append(' '); i++ }
                }
            }
        }
        return out.toString()
    }

    private data class LintRule(val regex: Regex, val level: LintLevel, val message: String)

    private val RULES = listOf(
        LintRule(Regex("\\bMath\\s*\\.\\s*random\\b"), LintLevel.ERROR, "Math.random() membuat hasil render berbeda tiap frame. Pakai rnd(i, k) berbasis seed."),
        LintRule(Regex("\\bDate\\s*\\.\\s*now\\b|\\bnew\\s+Date\\b|\\bperformance\\s*\\.\\s*now\\b"), LintLevel.ERROR, "Date/performance.now() tidak boleh dipakai. Animasi hanya boleh bergantung pada t."),
        LintRule(Regex("\\bfetch\\s*\\(|\\bXMLHttpRequest\\b|\\bWebSocket\\b"), LintLevel.ERROR, "Permintaan jaringan tidak diizinkan di composition."),
        LintRule(Regex("\\brequire\\s*\\(|(^|[^.\\w$])import(?![\\w$])\\s*(\\(|[\\w{*])"), LintLevel.ERROR, "import/require tidak didukung. Kode ini hanya berupa body fungsi."),
        LintRule(Regex("\\bAudioContext\\b|\\bwebkitAudioContext\\b|\\bnew\\s+Audio\\s*\\("), LintLevel.ERROR, "Kode audio tidak didukung. Pakai blok /* timeline [...] */ untuk efek suara."),
        LintRule(Regex("\\bnew\\s+Image\\s*\\("), LintLevel.ERROR, "new Image() tidak bisa dirender. Deklarasikan prop bertipe image lalu pakai P.nama."),
        LintRule(Regex("\\bdocument\\s*\\.|\\bwindow\\s*\\.|\\blocalStorage\\b|\\bsessionStorage\\b|\\bnavigator\\s*\\."), LintLevel.ERROR, "Akses DOM/browser tidak diizinkan di composition."),
        LintRule(Regex("\\bsetTimeout\\s*\\(|\\bsetInterval\\s*\\(|\\brequestAnimationFrame\\s*\\("), LintLevel.ERROR, "Timer/animasi asinkron tidak jalan saat render. Hitung semuanya dari t."),
        LintRule(Regex("\\beval\\s*\\(|\\bnew\\s+Function\\s*\\("), LintLevel.ERROR, "eval/new Function tidak boleh dipakai.")
    )

    fun lintStatic(code: String, effectiveDuration: Float): List<LintIssue> {
        val issues = mutableListOf<LintIssue>()
        if (code.isBlank()) {
            issues += LintIssue(LintLevel.ERROR, 1, "Kode composition masih kosong.")
            return issues
        }

        val stripped = stripCode(code)
        val lines = stripped.split('\n')

        for (rule in RULES) {
            val hits = mutableListOf<Int>()
            lines.forEachIndexed { idx, line ->
                if (rule.regex.containsMatchIn(line)) hits += (idx + 1)
            }
            if (hits.isNotEmpty()) {
                issues += LintIssue(rule.level, hits.first(), rule.message)
            }
        }

        // Balance ctx.save() / ctx.restore()
        val saves = Regex("\\bctx\\s*\\.\\s*save\\s*\\(").findAll(stripped).count()
        val restores = Regex("\\bctx\\s*\\.\\s*restore\\s*\\(").findAll(stripped).count()
        if (saves != restores) {
            issues += LintIssue(
                LintLevel.WARN,
                null,
                "ctx.save() ($saves) dan ctx.restore() ($restores) tidak seimbang. State canvas bisa bocor antar frame."
            )
        }

        // Check props block
        findBlock(code, "props")?.let { blk ->
            try {
                val arr = json.parseToJsonElement(blk.jsonText).jsonArray
                val seenKeys = mutableSetOf<String>()
                arr.forEachIndexed { i, el ->
                    val obj = el as? JsonObject
                    if (obj == null) {
                        issues += LintIssue(LintLevel.ERROR, blk.line, "Item props #${i + 1} harus berupa objek JSON.")
                        return@forEachIndexed
                    }
                    val key = obj["key"]?.jsonPrimitive?.contentOrNull
                    if (key.isNullOrBlank()) {
                        issues += LintIssue(LintLevel.ERROR, blk.line, "Item props #${i + 1} tidak punya 'key'.")
                    } else if (!seenKeys.add(key)) {
                        issues += LintIssue(LintLevel.WARN, blk.line, "Kunci prop '$key' duplikat.")
                    }
                    val type = obj["type"]?.jsonPrimitive?.contentOrNull
                    if (type != null && type !in PROP_TYPES) {
                        issues += LintIssue(LintLevel.WARN, blk.line, "Tipe prop '$type' tidak dikenal (pakai: ${PROP_TYPES.joinToString()}).")
                    }
                }
            } catch (e: Exception) {
                issues += LintIssue(LintLevel.ERROR, blk.line, "Blok props bukan JSON valid: ${e.message}")
            }
        }

        // Check config block
        findBlock(code, "config", needSpace = true)?.let { blk ->
            try {
                val obj = json.parseToJsonElement(blk.jsonText).jsonObject
                for (k in obj.keys) {
                    if (k !in CFG_KEYS) {
                        issues += LintIssue(LintLevel.WARN, blk.line, "Kunci config '$k' tidak dikenal.")
                    }
                }
                obj["rasio"]?.jsonPrimitive?.contentOrNull?.let { r ->
                    if (r !in VALID_RATIOS) issues += LintIssue(LintLevel.ERROR, blk.line, "Rasio '$r' tidak valid (1:1, 16:9, 9:16, 4:5).")
                }
                (obj["resolusi"] as? JsonPrimitive)?.intOrNull?.let { s ->
                    if (s !in VALID_SIZES) issues += LintIssue(LintLevel.ERROR, blk.line, "Resolusi '$s' tidak valid (480, 720, 1080, 1440, 2160).")
                }
            } catch (e: Exception) {
                issues += LintIssue(LintLevel.ERROR, blk.line, "Blok config bukan JSON valid: ${e.message}")
            }
        }

        // Check timeline block
        findBlock(code, "timeline", needSpace = true)?.let { blk ->
            try {
                val arr = json.parseToJsonElement(blk.jsonText).jsonArray
                arr.forEachIndexed { i, el ->
                    val obj = el as? JsonObject ?: return@forEachIndexed
                    val name = obj["n"]?.jsonPrimitive?.contentOrNull
                    val t = (obj["t"] as? JsonPrimitive)?.doubleOrNull
                    if (name == null || name !in SoundCatalog.allNames) {
                        issues += LintIssue(LintLevel.ERROR, blk.line, "Efek suara '${name ?: "?"}' (#${i + 1}) tidak ditemukan di katalog.")
                    }
                    if (t == null || t < 0.0) {
                        issues += LintIssue(LintLevel.ERROR, blk.line, "Waktu 't' tidak valid di event timeline #${i + 1}.")
                    } else if (t >= effectiveDuration) {
                        issues += LintIssue(LintLevel.WARN, blk.line, "Event '$name' di t=${t}s melebihi durasi video (${effectiveDuration}s).")
                    }
                }
            } catch (e: Exception) {
                issues += LintIssue(LintLevel.ERROR, blk.line, "Blok timeline bukan JSON valid: ${e.message}")
            }
        }

        if (!Regex("ctx\\s*\\.\\s*fillRect").containsMatchIn(stripped)) {
            issues += LintIssue(LintLevel.INFO, null, "Disarankan membersihkan frame dengan ctx.fillRect(0, 0, W, H) di awal kode.")
        }

        return issues
    }

    fun parseSrt(text: String): List<CaptionSegment> {
        val normalized = text.replace("\r", "").removePrefix("\uFEFF").trim()
        if (normalized.isEmpty()) return emptyList()
        val timeRegex = Regex("(\\d+):(\\d+):(\\d+)[,.](\\d+)\\s*-->\\s*(\\d+):(\\d+):(\\d+)[,.](\\d+)")
        fun toSec(h: String, m: String, s: String, ms: String): Double =
            h.toDouble() * 3600 + m.toDouble() * 60 + s.toDouble() + ms.padEnd(3, '0').take(3).toDouble() / 1000.0

        val out = mutableListOf<CaptionSegment>()
        for (block in normalized.split(Regex("\\n{2,}"))) {
            val lines = block.split("\n")
            val idx = lines.indexOfFirst { it.contains("-->") }
            if (idx < 0) continue
            val m = timeRegex.find(lines[idx]) ?: continue
            val start = toSec(m.groupValues[1], m.groupValues[2], m.groupValues[3], m.groupValues[4])
            val end = toSec(m.groupValues[5], m.groupValues[6], m.groupValues[7], m.groupValues[8])
            val content = lines.drop(idx + 1).joinToString(" ").replace(Regex("<[^>]+>"), "").trim().replace(Regex("\\s+"), " ")
            if (end > start && content.isNotEmpty()) {
                val ws = content.split(" ").filter { it.isNotEmpty() }
                val totalWeight = ws.sumOf { it.length + 1 }.coerceAtLeast(1)
                var acc = 0.0
                val words = ws.map { w ->
                    val wsStart = start + (end - start) * acc / totalWeight
                    acc += (w.length + 1)
                    val wsEnd = start + (end - start) * acc / totalWeight
                    CaptionWord(w, wsStart, wsEnd)
                }
                out += CaptionSegment(start, end, content, words)
            }
        }
        return out.sortedBy { it.start }
    }
}
