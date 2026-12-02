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
    val store = TimetableStore("data/sessions.csv")
    val notifications = NotificationStore()
    val zone = ZoneId.of("Europe/London")
    val clock = if (DEMO_NOW != null) {
        Clock.fixed(DEMO_NOW.atZone(zone).toInstant(), zone)
    } else {
        Clock.system(zone)
    }
    configureRouting(store, clock, notifications)
}