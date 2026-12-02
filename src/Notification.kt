package org.jetbrains.amper.ktor

import java.time.LocalDateTime

// recipient is the person's name: a student's name from users.csv,
// or a staff_member name from sessions.csv
data class Notification(
    val recipient: String,
    val sessionId: Int,
    val message: String,
    val createdAt: LocalDateTime
)

// Keeps notifications in a plain list in memory.
// NOTE: the list is lost when the server restarts (fine for this sprint).
class NotificationStore {
    private val notifications = mutableListOf<Notification>()

    fun add(notification: Notification) {
        notifications.add(notification)
    }

    // Newest first, because new ones are added to the end of the list
    fun forRecipient(name: String): List<Notification> {
        return notifications.filter { it.recipient == name }.reversed()
    }
}
