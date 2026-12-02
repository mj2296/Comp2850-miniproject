package org.jetbrains.amper.ktor

import io.ktor.server.application.*
import io.ktor.server.sessions.*
import kotlinx.html.*

// What we keep in the login cookie: just the username
data class UserSession(val username: String)

// DEMO ONLY: a real app would load this secret from config, not from the code
private val SESSION_SECRET = "comp2850-demo-secret-do-not-use-for-real".toByteArray()

fun Application.configureSessions() {
    install(Sessions) {
        cookie<UserSession>("user_session") {
            cookie.path = "/"
            cookie.httpOnly = true
            // the cookie only holds the username
            serializer = object : SessionSerializer<UserSession> {
                override fun serialize(session: UserSession): String = session.username
                override fun deserialize(text: String): UserSession = UserSession(text)
            }
            // signs the cookie so nobody can edit it to log in as someone else
            transform(SessionTransportTransformerMessageAuthentication(SESSION_SECRET))
        }
    }
}

// The logged in user, or null if nobody is logged in
fun ApplicationCall.currentUser(users: UserStore): User? {
    val session = sessions.get<UserSession>() ?: return null
    return users.find(session.username)
}

// The login page has no nav bar, because you can't use the other pages yet
fun HTML.loginPage(message: String?) {
    head {
        meta { charset = "utf-8" }
        meta { name = "viewport"; content = "width=device-width, initial-scale=1" }
        title { +"Log In" }
        script { src = "https://cdn.tailwindcss.com" }
    }

    body("bg-gray-100 font-sans") {
        h1("text-2xl font-bold text-center mt-8") { +"Log In" }

        form(action = "/login", method = FormMethod.post, classes = "max-w-md mx-auto mt-8 p-6 rounded-2xl shadow bg-white") {
            if (message != null) {
                messageBox(message, true)
            }

            p("mb-4") {
                label("block text-sm font-medium text-gray-700 mb-1") {
                    htmlFor = "username"
                    +"Username"
                }
                textInput(name = "username", classes = "w-full border border-gray-300 rounded-lg p-2") {
                    id = "username"
                }
            }

            p("mb-6") {
                label("block text-sm font-medium text-gray-700 mb-1") {
                    htmlFor = "password"
                    +"Password"
                }
                passwordInput(name = "password", classes = "w-full border border-gray-300 rounded-lg p-2") {
                    id = "password"
                }
            }

            button(type = ButtonType.submit, classes = "w-full bg-blue-600 hover:bg-blue-700 text-white font-semibold py-2 px-4 rounded-lg") {
                +"Log in"
            }
        }
    }
}

// Shown when a student tries to open a staff-only page
fun HTML.forbiddenPage(user: User?) {
    page("Not Allowed", activePath = "", user = user) {
        div("max-w-md mx-auto mt-8 p-6 rounded-2xl shadow bg-white text-center") {
            h1("text-2xl font-bold") { +"Not allowed" }
            p("text-gray-600 mt-2") { +"Only staff can change sessions." }
        }
    }
}
