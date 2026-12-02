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

    // 23 Nov 09:00, just before session 1 (HIST2105 Lecture at 10:00)
    private val beforeSession1 = LocalDateTime.of(2026, 11, 23, 9, 0)

    // Copies the real CSV into a temp folder so tests never change data/sessions.csv
    private fun csvCopy(): File {
        val copy = tempDir.resolve("sessions.csv").toFile()
        File("data/sessions.csv").copyTo(copy, overwrite = true)
        return copy
    }

    private fun clockAt(time: LocalDateTime): Clock =
        Clock.fixed(time.atZone(zone).toInstant(), zone)

    @Test
    fun `changeLocation updates the room and fills previous_location`() {
        val csv = csvCopy()

        assertTrue(TimetableStore(csv.path).changeLocation(1, "Bragg 2.05"))

        val updated = TimetableStore(csv.path).find(1)
        assertNotNull(updated)
        assertEquals("Bragg 2.05", updated.location)
        assertEquals("Michael Sadler RBLT (LG.X04)", updated.previous_location)
    }

    @Test
    fun `GET change-room shows the form and the session options`() = testApplication {
        val store = TimetableStore(csvCopy().path)
        environment { config = MapApplicationConfig() }
        application { configureRouting(store, clockAt(beforeSession1)) }

        val response = client.get("/change-room")
        assertEquals(HttpStatusCode.OK, response.status)

        val body = response.bodyAsText()
        assertTrue(body.contains("<form"))
        assertTrue(body.contains("name=\"room\""))
        assertTrue(body.contains("Send room change"))
        assertTrue(body.contains("value=\"1\""))
        assertTrue(body.contains("HIST2105 Lecture"))
    }

    @Test
    fun `POST change-room with a valid session and room saves it and shows success`() = testApplication {
        val store = TimetableStore(csvCopy().path)
        environment { config = MapApplicationConfig() }
        application { configureRouting(store, clockAt(beforeSession1)) }

        val response = client.submitForm("/change-room", parameters {
            append("sessionId", "1")
            append("room", "Bragg 2.05")
        })

        assertEquals(HttpStatusCode.OK, response.status)
        assertTrue(response.bodyAsText().contains("Room changed. Students on HIST2105 will now see Bragg 2.05."))
        assertEquals("Bragg 2.05", store.find(1)?.location)
    }

    @Test
    fun `POST change-room with a blank room says a room is required and saves nothing`() = testApplication {
        val csv = csvCopy()
        val before = csv.readText()
        environment { config = MapApplicationConfig() }
        application { configureRouting(TimetableStore(csv.path), clockAt(beforeSession1)) }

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
    fun `POST change-room with a missing, non-number or unknown session id returns 400`() = testApplication {
        val csv = csvCopy()
        val before = csv.readText()
        environment { config = MapApplicationConfig() }
        application { configureRouting(TimetableStore(csv.path), clockAt(beforeSession1)) }

        val missing = client.submitForm("/change-room", parameters {
            append("room", "Bragg 2.05")
        })
        val notANumber = client.submitForm("/change-room", parameters {
            append("sessionId", "abc")
            append("room", "Bragg 2.05")
        })
        val unknown = client.submitForm("/change-room", parameters {
            append("sessionId", "999")
            append("room", "Bragg 2.05")
        })

        for (response in listOf(missing, notANumber, unknown)) {
            assertEquals(HttpStatusCode.BadRequest, response.status)
            assertTrue(response.bodyAsText().contains("Please choose a valid session"))
        }
        assertEquals(before, csv.readText())
    }

    @Test
    fun `POST change-room with a comma in the room shows an error and saves nothing`() = testApplication {
        val csv = csvCopy()
        val before = csv.readText()
        environment { config = MapApplicationConfig() }
        application { configureRouting(TimetableStore(csv.path), clockAt(beforeSession1)) }

        val response = client.submitForm("/change-room", parameters {
            append("sessionId", "1")
            append("room", "Bragg, 2.05")
        })

        assertEquals(HttpStatusCode.BadRequest, response.status)
        assertTrue(response.bodyAsText().contains("Room names can't contain commas"))
        assertEquals(before, csv.readText())
    }

    @Test
    fun `after a room change the home page shows the new room and the room changed notice`() = testApplication {
        val store = TimetableStore(csvCopy().path)
        environment { config = MapApplicationConfig() }
        application { configureRouting(store, clockAt(beforeSession1)) }

        client.submitForm("/change-room", parameters {
            append("sessionId", "1")
            append("room", "Bragg 2.05")
        })

        val response = client.get("/")
        assertEquals(HttpStatusCode.OK, response.status)

        val body = response.bodyAsText()
        assertTrue(body.contains("Bragg 2.05"))
        assertTrue(body.contains("Room changed: this session has moved from Michael Sadler RBLT (LG.X04) to Bragg 2.05."))
    }

    @Test
    fun `every student on the module sees the new room, other students don't get the session`() {
        val store = TimetableStore(csvCopy().path)
        store.changeLocation(1, "Bragg 2.05")

        val mohammed = listOf("HIST2105", "HIST2210", "HIST1050")
        val anotherStudent = listOf("HIST2105", "LUBS2560")
        val notOnTheModule = listOf("LUBS2560")

        for (modules in listOf(mohammed, anotherStudent)) {
            val session = store.nextSession(modules, beforeSession1)
            assertNotNull(session)
            assertEquals(1, session.id)
            assertEquals("Bragg 2.05", session.location)
        }

        assertNotEquals(1, store.nextSession(notOnTheModule, beforeSession1)?.id)
    }
}
