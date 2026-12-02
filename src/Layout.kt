package org.jetbrains.amper.ktor

import kotlinx.html.*

private val navItems = listOf(
    "/" to "Next Session",
    "/timetable" to "Timetable",
    "/change-room" to "Change room",
    "/change-time" to "Change time",
    "/notifications" to "Notifications"
)

// Only staff see these links
private val staffOnlyPaths = listOf("/change-room", "/change-time")

// user is null when nobody is logged in
fun HTML.page(pageTitle: String, activePath: String, user: User? = null, bodyContent: BODY.() -> Unit) {
    head {
        meta { charset = "utf-8" }
        meta { name = "viewport"; content = "width=device-width, initial-scale=1" }
        title { +pageTitle }
        script { src = "https://cdn.tailwindcss.com" }
    }

    body("bg-gray-100 font-sans") {
        navBar(activePath, user)
        bodyContent()
    }
}

private fun BODY.navBar(activePath: String, user: User?) {
    // Students don't get the staff links
    val items = if (user != null && !user.isStaff()) {
        navItems.filter { it.first !in staffOnlyPaths }
    } else {
        navItems
    }

    nav("bg-white shadow") {
        div("max-w-6xl mx-auto flex items-center gap-2 px-6 py-3") {
            for ((path, label) in items) {
                val style = if (path == activePath) {
                    "bg-blue-600 text-white"
                } else {
                    "text-blue-600 hover:bg-gray-100"
                }

                a(href = path, classes = "px-4 py-2 rounded-xl text-sm font-semibold $style") {
                    +label
                }
            }

            if (user != null) {
                span("ml-auto text-sm text-gray-600") { +user.name }
                a(href = "/logout", classes = "px-4 py-2 rounded-xl text-sm font-semibold text-blue-600 hover:bg-gray-100") {
                    +"Log out"
                }
            }
        }
    }
}
