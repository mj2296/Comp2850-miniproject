package org.jetbrains.amper.ktor

import kotlinx.html.*
import java.time.format.DateTimeFormatter

// Shows the logged in user's notifications, newest first
fun HTML.notificationsPage(user: User, notifications: List<Notification>) {
    page("Notifications", activePath = "/notifications", user = user) {
        h1("text-2xl font-bold text-center mt-8") { +"Your Notifications" }

        div("max-w-md mx-auto mt-8 p-6 rounded-2xl shadow bg-white") {
            if (notifications.isEmpty()) {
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
