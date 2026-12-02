package org.jetbrains.amper.ktor

import kotlinx.html.*

private val navItems = listOf(
    "/" to "Next Session",
    "/timetable" to "Timetable",
    "/change-room" to "Change room",
    "/change-time" to "Change time",
    "/notifications" to "Notifications"
)

fun HTML.page(pageTitle: String, activePath: String, bodyContent: BODY.() -> Unit) {
    head {
        meta { charset = "utf-8" }
        meta { name = "viewport"; content = "width=device-width, initial-scale=1" }
        title { +pageTitle }
        script { src = "https://cdn.tailwindcss.com" }
    }

    body("bg-gray-100 font-sans") {
        navBar(activePath)
        bodyContent()
    }
}

private fun BODY.navBar(activePath: String) {
    nav("bg-white shadow") {
        div("max-w-6xl mx-auto flex gap-2 px-6 py-3") {
            for ((path, label) in navItems) {
                val style = if (path == activePath) {
                    "bg-blue-600 text-white"
                } else {
                    "text-blue-600 hover:bg-gray-100"
                }

                a(href = path, classes = "px-4 py-2 rounded-xl text-sm font-semibold $style") {
                    +label
                }
            }
        }
    }
}
