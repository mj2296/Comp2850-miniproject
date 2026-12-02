package org.jetbrains.amper.ktor

import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.http.parameters
import io.ktor.server.config.MapApplicationConfig
import io.ktor.server.testing.testApplication
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path
import java.time.Clock
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlin.test.*

class TaNotificationTest {

    @TempDir
    lateinit var tempDir: Path

    private val zone = ZoneId.of("Europe/London")
    private val now = LocalDateTime.of(2026, 11, 23, 9, 0)

    // Session 6 is a tutorial: Jacopo Peabody, HIST2210, Wed 25 Nov 15:00-16:00, Worsley SR (9.59)
    private val tutorialId = "6"
    private val ta = "Jacopo Peabody"

    // Session 1 is a lecture: Anna McFarlane, HIST2105, Mon 23 Nov 10:00-11:00
    private val lectureId = "1"

    // Copies the real CSV into a temp folder so tests never change data/sessions.csv
    private fun csvCopy(): File {
        val copy = tempDir.resolve("sessions.csv").toFile()
        File("data/sessions.csv").copyTo(copy, overwrite = true)
        return copy
    }

    private fun clockAt(time: LocalDateTime): Clock =
        Clock.fixed(time.atZone(zone).toInstant(), zone)

    // changeTime

    @Test
    fun `changeTime updates the start and finish times`() {
        val csv = csvCopy()

        assertTrue(TimetableStore(csv.path).changeTime(6, "14:00", "15:00"))

        val updated = TimetableStore(csv.path).find(6)
        assertNotNull(updated)
        assertEquals(LocalTime.of(14, 0), updated.start_time)
        assertEquals(LocalTime.of(15, 0), updated.finish_time)
        assertEquals("Worsley SR (9.59)", updated.location)
    }

    @Test
    fun `changeTime returns false for an unknown id`() {
        val store = TimetableStore(csvCopy().path)

        assertFalse(store.changeTime(999, "14:00", "15:00"))
    }

    @Test
    fun `changeTime returns false for a bad time format`() {
        val store = TimetableStore(csvCopy().path)

        assertFalse(store.changeTime(6, "2pm", "15:00"))
        assertFalse(store.changeTime(6, "9:00", "10:00"))
        assertFalse(store.changeTime(6, "14:00", "15:00:30"))
        assertFalse(store.changeTime(6, "25:00", "15:00"))
        assertEquals(LocalTime.of(15, 0), store.find(6)?.start_time)
    }

    @Test
    fun `changeTime returns false when the finish isn't after the start`() {
        val store = TimetableStore(csvCopy().path)

        assertFalse(store.changeTime(6, "15:00", "14:00"))
        assertFalse(store.changeTime(6, "15:00", "15:00"))
        assertEquals(LocalTime.of(15, 0), store.find(6)?.start_time)
    }

    @Test
    fun `changeTime returns false outside 09 00 to 17 00`() {
        val store = TimetableStore(csvCopy().path)

        assertFalse(store.changeTime(6, "08:00", "09:00"))
        assertFalse(store.changeTime(6, "16:00", "18:00"))
        assertEquals(LocalTime.of(15, 0), store.find(6)?.start_time)

        // the edges of the day are allowed
        assertTrue(store.changeTime(6, "09:00", "17:00"))
    }

    // Notifications

    @Test
    fun `a tutorial room change creates one notification for the TA`() = testApplication {
        val notifications = NotificationStore()
        environment { config = MapApplicationConfig() }
        application { configureRouting(TimetableStore(csvCopy().path), clockAt(now), notifications) }

        client.submitForm("/change-room", parameters {
            append("sessionId", tutorialId)
            append("room", "Newlyn SR (1.02)")
        })

        val list = notifications.forStaff(ta)
        assertEquals(1, list.size)
        assertEquals(6, list[0].sessionId)
        assertTrue(list[0].message.contains("HIST2210 Tutorial"))
        assertTrue(list[0].message.contains("moved from Worsley SR (9.59) to Newlyn SR (1.02)"))
    }

    @Test
    fun `a tutorial time change creates a notification with the old and new times`() = testApplication {
        val notifications = NotificationStore()
        environment { config = MapApplicationConfig() }
        application { configureRouting(TimetableStore(csvCopy().path), clockAt(now), notifications) }

        val response = client.submitForm("/change-time", parameters {
            append("sessionId", tutorialId)
            append("start", "14:00")
            append("finish", "15:00")
        })
        assertEquals(HttpStatusCode.OK, response.status)

        val list = notifications.forStaff(ta)
        assertEquals(1, list.size)
        assertTrue(list[0].message.contains("changed from 15:00–16:00 to 14:00–15:00"))
    }

    // This is the bug that was reported: changing a lecture notified nobody
    @Test
    fun `a lecture room change notifies the lecturer and no other staff`() = testApplication {
        val store = TimetableStore(csvCopy().path)
        val notifications = NotificationStore()
        environment { config = MapApplicationConfig() }
        application { configureRouting(store, clockAt(now), notifications) }

        client.submitForm("/change-room", parameters {
            append("sessionId", lectureId)
            append("room", "Newlyn SR (1.02)")
        })

        assertEquals("Newlyn SR (1.02)", store.find(1)?.location)

        val list = notifications.forStaff("Anna McFarlane")
        assertEquals(1, list.size)
        assertEquals("HIST2105 Lecture on Mon 23 Nov 10:00 moved from Michael Sadler RBLT (LG.X04) to Newlyn SR (1.02)", list[0].message)

        for (other in listOf("Jacopo Peabody", "Henry Formon", "Andrew Treanor")) {
            assertTrue(notifications.forStaff(other).isEmpty())
        }
    }

    @Test
    fun `a lecture time change notifies the lecturer`() = testApplication {
        val notifications = NotificationStore()
        environment { config = MapApplicationConfig() }
        application { configureRouting(TimetableStore(csvCopy().path), clockAt(now), notifications) }

        client.submitForm("/change-time", parameters {
            append("sessionId", lectureId)
            append("start", "13:00")
            append("finish", "14:00")
        })

        val list = notifications.forStaff("Anna McFarlane")
        assertEquals(1, list.size)
        assertEquals("HIST2105 Lecture on Mon 23 Nov changed from 10:00–11:00 to 13:00–14:00", list[0].message)
    }

    @Test
    fun `notifications page only shows the TA their own notifications`() = testApplication {
        environment { config = MapApplicationConfig() }
        application { configureRouting(TimetableStore(csvCopy().path), clockAt(now), NotificationStore()) }

        client.submitForm("/change-room", parameters {
            append("sessionId", tutorialId)
            append("room", "Newlyn SR (1.02)")
        })

        val forTa = client.get("/notifications") { parameter("staff", ta) }
        assertEquals(HttpStatusCode.OK, forTa.status)
        assertTrue(forTa.bodyAsText().contains("moved from Worsley SR (9.59) to Newlyn SR (1.02)"))

        // Henry is another TA and Anna has no notifications at all
        for (other in listOf("Henry Formon", "Anna McFarlane")) {
            val body = client.get("/notifications") { parameter("staff", other) }.bodyAsText()
            assertFalse(body.contains("Newlyn SR (1.02)"))
            assertTrue(body.contains("No notifications"))
        }
    }

    @Test
    fun `notifications page with no staff lists links for each staff member`() = testApplication {
        environment { config = MapApplicationConfig() }
        application { configureRouting(TimetableStore(csvCopy().path), clockAt(now), NotificationStore()) }

        val response = client.get("/notifications")
        assertEquals(HttpStatusCode.OK, response.status)

        val body = response.bodyAsText()
        assertTrue(body.contains("/notifications?staff=Jacopo%20Peabody"))
        assertTrue(body.contains("Henry Formon"))
    }

    // POST /change-time errors

    @Test
    fun `POST change-time with blank or bad times returns 400 and saves nothing`() = testApplication {
        val csv = csvCopy()
        val before = csv.readText()
        val notifications = NotificationStore()
        environment { config = MapApplicationConfig() }
        application { configureRouting(TimetableStore(csv.path), clockAt(now), notifications) }

        val blank = client.submitForm("/change-time", parameters {
            append("sessionId", tutorialId)
            append("start", "")
            append("finish", "  ")
        })
        assertEquals(HttpStatusCode.BadRequest, blank.status)
        assertTrue(blank.bodyAsText().contains("Start and finish times are required"))

        val badFormat = client.submitForm("/change-time", parameters {
            append("sessionId", tutorialId)
            append("start", "2pm")
            append("finish", "15:00")
        })
        assertEquals(HttpStatusCode.BadRequest, badFormat.status)
        assertTrue(badFormat.bodyAsText().contains("Times must be in HH:mm format"))

        val backwards = client.submitForm("/change-time", parameters {
            append("sessionId", tutorialId)
            append("start", "15:00")
            append("finish", "14:00")
        })
        assertEquals(HttpStatusCode.BadRequest, backwards.status)
        assertTrue(backwards.bodyAsText().contains("The finish time must be after the start time"))

        val badId = client.submitForm("/change-time", parameters {
            append("sessionId", "abc")
            append("start", "14:00")
            append("finish", "15:00")
        })
        assertEquals(HttpStatusCode.BadRequest, badId.status)
        assertTrue(badId.bodyAsText().contains("Please choose a valid session"))

        assertEquals(before, csv.readText())
        assertTrue(notifications.forStaff(ta).isEmpty())
    }

    @Test
    fun `POST change-time outside 09 00 to 17 00 shows a clear error`() = testApplication {
        val csv = csvCopy()
        val before = csv.readText()
        environment { config = MapApplicationConfig() }
        application { configureRouting(TimetableStore(csv.path), clockAt(now), NotificationStore()) }

        val response = client.submitForm("/change-time", parameters {
            append("sessionId", tutorialId)
            append("start", "16:00")
            append("finish", "18:00")
        })

        assertEquals(HttpStatusCode.BadRequest, response.status)
        assertTrue(response.bodyAsText().contains("Sessions must be between 09:00 and 17:00"))
        assertEquals(before, csv.readText())
    }

    @Test
    fun `finished sessions are not in the change-time dropdown and can't be posted`() = testApplication {
        val csv = csvCopy()
        val before = csv.readText()
        environment { config = MapApplicationConfig() }
        // 2 Dec 13:00: session 6 (25 Nov) and 15 (11:00 today) are over, 16 (14:00 today) isn't
        application { configureRouting(TimetableStore(csv.path), clockAt(LocalDateTime.of(2026, 12, 2, 13, 0)), NotificationStore()) }

        val body = client.get("/change-time").bodyAsText()
        assertFalse(body.contains("value=\"6\""))
        assertFalse(body.contains("value=\"15\""))
        assertTrue(body.contains("value=\"16\""))

        val response = client.submitForm("/change-time", parameters {
            append("sessionId", tutorialId)
            append("start", "14:00")
            append("finish", "15:00")
        })
        assertEquals(HttpStatusCode.BadRequest, response.status)
        assertTrue(response.bodyAsText().contains("Please choose a valid session"))
        assertEquals(before, csv.readText())
    }

    @Test
    fun `the nav bar links to change time and notifications`() = testApplication {
        environment { config = MapApplicationConfig() }
        application { configureRouting(TimetableStore(csvCopy().path), clockAt(now), NotificationStore()) }

        val body = client.get("/").bodyAsText()

        assertTrue(body.contains("href=\"/change-time\""))
        assertTrue(body.contains("href=\"/notifications\""))
    }
}
