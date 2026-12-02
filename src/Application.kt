package org.jetbrains.amper.ktor

import io.ktor.server.application.*
import java.time.Clock
import java.time.LocalDateTime
import java.time.ZoneId

private val DEMO_NOW: LocalDateTime? = null

fun main(args: Array<String>) {
    io.ktor.server.netty.EngineMain.main(args)
}

fun Application.module() {
    // Tests can point these at temp copies with app.sessionsFile / app.usersFile
    val sessionsFile = environment.config.propertyOrNull("app.sessionsFile")?.getString() ?: "data/sessions.csv"
    val usersFile = environment.config.propertyOrNull("app.usersFile")?.getString() ?: "data/users.csv"

    val store = TimetableStore(sessionsFile)
    val users = UserStore(usersFile)
    val notifications = NotificationStore()
    val zone = ZoneId.of("Europe/London")
    val clock = if (DEMO_NOW != null) {
        Clock.fixed(DEMO_NOW.atZone(zone).toInstant(), zone)
    } else {
        Clock.system(zone)
    }
    configureRouting(store, clock, notifications, users, requireLogin = true)
}