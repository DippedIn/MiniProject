package com.example

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private data class ClassSession(
    val id: String,
    val name: String,
    val day: Int,
    val start: String,
    val end: String,
    val location: String,
)

private data class TimetableEntry(
    val date: LocalDate,
    val session: ClassSession,
    val start: Long,
    val end: Long,
)

internal data class Reminder(val sessionId: String?, val title: String, val body: String)

internal data class Snapshot(
    val now: Long,
    val reminders: List<Reminder>,
)

private val sessions = listOf(
    ClassSession("mon-1", "COMP287001/TUT 1/03", 1, "11:00", "12:00", "EC Stoner SR (7.78)"),
    ClassSession("mon-2", "COMP287001/LAB 1/03", 1, "12:00", "13:00", "Clarendon Building Cluster (GR.07)"),
    ClassSession("mon-3", "COMP Maths Lunch 1/01 JA", 1, "13:00", "14:00", "William Bragg SR (GR.18)"),
    ClassSession("mon-4", "COMP287001/LEC 2/01", 1, "14:00", "16:00", "Chemistry LT A (2.15)"),
    ClassSession("tue-1", "COMP286001/LEC 2/01", 2, "09:00", "11:00", "Chemistry LT A (2.15)"),
    ClassSession("tue-2", "COMP285001/LEC 1/02", 2, "13:00", "15:00", "William Bragg Computing UG teaching lab (2.05)"),
    ClassSession("tue-3", "COMP286001/LAB 1/03", 2, "16:00", "18:00", "Chemical and Process Engineering Cluster (GR.06)"),
    ClassSession("wed-1", "COMP287001/LEC 1/01", 3, "10:00", "12:00", "Chemistry LT A (2.15)"),
    ClassSession("wed-2", "COMP Maths Lunch 2/01 JA", 3, "13:00", "14:00", "William Bragg SR (GR.18)"),
    ClassSession("thu-1", "COMP286001/LEC 1/01", 4, "11:00", "13:00", "Michael Sadler RBLT (LG.X04)"),
    ClassSession("thu-2", "COMP285001/LEC 2/02", 4, "14:00", "16:00", "Baines Wing SR (4.12)"),
)

private val offsets = listOf(-15, -10, -5)
private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")
private val monthFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)
private val sessionDateFormatter = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH)

private val fixedNow = LocalDateTime.of(2026, 11, 2, 12, 0)
    .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

private val lock = Any()
private var simAnchor = 0L
private var realAnchor = 0L
private var debug = false
private var lastTick = System.currentTimeMillis() - 1000
private val fired = HashSet<String>()
private val checkedIn = HashSet<String>()

internal fun tick(): Snapshot = synchronized(lock) {
    val now = nowUnsafe()
    val reminders = mutableListOf<Reminder>()
    if (now > lastTick) {
        for (day in listOf(dayKey(lastTick), dayKey(now)).distinct().map(LocalDate::parse)) {
            for (session in sessions) {
                if (session.day != dayNumber(day)) continue
                val key = "$day|${session.id}"
                if (key in checkedIn || isCheckedIn(day.toString(), session.id)) continue
                for (offset in offsets) {
                    val at = atTime(day, session.end) + offset * 60_000L
                    if (at <= lastTick || at > now || !fired.add("$key|$offset")) continue
                    reminders += Reminder(
                        session.id,
                        "${session.name} ${describeOffset(offset)}",
                        "${session.location} · ${session.start}–${session.end}",
                    )
                }
            }
            endOfDayReminder(day, lastTick, now)?.let { reminders += it }
        }
        lastTick = now
    } else {
        lastTick = now
    }
    Snapshot(now, reminders)
}

internal fun setDebugTime(date: String?, hour: String?, minute: String?) {
    runCatching {
        val day = date?.let(LocalDate::parse) ?: localDate(nowUnsafe())
        val time = day.atTime(hour?.toInt() ?: 0, minute?.toInt() ?: 0)
        setDebugTime(time.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
    }
}

internal fun setDebugTime(ms: Long): Unit = synchronized(lock) {
    simAnchor = ms
    realAnchor = System.currentTimeMillis()
    debug = true
    lastTick = ms - 1000
    fired.clear()
    checkedIn.clear()
}

internal fun checkIn(sessionId: String): Unit = synchronized(lock) {
    val day = dayKey(nowUnsafe())
    val date = LocalDate.parse(day)
    val session = sessions.firstOrNull { it.id == sessionId && it.day == dayNumber(date) } ?: return
    checkedIn += "$day|$sessionId"
    saveCheckIn(day, sessionId, fmtTime(nowUnsafe()))
}

private fun nowUnsafe(): Long =
    if (debug) simAnchor + (System.currentTimeMillis() - realAnchor) else fixedNow

internal fun page(snapshot: Snapshot, month: String? = null): String = """
<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8">
  <title>Check in Reminder and Timetable view</title>
  <link rel="stylesheet" href="style.css">
</head>
<body>
  <h1>UniLeeds</h1>
  <b>${fmtTime(snapshot.now)}</b>

  <main>
    <section class="controls">
    <h2>Date/time picker <small>[debug only]</small></h2>
${controls(snapshot.now, month)}
${checkInButton(snapshot.now)}
${resetButton()}
    </section>

    <section class="timetable">
    <h2>Timetable view</h2>
    <div class="scroll-box">
    ${timetable(snapshot.now, month)}
    </div>
    </section>
  </main>

${dialog(snapshot.reminders)}
</body>
</html>
""".trimIndent()

private fun controls(now: Long, month: String?): String {
    val ldt = LocalDateTime.ofInstant(Instant.ofEpochMilli(now), ZoneId.systemDefault())
    return """
    <form method="post" action="/control">
      <input type="hidden" name="action" value="set">
${calendar(now, month)}
      <label class="clock-time">Time
        <select name="hour">${options(24, ldt.hour)}</select> :
        <select name="minute">${options(60, ldt.minute)}</select>
      </label>
      <button type="submit">Set time</button>
    </form>
""".trimIndent()
}

private fun calendar(now: Long, month: String?): String {
    val date = localDate(now)
    val view = month?.let { runCatching { YearMonth.parse(it) }.getOrNull() } ?: YearMonth.from(date)
    val lines = mutableListOf<String>()
    lines += """      <div class="cal-header">
        <a class="cal-nav" href="/?month=${view.minusMonths(1)}" aria-label="Previous month">‹</a>
        <span>${view.format(monthFormatter)}</span>
        <a class="cal-nav" href="/?month=${view.plusMonths(1)}" aria-label="Next month">›</a>
      </div>"""
    lines += """      <div class="cal-grid">"""
    for (name in listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")) {
        lines += """        <span class="cal-weekday">$name</span>"""
    }
    val firstOffset = view.atDay(1).dayOfWeek.value % 7
    repeat(firstOffset) { lines += """        <span></span>""" }
    for (day in 1..view.lengthOfMonth()) {
        val d = view.atDay(day)
        val selected = if (d == date) " selected" else ""
        lines += """        <button type="submit" name="date" value="$d" class="cal-day$selected">$day</button>"""
    }
    lines += """      </div>"""
    return """      <div class="calendar">
${lines.joinToString("\n")}
      </div>"""
}

private fun options(count: Int, selected: Int): String =
    (0 until count).joinToString("") { value ->
        val sel = if (value == selected) " selected" else ""
        """<option value="$value"$sel>${"%02d".format(value)}</option>"""
    }

private fun state(entry: TimetableEntry, now: Long, nextStart: Long?): String = when {
    entry.end <= now -> "previous"
    isCheckedIn(entry.date.toString(), entry.session.id) -> "current_checked_in"
    entry.start <= now -> "current"
    entry.start == nextStart -> "next"
    else -> ""
}

    
private fun timetable(now: Long, month: String?): String {
    val today = localDate(now)
    val view = month?.let { runCatching { YearMonth.parse(it) }.getOrNull() } ?: YearMonth.from(today)
    val entries = buildList {
        for (day in 1..view.lengthOfMonth()) {
            val date = view.atDay(day)
            for (session in sessions.filter { it.day == dayNumber(date) }) {
                add(TimetableEntry(date, session, atTime(date, session.start), atTime(date, session.end)))
            }
        }
    }.filter { it.date >= today }.sortedBy { it.start }
    val nextStart = entries.firstOrNull { it.start > now }?.start

    val lines = mutableListOf<String>()
    var shownDate: LocalDate? = null
    for (entry in entries) {
        if (entry.date != shownDate) {
            shownDate = entry.date
            val isToday = entry.date == today
            lines += """  <h3>${entry.date.format(sessionDateFormatter)}${if (isToday) " [TODAY]" else ""}</h3>"""
        }
        val cls = listOf("session", state(entry, now, nextStart)).filter { it.isNotBlank() }.joinToString(" ")
        lines += """  <div class="$cls">${entry.session.start}–${entry.session.end} ${escapeHtml(entry.session.name)} · ${escapeHtml(entry.session.location)}</div>"""
    }
    return lines.joinToString("\n")
    for (day in 1..view.lengthOfMonth()) {
        val date = view.atDay(day)
        val daySessions = sessions.filter { it.day == dayNumber(date) }.sortedBy { it.start }
        if (daySessions.isEmpty()) continue
        val isToday = date == today
        lines += """  <h3>${date.format(sessionDateFormatter)}${if (isToday) " [TODAY]" else ""}</h3>"""
        for (session in daySessions) {
            val state = if (isToday) sessionState(session, date, now) else ""
            val cls = listOf("session", state).filter { it.isNotBlank() }.joinToString(" ")
            lines += """  <div class="$cls">${session.start}–${session.end} ${escapeHtml(session.name)} · ${escapeHtml(session.location)}</div>"""
        }
    }
    
    return lines.joinToString("\n")
}

private fun dialog(reminders: List<Reminder>): String {
    if (reminders.isEmpty()) return ""
    val cards = reminders.joinToString("\n") { item ->
        val action = item.sessionId?.let { checkInForm(it) } ?: webCheckInLink()
        """
    <div class="reminder">
      <strong>${escapeHtml(item.title)}</strong>
      <span>${escapeHtml(item.body)}</span>
$action
    </div>""".trimIndent()
    }
    return """
<dialog id="reminder" open>
  <h2>Check in reminder</h2>
$cards
  <form method="dialog"><button type="submit">Close</button></form>
</dialog>""".trimIndent()
}

private fun webCheckInLink(): String =
    """<a href="$WEB_CHECK_IN_URL" target="_blank" rel="noopener">Use web check in</a>"""

private fun currentSession(now: Long): ClassSession? {
    val date = localDate(now)
    return sessions.firstOrNull {
        it.day == dayNumber(date) &&
                atTime(date, it.start) <= now && now < atTime(date, it.end)
    }
}

private fun checkInButton(now: Long): String {
    val session = currentSession(now)
        ?: return """<button type="button" class="check-in">Check In</button>"""

    return """
    <form method="post" action="/check-in">
      <input type="hidden" name="session" value="${escapeHtml(session.id)}">
      <button type="submit" class="check-in">Check In</button>
    </form>""".trimIndent()
}

private fun checkInForm(sessionId: String): String = """
    <form method="post" action="/check-in">
      <input type="hidden" name="session" value="${escapeHtml(sessionId)}">
      <button type="submit">Check in</button>
    </form>""".trimIndent()

private fun resetButton(): String = """
    <form method="post" action="/reset">
      <button type="submit" class="reset">Reset check ins</button>
    </form>""".trimIndent()

private fun sessionState(session: ClassSession, date: LocalDate, now: Long): String {
    val start = atTime(date, session.start)
    val end = atTime(date, session.end)
    return when {
        now >= end -> "done"
        now >= start -> "live"
        else -> ""
    }
}

private fun atTime(day: LocalDate, hhmm: String): Long {
    val (hour, minute) = hhmm.split(":").map(String::toInt)
    return day.atTime(hour, minute).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
}

private const val END_OF_DAY = "20:00"
private const val WEB_CHECK_IN_URL = "https://students.leeds.ac.uk/attendance-absences/doc/check-into-teaching-session"

private fun endOfDayReminder(day: LocalDate, from: Long, to: Long): Reminder? {
    val at = atTime(day, END_OF_DAY)
    if (at <= from || at > to || !fired.add("$day|eod")) return null

    val missed = sessions
        .filter { it.day == dayNumber(day) && atTime(day, it.end) <= at }
        .filter { "$day|${it.id}" !in checkedIn && !isCheckedIn(day.toString(), it.id) }
        .sortedBy { it.start }
    if (missed.isEmpty()) return null

    val noun = if (missed.size == 1) "class" else "classes"
    return Reminder(
        sessionId = null,
        title = "You didn't check into ${missed.size} $noun today",
        body = missed.joinToString("\n") { "${it.start}–${it.end} ${it.name}" },
    )
}
private fun describeOffset(offset: Int): String = when {
    offset < 0 -> "ends in ${-offset} minutes"
    offset == 0 -> "has just ended"
    else -> "ended $offset minutes ago"
}

private fun dayNumber(date: LocalDate): Int = date.dayOfWeek.value % 7
private fun dayKey(ms: Long): String = localDate(ms).toString()
private fun localDate(ms: Long): LocalDate = LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), ZoneId.systemDefault()).toLocalDate()
private fun fmtTime(ms: Long): String = LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), ZoneId.systemDefault()).format(timeFormatter)

private fun escapeHtml(value: String): String = buildString(value.length) {
    for (char in value) {
        when (char) {
            '&' -> append("&amp;")
            '<' -> append("&lt;")
            '>' -> append("&gt;")
            '"' -> append("&quot;")
            '\'' -> append("&#39;")
            else -> append(char)
        }
    }
}
