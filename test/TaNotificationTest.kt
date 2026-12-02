package org.jetbrains.amper.ktor

import io.ktor.client.HttpClient
import io.ktor.client.plugins.cookies.HttpCookies
import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.http.parameters
import io.ktor.server.config.MapApplicationConfig
import io.ktor.server.testing.ApplicationTestBuilder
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

    // Session 1 is a lecture: Anna McFarlane, HIST2105, Mon 23 Nov 10:00-11:00, Michael Sadler RBLT (LG.X04)
    private val lectureId = "1"
    private val lecturer = "Anna McFarlane"

    private val allStaff = listOf("Anna McFarlane", "Jacopo Peabody", "Henry Formon", "Andrew Treanor")

    // Students in data/users.csv:
    // Mohammed (HIST2105, HIST2210, HIST1050), Sara Ahmed (HIST2105), Liam Brown (LUBS2560)

    // Copies the real CSVs into a temp folder so tests never change the files in data/
    private fun csvCopy(): File {
        val copy = tempDir.resolve("sessions.csv").toFile()
        File("data/sessions.csv").copyTo(copy, overwrite = true)
        return copy
    }

    private fun usersCopy(): UserStore {
        val copy = tempDir.resolve("users.csv").toFile()
        File("data/users.csv").copyTo(copy, overwrite = true)
        return UserStore(copy.path)
    }

    private fun clockAt(time: LocalDateTime): Clock =
        Clock.fixed(time.atZone(zone).toInstant(), zone)

    // A client that keeps the login cookie, already logged in as username
    private suspend fun ApplicationTestBuilder.loggedIn(username: String): HttpClient {
        val c = createClient {
            install(HttpCookies)
            followRedirects = false
        }
        c.submitForm("/login", parameters {
            append("username", username)
            append("password", "demo123")
        })
        return c
    }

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

    // Who gets notified

    @Test
    fun `a lecture room change notifies the lecturer and every student on that module`() = testApplication {
        val store = TimetableStore(csvCopy().path)
        val notifications = NotificationStore()
        environment { config = MapApplicationConfig() }
        application { configureRouting(store, clockAt(now), notifications, usersCopy()) }

        client.submitForm("/change-room", parameters {
            append("sessionId", lectureId)
            append("room", "Newlyn SR (1.02)")
        })

        assertEquals("Newlyn SR (1.02)", store.find(1)?.location)

        val expected = "HIST2105 Lecture on Mon 23 Nov 10:00 moved from Michael Sadler RBLT (LG.X04) to Newlyn SR (1.02)"
        // the lecturer and both HIST2105 students
        for (person in listOf(lecturer, "Mohammed", "Sara Ahmed")) {
            val list = notifications.forRecipient(person)
            assertEquals(1, list.size, "$person should get one notification")
            assertEquals(expected, list[0].message)
        }

        // other staff and the student who isn't on HIST2105
        for (person in allStaff - lecturer + "Liam Brown") {
            assertTrue(notifications.forRecipient(person).isEmpty(), "$person shouldn't be notified")
        }
    }

    @Test
    fun `a lecture time change notifies the lecturer and the students`() = testApplication {
        val notifications = NotificationStore()
        environment { config = MapApplicationConfig() }
        application { configureRouting(TimetableStore(csvCopy().path), clockAt(now), notifications, usersCopy()) }

        client.submitForm("/change-time", parameters {
            append("sessionId", lectureId)
            append("start", "13:00")
            append("finish", "14:00")
        })

        val expected = "HIST2105 Lecture on Mon 23 Nov changed from 10:00–11:00 to 13:00–14:00"
        for (person in listOf(lecturer, "Mohammed", "Sara Ahmed")) {
            val list = notifications.forRecipient(person)
            assertEquals(1, list.size, "$person should get one notification")
            assertEquals(expected, list[0].message)
        }
        for (person in allStaff - lecturer + "Liam Brown") {
            assertTrue(notifications.forRecipient(person).isEmpty(), "$person shouldn't be notified")
        }
    }

    @Test
    fun `a tutorial room change notifies its TA once and only students on that module`() = testApplication {
        val notifications = NotificationStore()
        environment { config = MapApplicationConfig() }
        application { configureRouting(TimetableStore(csvCopy().path), clockAt(now), notifications, usersCopy()) }

        client.submitForm("/change-room", parameters {
            append("sessionId", tutorialId)
            append("room", "Newlyn SR (1.02)")
        })

        val list = notifications.forRecipient(ta)
        assertEquals(1, list.size)
        assertEquals(6, list[0].sessionId)
        assertEquals("HIST2210 Tutorial on Wed 25 Nov 15:00 moved from Worsley SR (9.59) to Newlyn SR (1.02)", list[0].message)

        // Mohammed takes HIST2210, Sara and Liam don't
        assertEquals(1, notifications.forRecipient("Mohammed").size)
        for (person in allStaff - ta + "Sara Ahmed" + "Liam Brown") {
            assertTrue(notifications.forRecipient(person).isEmpty(), "$person shouldn't be notified")
        }
    }

    @Test
    fun `a tutorial time change notifies its TA with the old and new times`() = testApplication {
        val notifications = NotificationStore()
        environment { config = MapApplicationConfig() }
        application { configureRouting(TimetableStore(csvCopy().path), clockAt(now), notifications, usersCopy()) }

        val response = client.submitForm("/change-time", parameters {
            append("sessionId", tutorialId)
            append("start", "14:00")
            append("finish", "15:00")
        })
        assertEquals(HttpStatusCode.OK, response.status)

        val list = notifications.forRecipient(ta)
        assertEquals(1, list.size)
        assertTrue(list[0].message.contains("changed from 15:00–16:00 to 14:00–15:00"))
        for (person in allStaff - ta) {
            assertTrue(notifications.forRecipient(person).isEmpty(), "$person shouldn't be notified")
        }
    }

    @Test
    fun `the notifications page only shows the logged in user's own notifications`() = testApplication {
        environment { config = MapApplicationConfig() }
        application {
            configureRouting(TimetableStore(csvCopy().path), clockAt(now), NotificationStore(), usersCopy(), requireLogin = true)
        }

        // Jacopo moves his HIST2210 tutorial, Anna moves her HIST2105 lecture
        loggedIn("jacopo").submitForm("/change-room", parameters {
            append("sessionId", tutorialId)
            append("room", "Newlyn SR (1.02)")
        })
        loggedIn("anna").submitForm("/change-room", parameters {
            append("sessionId", lectureId)
            append("room", "Roger Stevens LT 20.06")
        })

        val tutorialText = "moved from Worsley SR (9.59) to Newlyn SR (1.02)"
        val lectureText = "moved from Michael Sadler RBLT (LG.X04) to Roger Stevens LT 20.06"

        // Mohammed is on both modules
        val mohammed = loggedIn("mohammed").get("/notifications").bodyAsText()
        assertTrue(mohammed.contains(tutorialText))
        assertTrue(mohammed.contains(lectureText))

        // Sara is only on HIST2105
        val sara = loggedIn("sara").get("/notifications").bodyAsText()
        assertFalse(sara.contains(tutorialText))
        assertTrue(sara.contains(lectureText))

        // Jacopo only sees his own tutorial
        val jacopo = loggedIn("jacopo").get("/notifications").bodyAsText()
        assertTrue(jacopo.contains(tutorialText))
        assertFalse(jacopo.contains(lectureText))

        // Liam and Henry have none
        for (username in listOf("liam", "henry")) {
            val body = loggedIn(username).get("/notifications").bodyAsText()
            assertTrue(body.contains("No notifications"))
            assertFalse(body.contains(tutorialText))
            assertFalse(body.contains(lectureText))
        }
    }

    @Test
    fun `newest notification comes first`() = testApplication {
        val notifications = NotificationStore()
        environment { config = MapApplicationConfig() }
        application { configureRouting(TimetableStore(csvCopy().path), clockAt(now), notifications, usersCopy()) }

        client.submitForm("/change-room", parameters {
            append("sessionId", tutorialId)
            append("room", "Newlyn SR (1.02)")
        })
        client.submitForm("/change-time", parameters {
            append("sessionId", tutorialId)
            append("start", "14:00")
            append("finish", "15:00")
        })

        val list = notifications.forRecipient(ta)
        assertEquals(2, list.size)
        assertTrue(list[0].message.contains("changed from 15:00–16:00 to 14:00–15:00"))
        assertTrue(list[1].message.contains("moved from Worsley SR (9.59)"))
    }

    // POST /change-time errors

    @Test
    fun `POST change-time with blank or bad times returns 400 and saves nothing`() = testApplication {
        val csv = csvCopy()
        val before = csv.readText()
        val notifications = NotificationStore()
        environment { config = MapApplicationConfig() }
        application { configureRouting(TimetableStore(csv.path), clockAt(now), notifications, usersCopy()) }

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
        assertTrue(notifications.forRecipient(ta).isEmpty())
    }

    @Test
    fun `POST change-time outside 09 00 to 17 00 shows a clear error`() = testApplication {
        val csv = csvCopy()
        val before = csv.readText()
        environment { config = MapApplicationConfig() }
        application { configureRouting(TimetableStore(csv.path), clockAt(now), NotificationStore(), usersCopy()) }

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
        application { configureRouting(TimetableStore(csv.path), clockAt(LocalDateTime.of(2026, 12, 2, 13, 0)), NotificationStore(), usersCopy()) }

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
        application { configureRouting(TimetableStore(csvCopy().path), clockAt(now), NotificationStore(), usersCopy()) }

        val body = client.get("/").bodyAsText()

        assertTrue(body.contains("href=\"/change-time\""))
        assertTrue(body.contains("href=\"/notifications\""))
    }
}
