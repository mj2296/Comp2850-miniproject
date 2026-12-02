package org.jetbrains.amper.ktor

import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.html.*
import io.ktor.server.html.*
import java.time.Clock
import java.time.LocalDateTime
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.DayOfWeek
import java.time.temporal.TemporalAdjusters

private val MOHAMMED_MODULES = listOf("HIST2105", "HIST2210", "HIST1050")

// notifications has a default so older tests can still call configureRouting(store, clock)
fun Application.configureRouting(
    store: TimetableStore,
    clock: Clock,
    notifications: NotificationStore = NotificationStore()
) {
    routing {
        get("/") {
            val now = LocalDateTime.now(clock)
            val event = store.nextSession(MOHAMMED_MODULES, now)
            val today = now.toLocalDate()

            call.respondHtml {
                page("Next Session", activePath = "/") {
                    h1("text-2xl font-bold text-center mt-8") { +"Your Next Session" }
                    if (event == null) {
                        div("max-w-md mx-auto mt-8 p-6 rounded-2xl shadow bg-white text-center") {
                            p("text-gray-600") { +"No upcoming sessions"}
                        }
                        
                    } 
                    else {
                        val start = LocalDateTime.of(event.date, event.start_time)
                        val finish = LocalDateTime.of(event.date, event.finish_time)
                        val isNow = !now.isBefore(start) && now.isBefore(finish)
                        val label = if (isNow) "Now" else "Next"

                        div("max-w-md mx-auto mt-8 p-6 rounded-2xl shadow bg-white") {
                            p("text-sm font-semibold uppercase text-blue-600") { +label }
                            p("text-sm text-gray-600 mt-1") {
                                +"${dateLabel(event.date, today)} | ${event.start_time} - ${event.finish_time}" 
                            }
                            h2("text-3xl font-bold mt-2") { +event.location }
                            p("text-lg font-medium text-gray-800 mt-1") { +event.module_code }
                            p("text-gray-600 mt-1") { +event.staff_member }

                            // Every student on this module sees this, because the page reads the CSV
                            val oldRoom = event.previous_location
                            if (oldRoom != null && oldRoom != event.location) {
                                p("mt-4 p-3 rounded-lg bg-yellow-100 text-yellow-800 text-sm font-medium") {
                                    +"Room changed: this session has moved from $oldRoom to ${event.location}."
                                }
                            }
                        }
                    }
                }
            }
        }
        
        get("/timetable") {
            val today = LocalDate.now(clock)
            val thisMonday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            val weekStart = call.request.queryParameters["week"]
                ?.let {runCatching {LocalDate.parse(it)}.getOrNull()}
                ?.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                ?: thisMonday
            val weekEvents = store.all().filter {it.date in weekStart..weekStart.plusDays(6)}
            
            call.respondHtml {timetablePage(weekEvents, today, weekStart)}
        }

        get("/change-room") {
            call.showChangeRoom(store, clock, null, false)
        }

        post("/change-room") {
            val params = call.receiveParameters()
            val id = params["sessionId"]?.toIntOrNull()
            val room = params["room"]?.trim() ?: ""

            // Only sessions shown in the dropdown can be changed (not finished ones)
            val event = store.upcoming(LocalDateTime.now(clock)).firstOrNull { it.id == id }

            if (event == null) {
                call.showChangeRoom(store, clock, "Please choose a valid session", true, HttpStatusCode.BadRequest)
                return@post
            }
            if (room.isEmpty()) {
                call.showChangeRoom(store, clock, "A room is required", true, HttpStatusCode.BadRequest)
                return@post
            }
            // Stops a hand-made POST from saving a room that isn't in the dropdown
            if (room !in store.allRooms()) {
                call.showChangeRoom(store, clock, "Please choose a room from the list", true, HttpStatusCode.BadRequest)
                return@post
            }
            if (room == event.location) {
                call.showChangeRoom(store, clock, "That session is already in $room", true, HttpStatusCode.BadRequest)
                return@post
            }
            if (!store.changeLocation(event.id, room)) {
                call.showChangeRoom(store, clock, "Sorry, the room couldn't be changed", true, HttpStatusCode.BadRequest)
                return@post
            }

            // Tell whoever teaches the session (lecturer or TA), whatever type it is
            val message = "${event.module_code} ${event.type} on ${shortDate(event.date)} ${event.start_time} moved from ${event.location} to $room"
            notifications.add(Notification(event.staff_member, event.id, message, LocalDateTime.now(clock)))

            call.showChangeRoom(store, clock, "Room changed. Students on ${event.module_code} will now see $room.", false)
        }

        get("/change-time") {
            call.showChangeTime(store, clock, null, false)
        }

        post("/change-time") {
            val params = call.receiveParameters()
            val id = params["sessionId"]?.toIntOrNull()
            val start = params["start"]?.trim() ?: ""
            val finish = params["finish"]?.trim() ?: ""

            // Only sessions shown in the dropdown can be changed (not finished ones)
            val event = store.upcoming(LocalDateTime.now(clock)).firstOrNull { it.id == id }

            if (event == null) {
                call.showChangeTime(store, clock, "Please choose a valid session", true, HttpStatusCode.BadRequest)
                return@post
            }
            val timeError = checkTimes(start, finish)
            if (timeError != null) {
                call.showChangeTime(store, clock, timeError, true, HttpStatusCode.BadRequest)
                return@post
            }
            if (!store.changeTime(event.id, start, finish)) {
                call.showChangeTime(store, clock, "Sorry, the time couldn't be changed", true, HttpStatusCode.BadRequest)
                return@post
            }

            // Tell whoever teaches the session (lecturer or TA), whatever type it is
            val message = "${event.module_code} ${event.type} on ${shortDate(event.date)} changed from " +
                "${event.start_time}–${event.finish_time} to $start–$finish"
            notifications.add(Notification(event.staff_member, event.id, message, LocalDateTime.now(clock)))

            call.showChangeTime(store, clock, "Time changed. ${event.module_code} ${event.type} is now $start–$finish.", false)
        }

        get("/notifications") {
            val staff = call.request.queryParameters["staff"]
            val staffNames = store.all().map { it.staff_member }.distinct().sorted()
            val list = if (staff == null) emptyList() else notifications.forStaff(staff)

            call.respondHtml { notificationsPage(staff, staffNames, list) }
        }
    }
}

// Shows the change time form, with an optional success or error message
private suspend fun ApplicationCall.showChangeTime(
    store: TimetableStore,
    clock: Clock,
    message: String?,
    isError: Boolean,
    status: HttpStatusCode = HttpStatusCode.OK
) {
    val sessions = store.upcoming(LocalDateTime.now(clock))
    respondHtml(status) { changeTimePage(sessions, message, isError) }
}

// Shows the change room form, with an optional success or error message
private suspend fun ApplicationCall.showChangeRoom(
    store: TimetableStore,
    clock: Clock,
    message: String?,
    isError: Boolean,
    status: HttpStatusCode = HttpStatusCode.OK
) {
    val sessions = store.upcoming(LocalDateTime.now(clock))
    respondHtml(status) { changeRoomPage(sessions, store.allRooms(), message, isError) }
}

private fun dateLabel(date: LocalDate, today: LocalDate): String {
    return when (date) {
        today -> "Today"
        today.plusDays(1) -> "Tomorrow"
        else -> date.format(DateTimeFormatter.ofPattern("EEE d MMM"))
    }
}