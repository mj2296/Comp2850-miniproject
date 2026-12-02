package org.jetbrains.amper.ktor

import io.ktor.client.HttpClient
import io.ktor.client.plugins.cookies.HttpCookies
import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.get
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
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
import java.time.ZoneId
import kotlin.test.*

class LoginTest {

    @TempDir
    lateinit var tempDir: Path

    private val zone = ZoneId.of("Europe/London")

    // 23 Nov 09:00, so every session in the CSV is still upcoming
    private val now = LocalDateTime.of(2026, 11, 23, 9, 0)

    // Copies the real CSVs into a temp folder so tests never change the files in data/
    private fun sessionsCopy(): File {
        val copy = tempDir.resolve("sessions.csv").toFile()
        File("data/sessions.csv").copyTo(copy, overwrite = true)
        return copy
    }

    private fun usersCopy(): File {
        val copy = tempDir.resolve("users.csv").toFile()
        File("data/users.csv").copyTo(copy, overwrite = true)
        return copy
    }

    private fun clockAt(time: LocalDateTime): Clock =
        Clock.fixed(time.atZone(zone).toInstant(), zone)

    // Starts the app with login switched on, like Application.module() does
    private fun ApplicationTestBuilder.startWithLogin() {
        environment { config = MapApplicationConfig() }
        application {
            configureRouting(
                TimetableStore(sessionsCopy().path),
                clockAt(now),
                NotificationStore(),
                UserStore(usersCopy().path),
                requireLogin = true
            )
        }
    }

    // A client that keeps cookies and doesn't follow redirects, so we can check them
    private fun ApplicationTestBuilder.browser(): HttpClient {
        return createClient {
            install(HttpCookies)
            followRedirects = false
        }
    }

    private suspend fun HttpClient.logIn(username: String, password: String = "demo123"): HttpResponse {
        return submitForm("/login", parameters {
            append("username", username)
            append("password", password)
        })
    }

    private fun assertRedirectsToLogin(response: HttpResponse, what: String) {
        assertEquals(HttpStatusCode.Found, response.status, "$what should redirect")
        assertEquals("/login", response.headers[HttpHeaders.Location], "$what should go to /login")
    }

    @Test
    fun `the real app (module) has login switched on`() = testApplication {
        environment {
            config = MapApplicationConfig(
                "app.sessionsFile" to sessionsCopy().path,
                "app.usersFile" to usersCopy().path
            )
        }
        application { module() }

        assertRedirectsToLogin(browser().get("/"), "GET /")
        assertEquals(HttpStatusCode.OK, browser().get("/login").status)
    }

    @Test
    fun `every page redirects to login when nobody is logged in`() = testApplication {
        startWithLogin()
        val b = browser()

        for (path in listOf("/", "/timetable", "/notifications", "/change-room", "/change-time")) {
            assertRedirectsToLogin(b.get(path), "GET $path")
        }

        val roomPost = b.submitForm("/change-room", parameters {
            append("sessionId", "1")
            append("room", "Roger Stevens LT 20.06")
        })
        assertRedirectsToLogin(roomPost, "POST /change-room")

        val timePost = b.submitForm("/change-time", parameters {
            append("sessionId", "1")
            append("start", "13:00")
            append("finish", "14:00")
        })
        assertRedirectsToLogin(timePost, "POST /change-time")

        // nothing was saved
        assertEquals(File("data/sessions.csv").readText(), tempDir.resolve("sessions.csv").toFile().readText())
    }

    @Test
    fun `the login page itself is open`() = testApplication {
        startWithLogin()

        val response = browser().get("/login")

        assertEquals(HttpStatusCode.OK, response.status)
        assertTrue(response.bodyAsText().contains("name=\"password\""))
    }

    @Test
    fun `a correct login redirects to the home page which shows the person's name`() = testApplication {
        startWithLogin()
        val b = browser()

        val login = b.logIn("mohammed")
        assertEquals(HttpStatusCode.Found, login.status)
        assertEquals("/", login.headers[HttpHeaders.Location])

        val home = b.get("/")
        assertEquals(HttpStatusCode.OK, home.status)
        val body = home.bodyAsText()
        assertTrue(body.contains("Mohammed"))
        assertTrue(body.contains("Log out"))
    }

    @Test
    fun `a wrong password or unknown user shows an error`() = testApplication {
        startWithLogin()
        val b = browser()

        for (response in listOf(b.logIn("mohammed", "wrong"), b.logIn("nobody"), b.logIn("", ""))) {
            assertEquals(HttpStatusCode.BadRequest, response.status)
            assertTrue(response.bodyAsText().contains("Wrong username or password"))
        }

        // still not logged in
        assertRedirectsToLogin(b.get("/"), "GET /")
    }

    @Test
    fun `the home page uses the logged in student's modules`() = testApplication {
        startWithLogin()

        // Liam only takes LUBS2560, so his next session is Andrew Treanor's lecture (session 3)
        val liam = browser()
        liam.logIn("liam")
        val body = liam.get("/").bodyAsText()

        assertTrue(body.contains("LUBS2560"))
        assertTrue(body.contains("Chemistry LT A (2.15)"))
        assertFalse(body.contains("HIST2105"))
    }

    @Test
    fun `a student can't open or post to the change pages`() = testApplication {
        val sessions = sessionsCopy()
        val before = sessions.readText()
        environment { config = MapApplicationConfig() }
        application {
            configureRouting(TimetableStore(sessions.path), clockAt(now), NotificationStore(), UserStore(usersCopy().path), requireLogin = true)
        }
        val b = browser()
        b.logIn("mohammed")

        assertEquals(HttpStatusCode.Forbidden, b.get("/change-room").status)
        assertEquals(HttpStatusCode.Forbidden, b.get("/change-time").status)

        val roomPost = b.submitForm("/change-room", parameters {
            append("sessionId", "1")
            append("room", "Roger Stevens LT 20.06")
        })
        assertEquals(HttpStatusCode.Forbidden, roomPost.status)

        val timePost = b.submitForm("/change-time", parameters {
            append("sessionId", "1")
            append("start", "13:00")
            append("finish", "14:00")
        })
        assertEquals(HttpStatusCode.Forbidden, timePost.status)

        assertEquals(before, sessions.readText())
    }

    @Test
    fun `a staff member only sees and can only change their own sessions`() = testApplication {
        val sessions = sessionsCopy()
        val before = sessions.readText()
        environment { config = MapApplicationConfig() }
        application {
            configureRouting(TimetableStore(sessions.path), clockAt(now), NotificationStore(), UserStore(usersCopy().path), requireLogin = true)
        }
        val jacopo = browser()
        jacopo.logIn("jacopo")

        for (path in listOf("/change-room", "/change-time")) {
            val response = jacopo.get(path)
            assertEquals(HttpStatusCode.OK, response.status)

            val body = response.bodyAsText()
            // 2, 6 and 9 are Jacopo's, 1 is Anna's, 3 is Andrew's, 4 is Henry's
            assertTrue(body.contains("value=\"2\""))
            assertTrue(body.contains("value=\"6\""))
            assertTrue(body.contains("value=\"9\""))
            assertFalse(body.contains("value=\"1\""))
            assertFalse(body.contains("value=\"3\""))
            assertFalse(body.contains("value=\"4\""))
        }

        // a hand-made POST for Anna's lecture is refused
        val response = jacopo.submitForm("/change-room", parameters {
            append("sessionId", "1")
            append("room", "Roger Stevens LT 20.06")
        })
        assertEquals(HttpStatusCode.BadRequest, response.status)
        assertTrue(response.bodyAsText().contains("Please choose a valid session"))
        assertEquals(before, sessions.readText())
    }

    @Test
    fun `a student's nav has no staff links but a staff member's does`() = testApplication {
        startWithLogin()

        val student = browser()
        student.logIn("sara")
        val studentNav = student.get("/").bodyAsText()
        assertFalse(studentNav.contains("Change room"))
        assertFalse(studentNav.contains("Change time"))
        assertTrue(studentNav.contains("href=\"/timetable\""))
        assertTrue(studentNav.contains("href=\"/notifications\""))

        val staff = browser()
        staff.logIn("anna")
        val staffNav = staff.get("/").bodyAsText()
        assertTrue(staffNav.contains("Change room"))
        assertTrue(staffNav.contains("Change time"))
        assertTrue(staffNav.contains("Anna McFarlane"))
    }

    @Test
    fun `after logging out the home page redirects to login again`() = testApplication {
        startWithLogin()
        val b = browser()
        b.logIn("mohammed")
        assertEquals(HttpStatusCode.OK, b.get("/").status)

        val logout = b.get("/logout")
        assertRedirectsToLogin(logout, "GET /logout")

        assertRedirectsToLogin(b.get("/"), "GET / after logout")
    }
}
