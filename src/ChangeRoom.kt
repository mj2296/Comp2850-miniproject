package org.jetbrains.amper.ktor

import kotlinx.html.*
    
fun HTML.changeRoom(events: List<Event>) {
    head {
        meta {charset = "utf-8"}
        meta {name = "viewport"; content = "width=device-width, initial-scale=1"}
        title {+"Change Room"}
        script {src = "https://cdn.tailwindcss.com"}
    }
        
    body("bg-gray-100 font-sans min-h-screen") {
        h1("text-2xl font-bold text-center mt-8"){
            +"Change room"}
        
        form(
            classes = "max-w-md mx-auto mt-8 p-6 rounded-2xl shadow bg-white",
            action = "/change-room",
            method = FormMethod.post
            ) {
            id = "change-room-form"
            onSubmit = """
                event.preventDefault();
                const form = this;
                fetch(form.action, {
                    method: "POST",
                    body : new FormData(this)
                }).then(response => {
                    if (response.ok) {
                        document.getElementById("saveRoomButton").textContent = "Room submitted!";
                    }
                });
            """.trimIndent()
                
            p("mb-4") {
                label("block text-sm font-medium text-gray-700 mb-1") {
                    htmlFor = "eventId"
                    +"Event"
                }
                select("w-full border border-gray-300 rounded-lg p-2") {
                    id="eventId"
                    name="eventId"
                
                    events.forEach { event ->
                        option {
                            value = event.id.toString()
                            +"${event.module_code} - ${event.date}, ${event.start_time} - ${event.finish_time}, ${event.location}"
                        }
                    }
                }
            }
            p ("mb-6"){
                label("block text-sm font-medium text-gray-700 mb-1"){
                    htmlFor = "room"
                    +"New Room"
                }
                input(classes = "w-full border border-gray-300 rounded-lg p-2") {
                    id = "room"
                    name = "room"
                    required = true
                }
            }
            button(
                classes = "w-full bg-blue-600 hover:bg-blue-700 text-white font-semibold py-2 px-4 rounded-lg",
                type = ButtonType.submit
                ) {
                    id = "saveRoomButton"
                    +"Save room"
                }
        }
    }
}
        

    
