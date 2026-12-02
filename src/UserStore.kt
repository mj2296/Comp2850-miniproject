package org.jetbrains.amper.ktor

import java.io.File

data class User(
    val username: String,
    val password: String,
    val name: String,
    val role: String,
    val modules: List<String>
) {
    fun isStaff(): Boolean = role == "staff"
}

// Reads data/users.csv, like TimetableStore reads sessions.csv.
// DEMO ONLY: passwords are plain text. Real passwords must be hashed, never compared like this.
class UserStore(private val path: String) {

    fun all(): List<User> {
        // skip the "#" comment line, then the header row
        val lines = File(path).readLines()
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .drop(1)

        return lines.map { line ->
            val fields = line.split(",")

            User(
                username = fields[0],
                password = fields[1],
                name = fields[2],
                role = fields[3],
                modules = fields.getOrElse(4) { "" }.split(";").filter { it.isNotBlank() }
            )
        }
    }

    fun find(username: String): User? {
        return all().firstOrNull { it.username == username }
    }

    // The user if the username and password match, otherwise null
    fun login(username: String, password: String): User? {
        val user = find(username) ?: return null
        return if (user.password == password) user else null
    }

    fun studentsOn(module: String): List<User> {
        return all().filter { it.role == "student" && module in it.modules }
    }
}
