package com.simplified.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** One way to read a time that was said without AM or PM. */
data class TimeChoice(
    val time: LocalTime,
    val end: LocalTime? = null,
    /** Set when picking this time also settles the day: "at 7" said at noon is 7 PM today or 7 AM tomorrow. */
    val date: LocalDate? = null,
)

/** A task made from speech, waiting for a yes. Nothing here is saved until it is added. */
data class SpokenTask(
    val title: String,
    val type: ItemType,
    val date: LocalDate,
    val endDate: LocalDate? = null,
    val time: LocalTime? = null,
    val endTime: LocalTime? = null,
    val repeat: Repeat = Repeat(),
    val priority: Priority = Priority.NONE,
    /** Null means "the reminders new plans get". */
    val reminders: List<Int>? = null,
    val tentative: Boolean = false,
    val category: String? = null,
    /** An existing list it was asked to go to ("add milk to my shopping list"). */
    val listId: String? = null,
    /** "At 5" could be morning or evening: both are offered and neither is picked. */
    val timeChoices: List<TimeChoice> = emptyList(),
    /** The words that gave [timeChoices]; they go back into the title if no time is ever picked. */
    val timeWords: String = "",
    /** Two days it could mean. [date] is one of them. */
    val dateChoices: List<LocalDate> = emptyList(),
    val dateHeard: Boolean = false,
    /** One plain line about anything that was worked out rather than heard. */
    val note: String = "",
) {
    /** The title to save: an hour that was never settled stays in words, so nothing said is lost. */
    val savedTitle: String get() = if (time == null && timeChoices.isNotEmpty() && timeWords.isNotEmpty()) "$title $timeWords" else title
}

/**
 * Turns rambling speech into clean tasks: splits it, drops the filler, applies corrections ("no wait,
 * Saturday"), and reads days, times, repeats, priority and reminders. Works offline with plain rules.
 * It never makes up a time: no hour heard means no time, and an hour without AM or PM is a question.
 */
object Speech {

    fun parse(text: String, now: LocalDateTime, data: AppData = AppData(), day: LocalDate = now.toLocalDate()): List<SpokenTask> {
        val toks = correct(clean(numbered(tokenize(text))))
        if (toks.isEmpty()) return emptyList()
        val out = ArrayList<Parsed>()
        var ctxDate: Parsed? = null
        var ctxPriority = Priority.NONE
        var ctxRemind = false
        var ctxList: String? = null
        for (c in clauses(toks)) {
            if (c.dropsPrevious) {
                if (out.isNotEmpty()) out.removeAt(out.size - 1)
                continue
            }
            val p = ClauseReader(c.toks.map { Tok(it.raw, it.low, it.brk) }, now, data, day).read()
            if (p.intro || p.title.isEmpty()) {
                // "Tomorrow I have three things to do" or "On Friday." on its own: a day for what follows.
                // "That's urgent" or "At 5 pm": about the task just said.
                val prev = out.lastOrNull()
                if (p.intro || prev == null) {
                    if (p.dateHeard) ctxDate = p
                    if (p.priority != Priority.NONE) ctxPriority = p.priority
                    if (p.listId != null) ctxList = p.listId
                } else {
                    out[out.size - 1] = prev.absorb(p)
                }
                continue
            }
            var q = p
            if (ctxPriority != Priority.NONE) {
                if (q.priority == Priority.NONE) q = q.copy(priority = ctxPriority)
                ctxPriority = Priority.NONE
            }
            val from = ctxDate
            if (q.dateHeard) {
                ctxDate = q
            } else if (from != null && !q.repeat.isRepeating && q.relativeTo == null && q.listId == null) {
                // "Tomorrow I need to ..." covers what follows, and so does "... tomorrow, and then ...".
                // "Call the bank tomorrow and buy milk" could mean either, so both days are offered.
                if (from.intro || from.dateLeads || c.link == Link.THEN) q = q.onDayOf(from, day)
                else if (c.link == Link.AND && from.start != day && from.end == from.start) q = q.copy(dateChoices = listOf(day, from.start).sorted())
            }
            if (c.link == Link.AND && ctxRemind && q.reminders == null) q = q.copy(reminders = listOf(0))
            ctxRemind = q.reminders == listOf(0)
            if (q.listId == null && ctxList != null && !q.dateHeard) q = q.copy(listId = ctxList)
            out += q
        }
        return out.flatMap { perThing(it) }.map { it.finish(now, data) }
    }

    /** "Milk, eggs and bread" for a list is three entries. On a day it stays one task. */
    private fun perThing(p: Parsed): List<Parsed> {
        if (p.listId == null || p.time != null || p.choices.isNotEmpty()) return listOf(p)
        val first = p.title.substringBefore(' ').lowercase().trim(',')
        if (first in VERBS && ',' !in p.title) return listOf(p)
        val parts = when {
            ',' in p.title -> p.title.split(Regex(",\\s*(?:and\\s+|aur\\s+)?|\\s+(?:and|aur|&)\\s+"))
            Regex("^\\S+ (and|aur|&) \\S+$").matches(p.title) -> p.title.split(Regex("\\s+(?:and|aur|&)\\s+"))
            else -> return listOf(p)
        }
        return parts.map { it.trim() }.filter { it.isNotEmpty() }.map { x -> p.copy(title = x.replaceFirstChar { it.uppercase() }) }
    }

    /** Joins a task that was split by mistake back onto the one before it. */
    fun join(a: SpokenTask, b: SpokenTask): SpokenTask = a.copy(
        title = a.savedTitle + " and " + b.savedTitle.replaceFirstChar { if (b.savedTitle.drop(1).take(1).any(Char::isUpperCase)) it else it.lowercaseChar() },
        time = a.time ?: b.time,
        endTime = if (a.time != null) a.endTime else b.endTime,
        date = if (a.dateHeard || !b.dateHeard) a.date else b.date,
        dateHeard = a.dateHeard || b.dateHeard,
        endDate = a.endDate ?: b.endDate,
        repeat = if (a.repeat.isRepeating) a.repeat else b.repeat,
        priority = maxOf(a.priority, b.priority),
        reminders = a.reminders ?: b.reminders,
        timeChoices = emptyList(), timeWords = "", note = "",
    )

    /** True when the same words are already on that day, so adding them again would double up. */
    fun alreadyThere(data: AppData, t: SpokenTask): Boolean {
        val key = plain(t.savedTitle)
        if (t.listId != null) return data.list(t.listId)?.tasks?.any { !it.done && plain(it.text) == key } == true
        return data.items.any { plain(it.title) == key && Recurrence.occurrences(it, t.date, t.date, data.daysOff).isNotEmpty() }
    }

    private fun plain(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    /** What to save for a task that goes on a day. */
    fun toItem(t: SpokenTask, id: String, s: Settings): Item = Item(
        id = id, title = t.savedTitle.trim(), type = t.type, category = t.category ?: s.defaultCategory,
        date = t.date, endDate = t.endDate, time = t.time, endTime = if (t.time != null) t.endTime else null,
        repeat = t.repeat, priority = if (t.type == ItemType.TASK) t.priority else Priority.NONE,
        tentative = t.tentative, reminders = t.reminders ?: s.defaultReminders,
    )

    /** What to save for a task that goes to a list. A list task has a due day only when one was said. */
    fun toListTask(t: SpokenTask, id: String): ListTask = ListTask(
        id = id, text = t.savedTitle.trim(), due = if (t.dateHeard) t.date else null,
        dueTime = if (t.dateHeard) t.time else null, remind = t.dateHeard && t.reminders?.isNotEmpty() == true, priority = t.priority,
    )

    // ------------------------------------------------------------------ words

    private enum class Brk { NONE, COMMA, PAUSE, STOP }

    private class Tok(val raw: String, val low: String, var brk: Brk = Brk.NONE) {
        var used = false
        var sched = false
        override fun toString() = raw + when (brk) { Brk.NONE -> ""; Brk.COMMA -> ","; Brk.PAUSE -> "/"; Brk.STOP -> "." }
    }

    private val ABBREV = setOf("dr", "mr", "mrs", "ms", "rs", "no", "st", "vs", "approx", "etc", "e.g", "i.e")

    private fun tokenize(text: String): List<Tok> {
        var s = text.replace('’', '\'').replace('‘', '\'').replace('–', '-').replace('—', ',').replace("…", " ")
        s = s.replace(Regex("(?i)\\b([ap])\\s?\\.\\s?m\\b\\.?(?=\\s+[A-Z])"), "$1m.")   // "5 p.m. Buy": the sentence ends too
        s = s.replace(Regex("(?i)\\b([ap])\\s?\\.\\s?m\\b\\.?"), "$1m")
        s = s.replace(Regex("(?i)(\\d)\\s*([ap]m)\\b"), "$1 $2")
        s = s.replace(Regex("\\s+-\\s+"), " , ").replace(Regex("(?m)^\\s*(?:[-*•]|\\d{1,2}[.)])\\s+"), "")
        val out = ArrayList<Tok>()
        for (line in s.split('\n')) {
            for (piece in line.trim().split(Regex("\\s+"))) {
                val raw = piece.trim(',', '.', ';', '!', '?', '"', '(', ')', ':', '\'', '“', '”', '[', ']')
                val tail = piece.takeLastWhile { !it.isLetterOrDigit() && it != '%' && it != '₹' }
                val b = when {
                    tail.any { it == '!' || it == '?' || it == ';' } -> Brk.STOP
                    tail.contains('.') && raw.lowercase() !in ABBREV -> Brk.STOP
                    tail.any { it == ',' || it == ':' } -> Brk.COMMA
                    else -> Brk.NONE
                }
                if (raw.isEmpty()) {
                    out.lastOrNull()?.let { if (b > it.brk) it.brk = b }
                    continue
                }
                out += Tok(raw, raw.lowercase(), b)
            }
            out.lastOrNull()?.let { if (it.brk < Brk.PAUSE) it.brk = Brk.PAUSE }
        }
        return out
    }

    private fun seqAt(t: List<Tok>, i: Int, words: List<String>): Boolean =
        i >= 0 && i + words.size <= t.size && words.indices.all { t[i + it].low == words[it] && !t[i + it].used }

    private fun phrases(vararg p: String): List<List<String>> = p.map { it.split(' ') }.sortedByDescending { it.size }

    private val NOISE = setOf("um", "umm", "ummm", "uh", "uhh", "uhm", "er", "erm", "hmm", "hmmm", "hm", "mm", "ah", "aah", "haan",
        "oh", "matlab", "yaar", "toh", "arre", "arey", "accha", "acha", "achha", "basically", "literally", "honestly")
    private val NOISE_PHRASES = phrases("you know", "i was thinking that", "i was thinking", "i am thinking", "i'm thinking", "the thing is", "i feel like", "kind of", "sort of", "and all", "and stuff", "or something", "or whatever", "i guess", "i think",
        "to be honest", "you see", "and so on", "as well")
    /** Thinking aloud: dropped, and what follows is a new thought. */
    private val PAUSES = phrases("what else", "let me think", "let me see", "let's see", "lets see", "anything else", "that's it", "thats it", "that is it", "that's all",
        "thats all", "that is all", "that's about it", "nothing else", "i'm done", "im done", "okay done", "ok done", "aur kya", "bas itna hi")
    private val OPENERS = setOf("so", "ok", "okay", "well", "right", "now", "hey", "yeah", "yes", "oh", "alright", "actually", "like", "hello", "claude", "simplified")

    private fun clean(input: List<Tok>): List<Tok> {
        val t = input
        val out = ArrayList<Tok>()
        fun drop(n: Int, from: Int, atLeast: Brk = Brk.NONE) {
            val b = maxOf(atLeast, (from until from + n).maxOf { t[it].brk })
            out.lastOrNull()?.let { if (b > it.brk) it.brk = b }
        }
        var i = 0
        while (i < t.size) {
            val start = out.isEmpty() || out.last().brk != Brk.NONE
            val pause = PAUSES.firstOrNull { seqAt(t, i, it) }
            if (pause != null) { drop(pause.size, i, Brk.STOP); i += pause.size; continue }
            val np = NOISE_PHRASES.firstOrNull { seqAt(t, i, it) }
            if (np != null && !(np[0] == "you" && !start && out.last().low in setOf("do", "did", "if", "let")) && !(np == listOf("kind", "of") && out.lastOrNull()?.low in setOf("what", "which", "a", "the", "this", "that"))) {
                drop(np.size, i); i += np.size; continue
            }
            val low = t[i].low
            if (low in NOISE) { drop(1, i); i++; continue }
            if (low in OPENERS && start && i + 1 < t.size && !(low == "right" && t[i + 1].low in setOf("to", "a", "the"))) { drop(1, i); i++; continue }
            if (low == "like" && (t[i].brk == Brk.COMMA || out.lastOrNull()?.low in setOf("also", "and", "then", "so", "just", "but"))) { drop(1, i); i++; continue }
            // A stutter: "call call the bank", "I need I need to". Numbers can truly repeat, so they stay.
            if (out.isNotEmpty() && out.last().low == low && low.none(Char::isDigit) && low !in setOf("no", "that", "had")) {
                out[out.size - 1] = Tok(out.last().raw, low, maxOf(out.last().brk.takeIf { it != Brk.PAUSE } ?: Brk.NONE, t[i].brk)); i++; continue
            }
            if (out.size >= 2 && i + 1 < t.size && out[out.size - 2].low == low && out.last().low == t[i + 1].low && (low + t[i + 1].low).none(Char::isDigit)) {
                out.last().brk = t[i + 1].brk; i += 2; continue
            }
            out += Tok(t[i].raw, low, t[i].brk)
            i++
        }
        return out
    }

    /** "One buy milk, two call the plumber" or "number one ...": the numbers go and each one starts a new thought. */
    private fun numbered(t: List<Tok>): List<Tok> {
        val cuts = ArrayList<IntRange>()
        var want = 1
        for (i in t.indices) {
            val n = num(t[i].low) ?: NUMS[t[i].low] ?: continue
            if (n != want || i + 1 >= t.size) continue
            val named = i > 0 && t[i - 1].low in setOf("number", "point", "task")
            if (named || isVerbAt(Reader(t.subList(i + 1, t.size)), 0)) { cuts += (if (named) i - 1 else i)..i; want++ }
        }
        if (cuts.size < 2) return t
        val out = ArrayList<Tok>()
        t.forEachIndexed { i, x ->
            val cut = cuts.firstOrNull { i in it }
            if (cut == null) out += x else if (i == cut.first) out.lastOrNull()?.brk = Brk.STOP
        }
        return out
    }

    // ------------------------------------------------------------------ corrections

    private val FIXES = phrases("no wait", "wait no", "no no no", "no no", "no sorry", "sorry no", "oh sorry", "sorry", "i mean", "or rather", "no make it", "actually make it", "make it",
        "make that", "no actually", "actually no", "actually", "nahi nahi", "no not", "wait", "nahi", "no")

    /** "On Friday, no wait, Saturday" keeps Saturday. "Call Rahul, sorry, Rohit" keeps Rohit. */
    private fun correct(input: List<Tok>): List<Tok> {
        val t = ArrayList(input)
        var i = 1
        while (i < t.size - 1) {
            val fix = FIXES.firstOrNull { seqAt(t, i, it) }
            if (fix == null) { i++; continue }
            val after = i + fix.size
            if (after >= t.size) { i++; continue }
            val left = Reader(t.subList(0, i).map { Tok(it.raw, it.low) })
            val right = Reader(t.subList(after, t.size).map { Tok(it.raw, it.low) })
            var done = false
            // the right side: a day or a time, straight away or after a small word
            for (lead in 0..1) {
                if (done) break
                if (lead == 1 && right.low(0) !in setOf("on", "at", "to", "it's", "its", "for", "by")) break
                val rt = right.clockAt(lead) ?: right.bareClockAt(lead)
                val rd = right.dateAt(lead)
                if (rd != null) {
                    val l = (left.t.indices).mapNotNull { k -> left.dateAt(k)?.let { k to it.first } }.lastOrNull { it.second >= left.t.size - 4 && it.second > it.first }
                    if (l != null) {
                        val from = if (l.first > 0 && right.low(0) in setOf("on", "by", "for") && t[l.first - 1].low in setOf("on", "by", "for")) l.first - 1 else l.first
                        // what was said between the first day and the correction stays
                        val keep = t.subList(l.second, i).toList()
                        rebuild(t, from, after, keep); done = true
                    }
                } else if (rt != null) {
                    val l = (left.t.indices).mapNotNull { k -> (left.clockAt(k) ?: if (left.low(k - 1) in AT_WORDS) left.bareClockAt(k) else null)?.let { Triple(k, it.to, it) } }.lastOrNull { it.second >= left.t.size - 4 }
                    if (l != null) {
                        val hadAt = l.first > 0 && t[l.first - 1].low in AT_WORDS
                        val keep = t.subList(l.second, i).toList()
                        val from = if (hadAt) l.first - 1 else l.first
                        val ap = l.third.ap
                        rebuild(t, from, after + lead, keep)
                        val at = from + keep.size
                        t.add(at, Tok("at", "at"))
                        // "5 pm, no 6": still pm
                        if (rt.ap == null && ap != null && !rt.exact) {
                            val end = at + 1 + (rt.to - lead)
                            val b = t[end - 1].brk
                            t[end - 1].brk = Brk.NONE
                            t.add(end, Tok(ap, ap, b))
                        }
                        done = true
                    }
                }
            }
            if (!done && fix != listOf("no") && fix != listOf("wait") && fix[0] != "make") {
                // one name for another
                val a = t[i - 1]; val b = t[after]
                if (a.raw.first().isUpperCase() && b.raw.first().isUpperCase() && b.low !in setOf("i", "i'm", "i'll") && fix != listOf("actually")) {
                    rebuild(t, i - 1, after, emptyList()); done = true
                } else if (fix != listOf("nahi") && fix != listOf("no", "not")) {
                    val b0 = t[i - 1].brk
                    val gone = (i until after).maxOf { t[it].brk }
                    repeat(fix.size) { t.removeAt(i) }
                    t[i - 1].brk = maxOf(b0, gone)
                    continue
                }
            }
            if (!done) i++
        }
        return t
    }

    /** Cuts [from, to) out of [t], putting [keep] in its place, with no break left behind. */
    private fun rebuild(t: ArrayList<Tok>, from: Int, to: Int, keep: List<Tok>) {
        repeat(to - from) { t.removeAt(from) }
        t.addAll(from, keep.map { Tok(it.raw, it.low) })
        if (from > 0) t[from - 1].brk = Brk.NONE
    }

    // ------------------------------------------------------------------ splitting

    /** How a thought hangs on the one before it: a new sentence, "and", or "then". */
    private enum class Link { NEW, AND, THEN }

    private class Clause(val toks: List<Tok>, val link: Link, val dropsPrevious: Boolean = false)

    private val DROPS = phrases("scratch that", "cancel that", "delete that", "forget that", "forget it", "ignore that", "remove that", "skip that", "leave that", "rehne do", "drop that")

    /** Joining words that start a new thought when a task follows them. */
    private val STRONG = phrases("and then", "and also", "then also", "then", "also", "plus", "and after that", "after that", "and next", "next", "next one", "and another thing",
        "another thing", "another one", "one more thing", "and one more thing", "one more", "first", "firstly", "secondly", "second", "third", "thirdly", "lastly", "finally", "and finally", "phir", "aur phir", "uske baad", "aur")
    private val WEAK = setOf("and", "&", "aur")
    private val OR = setOf("and", "&", "aur", "or", "ya")
    private val SURE = phrases("and after that", "after that", "and another thing", "another thing", "one more thing", "and one more thing", "uske baad", "secondly", "thirdly", "lastly")

    private fun clauses(t: List<Tok>): List<Clause> {
        val out = ArrayList<Clause>()
        var cur = ArrayList<Tok>()
        var link = Link.NEW
        fun close(next: Link) {
            if (cur.isNotEmpty()) out += Clause(cur, link)
            cur = ArrayList()
            link = next
        }
        var i = 0
        while (i < t.size) {
            val d = DROPS.firstOrNull { seqAt(t, i, it) }
            if (d != null) {
                val n = i + d.size
                if (n >= t.size || t[n - 1].brk != Brk.NONE || t[n].low in WEAK || startsTask(t, n)) {
                    // drops the thought just said, and nothing before it
                    cur = ArrayList()
                    if (i > 0 && t[i - 1].brk == Brk.STOP || i == 0) out += Clause(emptyList(), Link.NEW, dropsPrevious = true)
                    i = n
                    while (i < t.size && t[i].low in WEAK) i++
                    link = Link.NEW
                    continue
                }
            }
            if (cur.isEmpty()) { cur.add(t[i]); i++; continue }
            val brk = cur.last().brk
            if (brk == Brk.STOP || brk == Brk.PAUSE) {
                val dangling = brk == Brk.PAUSE && (cur.last().low in DANGLING || bareVerb(cur))
                if (!dangling && !continues(t, i)) {
                    close(Link.NEW)
                    i = skipJoin(t, i)
                    if (i < t.size) { cur.add(t[i]); i++ }
                    continue
                }
                cur.last().brk = Brk.NONE
            }
            val strong = STRONG.firstOrNull { seqAt(t, i, it) }
            if (strong != null && i + strong.size < t.size && hasContent(cur)) {
                val n = i + strong.size
                if (strong in SURE || (!bareVerb(cur) && (startsTask(t, n) || (strong != listOf("aur") && startsEvent(t, n)) || bothTimed(cur, t, n)))) {
                    close(if (strong.any { it in SEQUENCE }) Link.THEN else Link.AND)
                    i = n; continue
                }
            }
            // "bank jaana hai aur ...": the Hindi verb closes the thought
            if (t[i].low in WEAK && i + 1 < t.size && cur.last().low in setOf("hai", "hain", "hoga") && hasContent(cur)) { close(Link.AND); i++; continue }
            if (t[i].low in WEAK && i + 1 < t.size) {
                val verb = sameVerb(cur, t, i + 1)
                if (verb != null) { close(Link.AND); cur.add(Tok(verb.raw, verb.low)); i++; continue }
            }
            if (t[i].low in WEAK && i + 1 < t.size && hasContent(cur) && !bareVerb(cur) && (startsTask(t, i + 1) || bothTimed(cur, t, i + 1))) {
                close(Link.AND); i++; continue
            }
            if (brk == Brk.NONE && opensMidway(cur, t, i)) { close(Link.NEW); cur.add(t[i]); i++; continue }
            if (brk == Brk.COMMA && hasContent(cur)) {
                val n = skipJoin(t, i)
                if (n < t.size && !bareVerb(cur) && (startsTask(t, n) || startsEvent(t, n) || bothTimed(cur, t, n))) {
                    close(Link.AND); i = n; cur.add(t[i]); i++; continue
                }
            }
            cur.add(t[i]); i++
        }
        close(Link.NEW)
        return out
    }

    private val SEQUENCE = setOf("then", "after", "next", "phir", "baad")

    /** "Call Rahul at 5 and Meera at 6" is two calls: the verb for the second name, or null when it isn't that shape. */
    private fun sameVerb(cur: List<Tok>, t: List<Tok>, i: Int): Tok? {
        val s = strip(cur)
        if (s.size < 2 || (s[0].low !in VERBS && s[0].low !in MAYBE_VERBS) || !(t[i].raw.first().isUpperCase() || t[i].low in KIN)) return null
        fun whenAt(r: Reader, k: Int) = r.dateAt(k) != null || r.clockAt(k) != null || (r.low(k) == "at" && r.bareClockAt(k + 1) != null) || (r.low(k) in setOf("on", "at") && (r.dateAt(k + 1) != null || r.clockAt(k + 1) != null))
        val l = Reader(cur.map { Tok(it.raw, it.low) })
        if (l.t.indices.none { whenAt(l, it) }) return null
        val r = Reader(t.subList(i, minOf(t.size, i + 6)).map { Tok(it.raw, it.low, it.brk) })
        if (isVerbAt(r, 0) || r.low(0) in EVENTS || whenAt(r, 0)) return null
        return if (whenAt(r, 1) || (whenAt(r, 2) && r.t.getOrNull(1)?.raw?.first()?.isUpperCase() == true)) s[0] else null
    }

    private val KIN = setOf("mom", "mummy", "mum", "dad", "papa", "aai", "baba", "sister", "brother", "didi", "bhai", "uncle", "aunty", "mama", "mami")

    private val FIRM = phrases("remind me to", "remind me about", "don't forget to", "dont forget to", "remember to", "make sure to")
    private val NEEDS = phrases("i need to", "i have to", "i've got to", "i gotta", "i should", "i must", "i also need to", "i also have to", "we need to", "we have to")
    /** Verbs that nearly always open a new errand, even with no "and" before them. */
    private val ERRANDS = setOf("buy", "pay", "submit", "renew", "recharge", "collect", "pick", "deposit")
    private val HELPERS = setOf("help", "let", "make", "ask", "tell", "watch", "see", "have", "get", "go", "want", "remind")
    private val NOT_BEFORE_ERRAND = setOf("to", "and", "or", "will", "can", "i", "you", "we", "he", "she", "they", "me", "him", "her", "them", "us", "must", "should", "please", "not", "don't", "dont", "never", "auto", "the", "a", "an", "my", "how", "then", "also", "of", "for", "with", "from")

    /** People often run errands together with no joining word: "call the bank I need to buy milk pay the rent". */
    private fun opensMidway(cur: List<Tok>, t: List<Tok>, i: Int): Boolean {
        if (!hasContent(cur) || bareVerb(cur)) return false
        if (cur.last().low in DANGLING) return false
        if (FIRM.any { seqAt(t, i, it) && i + it.size < t.size }) return true
        val need = NEEDS.firstOrNull { seqAt(t, i, it) }
        if (need != null) {
            if (cur.last().low in setOf("that", "what", "which", "because", "if", "when", "before", "after", "thing", "things", "stuff", "everything", "something", "as")) return false
            val r = Reader(t.subList(i + need.size, t.size).map { Tok(it.raw, it.low, it.brk) })
            return isVerbAt(r, 0)
        }
        if (t[i].low in ERRANDS && cur.last().low !in NOT_BEFORE_ERRAND) {
            val s = strip(cur)
            return s.size >= 2 && s[0].low !in HELPERS && isVerbAt(Reader(t.subList(i, t.size).map { Tok(it.raw, it.low, it.brk) }), 0)
        }
        return false
    }

    private fun skipJoin(t: List<Tok>, from: Int): Int {
        var i = from
        while (i < t.size) {
            val s = STRONG.firstOrNull { seqAt(t, i, it) }
            i += when {
                s != null && !(s == listOf("next") && i + 1 < t.size && Reader(t.subList(i, t.size)).dateAt(0) != null) -> s.size
                t[i].low in WEAK -> 1
                else -> return i
            }
        }
        return i
    }

    private val DANGLING = setOf("to", "the", "a", "an", "my", "for", "with", "about", "on", "at", "in", "of", "and", "or", "from", "by", "her", "his", "our", "their", "ko", "ka", "ki", "ke")
    private val CONTINUES = setOf("about", "for", "with", "because", "regarding", "from", "of", "to", "or", "so", "which", "that", "ke", "ka", "ki", "ko", "before", "after")

    /** Words after a pause that carry on the same thought: "call the bank ... about my card". */
    private fun continues(t: List<Tok>, i: Int): Boolean {
        val w = t[i].low
        if (w !in CONTINUES) return false
        val r = Reader(t.subList(i, minOf(t.size, i + 8)).map { Tok(it.raw, it.low) })
        if (r.dateAt(0) != null || r.dateAt(1) != null) return false  // "for Friday, call ..." opens a new thought
        if (w == "that" || w == "so") return false
        return true
    }

    /** Verbs that open a task and are hardly ever nouns. */
    private val VERBS = setOf(
        "buy", "pay", "send", "finish", "complete", "submit", "renew", "collect", "recharge", "transfer", "apply", "cancel", "ask", "tell", "remind",
        "go", "get", "take", "make", "meet", "prepare", "pick", "drop", "bring", "write", "read", "fix", "repair", "install", "download", "upload", "return",
        "talk", "speak", "reply", "respond", "arrange", "confirm", "follow", "learn", "watch", "wash", "fill", "give", "attend", "join", "create", "build",
        "schedule", "reschedule", "set", "start", "begin", "stop", "find", "search", "look", "see", "try", "move", "shift", "put", "remove", "delete", "add", "share",
        "discuss", "invite", "wish", "deposit", "withdraw", "invest", "sell", "replace", "organize", "organise", "sort", "pack", "charge", "refill",
        "register", "enroll", "enrol", "verify", "print", "scan", "post", "publish", "push", "deploy", "configure", "setup", "connect", "contact", "inform", "visit",
        "wake", "sleep", "eat", "drink", "practice", "practise", "revise", "solve", "explore", "compare", "close", "open", "clear", "empty", "keep", "leave", "reach", "catch",
        "think", "consider", "decide", "draft", "edit", "approve", "chase", "escalate", "resolve", "raise", "enable", "migrate", "refresh", "purchase", "claim", "activate", "block", "unsubscribe", "subscribe",
    )
    /** Verbs that are just as often nouns ("a call", "the report"): they need a thing after them. */
    private val MAYBE_VERBS = setOf(
        "call", "book", "order", "report", "plan", "review", "test", "text", "water", "record", "check", "email", "mail", "message", "update", "change", "study", "work",
        "iron", "cook", "clean", "note", "file", "document", "sign", "copy", "design", "research", "walk", "run", "drive", "exercise", "service", "phone", "ring", "ping", "help",
        "track", "map", "measure", "backup", "back", "cut", "stitch", "fetch", "charge", "display", "process", "request", "whatsapp",
    )
    /** Verbs that are complete on their own. */
    private val ALONE = setOf("exercise", "meditate", "sleep", "study", "pack", "cook", "run", "walk", "workout", "shower", "journal", "clean", "revise", "relax", "rest", "vote")
    private val VERB_PAIRS = setOf("work on", "check on", "check in", "check with", "check for", "plan for", "sign up", "sign for", "report to", "call back", "back up", "clean up", "file for", "help with", "help in",
        "order from", "study for", "text to", "message to", "mail to", "email to", "call to", "change to")
    private val TRIGGERS = phrases(
        "i need to", "i have to", "i've to", "i've got to", "i have got to", "i got to", "i gotta", "i must", "i should", "i want to", "i would like to", "i'd like to", "i also need to", "i also have to",
        "i also want to", "i will have to", "i'll have to", "we need to", "we have to", "we should", "need to", "have to", "has to", "got to", "gotta", "want to", "remind me to", "remind me about", "remind me that i have to",
        "remind me that", "remind me for", "remind me of", "remind me", "don't forget to", "dont forget to", "do not forget to", "not forget to", "remember to", "i need to remember to", "make sure to", "make sure that i", "make sure i", "make sure",
        "add a task to", "add a task for", "add a task called", "add a task", "add task to", "add task for", "add task", "add a reminder to", "add a reminder for", "add a reminder", "add an event for", "add an event", "add event",
        "create a task to", "create a task for", "create a task", "create task", "new task", "a task to", "task to", "next task is to", "next task is", "next task", "first task is to", "first task is", "first task", "another task is to", "another task is", "another task",
        "set a reminder to", "set a reminder for", "set reminder to", "set reminder for", "set a reminder", "reminder to", "reminder for", "reminder", "put a reminder to", "put a reminder for", "note to self",
        "can you", "could you", "can you please", "please", "let me", "i'm going to", "i am going to", "i'm supposed to", "i am supposed to", "i will", "i'll", "i need", "i have a", "i have an", "i have", "i've got a", "i've got", "i want",
        "there is a", "there's a", "there is an", "there is", "there's", "mujhe", "mereko", "mere ko", "humko", "hume", "yaad dila dena", "yaad dilana", "yaad dilao", "yaad dila do", "it is to", "it's to", "first i need to", "first", "firstly", "one is to",
    )
    private val REMIND = setOf("remind", "reminder", "yaad")
    private val EVENTS = setOf(
        "meeting", "trip", "dinner", "lunch", "breakfast", "brunch", "movie", "flight", "train", "bus", "appointment", "party", "wedding", "shaadi", "interview", "class",
        "course", "gym", "match", "concert", "birthday", "anniversary", "function", "puja", "pooja", "webinar", "session", "workshop", "holiday", "vacation", "outing", "haircut",
        "dentist", "doctor", "standup", "stand-up", "catchup", "catch-up", "sync", "demo", "training", "exam", "delivery", "checkup", "check-up", "yoga", "festival", "reception", "engagement", "housewarming", "game", "ceremony",
    )
    private val BACK_REFS = setOf("him", "her", "them", "it", "that", "those", "these", "this")

    private fun isVerbAt(r: Reader, i: Int): Boolean {
        val w = r.low(i) ?: return false
        val next = r.low(i + 1)
        if (w == "ask" && next == "about") return false
        if (next in setOf("karna", "karni", "karne", "karo", "karke", "kar")) return false
        val ends = next == null || r.breakAfter(i) || next in WEAK || r.dateAt(i + 1) != null || r.clockAt(i + 1) != null || (next in AT_WORDS && r.bareClockAt(i + 2) != null) || next in DAYPART_WORDS ||
            (next in setOf("on", "by", "from") && r.dateAt(i + 2) != null) || next == "every" || next == "daily"
        if (w in ALONE && ends) return true
        if (next == null || ends) return false
        if (next in BACK_REFS && r.low(i + 2).let { it == null || it in WEAK || r.breakAfter(i + 1) || it in setOf("to", "about", "on", "at", "by", "with", "for", "if") }) return false
        // "... and tell Meera" only makes sense with what came before
        if (w in setOf("tell", "ask", "inform", "update") && (i + 1 until r.t.size).takeWhile { it == i + 1 || !r.breakAfter(it - 1) }.size < 3) return false
        if ("$w $next" in VERB_PAIRS) return true
        if (w in VERBS) return next !in setOf("of", "is", "was")
        if (w in MAYBE_VERBS) return next !in setOf("with", "of", "for", "to", "from", "on", "at", "in", "by", "about", "is", "was", "or", "ke", "ka", "ki")
        return false
    }

    /** Where the real words start, after "tomorrow", "at 5 pm" and "I need to". */
    private fun Reader.skipLead(from: Int): Pair<Int, Boolean> {
        var i = from
        var any = false
        while (i < t.size) {
            val lead = if (low(i) in setOf("on", "at", "by", "for", "from", "the", "in", "around")) 1 else 0
            val d = dateAt(i) ?: if (lead == 1) dateAt(i + 1) else null
            if (d != null) { i = d.first; any = true; continue }
            val c = clockAt(i) ?: if (lead == 1) clockAt(i + 1) ?: (if (low(i) == "at") bareClockAt(i + 1) else null) else null
            if (c != null) { i = c.to; any = true; continue }
            if (any && low(i) in DAYPART_WORDS) { i++; continue }
            if (low(i) == "in" && low(i + 1) == "the" && low(i + 2) in DAYPART_WORDS) { i += 3; any = true; continue }
            break
        }
        return i to any
    }

    private fun startsTask(t: List<Tok>, i: Int): Boolean {
        if (i >= t.size) return false
        val r = Reader(t.subList(i, t.size).map { Tok(it.raw, it.low, it.brk) })
        val (j, dated) = r.skipLead(0)
        if (j >= r.t.size) return false
        val trig = TRIGGERS.firstOrNull { seqAt(r.t, j, it) }
        if (trig != null && j + trig.size < r.t.size && trig != listOf("first") && trig != listOf("reminder")) return true
        if (isVerbAt(r, j)) return true
        return dated && j > 0 && r.low(j) in EVENTS
    }

    private fun startsEvent(t: List<Tok>, i: Int): Boolean {
        val r = Reader(t.subList(i, minOf(t.size, i + 12)).map { Tok(it.raw, it.low, it.brk) })
        var (j, _) = r.skipLead(0)
        if (r.low(j) in setOf("a", "an", "the", "my")) j++
        return r.low(j) in EVENTS || r.low(j + 1) in EVENTS && !r.breakAfter(j) && r.low(j) !in setOf("and", "or", "for", "after", "before")
    }

    /** "Lunch at 1 and movie at 4": both sides have their own time. */
    private fun bothTimed(left: List<Tok>, t: List<Tok>, i: Int): Boolean {
        val l = Reader(left.map { Tok(it.raw, it.low) })
        val end = (i until t.size).firstOrNull { it > i && (t[it].low in WEAK || t[it - 1].brk != Brk.NONE) } ?: t.size
        val r = Reader(t.subList(i, end).map { Tok(it.raw, it.low) })
        fun timed(x: Reader) = x.t.indices.any { k -> x.clockAt(k) != null || (x.low(k) == "at" && x.bareClockAt(k + 1) != null) }
        fun dated(x: Reader) = x.t.indices.any { k -> x.dateAt(k) != null }
        val j = r.skipLead(0).first
        if (j >= r.t.size) return false
        return (timed(l) && timed(r) && r.low(0) !in setOf("at", "from", "till", "until")) || ((timed(l) || dated(l)) && (timed(r) || dated(r)) && startsEvent(t, i))
    }

    private fun strip(cur: List<Tok>): List<Tok> {
        val r = Reader(cur.map { Tok(it.raw, it.low, it.brk) })
        var i = r.skipLead(0).first
        while (i < r.t.size) {
            val trig = TRIGGERS.firstOrNull { seqAt(r.t, i, it) } ?: break
            i += trig.size
            i = r.skipLead(i).first
        }
        return r.t.drop(i)
    }

    private fun hasContent(cur: List<Tok>): Boolean = strip(cur).any { it.low !in DANGLING }

    /** Only a verb so far ("read and reply to the mail"): not a task yet. */
    private fun bareVerb(cur: List<Tok>): Boolean {
        val s = strip(cur)
        return s.size == 1 && s[0].low !in ALONE && (s[0].low in VERBS || s[0].low in MAYBE_VERBS)
    }

    // ------------------------------------------------------------------ days and times

    private val AT_WORDS = setOf("at", "@", "around", "by", "about", "till", "until")
    private val MONTHS = mapOf(
        "jan" to 1, "january" to 1, "feb" to 2, "february" to 2, "mar" to 3, "march" to 3, "apr" to 4, "april" to 4, "may" to 5, "jun" to 6, "june" to 6, "jul" to 7, "july" to 7,
        "aug" to 8, "august" to 8, "sep" to 9, "sept" to 9, "september" to 9, "oct" to 10, "october" to 10, "nov" to 11, "november" to 11, "dec" to 12, "december" to 12,
    )
    private val WEEKDAYS: Map<String, DayOfWeek> = buildMap {
        listOf("monday mon somvar somwar", "tuesday tue tues mangalvar mangalwar", "wednesday wed budhvar budhwar", "thursday thu thur thurs guruvar guruwar",
            "friday fri shukravar shukrawar", "saturday shanivar shaniwar", "sunday ravivar raviwar itwar")
            .forEachIndexed { k, names -> names.split(' ').forEach { put(it, DayOfWeek.of(k + 1)) } }
        DayOfWeek.entries.forEach { d -> put(d.name.lowercase() + "s", d) }
    }
    private val NUMS = mapOf(
        "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6, "seven" to 7, "eight" to 8, "nine" to 9, "ten" to 10, "eleven" to 11, "twelve" to 12,
        "fifteen" to 15, "twenty" to 20, "thirty" to 30, "forty" to 40, "fifty" to 50,
    )
    private val HINDI = mapOf("ek" to 1, "do" to 2, "teen" to 3, "char" to 4, "chaar" to 4, "paanch" to 5, "panch" to 5, "chhe" to 6, "che" to 6, "cheh" to 6, "saat" to 7, "aath" to 8, "nau" to 9, "das" to 10, "gyarah" to 11, "barah" to 12)
    private val BAJE = setOf("baje", "bje", "o'clock", "oclock")
    private val TARIKH = setOf("tarikh", "tareekh", "tarik", "taarikh")
    private val TO_WORDS = setOf("to", "till", "until", "through", "-", "se", "tak")
    private val EVERY = setOf("every", "har", "each")
    private val THIS = setOf("this", "coming", "is", "iss", "upcoming")
    private val NEXT = setOf("next", "agle", "agla", "agli")
    private val MORNING = setOf("morning", "subah", "savere", "subha")
    private val AFTERNOON = setOf("afternoon", "dopahar", "dopaher")
    private val EVENING = setOf("evening", "shaam", "sham")
    private val NIGHT = setOf("night", "raat", "tonight")
    private val DAYPART_WORDS = MORNING + AFTERNOON + EVENING + NIGHT
    private val UNITS = mapOf("min" to 1L, "mins" to 1L, "minute" to 1L, "minutes" to 1L, "hour" to 60L, "hours" to 60L, "hr" to 60L, "hrs" to 60L, "ghanta" to 60L, "ghante" to 60L)
    private val DAY_UNITS = mapOf("day" to 1440L, "days" to 1440L, "din" to 1440L, "week" to 10080L, "weeks" to 10080L)
    /** "At 5 star hotel" and "the 2nd floor" are not times or days. */
    private val NOT_TIME = setOf("star", "stars", "places", "place", "people", "persons", "rupees", "rs", "percent", "%", "degrees", "km", "kms", "kg", "lakh", "lakhs", "crore", "thousand", "hundred", "times", "points", "x", "dollars", "stores", "shops")
    private val NOT_DAY = setOf("floor", "class", "year", "round", "phase", "draft", "version", "time", "one", "person", "half", "quarter", "semester", "sem", "standard", "std", "anniversary", "birthday",
        "option", "part", "page", "chapter", "slot", "shift", "attempt", "gear", "place", "prize", "task", "thing", "point", "step", "week", "month", "level", "test", "interview", "meeting", "dose", "visit", "house", "row", "seat")

    private fun ordinal(s: String?): Int? = s?.let { Regex("^(\\d{1,2})(st|nd|rd|th)$").find(it)?.groupValues?.get(1)?.toInt()?.takeIf { n -> n in 1..31 } }
    private fun num(s: String?): Int? = if (s != null && s.length <= 4 && s.isNotEmpty() && s.all(Char::isDigit)) s.toInt() else null
    private fun dayNum(s: String?): Int? = (ordinal(s) ?: num(s))?.takeIf { it in 1..31 }
    private fun yearNum(s: String?): Int? = num(s)?.takeIf { it in 2000..2100 }

    private sealed class DSpec {
        data class Abs(val day: Int, val month: Int?, val year: Int?) : DSpec()
        data class Rel(val days: Int, val word: String) : DSpec()
        data class Wd(val dow: DayOfWeek, val next: Boolean) : DSpec()
        data class Weekend(val next: Boolean) : DSpec()
        data class NextWeek(val months: Boolean) : DSpec()
        object MonthEnd : DSpec()
    }

    /** An hour as it was said. [exact] means a 24-hour time or one that carries its own AM or PM. */
    private class Clock(val to: Int, val h: Int, val m: Int, val ap: String?, val exact: Boolean = false)

    /** [several]: days that aren't next to each other ("28th and 31st December"), which one task can't hold. */
    private class DateHit(val from: Int, val to: Int, val a: DSpec, val b: DSpec?, val several: Boolean = false)

    private open class Reader(val t: List<Tok>) {
        fun low(i: Int): String? = if (i in t.indices && !t[i].used) t[i].low else null
        fun breakAfter(i: Int): Boolean = i in t.indices && t[i].brk != Brk.NONE

        /** The day phrase starting at [i], as (next index, what it says). */
        fun dateAt(i: Int): Pair<Int, DSpec>? {
            val a = low(i) ?: return null
            val b = low(i + 1)
            if (a == "day" && b == "after" && low(i + 2) in setOf("tomorrow", "kal")) return (i + 3) to DSpec.Rel(2, a)
            if (a == "parso" || a == "parson" || a == "parsu") return (i + 1) to DSpec.Rel(2, a)
            if (a in setOf("tomorrow", "kal", "tmrw", "tomorow", "tommorow")) return (i + 1) to DSpec.Rel(1, "tomorrow")
            if (a == "today" || a == "aaj") return (i + 1) to DSpec.Rel(0, "today")
            if (a == "tonight") return (i + 1) to DSpec.Rel(0, "tonight")
            if (a in THIS && b in setOf("morning", "afternoon", "evening")) return (i + 1) to DSpec.Rel(0, "today")
            if (a == "weekend") return (i + 1) to DSpec.Weekend(false)
            if (a in THIS && b == "weekend") return (i + 2) to DSpec.Weekend(false)
            if (a in NEXT && b == "weekend") return (i + 2) to DSpec.Weekend(true)
            if (a in NEXT && b == "week") return (i + 2) to DSpec.NextWeek(false)
            if (a in NEXT && b == "month") return (i + 2) to DSpec.NextWeek(true)
            WEEKDAYS[a]?.let { d ->
                // "the Monday report" names a report
                if (low(i - 1) == "the" && low(i - 2) !in setOf("on", "by", "before", "from") && content(i + 1)) return null
                if (a.length <= 4 && a != "fri" && a != "mon" && a != "wed" && a != "thu" && a != "tue" && a != "tues") return null
                if (b in NEXT && low(i + 2) == "week") return (i + 3) to DSpec.Wd(d, true)
                return (i + 1) to DSpec.Wd(d, false)
            }
            if (a in THIS) WEEKDAYS[b]?.let { return (i + 2) to DSpec.Wd(it, false) }
            if (a in NEXT) WEEKDAYS[b]?.let { return (i + 2) to DSpec.Wd(it, true) }
            Regex("^(\\d{1,2})/(\\d{1,2})(?:/(\\d{2,4}))?$").find(a)?.let { m ->
                val d = m.groupValues[1].toInt(); val mo = m.groupValues[2].toInt()
                val y = m.groupValues[3].toIntOrNull()?.let { if (it < 100) 2000 + it else it }
                if (d in 1..31 && mo in 1..12) return (i + 1) to DSpec.Abs(d, mo, y)
            }
            Regex("^(\\d{1,2})-(\\d{1,2})-(\\d{4})$").find(a)?.let { m ->
                val d = m.groupValues[1].toInt(); val mo = m.groupValues[2].toInt()
                if (d in 1..31 && mo in 1..12) return (i + 1) to DSpec.Abs(d, mo, m.groupValues[3].toInt())
            }
            val dn = dayNum(a)
            if (dn != null) {
                val j = if (b == "of") i + 2 else i + 1
                MONTHS[low(j)]?.let { mo ->
                    val y = yearNum(low(j + 1))
                    return (if (y != null) j + 2 else j + 1) to DSpec.Abs(dn, mo, y)
                }
                if (b in TARIKH) return (i + 2) to DSpec.Abs(dn, null, null)
                if (ordinal(a) != null && b !in NOT_DAY) {
                    val p = low(i - 1)
                    val prep = p in DAY_PREPS || (p == "the" && low(i - 2) in DAY_PREPS)
                    if (prep || b == null || breakAfter(i) || b in DAY_FOLLOW || i == 0) {
                        if (b == "of" && low(i + 2) in setOf("this", "next")) {
                            return if (low(i + 3) == "month") (i + 4) to DSpec.Abs(dn, if (low(i + 2) == "next") -1 else null, null) else null
                        }
                        return (i + 1) to DSpec.Abs(dn, null, null)
                    }
                }
            }
            MONTHS[a]?.let { mo ->
                val d2 = dayNum(b)
                if (d2 != null && clockAt(i + 1) == null) {
                    val y = yearNum(low(i + 2))
                    return (if (y != null) i + 3 else i + 2) to DSpec.Abs(d2, mo, y)
                }
            }
            if (a == "in" || a == "after" || a == "within") {
                val n = num(b) ?: NUMS[b] ?: if (b == "a") 1 else null
                val u = low(i + 2)
                if (n != null && u in setOf("day", "days", "din")) return (i + 3) to DSpec.Rel(n, "in")
                if (n != null && u in setOf("week", "weeks")) return (i + 3) to DSpec.Rel(n * 7, "in")
            }
            val nb = num(a)
            if (nb != null && b == "din" && low(i + 2) == "baad") return (i + 3) to DSpec.Rel(nb, "in")
            if (a == "month" && b == "end") return (i + 2) to DSpec.MonthEnd
            if (a == "end" && b == "of") {
                if (low(i + 2) == "month") return (i + 3) to DSpec.MonthEnd
                if (low(i + 2) in setOf("the", "this") && low(i + 3) == "month") return (i + 4) to DSpec.MonthEnd
            }
            return null
        }

        /** True when the word at [i] is an ordinary word, not a joining word, a day or a time. */
        fun content(i: Int): Boolean {
            val w = low(i) ?: return false
            if (breakAfter(i - 1)) return false
            return w !in WEAK && w !in DAY_FOLLOW && w !in setOf("for", "to", "with", "about", "from", "or", "i", "we") && w !in DAYPART_WORDS && WEEKDAYS[w] == null && num(w) == null && ordinal(w) == null
        }

        /** An hour that says it is one: "5 pm", "5:30", "half past 6", "7 baje", "noon", "17:00". */
        fun clockAt(i: Int): Clock? {
            val a = low(i) ?: return null
            fun ap(k: Int): String? = low(k)?.takeIf { it == "am" || it == "pm" }
            fun hourWord(k: Int): Int? = (num(low(k)) ?: NUMS[low(k)] ?: HINDI[low(k)])?.takeIf { it in 1..12 }
            Regex("^(\\d{1,2})[:.](\\d{2})$").find(a)?.let { m ->
                val h = m.groupValues[1].toInt(); val mm = m.groupValues[2].toInt()
                val p = ap(i + 1)
                if (h in 0..23 && mm in 0..59 && (a.contains(':') || p != null)) return Clock(if (p != null) i + 2 else i + 1, h, mm, p, exact = p != null || h > 12 || h == 0)
            }
            if (a == "noon") return Clock(i + 1, 12, 0, "pm", true)
            if (a == "half" && low(i + 1) == "past") hourWord(i + 2)?.let { h -> return tail(i + 3, h, 30) }
            if (a == "quarter") {
                val h = hourWord(i + 2)
                if (h != null && low(i + 1) == "past") return tail(i + 3, h, 15)
                if (h != null && low(i + 1) == "to") return tail(i + 3, if (h == 1) 12 else h - 1, 45)
            }
            if (a == "dhai" || a == "dhaai") return tail(i + 1, 2, 30)
            if (a == "dedh") return tail(i + 1, 1, 30)
            if (a in setOf("saade", "sadhe", "sade", "sava", "sawa", "paune", "pone")) hourWord(i + 1)?.let { n ->
                return when (a) {
                    "saade", "sadhe", "sade" -> tail(i + 2, n, 30)
                    "sava", "sawa" -> tail(i + 2, n, 15)
                    else -> tail(i + 2, if (n == 1) 12 else n - 1, 45)
                }
            }
            val n = num(a) ?: NUMS[a]
            if (n != null && n in 1..12) {
                val nx = low(i + 1)
                val mm = if (nx != null && nx.length == 2) num(nx) else NUMS[nx]?.takeIf { it >= 15 }
                if (mm != null && mm in 0..59 && ap(i + 2) != null) return Clock(i + 3, n, mm, ap(i + 2), true)
                if (ap(i + 1) != null) return Clock(i + 2, n, 0, ap(i + 1), true)
            }
            val hw = hourWord(i)
            if (hw != null && low(i + 1) in BAJE) return tail(i + 1, hw, 0)
            return null
        }

        private fun tail(from: Int, h: Int, m: Int): Clock {
            var j = from
            if (low(j) in BAJE) j++
            val p = low(j)?.takeIf { it == "am" || it == "pm" }
            return Clock(if (p != null) j + 1 else j, h, m, p, p != null)
        }

        /** A bare "5" or "9 30", which only counts as an hour after "at" (or in "from 3 to 5"). */
        fun bareClockAt(i: Int): Clock? {
            val h = (num(low(i)) ?: NUMS[low(i)])?.takeIf { it in 1..12 } ?: return null
            val nx = low(i + 1)
            if (nx in NOT_TIME || MONTHS[nx] != null || UNITS[nx] != null || DAY_UNITS[nx] != null) return null
            val mm = if (nx != null && nx.length == 2) num(nx) else NUMS[nx]?.takeIf { it >= 15 }
            if (mm != null && mm in setOf(0, 10, 15, 20, 30, 40, 45, 50)) return Clock(i + 2, h, mm, null)
            return Clock(i + 1, h, 0, null)
        }
    }

    private val DAY_PREPS = setOf("on", "by", "before", "till", "until", "from", "due", "to", "for")
    private val DAY_FOLLOW = setOf("at", "ko", "in", "on", "by", "and", "aur", "to", "till", "until", "from", "se", "tak", "morning", "evening", "afternoon", "night", "of", "return", "subah", "shaam", "every", "as", "it's", "that's", "is")

    // ------------------------------------------------------------------ one clause

    private data class Parsed(
        val title: String,
        val type: ItemType,
        val start: LocalDate,
        val end: LocalDate,
        val dateHeard: Boolean,
        /** The day came first ("tomorrow I need to ..."), so it also covers what follows. */
        val dateLeads: Boolean,
        val time: LocalTime?,
        val endTime: LocalTime?,
        val choices: List<TimeChoice>,
        val timeWords: String,
        val dateChoices: List<LocalDate>,
        val repeat: Repeat,
        val priority: Priority,
        val reminders: List<Int>?,
        val tentative: Boolean,
        val listId: String?,
        val notes: List<String>,
        val intro: Boolean,
        val relativeTo: LocalDateTime?,
        /** "In the evening" with no hour, waiting to join the title it belongs to. */
        val loose: String = "",
        val looseNote: String = "",
    ) {
        fun onDayOf(from: Parsed, today: LocalDate): Parsed = if (from.intro) copy(start = from.start, end = from.start, dateHeard = true, dateChoices = from.dateChoices) else copy(
            start = from.start, end = from.start,
            dateChoices = if (from.start != today) listOf(from.start, today).sorted() else from.dateChoices,
            notes = if (from.start != today) notes + "No day said, so the same day as the task before." else notes,
        )

        /** "At 5 pm." or "That's urgent." said after a task belongs to it. */
        fun absorb(p: Parsed): Parsed {
            var r = this
            if (p.dateHeard && !r.dateHeard) r = r.copy(start = p.start, end = p.end, dateHeard = true, dateChoices = p.dateChoices, notes = r.notes + p.notes)
            if (r.time == null && r.choices.isEmpty() && (p.time != null || p.choices.isNotEmpty())) r = r.copy(time = p.time, endTime = p.endTime, choices = p.choices, timeWords = p.timeWords)
            if (p.repeat.isRepeating && !r.repeat.isRepeating) r = r.copy(repeat = p.repeat, start = if (r.dateHeard) r.start else p.start, end = if (r.dateHeard) r.end else p.start)
            if (p.priority != Priority.NONE) r = r.copy(priority = p.priority)
            if (p.reminders != null) r = r.copy(reminders = p.reminders)
            if (p.tentative) r = r.copy(tentative = true)
            if (p.listId != null) r = r.copy(listId = p.listId)
            if (p.loose.isNotEmpty() && r.time == null && r.choices.isEmpty()) r = r.copy(title = r.title + " " + p.loose, notes = r.notes + p.looseNote)
            return r
        }

        fun finish(now: LocalDateTime, data: AppData): SpokenTask {
            val today = now.toLocalDate()
            var date = start; var last = end; var t = time; var e = endTime
            var ch = choices
            val said = notes.toMutableList()
            if (relativeTo == null && date == today && !repeat.isRepeating) {
                val n = now.toLocalTime()
                val left = ch.filter { it.time.isAfter(n) }
                val tomorrow = today.plusDays(1)
                when {
                    // "Today at 7", said at noon, can only be 7 PM.
                    dateHeard && dateChoices.size < 2 && ch.size == 2 && left.size == 1 -> { t = left[0].time; e = left[0].end; ch = emptyList() }
                    !dateHeard && ch.isNotEmpty() -> ch = ch.map { if (it.time.isAfter(n)) it.copy(date = today) else it.copy(date = tomorrow) }.sortedBy { it.date!!.atTime(it.time) }
                    !dateHeard && t != null && !t.isAfter(n) -> {
                        date = tomorrow; last = date
                        said += "That time has passed today, so tomorrow."
                    }
                }
            }
            return SpokenTask(
                title = title, type = if (listId != null) ItemType.TASK else type, date = date, endDate = last.takeIf { it > date }, time = t, endTime = e, repeat = repeat,
                priority = priority, reminders = reminders, tentative = tentative, category = guessCategory(title, data), listId = listId,
                timeChoices = ch, timeWords = if (ch.isEmpty()) "" else timeWords, dateChoices = dateChoices.filter { it >= today }.distinct().takeIf { it.size > 1 } ?: emptyList(),
                dateHeard = dateHeard || repeat.isRepeating, note = said.distinct().joinToString(" "),
            )
        }
    }

    private val HIGH = phrases("high priority", "top priority", "highest priority", "first priority", "priority high", "very important", "most important", "really important", "super important", "very urgent", "really urgent", "super urgent",
        "urgent", "urgently", "asap", "as soon as possible", "zaroori", "bahut zaroori", "important")
    private val MEDIUM = phrases("medium priority", "priority medium", "normal priority")
    private val LOW = phrases("low priority", "priority low", "not urgent", "not that urgent", "not so urgent", "not important", "no rush", "no hurry", "whenever possible", "whenever i can", "whenever i get time", "when i get time", "if i get time")
    private val RANK_LEAD = phrases("it's a", "it is a", "that's a", "this is a", "it's", "its", "it is", "that's", "thats", "that is", "this is", "this one is", "this one's", "which is", "with", "mark it as", "mark it", "mark this as", "mark as", "make it", "and it's", "and that's", "is", "as")

    private val MAYBE = setOf("tentative", "tentatively", "maybe", "shayad", "probably", "perhaps")
    private val BEFORE = setOf("before", "pehle", "prior", "early", "ahead")
    private val LEAD_DROP = setOf("add", "please", "pls", "a", "an", "the", "to", "also", "and", "then", "that", "about", "for", "on", "at", "of", "is", "by", "in", "just", "ok", "okay", "so", "too", "ko", "aur", "plus", "called")
    private val TAIL_DROP = setOf("on", "at", "in", "the", "ko", "hai", "h", "from", "by", "and", "for", "to", "is", "aur", "hain", "a", "an", "also", "too", "please", "pls", "na", "bas", "or", "then", "as", "just", "of", "hoga", "ok", "okay", "every", "it's", "its", "that's")
    private val KEEP_TAIL = setOf("log in", "check in", "sign in", "hand in", "turn on", "switch on", "fill in", "drop in", "plug in", "go on", "log on", "work on", "put on", "try on", "web check-in")

    private val INTRO = Regex("^(i have|i've|there are|there's|there is|here are|these are|following are|the following|we have|my|all my|some|a few|few|lots? of|a lot of|\\w+)?( got)?( to do)?( the following| these| a few| some| a couple of| a lot of| lots of| many| so many| multiple| \\w+)?( important| urgent| small| different| pending)?( things?| tasks?| works?| stuff| items?| kaam)( to do| to finish| to complete| pending| are| is| karna hai| karne hai| hai)*$")
    private val INTRO_WORDS = setOf("to do list", "to-do list", "todo list", "todo", "to-do", "to do", "tasks", "task", "things to do", "my list", "a list", "list", "my day", "reminder", "reminders", "note", "plan", "my plan", "plans", "add", "following", "do the following", "do these things", "do")

    private class ClauseReader(t: List<Tok>, val now: LocalDateTime, val data: AppData, val day: LocalDate) : Reader(t) {
        val today: LocalDate = now.toLocalDate()
        val notes = ArrayList<String>()

        fun use(from: Int, to: Int, sched: Boolean = false) {
            for (k in from..to) if (k in t.indices) { t[k].used = true; if (sched) t[k].sched = true }
        }

        private fun find(list: List<List<String>>): Pair<Int, Int>? {
            for (i in t.indices) list.firstOrNull { seqAt(t, i, it) }?.let { return i to it.size }
            return null
        }

        fun read(): Parsed {
            var noteType = false
            for (p in phrases("note down that", "note down", "note that", "make a note that", "make a note of", "make a note")) if (seqAt(t, 0, p)) { noteType = true; use(0, p.size - 1); break }

            val priority = readPriority()
            val tentative = readTentative()
            val lead = readLead()
            val asked = t.indices.any { low(it) in REMIND && (low(it) != "remind" || low(it + 1) == "me") }
            val listId = readList()
            val rel = readRelative()
            val repeatRead = readSmartRepeat()
            val lasts = readLength()
            val firstWord = t.indices.firstOrNull { low(it) != null }
            var hit = findDate()
            var dateLeads = false
            var forDate = false
            var aboutDay: IntRange? = null
            if (hit != null) {
                var p = hit.from - 1
                if (low(p) == "the") p--
                val prep = low(p)
                val opened = (0 until hit.from).none { k -> low(k) != null && low(k) !in DAY_PREPS && low(k) != "the" && low(k) !in LEAD_DROP }
                dateLeads = opened || strip(t.subList(0, hit.from).filter { !it.used }).none { it.low !in DAY_PREPS && it.low !in LEAD_DROP }
                // "Tomorrow, submit the report by Friday": tomorrow is the day, Friday belongs to the words
                if (hit.several && dateLeads) hit = DateHit(hit.from, hit.to, hit.a, hit.b)
                // "Book a table for Friday": the booking may be for today
                // "Apply for leave from 28th to 30th": the days are the leave's
                if (!dateLeads && hasVerbBefore(p + 1) && (prep == "for" || hit.b != null && hit.a !is DSpec.Weekend)) {
                    forDate = true
                } else if (!hit.several) {
                    if (low(hit.from - 1) == "the") use(hit.from - 1, hit.from - 1, true)
                    if (prep in setOf("on", "from", "by", "for", "before", "till", "until", "due", "to") && !(prep == "to" && !dateLeads)) use(p, p, true)
                }
                if (hit.several) forDate = forDate || !dateLeads && hasVerbBefore(p + 1)
                else if (!forDate) use(hit.from, hit.to - 1, true)
                else if (hit.b == null) aboutDay = hit.from until hit.to
                if (low(hit.to) == "ko") use(hit.to, hit.to, true)
                if (low(hit.from - 1) == "due") use(hit.from - 1, hit.from - 1)
            }
            // "Book a cab for tomorrow 6 am": the hour is the cab's, so it stays in the words
            val whole = forDate || hit?.several == true
            val clock = if (whole) null else readClock()
            val part = if (whole) null else readDaypart(hit, clock != null)
            val times = settle(clock, part)
            val about = if (aboutDay != null) resolve(hit!!.a, null).first else null
            var title = readTitle(asked, times.isNotEmpty() || part != null, aboutDay, about)
            if (part != null && times.isEmpty() && title.isNotEmpty() && part.tail.isNotEmpty()) {
                title += " " + part.tail
                notes += "You said ${part.word}. Add a time if you want one."
            } else if (part != null && times.isEmpty() && title.isNotEmpty() && rel == null) {
                notes += "You said ${part.word}. Add a time if you want one."
            }

            // ---- the day
            var dateChoices: List<LocalDate> = emptyList()
            var start = day
            var end = day
            if (hit != null) {
                val r = resolve(hit.a, null)
                start = r.first; dateChoices = r.second
                end = if (hit.b != null) resolve(hit.b, start).first else start
                if (hit.a is DSpec.Weekend) end = if (start.dayOfWeek == DayOfWeek.SATURDAY) start.plusDays(1) else start
                if (end < start) end = start
                val before = hit.from >= 1 && t.getOrNull(hit.from - 1)?.low == "before" || (t.getOrNull(hit.from - 1)?.low == "the" && t.getOrNull(hit.from - 2)?.low == "before")
                if (before && hit.b == null && start > today) {
                    start = start.minusDays(1); end = start; dateChoices = emptyList()
                    notes += "Before ${Dates.shortDay(start.plusDays(1))}, so the day before."
                }
                if (forDate) {
                    dateChoices = listOf(day, start).distinct().sorted()
                    if (start != day) notes += "The day in the words is what it's for. Pick the day to do it."
                    start = day; end = day
                }
            }
            if (lasts?.days != null && lasts.days > 1 && hit?.b == null) end = start.plusDays(lasts.days - 1L)
            val repeat = repeatRead?.let { (r, first) ->
                if (hit == null) { start = first(times.singleOrNull()?.time); end = start }
                if (r.freq == Freq.WEEKLY && r.byDays.size == 1 && r.byDays[0] == start.dayOfWeek.value) r.copy(byDays = emptyList()) else r
            } ?: Repeat()

            var time = times.singleOrNull()?.time
            var endTime = times.singleOrNull()?.end
            var choices = if (times.size > 1) times else emptyList()
            if (lasts?.minutes != null) {
                fun plus(x: LocalTime) = x.plusMinutes(lasts.minutes).takeIf { it > x }
                if (time != null && endTime == null) endTime = plus(time)
                choices = choices.map { if (it.end == null) TimeChoice(it.time, plus(it.time)) else it }
            }
            if (rel != null) { start = rel.toLocalDate(); end = start; time = rel.toLocalTime(); endTime = null; choices = emptyList() }

            val words = title.split(' ').map { it.lowercase().trim('\'') }
            val opensWithVerb = words.firstOrNull().let { w -> w in VERBS || (w in MAYBE_VERBS && words.size > 1 && words[1] !in setOf("with", "for", "of", "at", "on")) || w == "meditate" }
            val type = when {
                noteType -> ItemType.NOTE
                asked || priority != Priority.NONE || opensWithVerb -> if (end > start && !opensWithVerb) ItemType.EVENT else ItemType.TASK
                end > start || (words.size <= 8 && words.any { it in EVENTS }) || (words.firstOrNull() == "call" && words.getOrNull(1) == "with" && (time != null || choices.isNotEmpty())) -> ItemType.EVENT
                else -> ItemType.TASK
            }
            if (hit?.a is DSpec.Weekend && type == ItemType.TASK && end > start) { dateChoices = listOf(start, end); end = start }
            val intro = !noteType && isIntro(title)
            return Parsed(
                title = if (intro) "" else title, type = type, start = start, end = end, dateHeard = (hit != null && !forDate) || rel != null, dateLeads = dateLeads && hit?.b == null && firstWord != null,
                time = time, endTime = endTime, choices = choices, timeWords = clock?.words ?: "", dateChoices = dateChoices, repeat = repeat, priority = priority,
                reminders = lead?.let { listOf(it) } ?: if (asked) listOf(0) else null, tentative = tentative, listId = listId, notes = notes, intro = intro && title.isNotEmpty(), relativeTo = rel,
                loose = if (title.isEmpty() && times.isEmpty()) part?.tail ?: "" else "", looseNote = part?.let { "You said ${it.word}. Add a time if you want one." } ?: "",
            )
        }

        private fun hasVerbBefore(p: Int): Boolean = t.subList(0, maxOf(p, 0)).any { !it.used && it.low != "leave" && (it.low in VERBS || it.low in MAYBE_VERBS) }

        private fun isIntro(title: String): Boolean {
            val s = title.lowercase()
            return s in INTRO_WORDS || (s.split(' ').size <= 8 && INTRO.matches(s) && s.split(' ').none { it in VERBS && it != "complete" && it != "finish" })
        }

        // ---- importance, "maybe", reminders

        private fun readPriority(): Priority {
            for ((list, p) in listOf(LOW to Priority.LOW, MEDIUM to Priority.MEDIUM, HIGH to Priority.HIGH)) {
                val (i, n) = find(list) ?: continue
                val leadIn = RANK_LEAD.firstOrNull { seqAt(t, i - it.size, it) }
                val next = low(i + n)
                if (n == 1 && t[i].low == "important") {
                    // "important documents" is a thing; "important: ..." and "it's important" are a rank
                    val stands = leadIn != null || next == null || breakAfter(i) || (i > 0 && breakAfter(i - 1) && next in WEAK)
                    if (!stands) continue
                }
                var from = i - (leadIn?.size ?: 0)
                if (low(from - 1) in WEAK && from > 0 && (next == null || leadIn != null)) from--
                use(from, i + n - 1)
                if (next == "to" || next == "task" || next == "one") use(i + n, i + n)
                return p
            }
            return Priority.NONE
        }

        private fun readTentative(): Boolean {
            var yes = false
            for (i in t.indices) {
                val a = low(i) ?: continue
                if (a in MAYBE) { yes = true; use(i, i) }
                else if (a == "not" && low(i + 1) in setOf("confirmed", "sure", "final")) {
                    yes = true; use(i, i + 1)
                    if (low(i + 2) == "yet") use(i + 2, i + 2)
                    if (low(i - 1) in setOf("it's", "is", "its", "i'm", "but")) use(i - 1, i - 1)
                }
            }
            return yes
        }

        /** "Remind me 15 minutes before", "an hour before". */
        private fun readLead(): Int? {
            for (i in t.indices) {
                val a = low(i) ?: continue
                val n = num(a) ?: NUMS[a] ?: if (a == "a" || a == "an" || a == "ek") 1 else null
                val unit = UNITS[low(i + 1)] ?: DAY_UNITS[low(i + 1)]
                var mins: Long? = null
                var e = -1
                if (n != null && unit != null && low(i + 2) in BEFORE) { mins = n * unit; e = i + 2 }
                else if (a in setOf("half", "aadha", "aadhe")) {
                    val j = if (low(i + 1) in setOf("an", "a")) i + 2 else i + 1
                    if (UNITS[low(j)] == 60L && low(j + 1) in BEFORE) { mins = 30; e = j + 1 }
                }
                if (mins == null) continue
                // "a day before the trip" is part of the task, not a reminder
                val asks = t.any { !it.used && it.low in REMIND }
                if (!asks && low(e + 1) != null) continue
                use(i, e)
                when {
                    low(i - 1) == "me" && low(i - 2) == "remind" -> { use(i - 2, i - 1); if (low(i - 3) in WEAK) use(i - 3, i - 3) }
                    low(i - 1) in setOf("reminder", "alert") -> use(i - 1, i - 1)
                }
                return mins.toInt()
            }
            return null
        }

        /** "Add milk to my shopping list": only a list that already exists, and only when it is called a list. */
        private fun readList(): String? {
            for (l in data.lists.sortedByDescending { it.title.length }) {
                val name = l.title.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
                if (name.isEmpty()) continue
                val called = name.last() == "list"
                for (i in t.indices) {
                    if (!seqAt(t, i, name)) continue
                    val said = low(i + name.size) == "list"
                    if (!called && !said) continue
                    var from = i
                    if (low(from - 1) in setOf("the", "my", "our")) from--
                    if (low(from - 1) !in setOf("to", "in", "on", "into", "onto", "under", "for") && from != 0) continue
                    if (from > 0) from--
                    use(from, i + name.size - (if (said) 0 else 1))
                    return l.id
                }
            }
            return null
        }

        // ---- repeats

        /** "last working day of every month", "every 2nd Saturday", "every working day", with "except holidays" after any of them. */
        private fun readSmartRepeat(): Pair<Repeat, (LocalTime?) -> LocalDate>? {
            val off = data.daysOff
            fun ord(i: Int): Int? = when (low(i)) { "first" -> 1; "second" -> 2; "third" -> 3; "fourth" -> 4; "last" -> -1; else -> ordinal(low(i))?.takeIf { it <= 5 } }
            /** The day named from [i], and where its words end. */
            fun named(i: Int): Pair<Repeat, Int>? {
                val n = ord(i) ?: return null
                val m = Repeat(Freq.MONTHLY)
                if (low(i + 1) in setOf("working", "business") && low(i + 2) == "day") return m.copy(monthRule = MonthRule.WORKDAY, nth = n) to i + 2
                WEEKDAYS[low(i + 1)]?.let { return m.copy(monthRule = MonthRule.WEEKDAY, nth = n, byDays = listOf(it.value)) to i + 1 }
                if (n == -1 && low(i + 1) == "day") return m.copy(monthRule = MonthRule.LAST_DAY) to i + 1
                return null
            }
            fun month(i: Int) = low(i) in setOf("month", "mahine", "mahina")
            fun holidays(r: Repeat): Repeat {
                for (i in t.indices) {
                    if (low(i) !in setOf("except", "skip", "skipping", "excluding", "not")) continue
                    var j = i + 1
                    while (low(j) in setOf("on", "the", "any", "my", "all", "office", "public")) j++
                    if (low(j) in setOf("holiday", "holidays")) { use(i, j, true); if (low(i - 1) in setOf("but", "and")) use(i - 1, i - 1, true); return r.copy(holiday = HolidayRule.SKIP) }
                }
                return r
            }
            fun first(r: Repeat): (LocalTime?) -> LocalDate = { tm ->
                val from = maxOf(today, day)
                val x = Recurrence.aligned(Item("x", "x", date = from, repeat = r), off)
                val days = Recurrence.startDates(x, from, from.plusMonths(14), off)
                days.firstOrNull { it > today || tm == null || tm > now.toLocalTime() } ?: x.date
            }
            for (i in t.indices) {
                if (low(i) in EVERY && low(i + 1) in setOf("working", "business") && low(i + 2) in setOf("day", "days")) {
                    use(i, i + 2, true); usePrep(i); val r = holidays(Repeat(Freq.DAILY, holiday = HolidayRule.SKIP)); return r to first(r)
                }
                if (low(i) in EVERY && low(i + 1) != null) {
                    named(i + 1)?.let { (r, e) ->
                        if (r.monthRule == MonthRule.LAST_DAY && !(low(e + 1) == "of")) return@let
                        var to = e
                        if (low(to + 1) in setOf("of", "in")) { var j = to + 2; if (low(j) in setOf("the", "each", "every")) j++; if (month(j)) to = j else return@let }
                        use(i, to, true); usePrep(i); val x = holidays(r); return x to first(x)
                    }
                    if (month(i + 1)) {
                        var j = i + 2
                        if (low(j) == "on") j++
                        if (low(j) == "the") j++
                        named(j)?.let { (r, e) -> use(i, e, true); val x = holidays(r); return x to first(x) }
                    }
                }
                named(i)?.let { (r, e) ->
                    if (low(e + 1) in setOf("of", "in") && low(e + 2) in EVERY && month(e + 3)) { use(i, e + 3, true); usePrep(i); val x = holidays(r); return x to first(x) }
                }
            }
            val plain = readRepeat() ?: return null
            val withRule = holidays(plain.first)
            return if (withRule == plain.first) plain else withRule to { tm -> plain.second(tm).let { d -> if (off.isHoliday(d)) first(withRule)(tm) else d } }
        }

        private fun readRepeat(): Pair<Repeat, (LocalTime?) -> LocalDate>? {
            fun next(days: List<Int>): (LocalTime?) -> LocalDate = { tm ->
                var d = maxOf(today, day)
                while (d.dayOfWeek.value !in days || (d == today && tm != null && !tm.isAfter(now.toLocalTime()))) d = d.plusDays(1)
                d
            }
            fun daily(n: Int): (LocalTime?) -> LocalDate = { tm -> if (day == today && tm != null && !tm.isAfter(now.toLocalTime()) && n == 1) today.plusDays(1) else day }
            fun monthly(dom: Int): (LocalTime?) -> LocalDate = {
                var ym = YearMonth.from(today)
                while (dom > ym.lengthOfMonth() || ym.atDay(dom) < today) ym = ym.plusMonths(1)
                ym.atDay(dom)
            }
            for (i in t.indices) {
                val a = low(i) ?: continue
                val ord = ordinal(a)
                if (ord != null && low(i + 1) == "of" && low(i + 2) in EVERY && low(i + 3) == "month") {
                    use(i, i + 3, true); usePrep(i); return Repeat(Freq.MONTHLY) to monthly(ord)
                }
                if (a == "alternate" && low(i + 1) in setOf("day", "days")) {
                    use(i, i + 1, true); usePrep(i); return Repeat(Freq.DAILY, 2) to daily(2)
                }
                if (a in setOf("weekdays", "weekends") && (low(i - 1) in setOf("on", "every", "all") || i == t.size - 1)) {
                    use(i, i, true); usePrep(i)
                    val days = if (a == "weekdays") listOf(1, 2, 3, 4, 5) else listOf(6, 7)
                    return Repeat(Freq.WEEKLY, byDays = days) to next(days)
                }
                if (a.endsWith("days") && WEEKDAYS[a] != null && low(i - 1) == "on") {
                    val (e, days) = dayList(i)
                    use(i - 1, e, true); return Repeat(Freq.WEEKLY, byDays = days) to next(days)
                }
                if (a !in EVERY) continue
                val b = low(i + 1)
                if (b in setOf("weekday", "weekdays")) { use(i, i + 1, true); usePrep(i); return Repeat(Freq.WEEKLY, byDays = listOf(1, 2, 3, 4, 5)) to next(listOf(1, 2, 3, 4, 5)) }
                if (b == "weekend") { use(i, i + 1, true); usePrep(i); return Repeat(Freq.WEEKLY, byDays = listOf(6, 7)) to next(listOf(6, 7)) }
                if (b == "single" && low(i + 2) == "day") { use(i, i + 2, true); return Repeat(Freq.DAILY) to daily(1) }
                if (b in setOf("day", "din", "roz")) { use(i, i + 1, true); return Repeat(Freq.DAILY) to daily(1) }
                if (b in setOf("morning", "evening", "night", "afternoon", "subah", "shaam", "raat")) { use(i, i, true); return Repeat(Freq.DAILY) to daily(1) }
                if (WEEKDAYS[b] != null) { val (e, days) = dayList(i + 1); use(i, e, true); usePrep(i); return Repeat(Freq.WEEKLY, byDays = days) to next(days) }
                if (b in setOf("week", "hafte", "hafta")) {
                    val j = if (low(i + 2) == "on") i + 3 else i + 2
                    if (WEEKDAYS[low(j)] != null) { val (e, days) = dayList(j); use(i, e, true); return Repeat(Freq.WEEKLY, byDays = days) to next(days) }
                    use(i, i + 1, true); return Repeat(Freq.WEEKLY) to { _ -> day }
                }
                if (b in setOf("month", "mahine", "mahina")) {
                    var j = i + 2
                    if (low(j) == "on") j++
                    if (low(j) == "the") j++
                    val dn = ordinal(low(j)) ?: num(low(j))?.takeIf { it in 1..31 && low(j + 1) in TARIKH }
                    if (dn != null) { use(i, if (low(j + 1) in TARIKH) j + 1 else j, true); return Repeat(Freq.MONTHLY) to monthly(dn) }
                    use(i, i + 1, true)
                    // "on 5th every month"
                    for (k in t.indices) ordinal(low(k))?.let { d -> use(k, k, true); usePrep(k); return Repeat(Freq.MONTHLY) to monthly(d) }
                    return Repeat(Freq.MONTHLY) to { _ -> day }
                }
                if (b in setOf("year", "saal")) { use(i, i + 1, true); return Repeat(Freq.YEARLY) to { _ -> day } }
                val n = num(b) ?: NUMS[b] ?: if (b == "other" || b == "alternate") 2 else null
                if (n != null && n in 2..60) {
                    val u = low(i + 2)
                    val f = when (u) { "day", "days" -> Freq.DAILY; "week", "weeks" -> Freq.WEEKLY; "month", "months" -> Freq.MONTHLY; "year", "years" -> Freq.YEARLY; else -> null }
                    if (f != null) { use(i, i + 2, true); return Repeat(f, n) to { _ -> day } }
                    if (WEEKDAYS[u] != null && n == 2 && num(b) == null) { val d = listOf(WEEKDAYS[u]!!.value); use(i, i + 2, true); return Repeat(Freq.WEEKLY, 2, d) to next(d) }
                }
            }
            for (i in t.indices) {
                val f = when (low(i)) { "daily", "everyday", "rozana", "roz" -> Freq.DAILY; "weekly" -> Freq.WEEKLY; "monthly" -> Freq.MONTHLY; "yearly", "annually" -> Freq.YEARLY; else -> null } ?: continue
                // "the weekly report" and "monthly review" are names
                if (low(i) in setOf("daily", "weekly", "monthly", "yearly") && content(i + 1) && (low(i - 1) in setOf("the", "a", "my", "our") || !isVerbAt(this, i + 1))) continue
                use(i, i, true)
                return Repeat(f) to (if (f == Freq.DAILY) daily(1) else { _ -> day })
            }
            return null
        }

        private fun usePrep(i: Int) { if (low(i - 1) == "the") use(i - 1, i - 1, true); if (low(i - 1) in setOf("on", "every") || t.getOrNull(i - 1)?.used == true && low(i - 2) == "on") use(if (low(i - 1) != null) i - 1 else i - 2, if (low(i - 1) != null) i - 1 else i - 2, true) }

        private fun dayList(from: Int): Pair<Int, List<Int>> {
            val days = sortedSetOf<Int>()
            var j = from; var last = from
            while (true) {
                val d = WEEKDAYS[low(j)] ?: break
                days += d.value; last = j; j++
                if (low(j) in WEAK && WEEKDAYS[low(j + 1)] != null) j++
            }
            return last to days.toList()
        }

        // ---- lengths and "in 20 minutes"

        private class Lasts(val days: Int?, val minutes: Long?)

        private fun readLength(): Lasts? {
            for (i in t.indices) {
                if (low(i) != "for") continue
                var j = i + 1
                if (low(j) in setOf("about", "around")) j++
                if (low(j) == "half" && low(j + 1) == "an" && low(j + 2) == "hour") { use(i, j + 2, true); return Lasts(null, 30) }
                val n = num(low(j)) ?: NUMS[low(j)] ?: if (low(j) in setOf("a", "an")) 1 else null
                val u = low(j + 1)
                if (n == null) continue
                if (UNITS[u] != null) { use(i, j + 1, true); return Lasts(null, n * UNITS[u]!!) }
                if (u in setOf("day", "days", "din")) { use(i, j + 1, true); return Lasts(n, null) }
                if (u in setOf("night", "nights")) { use(i, j + 1, true); return Lasts(n + 1, null) }
            }
            return null
        }

        private fun readRelative(): LocalDateTime? {
            for (i in t.indices) {
                if (low(i) !in setOf("in", "after")) continue
                var j = i + 1
                val mins: Long
                if (low(j) == "half" && low(j + 1) in setOf("an", "a")) { j += 2; if (UNITS[low(j)] != 60L) continue; mins = 30 }
                else {
                    val n = num(low(j)) ?: NUMS[low(j)] ?: if (low(j) in setOf("a", "an")) 1 else null
                    j++
                    val u = UNITS[low(j)]
                    if (n == null || u == null) continue
                    mins = n * u
                }
                use(i, j, true)
                if (low(j + 1) == "from" && low(j + 2) == "now") use(j + 1, j + 2, true)
                return now.plusMinutes(mins).truncatedTo(ChronoUnit.MINUTES)
            }
            return null
        }

        // ---- the day

        private fun findDate(): DateHit? {
            for (i in t.indices) {
                if (low(i) == null) continue
                val d1 = dayNum(low(i))
                if (d1 != null && (low(i + 1) in TO_WORDS || low(i + 1) in WEAK)) {
                    val d2 = dayNum(low(i + 2))
                    val j = if (low(i + 3) == "of") i + 4 else i + 3
                    val mo = MONTHS[low(j)]
                    if (d2 != null && mo != null) {
                        val y = yearNum(low(j + 1))
                        val apart = low(i + 1) in WEAK && d2 != d1 + 1
                        return DateHit(i, if (y != null) j + 2 else j + 1, DSpec.Abs(d1, mo, y), if (apart) null else DSpec.Abs(d2, mo, y), apart)
                    }
                }
                Regex("^(\\d{1,2})-(\\d{1,2})$").find(low(i)!!)?.let { m ->
                    val mo = MONTHS[low(i + 1)] ?: return@let
                    val y = yearNum(low(i + 2))
                    return DateHit(i, if (y != null) i + 3 else i + 2, DSpec.Abs(m.groupValues[1].toInt(), mo, y), DSpec.Abs(m.groupValues[2].toInt(), mo, y))
                }
                val one = dateAt(i) ?: continue
                var j = one.first
                if (low(j) in TO_WORDS) dateAt(j + 1)?.let { two -> return DateHit(i, two.first, one.second, two.second) }
                if (low(j) in setOf("return", "returning", "wapas")) {
                    j++
                    if (low(j) == "on") j++
                    dateAt(j)?.let { two -> return DateHit(i, two.first, one.second, two.second) }
                }
                // two days in one breath, like "on 28th or 30th": the words stay whole
                val more = (one.first until t.size).any { k -> !t[k].used && k > one.first && dateAt(k) != null && (low(k - 1) in OR || (low(k - 1) in setOf("on", "the") && low(k - 2) in OR)) }
                return DateHit(i, one.first, one.second, null, several = more)
            }
            return null
        }

        private fun on(year: Int, month: Int, d: Int): LocalDate = YearMonth.of(year, month).let { it.atDay(d.coerceAtMost(it.lengthOfMonth())) }

        private fun resolve(spec: DSpec, after: LocalDate?): Pair<LocalDate, List<LocalDate>> {
            val ref = after ?: today
            fun only(d: LocalDate) = d to emptyList<LocalDate>()
            return when (spec) {
                is DSpec.Abs -> {
                    val month = if (spec.month == -1) ref.plusMonths(1).monthValue else spec.month
                    if (month != null) {
                        var d = on(spec.year ?: ref.year, month, spec.day)
                        if (spec.year == null && d < ref) {
                            d = on(ref.year + 1, month, spec.day)
                            if (after == null && ChronoUnit.DAYS.between(on(ref.year, month, spec.day), ref) < 100) notes += "That date has passed this year, so ${d.year}."
                        }
                        only(d)
                    } else {
                        var ym = YearMonth.from(ref)
                        while (spec.day > ym.lengthOfMonth() || ym.atDay(spec.day) < ref) ym = ym.plusMonths(1)
                        only(ym.atDay(spec.day))
                    }
                }
                is DSpec.Rel -> {
                    val d = today.plusDays(spec.days.toLong())
                    // Past midnight, "tomorrow" can mean the morning that is about to come.
                    if (spec.word == "tomorrow" && now.hour < 4) today to listOf(today, d) else only(d)
                }
                is DSpec.Wd -> {
                    if (after != null) return only(after.plusDays(1).with(TemporalAdjusters.nextOrSame(spec.dow)))
                    val coming = today.with(TemporalAdjusters.next(spec.dow))
                    if (spec.next) {
                        // "Next Friday" said on a Monday can mean this week's or the one after.
                        val nextWeek = Dates.weekStartOf(today, 1).plusDays(7 + spec.dow.value - 1L)
                        if (coming == nextWeek) only(coming) else coming to listOf(coming, nextWeek)
                    } else if (today.dayOfWeek == spec.dow) {
                        today to listOf(today, today.plusDays(7))
                    } else only(coming)
                }
                is DSpec.MonthEnd -> only(YearMonth.from(ref).atEndOfMonth())
                is DSpec.NextWeek -> {
                    val d = if (spec.months) YearMonth.from(today).plusMonths(1).atDay(1) else Dates.weekStartOf(today, 1).plusDays(7)
                    notes += if (spec.months) "You said next month, so its first day. Change it if you know the day." else "You said next week, so Monday. Change it if you know the day."
                    only(d)
                }
                is DSpec.Weekend -> {
                    val sat = today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY))
                    when {
                        spec.next && today.dayOfWeek >= DayOfWeek.SATURDAY -> only(today.with(TemporalAdjusters.next(DayOfWeek.SATURDAY)))
                        spec.next -> sat.plusDays(7) to listOf(sat, sat.plusDays(7))
                        today.dayOfWeek == DayOfWeek.SUNDAY -> only(today)
                        else -> only(sat)
                    }
                }
            }
        }

        // ---- the time

        inner class Heard(val a: Clock, val b: Clock?, val words: String)

        private fun readClock(): Heard? {
            for (i in t.indices) {
                if (low(i) == null) continue
                val from = low(i - 1) in setOf("from", "between")
                val at = low(i - 1) in AT_WORDS || low(i - 1) == "after" || low(i - 1) == "before"
                val sure = clockAt(i)
                // "the 5 pm meeting" names a meeting
                if (sure != null && low(i - 1) in setOf("the", "my", "our") && content(sure.to)) continue
                val a = sure ?: if (at || from) bareClockAt(i) else if (num(low(i)) != null && low(i + 1) in TO_WORDS && clockAt(i + 2)?.ap != null) bareClockAt(i) else null
                if (a == null) continue
                if (sure == null && low(i - 1) == "about" && low(i - 2) != "at") continue
                if (sure == null && low(i - 1) in setOf("before", "after", "till", "until", "by") && content(a.to) && !isVerbAt(this, a.to)) continue
                var end = a.to
                var b: Clock? = null
                if (low(end) in TO_WORDS || (from && low(end) == "and")) {
                    b = clockAt(end + 1) ?: if (from || sure != null) bareClockAt(end + 1) else null
                    if (b != null) end = b.to
                }
                if (sure == null && b == null && from) continue
                var start = i
                if (at || from) start--
                if (low(start - 1) == "at" && low(start) in setOf("around", "about")) start--
                val words = (start until end).joinToString(" ") { t[it].raw }
                use(start, end - 1, true)
                if (low(end) == "ko") use(end, end, true)
                return Heard(a, b, if (at || from) words else "at $words")
            }
            return null
        }

        class Part(val name: String, val word: String, val tail: String)

        private fun readDaypart(hit: DateHit?, haveClock: Boolean): Part? {
            if (hit != null && (hit.a as? DSpec.Rel)?.word == "tonight") return Part("night", "tonight", "tonight")
            for (i in t.indices) {
                val a = low(i) ?: continue
                val name = when (a) { in MORNING -> "morning"; in AFTERNOON -> "afternoon"; in EVENING -> "evening"; in NIGHT -> "night"; else -> null } ?: continue
                val beside = t.getOrNull(i - 1)?.sched == true || t.getOrNull(i + 1)?.sched == true || (hit != null && i == hit.to) || i == t.size - 1 && i > 0
                val hindi = a in setOf("subah", "savere", "subha", "dopahar", "dopaher", "shaam", "sham", "raat")
                var from = i
                if (low(i - 1) == "the" && low(i - 2) == "in") from = i - 2
                else if (low(i - 1) in setOf("in", "at", "this", "by") && !(low(i - 1) == "by" && !haveClock)) from = i - 1
                val phrase = from < i || beside || hindi
                if (!phrase) { if (haveClock || i == 0) return Part(name, a, "") else continue }
                use(from, i, haveClock)
                if (low(i + 1) in setOf("ko", "mein")) use(i + 1, i + 1)
                return Part(name, a, if (name == "night") "at night" else "in the $name")
            }
            return null
        }

        /** The times it can be: one when it is clear, two when AM or PM wasn't said, none when no hour was. */
        private fun settle(c: Heard?, part: Part?): List<TimeChoice> {
            if (c == null) return emptyList()
            val meal = t.firstOrNull { it.low in setOf("breakfast", "lunch", "dinner") }?.low
            fun h24(h: Int, ap: String?): Int? = when {
                h == 0 || h > 12 -> h
                ap == "am" -> h % 12
                ap == "pm" -> h % 12 + 12
                else -> null
            }
            val byDay = when {
                part?.name == "morning" -> "am"
                part?.name == "afternoon" || part?.name == "evening" -> "pm"
                part?.name == "night" -> if (c.a.h in 1..4 || c.a.h == 12) "am" else "pm"
                meal == "breakfast" -> "am"
                meal == "dinner" -> "pm"
                meal == "lunch" -> if (c.a.h == 11 || c.a.h == 10) "am" else "pm"
                else -> null
            }
            fun range(h: Int): TimeChoice {
                val s = LocalTime.of(h, c.a.m)
                val b = c.b ?: return TimeChoice(s)
                val e = h24(b.h, b.ap)?.let { LocalTime.of(it, b.m) } ?: LocalTime.of(b.h % 12, b.m).let { x -> if (x > s) x else x.plusHours(12) }
                return TimeChoice(s, e.takeIf { it > s })
            }
            val direct = h24(c.a.h, c.a.ap ?: byDay)
            if (direct != null) return listOf(range(direct))
            val endAp = c.b?.ap
            if (endAp != null) {
                // "3 to 5 pm" starts at 3 pm; "11 to 1 pm" starts at 11 am
                val e = h24(c.b.h, endAp)!! * 60 + c.b.m
                val same = h24(c.a.h, endAp)!!
                val other = (same + 12) % 24
                return listOf(range(if (same * 60 + c.a.m < e) same else other))
            }
            val am = c.a.h % 12
            return listOf(range(am), range(am + 12))
        }

        // ---- the title

        private fun readTitle(asked: Boolean, timed: Boolean, aboutDay: IntRange?, about: LocalDate?): String {
            var w = t.filterIndexed { i, x -> !x.used && (aboutDay == null || about == null || i !in aboutDay || i == aboutDay.first) }
                .map { x -> if (about != null && x === t[aboutDay!!.first]) Dates.shortDay(about).let { Tok(it, it.lowercase(), if (aboutDay.last in t.indices) t[aboutDay.last].brk else Brk.NONE) } else x }.toMutableList()
            fun cut(n: Int) { w = w.drop(n).toMutableList() }
            var again = true
            while (again && w.isNotEmpty()) {
                again = false
                val trig = TRIGGERS.firstOrNull { seqAt(w, 0, it) }
                if (trig != null && !(w.size == trig.size && trig.size == 1 && trig[0] == "reminder" && false)) { cut(trig.size); again = true; continue }
                if (w.first().low in LEAD_DROP) { cut(1); again = true; continue }
                // "Schedule a call with Rahul at 5 pm" is the call; without a time, scheduling it is the task
                if (timed && w.size > 2 && w[0].low in setOf("schedule", "create", "put", "block", "set") && w[1].low in setOf("a", "an", "the", "my")) { cut(2); again = true; continue }
            }
            // "... and remind me", "... remind me to" left in the middle once a day was taken out
            if (asked) {
                var i = 0
                while (i < w.size) {
                    if (w[i].low == "remind" && w.getOrNull(i + 1)?.low == "me") {
                        w.removeAt(i); w.removeAt(i)
                        if (w.getOrNull(i)?.low in setOf("to", "about", "for") && i == 0) w.removeAt(i)
                        if (i > 0 && w.getOrNull(i - 1)?.low in WEAK) { w.removeAt(i - 1); i-- }
                    } else i++
                }
            }
            while (w.isNotEmpty() && w.last().low in TAIL_DROP) {
                if (w.size >= 2 && "${w[w.size - 2].low} ${w.last().low}" in KEEP_TAIL) break
                w.removeAt(w.size - 1)
            }
            while (w.isNotEmpty() && w.first().low in LEAD_DROP) w.removeAt(0)
            val sb = StringBuilder()
            w.forEachIndexed { k, x ->
                if (k > 0) sb.append(' ')
                // a word that only had a capital because it opened the sentence
                sb.append(x.raw)
                if (x.brk == Brk.COMMA && k < w.size - 1) sb.append(',')
            }
            return sb.toString().replaceFirstChar { it.uppercase() }
        }
    }

    // ------------------------------------------------------------------ category

    private val KEYWORDS: List<Pair<String, Set<String>>> = listOf(
        "health" to setOf("gym", "doctor", "dentist", "medicine", "medicines", "tablet", "tablets", "workout", "yoga", "physio", "checkup", "hospital", "pharmacy", "exercise", "meditate", "walk", "protein", "vitamin", "vitamins"),
        "travel" to setOf("flight", "train", "trip", "hotel", "ticket", "tickets", "visa", "passport", "hostel", "airport", "luggage", "itinerary"),
        "finance" to setOf("pay", "bill", "bills", "emi", "rent", "sip", "tax", "bank", "insurance", "premium", "recharge", "invest", "loan", "gst", "itr", "invoice", "refund", "fd", "policy", "salary", "card", "credit"),
        "work" to setOf("client", "ibp", "sap", "deck", "ppt", "presentation", "standup", "cadence", "office", "timesheet", "demo", "uat", "manager", "team", "sprint", "meeting", "joule", "forecast", "planner", "workshop", "stakeholder", "hypercare"),
        "family" to setOf("mom", "mummy", "mum", "dad", "papa", "sister", "brother", "aai", "baba", "mama", "mami", "family", "uncle", "aunt", "aunty", "grandma", "grandpa", "aaji", "ajoba", "cousin"),
    )

    /** A likely category from the words, or null for the usual one. Only categories that still exist count. */
    fun guessCategory(title: String, data: AppData): String? {
        val words = title.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).toSet()
        val postOffice = "post" in words && "office" in words
        val live = data.categories.map { it.id }.toSet()
        return KEYWORDS.filter { it.first in live }.map { it.first to it.second.count { k -> k in words && !(k == "office" && postOffice) } }.filter { it.second > 0 }.maxByOrNull { it.second }?.first
    }
}
