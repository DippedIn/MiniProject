package com.example

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString

@Serializable
data class CheckIn(
    val date: String,
    val sessionId: String,
    val time: String,
)
private val file = File("checkins.json")
private val history = mutableListOf<CheckIn>()

internal fun loadCheckIns() {
    if (file.exists()) {
        history.clear()
        history += Json.decodeFromString<List<CheckIn>>(file.readText())
    }
}
internal fun isCheckedIn(date: String, sessionId: String): Boolean =
    history.any { it.date == date && it.sessionId == sessionId }

internal fun saveCheckIn(date: String, sessionId: String, time: String) {
    if (isCheckedIn(date, sessionId)) return
    history += CheckIn(date, sessionId, time)
    file.writeText(Json.encodeToString(history.toList()))
}
internal fun history(): List<CheckIn> = history.toList()
internal fun resetCheckIns() {
    history.clear()
    file.writeText(Json.encodeToString(history.toList()))
}
