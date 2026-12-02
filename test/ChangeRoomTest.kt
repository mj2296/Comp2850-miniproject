package org.jetbrains.amper.ktor

import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.get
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
import java.time.ZoneId
import kotlin.test.*

class ChangeRoomTest {

    @TempDir
    lateinit var tempDir: Path

    private val zone = ZoneId.of("Europe/London")

    // 23 Nov 09:00, just before session 1 (HIST2105 Lecture at 10:00 in Michael Sadler RBLT (LG.X04))
    private val beforeSession1 = LocalDateTime.of(2026, 11, 23, 9, 0)

    // A room that is already in the CSV, so it's in the dropdown
    private val newRoom = "Roger Stevens LT 20.06"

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

    @Test
    fun `changeLocation updates the room and fills previous_location`() {
        val csv = csvCopy()

        assertTrue(TimetableStore(csv.path).changeLocation(1, newRoom))

        val updated = TimetableStore(csv.path).find(1)
        assertNotNull(updated)
        assertEquals(newRoom, updated.location)
        assertEquals("Michael Sadler RBLT (LG.X04)", updated.previous_location)
    }

    @Test
    fun `allRooms lists every current and previous room once, A to Z`() {
        val rooms = TimetableStore(csvCopy().path).allRooms()

        assertEquals(rooms.sorted(), rooms)
        assertEquals(rooms.distinct(), rooms)
        assertTrue(rooms.none { it.isBlank() })
        assertTrue("Michael Sadler RBLT (LG.X04)" in rooms)
        // only ever appears in the previous_location column
        assertTrue("Mechanical Engineering LT A (1.33)" in rooms)
    }

    @Test
    fun `GET change-room shows the form, the session options and the room options`() = testApplication {
        val store = TimetableStore(csvCopy().path)
        environment { config = MapApplicationConfig() }
        application { configureRouting(store, clockAt(beforeSession1), NotificationStore(), usersCopy()) }

        val response = client.get("/change-room")
        assertEquals(HttpStatusCode.OK, response.status)

        val body = response.bodyAsText()
        assertTrue(body.contains("<form"))
        assertTrue(body.contains("Send room change"))
        assertTrue(body.contains("value=\"1\""))
        assertTrue(body.contains("HIST2105 Lecture"))
        assertTrue(body.contains("-- Choose a room --"))
        assertTrue(body.contains("<option value=\"$newRoom\">"))
    }

    @Test
    fun `finished sessions are not in the dropdown`() = testApplication {
        environment { config = MapApplicationConfig() }
        // 2 Dec 13:00: session 15 (11:00-12:00 today) is over, session 16 (14:00 today) isn't
        application { configureRouting(TimetableStore(csvCopy().path), clockAt(LocalDateTime.of(2026, 12, 2, 13, 0)), NotificationStore(), usersCopy()) }

        val body = client.get("/change-room").bodyAsText()

        assertFalse(body.contains("value=\"1\""))
        assertFalse(body.contains("value=\"15\""))
        assertTrue(body.contains("value=\"16\""))
    }

    @Test
    fun `POST change-room with a valid session and room saves it and shows success`() = testApplication {
        val store = TimetableStore(csvCopy().path)
        environment { config = MapApplicationConfig() }
        application { configureRouting(store, clockAt(beforeSession1), NotificationStore(), usersCopy()) }

        val response = client.submitForm("/change-room", parameters {
            append("sessionId", "1")
            append("room", newRoom)
        })

        assertEquals(HttpStatusCode.OK, response.status)
        assertTrue(response.bodyAsText().contains("Room changed. Students on HIST2105 will now see $newRoom."))
        assertEquals(newRoom, store.find(1)?.location)
    }

    @Test
    fun `POST change-room with no room chosen says a room is required and saves nothing`() = testApplication {
        val csv = csvCopy()
        val before = csv.readText()
        environment { config = MapApplicationConfig() }
        application { configureRouting(TimetableStore(csv.path), clockAt(beforeSession1), NotificationStore(), usersCopy()) }

        // "" is the "-- Choose a room --" option
        for (blank in listOf("", "   ")) {
            val response = client.submitForm("/change-room", parameters {
                append("sessionId", "1")
                append("room", blank)
            })

            assertEquals(HttpStatusCode.BadRequest, response.status)
            assertTrue(response.bodyAsText().contains("A room is required"))
        }

        assertEquals(before, csv.readText())
    }

    @Test
    fun `POST change-room with a room that isn't in the list shows an error and saves nothing`() = testApplication {
        val csv = csvCopy()
        val before = csv.readText()
        environment { config = MapApplicationConfig() }
        application { configureRouting(TimetableStore(csv.path), clockAt(beforeSession1), NotificationStore(), usersCopy()) }

        for (madeUp in listOf("Bragg 2.05", "Bragg, 2.05")) {
            val response = client.submitForm("/change-room", parameters {
                append("sessionId", "1")
                append("room", madeUp)
            })

            assertEquals(HttpStatusCode.BadRequest, response.status)
            assertTrue(response.bodyAsText().contains("Please choose a room from the list"))
        }

        assertEquals(before, csv.readText())
    }

    @Test
    fun `POST change-room with the room it's already in shows an error and saves nothing`() = testApplication {
        val csv = csvCopy()
        val before = csv.readText()
        environment { config = MapApplicationConfig() }
        application { configureRouting(TimetableStore(csv.path), clockAt(beforeSession1), NotificationStore(), usersCopy()) }

        val response = client.submitForm("/change-room", parameters {
            append("sessionId", "1")
            append("room", "Michael Sadler RBLT (LG.X04)")
        })

        assertEquals(HttpStatusCode.BadRequest, response.status)
        assertTrue(response.bodyAsText().contains("That session is already in Michael Sadler RBLT (LG.X04)"))
        assertEquals(before, csv.readText())
    }

    @Test
    fun `POST change-room with a missing, non-number, unknown or finished session returns 400`() = testApplication {
        val csv = csvCopy()
        val before = csv.readText()
        environment { config = MapApplicationConfig() }
        // 2 Dec 13:00, so session 1 (23 Nov) has finished
        application { configureRouting(TimetableStore(csv.path), clockAt(LocalDateTime.of(2026, 12, 2, 13, 0)), NotificationStore(), usersCopy()) }

        val responses = listOf(null, "abc", "999", "1").map { id ->
            client.submitForm("/change-room", parameters {
                if (id != null) append("sessionId", id)
                append("room", newRoom)
            })
        }

        for (response in responses) {
            assertEquals(HttpStatusCode.BadRequest, response.status)
            assertTrue(response.bodyAsText().contains("Please choose a valid session"))
        }
        assertEquals(before, csv.readText())
    }

    @Test
    fun `after a room change the home page shows the new room and the room changed notice`() = testApplication {
        val store = TimetableStore(csvCopy().path)
        environment { config = MapApplicationConfig() }
        application { configureRouting(store, clockAt(beforeSession1), NotificationStore(), usersCopy()) }

        client.submitForm("/change-room", parameters {
            append("sessionId", "1")
            append("room", newRoom)
        })

        val response = client.get("/")
        assertEquals(HttpStatusCode.OK, response.status)

        val body = response.bodyAsText()
        assertTrue(body.contains(newRoom))
        assertTrue(body.contains("Room changed: this session has moved from Michael Sadler RBLT (LG.X04) to $newRoom."))
    }

    @Test
    fun `every student on the module sees the new room, other students don't get the session`() {
        val store = TimetableStore(csvCopy().path)
        store.changeLocation(1, newRoom)

        val mohammed = listOf("HIST2105", "HIST2210", "HIST1050")
        val anotherStudent = listOf("HIST2105", "LUBS2560")
        val notOnTheModule = listOf("LUBS2560")

        for (modules in listOf(mohammed, anotherStudent)) {
            val session = store.nextSession(modules, beforeSession1)
            assertNotNull(session)
            assertEquals(1, session.id)
            assertEquals(newRoom, session.location)
        }

        assertNotEquals(1, store.nextSession(notOnTheModule, beforeSession1)?.id)
    }

    @Test
    fun `the nav bar links to the change room page`() = testApplication {
        environment { config = MapApplicationConfig() }
        application { configureRouting(TimetableStore(csvCopy().path), clockAt(beforeSession1), NotificationStore(), usersCopy()) }

        val body = client.get("/").bodyAsText()

        assertTrue(body.contains("href=\"/change-room\""))
    }
}
