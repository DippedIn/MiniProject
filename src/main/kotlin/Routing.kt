package com.example

import io.ktor.http.ContentType
import io.ktor.server.application.*
import io.ktor.server.http.content.*
import io.ktor.server.request.receiveParameters
import io.ktor.server.response.*
import io.ktor.server.routing.*
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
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

private data class Reminder(val sessionId: String, val title: String, val body: String)

private data class Snapshot(
    val now: Long,
    val reminders: List<Reminder>,
    val checkedIn: Set<String>,
    val debug: Boolean,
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

private val offsets = listOf(-15, -10, -5, 0, 5)
private val dayNames = listOf("Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday")
private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")
private val dateFormatter = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.ENGLISH)
private val inputFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm")

private val lock = Any()
private var simAnchor = 0L
private var realAnchor = 0L
private var debug = false
private var lastTick = System.currentTimeMillis() - 1000
private val fired = HashSet<String>()
private val checkedIn = HashSet<String>()

fun Application.configureRouting() {
    routing {
        get("/") {
            call.respondText(page(tick()), ContentType.Text.Html)
        }

        post("/control") {
            val form = call.receiveParameters()
            when (form["action"]) {
                "set" -> form["value"]?.let { value ->
                    runCatching {
                        setDebugTime(LocalDateTime.parse(value).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
                    }
                }
                "real" -> useRealTime()
            }
            call.respondRedirect("/")
        }

        post("/check-in") {
            call.receiveParameters()["session"]?.let(::checkIn)
            call.respondRedirect("/")
        }

        staticResources("/", "static")
    }
}

private fun tick(): Snapshot = synchronized(lock) {
    val now = nowUnsafe()
    val reminders = mutableListOf<Reminder>()
    if (now > lastTick) {
        for (day in listOf(dayKey(lastTick), dayKey(now)).distinct().map(LocalDate::parse)) {
            for (session in sessions) {
                if (session.day != dayNumber(day)) continue
                val key = "$day|${session.id}"
                if (key in checkedIn) continue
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
        }
        lastTick = now
    } else {
        lastTick = now
    }
    Snapshot(now, reminders, checkedIn.toSet(), debug)
}

private fun setDebugTime(ms: Long): Unit = synchronized(lock) {
    simAnchor = ms
    realAnchor = System.currentTimeMillis()
    debug = true
    lastTick = ms - 1000
    fired.clear()
    checkedIn.clear()
}

private fun useRealTime(): Unit = synchronized(lock) {
    debug = false
    lastTick = System.currentTimeMillis() - 1000
    fired.clear()
    checkedIn.clear()
}

private fun checkIn(sessionId: String): Unit = synchronized(lock) {
    val day = dayKey(nowUnsafe())
    val date = LocalDate.parse(day)
    val session = sessions.firstOrNull { it.id == sessionId && it.day == dayNumber(date) } ?: return
    checkedIn += "$day|$sessionId"
}

private fun nowUnsafe(): Long =
    if (debug) simAnchor + (System.currentTimeMillis() - realAnchor) else System.currentTimeMillis()

private fun page(snapshot: Snapshot): String = """
<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8">
  <title>Check in Reminder</title>
  <link rel="stylesheet" href="style.css">
</head>
<body>
  <h1>Check in Reminder</h1>
  <b>${fmtTime(snapshot.now)}</b>

  <main>
    <section class="controls">
    <h2>Clock</h2>
    <form method="post" action="/control">
      <input type="datetime-local" name="value" value="${inputValue(snapshot.now)}">
      <button type="submit" name="action" value="set">Set time</button>
    </form>
    </section>

    <section class="timetable">
    <h2>Timetable</h2>
${timetable(snapshot.now)}
    </section>
  </main>

${dialog(snapshot.reminders)}
</body>
</html>
""".trimIndent()

private fun timetable(now: Long): String {
    val date = localDate(now)
    val lines = mutableListOf<String>()
    for (day in 1..5) {
        val daySessions = sessions.filter { it.day == day }.sortedBy { it.start }
        if (daySessions.isEmpty()) continue
        val today = dayNumber(date) == day
        lines += """  <h3>${dayNames[day]}${if (today) " [TODAY]" else ""}</h3>"""
        for (session in daySessions) {
            val state = if (today) sessionState(session, date, now) else ""
            val cls = listOf("session", state).filter { it.isNotBlank() }.joinToString(" ")
            lines += """  <div class="$cls">${session.start}–${session.end} ${escapeHtml(session.name)} · ${escapeHtml(session.location)}</div>"""
        }
    }
    return lines.joinToString("\n")
}

private fun dialog(reminders: List<Reminder>): String {
    if (reminders.isEmpty()) return ""
    val cards = reminders.joinToString("\n") { item ->
        """
    <div class="reminder">
      <strong>${escapeHtml(item.title)}</strong>
      <span>${escapeHtml(item.body)}</span>
${checkInForm(item.sessionId)}
    </div>""".trimIndent()
    }
    return """
<dialog id="reminder" open>
  <h2>Check in reminder</h2>
$cards
  <form method="dialog"><button type="submit">Close</button></form>
</dialog>""".trimIndent()
}

private fun checkInForm(sessionId: String): String = """
    <form method="post" action="/check-in">
      <input type="hidden" name="session" value="${escapeHtml(sessionId)}">
      <button type="submit">Check in</button>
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

private fun describeOffset(offset: Int): String = when {
    offset < 0 -> "ends in ${-offset} minutes"
    offset == 0 -> "has just ended"
    else -> "ended $offset minutes ago"
}

private fun dayNumber(date: LocalDate): Int = date.dayOfWeek.value % 7
private fun dayKey(ms: Long): String = localDate(ms).toString()
private fun localDate(ms: Long): LocalDate = LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), ZoneId.systemDefault()).toLocalDate()
private fun fmtTime(ms: Long): String = LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), ZoneId.systemDefault()).format(timeFormatter)
private fun fmtDate(ms: Long): String = LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), ZoneId.systemDefault()).format(dateFormatter)
private fun inputValue(ms: Long): String = LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), ZoneId.systemDefault()).format(inputFormatter)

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












































// 300 lines! ooooohhhhhhhhh