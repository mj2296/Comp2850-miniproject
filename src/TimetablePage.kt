package org.jetbrains.amper.ktor

import io.ktor.server.html.*
import kotlinx.html.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter

val typeClasses = mapOf(
    "Lecture" to "bg-green-100",
    "Tutorial" to "bg-indigo-100",
    "Lab" to "bg-lime-100",
    "Seminar" to "bg-yellow-100"
    )
    
fun HTML.timetablePage(events: List<Event>, today: LocalDate, weekStart: LocalDate) {
    head {
        title("Timetable")
        script(src="https://cdn.tailwindcss.com") {}
    }
    
    body(classes="bg-gray-100 font-sans") {
        h1(classes="text-2xl font-bold text-center mt-8") {
            +"Timetable"
        }

        val grouped = events.groupBy {it.date}.toSortedMap()
        val days = (0L..4L).map {weekStart.plusDays(it)}
        
        div(classes="max-w-6xl mx-auto mt-8 p-6 rounded-2xl shadow bg-white") {
            
            val dateFormat = DateTimeFormatter.ofPattern("d MMM")
            
            div (classes="flex items-center justify-between mb-4") {
                a(href="/timetable?week=${weekStart.minusWeeks(1)}", classes="px-3 rounded hover:bg-gray-100") {
                    +"<"
                }
                span(classes="font-semibold") {
                    +"${weekStart.format(dateFormat)} - ${weekStart.plusDays(4).format(dateFormat)}"
                }
                a(href="/timetable?week=${weekStart.plusWeeks(1)}", classes="px-3 rounded hover:bg-gray-100") {
                    +">"
                }                
            }
            
            table (classes="w-full table-fixed border-collapse") {
                tr {
                    th (classes="w-20") {}
                    for (date in days) {
                        val headStyle = if (date == today) "bg-blue-600 text-white rounded-t-xl" else "text-blue-600"              
                        th (classes="p-2 text-sm font-semibold uppercase $headStyle") {
                            +date.toString()
                        }
                    }
                }
                            
                val hours = 9..17
                val rowH = "(100vh_-_14rem)/${hours.count()}"
                            
                for (hour in hours) {
                    tr (classes="h-[calc($rowH)]") {
                        td(classes="p-2 text-sm text-gray-600") {
                            +"%02d:00".format(hour)
                        }
                        for (date in days) {
                            val dayEvents = grouped[date] ?: emptyList()
                            val starting = dayEvents.firstOrNull {
                                it.start_time.hour == hour
                            }
                            val covered = dayEvents.any {
                                it.start_time.hour < hour && it.finish_time.hour > hour
                            }
                            val columnTint = if (date == today) "bg-blue-50" else ""
                                        
                            if (starting != null) {
                                val colour = typeClasses[starting.type] ?: "bg-gray-100"
                                val span = starting.finish_time.hour - starting.start_time.hour
                                            
                                td(classes="border-t border-gray-200 p-1 align-top $columnTint") {
                                    rowSpan = span.toString()
                                
                                    div (classes="relative group rounded-xl p-2 $colour") {
                                        div(classes="h-[calc($rowH*${span}_-_1.5rem)] overflow-hidden break-words text-xs") {
                                            strong {
                                                +starting.module_code
                                            }
                                            div {
                                                +starting.location
                                            }
                                        }
                                        div(classes="absolute hidden group-hover:block bg-white border px-2 py-1 text-xs rounded-lg shadow z-10") {
                                            div {
                                                strong {
                                                    +"${starting.start_time} - ${starting.finish_time}"
                                                }
                                                div {
                                                    +"${starting.staff_member}"
                                                }
                                                if (starting.previous_location != null) {
                                                    em {
                                                        +"Moved from ${starting.previous_location}"
                                                    }
                                                }
                                            }           
                                        }
                                    }
                                }
                            }
                            else if (!covered) {
                                td (classes="border-t border-gray-200 $columnTint") {}
                            }
                        }
                    }
                }
            }
        }
    }
}