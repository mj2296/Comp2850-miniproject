package org.jetbrains.amper.ktor

import java.time.LocalDateTime

data class Notification(
    val staffMember: String,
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
    fun forStaff(staffMember: String): List<Notification> {
        return notifications.filter { it.staffMember == staffMember }.reversed()
    }
}
