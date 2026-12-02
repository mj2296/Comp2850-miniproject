package org.jetbrains.amper.ktor

import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.config.MapApplicationConfig
import io.ktor.server.testing.testApplication
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path
import java.time.Clock
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.*

class RoutingTest {

    @TempDir
    lateinit var tempDir: Path

    private val zone = ZoneId.of("Europe/London")

    private fun store(): TimetableStore {
        val copy = tempDir.resolve("sessions.csv").toFile()
        File("data/sessions.csv").copyTo(copy, overwrite = true)
        return TimetableStore(copy.path)
    }

    private fun clockAt(time: LocalDateTime): Clock =
        Clock.fixed(time.atZone(zone).toInstant(), zone)

    @Test
    fun `home page shows the next session`() = testApplication {
        environment { config = MapApplicationConfig() }
        application { configureRouting(store(), clockAt(LocalDateTime.of(2026, 11, 23, 9, 0))) }

        val response = client.get("/")
        assertEquals(HttpStatusCode.OK, response.status)

        val body = response.bodyAsText()
        assertTrue(body.contains("Michael Sadler RBLT (LG.X04)"))
        assertTrue(body.contains("10:00"))
        assertTrue(body.contains("Today"))
    }

    @Test
    fun `a session the next day is labelled as tomorrow properly on the home page`() = testApplication {
        environment { config = MapApplicationConfig() }
        application { configureRouting(store(), clockAt(LocalDateTime.of(2026, 11, 23, 15, 30))) }

        val response = client.get("/")
        assertEquals(HttpStatusCode.OK, response.status)

        val body = response.bodyAsText()
        assertTrue(body.contains("Tomorrow"))
    }

    @Test
    fun `when there are no sessions left, the home page shows an appropiate message - No upcoming sessions`() = testApplication {
        environment { config = MapApplicationConfig() }
        application { configureRouting(store(), clockAt(LocalDateTime.of(2026, 12, 12, 9, 0))) }

        val response = client.get("/")
        assertEquals(HttpStatusCode.OK, response.status)

        val body = response.bodyAsText()
        assertTrue(body.contains("No upcoming sessions"))
    }

    @Test
    fun `a session thats in progress is labelled as now on the home page`() = testApplication {
        environment { config = MapApplicationConfig() }
        application { configureRouting(store(), clockAt(LocalDateTime.of(2026, 11, 23, 10, 30))) }

        val response = client.get("/")
        assertEquals(HttpStatusCode.OK, response.status)

        val body = response.bodyAsText()
        assertTrue(body.contains("Now"))
    }

}
