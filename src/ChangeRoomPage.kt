package org.jetbrains.amper.ktor

import kotlinx.html.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter

// e.g. "Mon 23 Nov"
fun shortDate(date: LocalDate): String {
    return date.format(DateTimeFormatter.ofPattern("EEE d MMM"))
}

// Text for one session in the dropdown, e.g. "HIST2105 Lecture – Mon 23 Nov 10:00 – Newlyn SR (1.02)"
fun sessionLabel(event: Event): String {
    return "${event.module_code} ${event.type} – ${shortDate(event.date)} ${event.start_time} – ${event.location}"
}

// Green box for success, red box for errors
fun FlowContent.messageBox(message: String, isError: Boolean) {
    val colour = if (isError) "bg-red-100 text-red-800" else "bg-green-100 text-green-800"
    p("mb-4 p-3 rounded-lg text-sm font-medium $colour") { +message }
}

fun HTML.changeRoomPage(events: List<Event>, rooms: List<String>, user: User?, message: String?, isError: Boolean) {
    page("Change Room", activePath = "/change-room", user = user) {
        h1("text-2xl font-bold text-center mt-8") { +"Change a Session's Room" }

        form(action = "/change-room", method = FormMethod.post, classes = "max-w-md mx-auto mt-8 p-6 rounded-2xl shadow bg-white") {
            if (message != null) {
                messageBox(message, isError)
            }

            p("mb-4") {
                label("block text-sm font-medium text-gray-700 mb-1") {
                    htmlFor = "sessionId"
                    +"Session"
                }
                select("w-full border border-gray-300 rounded-lg p-2") {
                    id = "sessionId"
                    name = "sessionId"
                    for (event in events) {
                        option {
                            value = event.id.toString()
                            +sessionLabel(event)
                        }
                    }
                }
            }

            p("mb-6") {
                label("block text-sm font-medium text-gray-700 mb-1") {
                    htmlFor = "room"
                    +"New room"
                }
                select("w-full border border-gray-300 rounded-lg p-2") {
                    id = "room"
                    name = "room"
                    option {
                        value = ""
                        +"-- Choose a room --"
                    }
                    for (room in rooms) {
                        option {
                            value = room
                            +room
                        }
                    }
                }
            }

            button(type = ButtonType.submit, classes = "w-full bg-blue-600 hover:bg-blue-700 text-white font-semibold py-2 px-4 rounded-lg") {
                +"Send room change"
            }
        }
    }
}
