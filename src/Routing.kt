package org.jetbrains.amper.ktor

import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.sessions.*
import kotlinx.html.*
import io.ktor.server.html.*
import java.time.Clock
import java.time.LocalDateTime
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.DayOfWeek
import java.time.temporal.TemporalAdjusters

// Used on the home page when login is switched off (older tests)
private val MOHAMMED_MODULES = listOf("HIST2105", "HIST2210", "HIST1050")

// The extra parameters have defaults so older tests can still call configureRouting(store, clock).
// requireLogin is false in those tests. Application.module() passes true for the real app.
fun Application.configureRouting(
    store: TimetableStore,
    clock: Clock,
    notifications: NotificationStore = NotificationStore(),
    users: UserStore = UserStore("data/users.csv"),
    requireLogin: Boolean = false
) {
    configureSessions()

    routing {
        get("/login") {
            call.respondHtml { loginPage(null) }
        }

        post("/login") {
            val params = call.receiveParameters()
            val username = params["username"]?.trim() ?: ""
            val password = params["password"] ?: ""
            val user = users.login(username, password)

            if (user == null) {
                call.respondHtml(HttpStatusCode.BadRequest) { loginPage("Wrong username or password") }
                return@post
            }

            call.sessions.set(UserSession(user.username))
            call.respondRedirect("/")
        }

        get("/logout") {
            call.sessions.clear<UserSession>()
            call.respondRedirect("/login")
        }

        get("/") {
            val user = call.currentUser(users)
            if (call.sentToLogin(user, requireLogin)) return@get

            val now = LocalDateTime.now(clock)
            val event = store.nextSession(modulesFor(user, store), now)
            val today = now.toLocalDate()

            call.respondHtml {
                page("Next Session", activePath = "/", user = user) {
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
            val user = call.currentUser(users)
            if (call.sentToLogin(user, requireLogin)) return@get

            val today = LocalDate.now(clock)
            val thisMonday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            val weekStart = call.request.queryParameters["week"]
                ?.let {runCatching {LocalDate.parse(it)}.getOrNull()}
                ?.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                ?: thisMonday
            val weekEvents = store.all().filter {it.date in weekStart..weekStart.plusDays(6)}

            call.respondHtml {timetablePage(weekEvents, today, weekStart, user)}
        }

        get("/change-room") {
            val user = call.currentUser(users)
            if (call.sentToLogin(user, requireLogin)) return@get
            if (call.blockedStudent(user)) return@get

            call.showChangeRoom(store, clock, user, null, false)
        }

        post("/change-room") {
            val user = call.currentUser(users)
            if (call.sentToLogin(user, requireLogin)) return@post
            if (call.blockedStudent(user)) return@post

            val params = call.receiveParameters()
            val id = params["sessionId"]?.toIntOrNull()
            val room = params["room"]?.trim() ?: ""

            // Only sessions shown in the dropdown can be changed
            val event = changeableSessions(store, clock, user).firstOrNull { it.id == id }

            if (event == null) {
                call.showChangeRoom(store, clock, user, "Please choose a valid session", true, HttpStatusCode.BadRequest)
                return@post
            }
            if (room.isEmpty()) {
                call.showChangeRoom(store, clock, user, "A room is required", true, HttpStatusCode.BadRequest)
                return@post
            }
            // Stops a hand-made POST from saving a room that isn't in the dropdown
            if (room !in store.allRooms()) {
                call.showChangeRoom(store, clock, user, "Please choose a room from the list", true, HttpStatusCode.BadRequest)
                return@post
            }
            if (room == event.location) {
                call.showChangeRoom(store, clock, user, "That session is already in $room", true, HttpStatusCode.BadRequest)
                return@post
            }
            if (!store.changeLocation(event.id, room)) {
                call.showChangeRoom(store, clock, user, "Sorry, the room couldn't be changed", true, HttpStatusCode.BadRequest)
                return@post
            }

            val message = "${event.module_code} ${event.type} on ${shortDate(event.date)} ${event.start_time} moved from ${event.location} to $room"
            notifyEveryone(event, message, users, notifications, clock)

            call.showChangeRoom(store, clock, user, "Room changed. Students on ${event.module_code} will now see $room.", false)
        }

        get("/change-time") {
            val user = call.currentUser(users)
            if (call.sentToLogin(user, requireLogin)) return@get
            if (call.blockedStudent(user)) return@get

            call.showChangeTime(store, clock, user, null, false)
        }

        post("/change-time") {
            val user = call.currentUser(users)
            if (call.sentToLogin(user, requireLogin)) return@post
            if (call.blockedStudent(user)) return@post

            val params = call.receiveParameters()
            val id = params["sessionId"]?.toIntOrNull()
            val start = params["start"]?.trim() ?: ""
            val finish = params["finish"]?.trim() ?: ""

            // Only sessions shown in the dropdown can be changed
            val event = changeableSessions(store, clock, user).firstOrNull { it.id == id }

            if (event == null) {
                call.showChangeTime(store, clock, user, "Please choose a valid session", true, HttpStatusCode.BadRequest)
                return@post
            }
            val timeError = checkTimes(start, finish)
            if (timeError != null) {
                call.showChangeTime(store, clock, user, timeError, true, HttpStatusCode.BadRequest)
                return@post
            }
            if (!store.changeTime(event.id, start, finish)) {
                call.showChangeTime(store, clock, user, "Sorry, the time couldn't be changed", true, HttpStatusCode.BadRequest)
                return@post
            }

            val message = "${event.module_code} ${event.type} on ${shortDate(event.date)} changed from " +
                "${event.start_time}–${event.finish_time} to $start–$finish"
            notifyEveryone(event, message, users, notifications, clock)

            call.showChangeTime(store, clock, user, "Time changed. ${event.module_code} ${event.type} is now $start–$finish.", false)
        }

        get("/notifications") {
            val user = call.currentUser(users)
            // Notifications belong to a person, so this page always needs someone logged in
            if (user == null) {
                call.respondRedirect("/login")
                return@get
            }

            call.respondHtml { notificationsPage(user, notifications.forRecipient(user.name)) }
        }
    }
}

// Sends the browser to /login if login is required and nobody is logged in.
// Returns true if the route should stop here.
private suspend fun ApplicationCall.sentToLogin(user: User?, requireLogin: Boolean): Boolean {
    if (requireLogin && user == null) {
        respondRedirect("/login")
        return true
    }
    return false
}

// Shows a 403 page if a student tries to change sessions.
// Returns true if the route should stop here.
private suspend fun ApplicationCall.blockedStudent(user: User?): Boolean {
    if (user != null && !user.isStaff()) {
        respondHtml(HttpStatusCode.Forbidden) { forbiddenPage(user) }
        return true
    }
    return false
}

// Which modules the home page looks at
private fun modulesFor(user: User?, store: TimetableStore): List<String> {
    if (user == null) return MOHAMMED_MODULES
    if (user.isStaff()) {
        // the modules they teach
        return store.all().filter { it.staff_member == user.name }.map { it.module_code }.distinct()
    }
    return user.modules
}

// Sessions that can be changed: not finished yet, and only your own if you're staff
private fun changeableSessions(store: TimetableStore, clock: Clock, user: User?): List<Event> {
    val sessions = store.upcoming(LocalDateTime.now(clock))
    if (user == null) return sessions
    return sessions.filter { it.staff_member == user.name }
}

// Tells the session's staff member (lecturer or TA) and every student on that module
private fun notifyEveryone(event: Event, message: String, users: UserStore, notifications: NotificationStore, clock: Clock) {
    val now = LocalDateTime.now(clock)
    notifications.add(Notification(event.staff_member, event.id, message, now))
    for (student in users.studentsOn(event.module_code)) {
        notifications.add(Notification(student.name, event.id, message, now))
    }
}

// Shows the change time form, with an optional success or error message
private suspend fun ApplicationCall.showChangeTime(
    store: TimetableStore,
    clock: Clock,
    user: User?,
    message: String?,
    isError: Boolean,
    status: HttpStatusCode = HttpStatusCode.OK
) {
    val sessions = changeableSessions(store, clock, user)
    respondHtml(status) { changeTimePage(sessions, user, message, isError) }
}

// Shows the change room form, with an optional success or error message
private suspend fun ApplicationCall.showChangeRoom(
    store: TimetableStore,
    clock: Clock,
    user: User?,
    message: String?,
    isError: Boolean,
    status: HttpStatusCode = HttpStatusCode.OK
) {
    val sessions = changeableSessions(store, clock, user)
    respondHtml(status) { changeRoomPage(sessions, store.allRooms(), user, message, isError) }
}

private fun dateLabel(date: LocalDate, today: LocalDate): String {
    return when (date) {
        today -> "Today"
        today.plusDays(1) -> "Tomorrow"
        else -> date.format(DateTimeFormatter.ofPattern("EEE d MMM"))
    }
}
