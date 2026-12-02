package org.jetbrains.amper.ktor

import io.ktor.server.application.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.html.respondHtml
import kotlinx.html.*
import java.time.Clock
import java.time.LocalDateTime
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import io.ktor.server.request.*
import io.ktor.http.*

private val MOHAMMED_MODULES = listOf("HIST2105", "HIST2210", "HIST1050")

fun Application.configureRouting(store: TimetableStore, clock: Clock) {
    routing {
        get("/") {
            val now = LocalDateTime.now(clock)
            val event = store.nextSession(MOHAMMED_MODULES, now)
            val today = now.toLocalDate()

            call.respondHtml {
                head {
                    meta { charset = "utf-8" }
                    meta { name = "viewport"; content = "width=device-width, initial-scale=1" }
                    title { +"Next Session" }
                    script { src = "https://cdn.tailwindcss.com" }
                }

                body("bg-gray-100 font-sans") {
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
                        }
                    }
                }

            }
        }
        get("/change-room"){
            val events = store.all()
            call.respondHtml {
                changeRoom(events)
            }
        }
        post("/change-room") {
            val parameters = call.receiveParameters()
            val eventId = parameters["eventId"]!!.toInt()
            val room = parameters["room"]!!
            
            store.changeLocation(eventId, room)
            
            call.respondText("Room updated!")
        }
    }
}

private fun dateLabel(date: LocalDate, today: LocalDate): String {
    return when (date) {
        today -> "Today"
        today.plusDays(1) -> "Tomorrow"
        else -> date.format(DateTimeFormatter.ofPattern("EEE d MMM"))
    }
}