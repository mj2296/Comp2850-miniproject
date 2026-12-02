package org.jetbrains.amper.ktor

import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

// The timetable grid only shows sessions between these times
val DAY_START: LocalTime = LocalTime.of(9, 0)
val DAY_END: LocalTime = LocalTime.of(17, 0)

// Turns "14:00" into a LocalTime, or null if it isn't exactly HH:mm
fun parseTime(text: String): LocalTime? {
    return try {
        LocalTime.parse(text, DateTimeFormatter.ofPattern("HH:mm"))
    } catch (e: DateTimeParseException) {
        null
    }
}

// Returns what's wrong with the new times, or null if they're fine
fun checkTimes(newStart: String, newFinish: String): String? {
    if (newStart.isBlank() || newFinish.isBlank()) return "Start and finish times are required"

    val start = parseTime(newStart)
    val finish = parseTime(newFinish)

    if (start == null || finish == null) return "Times must be in HH:mm format, e.g. 14:00"
    if (!finish.isAfter(start)) return "The finish time must be after the start time"
    if (start.isBefore(DAY_START) || finish.isAfter(DAY_END)) {
        return "Sessions must be between 09:00 and 17:00 so they show on the timetable"
    }
    return null
}

class TimetableStore(private val path: String) {

    fun all(): List<Event> {
        val lines = File(path).readLines().drop(1).filter { it.isNotBlank() }

        return lines.map { line ->
            val fields = line.split(",")

            Event(
                id = fields[0].toInt(),
                staff_member = fields[1],
                module_code = fields[2],
                type = fields[3],
                date = LocalDate.parse(fields[4]),
                start_time = LocalTime.parse(fields[5]),
                finish_time = LocalTime.parse(fields[6]),
                location = fields[7],
                previous_location = fields[8].ifEmpty { null }
            )
        }
    }

    fun find(id: Int): Event? {
        return all().firstOrNull { it.id == id }
    }

    fun changeLocation(id: Int, newLocation: String): Boolean {
        if (newLocation.contains(",")) return false

        val event = find(id) ?: return false

        val updatedEvent = event.copy(
            previous_location = event.location,
            location = newLocation
        )

        val events = all().map {
            if (it.id == id) updatedEvent else it
        }

        val header = "id,staff_member,module_code,type,date,start_time,finish_time,location,previous_location"

        val lines = events.map {
            "${it.id},${it.staff_member},${it.module_code},${it.type},${it.date},${it.start_time},${it.finish_time},${it.location},${it.previous_location ?: ""}"
        }

        File(path).writeText((listOf(header) + lines).joinToString("\n"))

        return true
    }

    fun changeTime(id: Int, newStart: String, newFinish: String): Boolean {
        if (checkTimes(newStart, newFinish) != null) return false

        val start = parseTime(newStart) ?: return false
        val finish = parseTime(newFinish) ?: return false
        val event = find(id) ?: return false

        val updatedEvent = event.copy(start_time = start, finish_time = finish)

        val events = all().map {
            if (it.id == id) updatedEvent else it
        }

        saveAll(events)

        return true
    }

    // Writes every event back to the CSV, in the same format as changeLocation
    private fun saveAll(events: List<Event>) {
        val header = "id,staff_member,module_code,type,date,start_time,finish_time,location,previous_location"

        val lines = events.map {
            "${it.id},${it.staff_member},${it.module_code},${it.type},${it.date},${it.start_time},${it.finish_time},${it.location},${it.previous_location ?: ""}"
        }

        File(path).writeText((listOf(header) + lines).joinToString("\n"))
    }

    fun nextSession(modules: List<String>, now: LocalDateTime): Event? {
        return all()
            .filter { it.module_code in modules }
            .filter { LocalDateTime.of(it.date, it.finish_time).isAfter(now) }
            .sortedBy { LocalDateTime.of(it.date, it.start_time) }
            .firstOrNull()
    }

    // Sessions that haven't finished yet, soonest first
    fun upcoming(now: LocalDateTime): List<Event> {
        return all()
            .filter { LocalDateTime.of(it.date, it.finish_time).isAfter(now) }
            .sortedBy { LocalDateTime.of(it.date, it.start_time) }
    }

    // Every room named in the CSV (current and previous), A-Z, for the room dropdown
    fun allRooms(): List<String> {
        val rooms = mutableListOf<String>()
        for (event in all()) {
            rooms.add(event.location)
            if (event.previous_location != null) {
                rooms.add(event.previous_location)
            }
        }
        return rooms.filter { it.isNotBlank() }.distinct().sorted()
    }
}