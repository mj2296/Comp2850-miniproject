package org.jetbrains.amper.ktor

import io.ktor.http.*
import kotlinx.html.*
import java.time.format.DateTimeFormatter

// With no staff chosen, shows a link for each staff member.
// Otherwise shows that person's notifications, newest first.
fun HTML.notificationsPage(staff: String?, staffNames: List<String>, notifications: List<Notification>) {
    head {
        meta { charset = "utf-8" }
        meta { name = "viewport"; content = "width=device-width, initial-scale=1" }
        title { +"Notifications" }
        script { src = "https://cdn.tailwindcss.com" }
    }

    body("bg-gray-100 font-sans") {
        h1("text-2xl font-bold text-center mt-8") {
            +(if (staff == null) "Notifications" else "Notifications for $staff")
        }

        div("max-w-md mx-auto mt-8 p-6 rounded-2xl shadow bg-white") {
            if (staff == null) {
                p("text-gray-600 mb-3") { +"Choose a staff member:" }
                ul("space-y-2") {
                    for (name in staffNames) {
                        li {
                            a(href = "/notifications?staff=${name.encodeURLParameter()}", classes = "text-blue-600 hover:underline") {
                                +name
                            }
                        }
                    }
                }
            } else if (notifications.isEmpty()) {
                p("text-gray-600 text-center") { +"No notifications" }
            } else {
                val timeFormat = DateTimeFormatter.ofPattern("d MMM HH:mm")
                ul("space-y-3") {
                    for (notification in notifications) {
                        li("p-3 rounded-lg bg-yellow-100") {
                            p("text-sm font-medium text-gray-800") { +notification.message }
                            p("text-xs text-gray-600 mt-1") { +"Sent ${notification.createdAt.format(timeFormat)}" }
                        }
                    }
                }
            }
        }
    }
}
