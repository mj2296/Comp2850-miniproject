package org.jetbrains.amper.ktor

import io.ktor.server.application.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.html.*

fun Application.configureRouting() {
    routing {
        get("/") {
            val events = TimetableStore("data/sessions.csv").all()
            call.respondHtml {timetablePage(events)}
        }
    }
}
