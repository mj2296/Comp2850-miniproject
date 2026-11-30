package org.jetbrains.amper.ktor

import io.ktor.server.html.*
import kotlinx.html.*

val typeClasses = mapOf(
    "Lecture" to "bg-green-600",
    "Tutorial" to "bg-indigo-400",
    "Lab" to "bg-lime-400",
    "Seminar" to "bg-yellow-100"
    )
    
fun HTML.timetablePage(events: List<Event>) {
    head {
        title("Timetable")
        script(src="https://cdn.tailwindcss.com") {}
    }
    body(classes="bg-gray-100 font-sans") {
        header(classes="bg-gray-300 text-black p-4 text-center") {
            h1(classes="text-xl font-bold") {
                +"Timetable"
            }
        }

        val grouped = events.groupBy {it.date}.toSortedMap()
        
        div(classes="p-6") {
            table (classes="w-full table-fixed border-collapse bg-white") {
                tr {
                    th (classes="w-20 border p-2 bg-gray-200") {}
                    for (date in grouped.keys) {
                        th (classes="border p-2 bg-gray-200") {
                            +date.toString()
                        }
                    }
                }
                            
                val hours = 9..17
                val rowH = "(100vh_-_10rem)/${hours.count()}"
                            
                for (hour in hours) {
                    tr (classes="h-[calc($rowH)]") {
                        td(classes="border p-2 text-sm text-gray-500") {
                            +"%02d:00".format(hour)
                        }
                        for (date in grouped.keys) {
                            val dayEvents = grouped[date] ?: emptyList()
                            val starting = dayEvents.firstOrNull {
                                it.start_time.hour == hour
                            }
                            val covered = dayEvents.any {
                                it.start_time.hour < hour && it.finish_time.hour > hour
                            }
                                        
                            if (starting != null) {
                                val colour = typeClasses[starting.type] ?: "bg-gray-100"
                                val span = starting.finish_time.hour - starting.start_time.hour
                                            
                                td(classes="border p-2 align-top $colour") {
                                    rowSpan = span.toString()
                                
                                    div (classes="relative group") {
                                        div(classes="h-[calc($rowH*${span}_-_1rem)] overflow-hidden break-words text-xs") {
                                            strong {
                                                +starting.module_code
                                            }
                                            div {
                                                +starting.type
                                            }
                                            div {
                                                +starting.location
                                            }
                                        }
                                        div(classes="absolute hidden group-hover:block bg-white border rounded px-2 py-1 text-xs") {
                                            div {
                                                +"${starting.start_time} - ${starting.finish_time}"
                                            }           
                                        }
                                    }
                                }
                            }
                            else if (!covered) {
                                td (classes="border p-2") {}
                            }
                        }
                    }
                }
            }
        }
    }
}