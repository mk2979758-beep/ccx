package com.lifeos.app.core

import com.lifeos.app.data.Flashcard
import com.lifeos.app.data.Skill
import com.lifeos.app.data.TaskItem
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.random.Random

fun today(): String = LocalDate.now().toString()
fun nowMin(): Int = LocalTime.now().let { it.hour * 60 + it.minute }
fun fmtTime(m: Int): String { val x = ((m % 1440) + 1440) % 1440; return "%02d:%02d".format(x / 60, x % 60) }
fun fmtDur(min: Int): String { val h = min / 60; val m = min % 60
    return when { h > 0 && m > 0 -> "$h hr $m min"; h > 0 -> "$h hr"; else -> "$m min" } }
fun fmtMs(ms: Long): String = if (ms in 1..59_999) "<1 min" else fmtDur((ms / 60_000).toInt())
fun ceil5(x: Int) = ((x + 4) / 5) * 5

data class Slot(val s: Int, val e: Int) { val len get() = e - s }
data class Demand(val title: String, val skillId: Long?, val minutes: Int, val priority: Int, val isTask: Boolean, val weight: Double = 1.0)
data class TaskReq(val title: String, val minutes: Int, val priority: Int, val deadline: String?)
data class PlanResult(val tasks: List<TaskItem>, val notes: List<String>)
data class ReschedResult(val missed: List<TaskItem>, val today: List<TaskItem>, val tomorrow: List<TaskItem>)

/** On-device scheduling engine. Plain rules and arithmetic: no network, no model, no randomness. */
object Planner {
    private val periodStart = mapOf("morning" to 8 * 60, "afternoon" to 14 * 60, "evening" to 18 * 60, "night" to 21 * 60)
    private val I = RegexOption.IGNORE_CASE
    private val durRe = Regex("""(\d+(?:\.\d+)?)\s*(hours?|hrs?|hr|h|minutes?|mins?|min)\b\s*(?:in|during|at|for|of)?\s*(?:the\s*)?(morning|afternoon|evening|night)""", I)
    private val rangeRe = Regex("""(\d{1,2})(?::(\d{2}))?\s*(am|pm)?\s*(?:to|-|until|till)\s*(\d{1,2})(?::(\d{2}))?\s*(am|pm)?""", I)
    private val anyDurRe = Regex("""(\d+(?:\.\d+)?)\s*(hours?|hrs?|hr|h|minutes?|mins?|min)\b""", I)

    private fun toMin(v: String, u: String): Int { val x = v.toDouble(); return if (u.lowercase().startsWith("h")) (x * 60).roundToInt() else x.roundToInt() }

    private fun clock(h: String, m: String, ap: String, fallback: String): Int? {
        var hh = h.toIntOrNull() ?: return null; val mm = if (m.isBlank()) 0 else m.toInt()
        if (hh > 24 || mm > 59) return null
        val a = ap.ifBlank { fallback }.lowercase()
        if (a == "pm" && hh < 12) hh += 12
        if (a == "am" && hh == 12) hh = 0
        if (a.isBlank() && hh in 1..7) hh += 12
        return hh * 60 + mm
    }

    /** Reads "2 hours in the morning", "6pm to 9pm", or a bare "2 hours free" from the user's text. */
    fun parseSlots(text: String, nowMinutes: Int?): List<Slot> {
        val out = mutableListOf<Slot>()
        val per = LinkedHashMap<String, Int>()
        durRe.findAll(text).forEach { m -> val p = m.groupValues[3].lowercase(); per[p] = (per[p] ?: 0) + toMin(m.groupValues[1], m.groupValues[2]) }
        per.forEach { (p, mins) -> val s = periodStart.getValue(p); out += Slot(s, s + mins) }
        rangeRe.findAll(text).forEach { m ->
            val g = m.groupValues
            if (g[2].isBlank() && g[3].isBlank() && g[5].isBlank() && g[6].isBlank()) return@forEach
            val a = clock(g[1], g[2], g[3], g[6]); val b = clock(g[4], g[5], g[6], "")
            if (a != null && b != null && b > a) out += Slot(a, b)
        }
        if (out.isEmpty()) anyDurRe.find(text)?.let { m ->
            val s = nowMinutes?.let { ceil5(it + 5) } ?: 18 * 60
            out += Slot(s, s + toMin(m.groupValues[1], m.groupValues[2]))
        }
        val merged = mutableListOf<Slot>()
        for (s in out.sortedBy { it.s }) {
            val last = merged.lastOrNull()
            if (last != null && s.s <= last.e) merged[merged.lastIndex] = Slot(last.s, max(last.e, s.e)) else merged += s
        }
        return merged.map { Slot(if (nowMinutes != null) max(it.s, ceil5(nowMinutes + 2)) else it.s, min(it.e, 1439)) }.filter { it.len >= 15 }
    }

    fun parseTopics(text: String): List<String> {
        val re = Regex("""(?:improve|learn|study|practice|practise|revise|work on|focus on|master)\s+(?:my\s+|on\s+|the\s+)?([^.;\n]+)""", I)
        val noise = setOf("skills", "skill", "today", "also", "more", "my", "the", "some")
        return re.findAll(text).flatMap { it.groupValues[1].split(Regex(""",|&|\band\b|\bplus\b""", I)).asSequence() }
            .map { it.trim().trim('.', ' ') }
            .map { it.split(" ").filter { w -> w.lowercase() !in noise }.joinToString(" ") }
            .filter { it.length in 2..30 && it.none(Char::isDigit) && !it.contains(Regex("""morning|afternoon|evening|night|hour|minute""", I)) }
            .distinctBy { it.lowercase() }.toList()
    }

    fun parseTasks(text: String): List<TaskReq> = text.lines().map { it.trim() }.filter { it.isNotBlank() }.map { line ->
        var t = line
        val dm = anyDurRe.find(t); val mins = dm?.let { toMin(it.groupValues[1], it.groupValues[2]) } ?: 30
        if (dm != null) t = t.replace(dm.value, "")
        val dl = Regex("""by\s+(\d{4}-\d{2}-\d{2})""", I).find(t); val deadline = dl?.groupValues?.get(1)
        if (dl != null) t = t.replace(dl.value, "")
        var pr = 2
        if (Regex("""\b(high|urgent|important|asap)\b""", I).containsMatchIn(t)) pr = 3
        else if (Regex("""\blow\b""", I).containsMatchIn(t)) pr = 1
        t = t.replace(Regex("""\b(high|urgent|important|asap|low)\b( priority)?""", I), "").replace(Regex("""\s+"""), " ").trim(' ', '-', ',', ':', '|')
        TaskReq(t.ifBlank { line }, mins.coerceIn(10, 240), pr, deadline)
    }

    /** Maps a topic such as "Python" or "maths" onto an existing skill, or null if none fits. */
    fun resolve(topic: String, skills: List<Skill>): Skill? {
        val t = topic.lowercase().trim()
        skills.firstOrNull { it.name.equals(t, true) }?.let { return it }
        val alias = mapOf(
            "Programming" to listOf("python", "java", "kotlin", "coding", "code", "programming", "c++", "javascript"),
            "Mathematics" to listOf("math", "maths", "mathematics", "algebra", "calculus", "geometry"),
            "English" to listOf("english", "vocabulary", "grammar", "writing"),
            "Communication" to listOf("communication", "speaking", "public speaking"),
            "Reading" to listOf("reading", "books")
        )
        val key = alias.entries.firstOrNull { (_, v) -> v.any { t == it || t.contains(it) } }?.key ?: return null
        return skills.firstOrNull { it.name.equals(key, true) }
    }

    fun subtract(slots: List<Slot>, busy: List<Slot>): List<Slot> {
        var cur = slots
        for (b in busy.sortedBy { it.s }) cur = cur.flatMap { s ->
            if (b.e <= s.s || b.s >= s.e) listOf(s)
            else listOfNotNull(if (b.s > s.s) Slot(s.s, b.s) else null, if (b.e < s.e) Slot(b.e, s.e) else null)
        }
        return cur.filter { it.len >= 15 }
    }

    private class Rem(val d: Demand, var left: Int)

    private fun factor(skillId: Long?, rate: Map<Long, Double>): Double {
        val r = skillId?.let { rate[it] } ?: return 1.0
        return if (r < 0.5) 0.7 else if (r > 0.85) 1.15 else 1.0
    }

    private fun pick(rems: List<Rem>): Rem? {
        rems.filter { it.d.isTask && it.left >= 10 }.maxByOrNull { it.d.priority * 1000 + it.left }?.let { return it }
        return rems.filter { !it.d.isTask && it.left >= 10 }.maxByOrNull { it.left }
    }

    /** Arranges demands into free slots: important tasks first (priority, then deadline pressure),
     *  remaining time split between subjects by weight, breaks between blocks, nothing overlapping.
     *  Block length shrinks/grows with the user's real completion rate per skill. */
    fun plan(date: String, slotsIn: List<Slot>, demands: List<Demand>, block: Int, brk: Int, rate: Map<Long, Double>): PlanResult {
        val slots = slotsIn.filter { it.len >= 15 }
        if (slots.isEmpty()) return PlanResult(emptyList(), listOf("No usable free time found (each slot needs at least 15 minutes)."))
        if (demands.isEmpty()) return PlanResult(emptyList(), listOf("Nothing to schedule. Mention subjects (\"I want to improve English\") or add important tasks."))
        val total = slots.sumOf { it.len }
        val rems = mutableListOf<Rem>()
        demands.filter { it.isTask }.forEach { rems += Rem(it, min(it.minutes, total)) }
        val budget = max(0, (total * block.toDouble() / (block + brk)).toInt() - rems.sumOf { it.left })
        val subj = demands.filter { !it.isTask }
        val wSum = subj.sumOf { it.weight }.takeIf { it > 0 } ?: 1.0
        subj.forEach { rems += Rem(it, ((budget * it.weight / wSum) / 5).roundToInt() * 5) }

        val out = mutableListOf<TaskItem>()
        for (slot in slots) {
            var cur = slot.s
            while (slot.e - cur >= 15) {
                val r = pick(rems) ?: break
                var len = (block * factor(r.d.skillId, rate) / 5).roundToInt() * 5
                if (r.d.isTask) len = max(len, 30)
                len = min(min(len.coerceIn(15, 90), r.left), slot.e - cur)
                if (len < 10) { r.left = 0; continue }
                out += TaskItem(date = date, title = r.d.title, skillId = r.d.skillId, startMin = cur, durationMin = len, priority = r.d.priority)
                r.left -= len; cur += len
                if (slot.e - cur >= brk + 15 && rems.any { it.left >= 10 }) {
                    out += TaskItem(date = date, title = "Break", startMin = cur, durationMin = brk, priority = 0, isBreak = true); cur += brk
                }
            }
        }
        val notes = mutableListOf<String>()
        rems.filter { it.left >= 10 }.forEach { notes += "Couldn't fit ${it.d.title} (${it.left} min). Try Auto-Reschedule or a longer window." }
        val adapted = demands.filter { factor(it.skillId, rate) != 1.0 }.map { it.title }.distinct()
        if (adapted.isNotEmpty()) notes += "Block length adjusted from your completion history for: ${adapted.joinToString()}."
        return PlanResult(out, notes)
    }

    /** After a manual drag: keep the same set of start times but never let blocks overlap. */
    fun retime(order: List<TaskItem>, originalStarts: List<Int>): List<TaskItem> {
        var prevEnd = -1
        return order.mapIndexed { i, t ->
            val s = max(originalStarts.getOrElse(i) { prevEnd }, prevEnd)
            prevEnd = s + t.durationMin
            t.copy(startMin = s)
        }
    }

    fun reschedule(todayAll: List<TaskItem>, tomorrowAll: List<TaskItem>, now: Int, todayDate: String, tomorrowDate: String): ReschedResult {
        val missed = todayAll.filter { !it.isBreak && it.status == "TODO" && it.startMin + it.durationMin <= now }
        if (missed.isEmpty()) return ReschedResult(emptyList(), emptyList(), emptyList())
        val busyToday = todayAll.filter { it.status != "MISSED" && it !in missed }.map { Slot(it.startMin - 5, it.startMin + it.durationMin + 5) }
        val winToday = subtract(listOf(Slot(ceil5(now + 5), 22 * 60)), busyToday).toMutableList()
        val busyTom = tomorrowAll.filter { it.status != "MISSED" }.map { Slot(it.startMin - 5, it.startMin + it.durationMin + 5) }
        val winTom = subtract(listOf(Slot(8 * 60, 22 * 60)), busyTom).toMutableList()
        val nt = mutableListOf<TaskItem>(); val nm = mutableListOf<TaskItem>()
        for (t in missed.sortedWith(compareByDescending<TaskItem> { it.priority }.thenBy { it.startMin })) {
            if (!place(t, winToday, todayDate, nt)) place(t, winTom, tomorrowDate, nm)
        }
        return ReschedResult(missed.map { it.copy(status = "MISSED") }, nt, nm)
    }

    private fun place(t: TaskItem, wins: MutableList<Slot>, date: String, out: MutableList<TaskItem>): Boolean {
        val i = wins.indexOfFirst { it.len >= t.durationMin }
        if (i < 0) return false
        val w = wins[i]
        out += t.copy(id = 0, date = date, startMin = w.s, status = "TODO")
        val ns = w.s + t.durationMin + 5
        if (w.e - ns >= 15) wins[i] = Slot(ns, w.e) else wins.removeAt(i)
        return true
    }
}

object TextTools {
    private val stop = setOf("the", "and", "for", "are", "was", "were", "that", "this", "with", "from", "which", "can", "has", "have",
        "had", "not", "but", "also", "their", "its", "into", "than", "then", "such", "these", "those", "they", "them", "will", "would")
    private fun sentences(t: String) = t.split(Regex("(?<=[.!?])\\s+|\\n+")).map { it.trim() }.filter { it.length > 25 }
    private fun words(s: String) = Regex("[A-Za-z][A-Za-z'-]{2,}").findAll(s).map { it.value.lowercase() }.filter { it !in stop }.toList()

    /** Extractive summary: picks the highest-scoring sentences by word frequency. */
    fun summarize(t: String, n: Int = 5): List<String> {
        val ss = sentences(t); if (ss.size <= n) return ss
        val freq = words(t).groupingBy { it }.eachCount()
        val scored = ss.mapIndexed { i, s -> val w = words(s); i to (if (w.isEmpty()) 0.0 else w.sumOf { freq[it] ?: 0 }.toDouble() / sqrt(w.size.toDouble())) }
        return scored.sortedByDescending { it.second }.take(n).map { it.first }.sorted().map { ss[it] }
    }

    /** Cloze flashcards: the key term of an important sentence is blanked out. */
    fun cards(t: String, n: Int = 6): List<Pair<String, String>> {
        val freq = words(t).groupingBy { it }.eachCount()
        return summarize(t, n).mapNotNull { s ->
            val kw = words(s).filter { it.length > 4 }.maxByOrNull { (freq[it] ?: 0) * 10 + it.length } ?: return@mapNotNull null
            s.replaceFirst(Regex(Regex.escape(kw), RegexOption.IGNORE_CASE), "_____") to kw
        }
    }
}

data class Quiz(val q: String, val opts: List<String>, val answer: Int)

object Learning {
    private val bank = listOf(
        Quiz("Which word means \"happening once a year\"?", listOf("Annual", "Monthly", "Daily", "Rare"), 0),
        Quiz("Choose the correct sentence.", listOf("She doesn't like tea.", "She don't like tea.", "She not like tea.", "She no likes tea."), 0),
        Quiz("What is the synonym of \"rapid\"?", listOf("Slow", "Quick", "Heavy", "Quiet"), 1),
        Quiz("In Python, which keyword defines a function?", listOf("func", "define", "def", "fn"), 2),
        Quiz("What does len([4, 5, 6]) return in Python?", listOf("2", "3", "4", "6"), 1),
        Quiz("What is 12 × 12?", listOf("124", "132", "144", "154"), 2),
        Quiz("What is the value of 2^5?", listOf("10", "16", "25", "32"), 3),
        Quiz("What is 15% of 200?", listOf("20", "25", "30", "35"), 2),
        Quiz("Which is a good habit for a speaker?", listOf("Pause between ideas", "Speak as fast as possible", "Avoid eye contact", "Never prepare"), 0),
        Quiz("Active reading means…", listOf("Skimming only", "Asking questions while reading", "Reading once, never again", "Reading while distracted"), 1)
    )

    fun pick(cards: List<Flashcard>): Quiz {
        if (cards.size >= 4 && Random.nextBoolean()) {
            val c = cards.random()
            val others = cards.filter { it.id != c.id }.map { it.back }.distinct().shuffled().take(3)
            if (others.size == 3) { val o = (others + c.back).shuffled(); return Quiz(c.front, o, o.indexOf(c.back)) }
        }
        return bank.random()
    }
}

data class Alt(val skill: String, val text: String)

object Opportunity {
    private fun unit(name: String): Pair<Int, String> { val n = name.lowercase()
        return when {
            "english" in n -> 15 to "vocabulary sets (10 words each)"
            "program" in n || "python" in n || "code" in n -> 25 to "Python practice problems"
            "math" in n -> 30 to "mathematics revision sets"
            "commun" in n || "speak" in n -> 15 to "speaking drills"
            "read" in n -> 20 to "reading sprints (about 10 pages)"
            else -> 25 to "focused practice blocks"
        } }

    /** Estimates only. These are suggestions for time that was spent elsewhere, never completed work. */
    fun alternatives(minutes: Int, skills: List<Skill>, limit: Int = 4): List<Alt> = skills.take(limit).map { s ->
        val (u, what) = unit(s.name); val n = minutes / u
        Alt(s.name, if (n >= 1) "≈ $n × $u-min $what" else "Needs $u min for one block of $what")
    }
}
