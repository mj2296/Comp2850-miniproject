package org.jetbrains.amper.ktor

import kotlinx.html.*

// Text for one session in the dropdown, e.g. "HIST2210 Tutorial – Wed 25 Nov 15:00–16:00"
fun sessionTimeLabel(event: Event): String {
    return "${event.module_code} ${event.type} – ${shortDate(event.date)} ${event.start_time}–${event.finish_time}"
}

fun HTML.changeTimePage(events: List<Event>, message: String?, isError: Boolean) {
    head {
        meta { charset = "utf-8" }
        meta { name = "viewport"; content = "width=device-width, initial-scale=1" }
        title { +"Change Time" }
        script { src = "https://cdn.tailwindcss.com" }
    }

    body("bg-gray-100 font-sans") {
        h1("text-2xl font-bold text-center mt-8") { +"Change a Session's Time" }

        form(action = "/change-time", method = FormMethod.post, classes = "max-w-md mx-auto mt-8 p-6 rounded-2xl shadow bg-white") {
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
                            +sessionTimeLabel(event)
                        }
                    }
                }
            }

            div("mb-6 flex gap-4") {
                p("flex-1") {
                    label("block text-sm font-medium text-gray-700 mb-1") {
                        htmlFor = "start"
                        +"New start (09:00 – 17:00)"
                    }
                    timeInput(name = "start", classes = "w-full border border-gray-300 rounded-lg p-2") {
                        id = "start"
                    }
                }
                p("flex-1") {
                    label("block text-sm font-medium text-gray-700 mb-1") {
                        htmlFor = "finish"
                        +"New finish"
                    }
                    timeInput(name = "finish", classes = "w-full border border-gray-300 rounded-lg p-2") {
                        id = "finish"
                    }
                }
            }

            button(type = ButtonType.submit, classes = "w-full bg-blue-600 hover:bg-blue-700 text-white font-semibold py-2 px-4 rounded-lg") {
                +"Send time change"
            }
        }
    }
}
