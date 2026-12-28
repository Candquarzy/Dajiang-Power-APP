package io.github.powerlite.cloud

import android.net.Uri
import net.openid.appauth.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.runBlocking

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BrowserLoginTest {
    private fun registration(url: String = "https://example.invalid/authorize") =
        Registration(Uri.parse(url), Uri.parse("https://example.invalid/token"),
            Uri.parse("https://app.example.invalid/login"), "test-native", setOf("test.read"))

    private val body = ByteArrayOutputStream()
    private fun login(): BrowserLogin {
        val settings = AppAuthConfiguration.Builder().setConnectionBuilder { uri ->
            check(uri.toString() == "https://example.invalid/token")
            object : HttpURLConnection(URL(uri.toString())) {
                override fun connect() {}
                override fun disconnect() {}
                override fun usingProxy() = false
                override fun getResponseCode() = 200
                override fun getOutputStream() = body
                override fun getInputStream() =
                    """{"access_token":"fixture","expires_in":3600,"token_type":"Bearer"}""".byteInputStream()
            }
        }.build()
        return BrowserLogin(registration(), AuthorizationService(RuntimeEnvironment.getApplication(), settings))
    }

    @Test fun onlyHttpsWithFreshPkce() {
        assertThrows(IllegalArgumentException::class.java) { registration("http://example.invalid/authorize") }
        val a = registration().request()
        val b = registration().request()
        assertNotEquals(a.state, b.state)
        assertNotEquals(a.codeVerifier, b.codeVerifier)
        assertEquals("S256", a.toUri().getQueryParameter("code_challenge_method"))
        assertNull(a.toUri().getQueryParameter("code_verifier"))
    }

    @Test fun rejectCancellationOrMismatchedState() {
        login().use { login ->
            login.prepare()
            login.finish(null) { assertFalse(it) }
            val request = login.prepare()
            val wrong = AuthorizationResponse.Builder(request)
                .setAuthorizationCode("code").setState("wrong").build().toIntent()
            login.finish(wrong) { assertFalse(it) }
            assertEquals(0, body.size())
        }
    }

    @Test fun exchangeOnceThenLogout() {
        login().use { login ->
            val request = login.prepare()
            val result = AuthorizationResponse.Builder(request)
                .setAuthorizationCode("test-code").setState(request.state).build().toIntent()
            var ok: Boolean? = null
            login.finish(result) { ok = it }
            val deadline = System.nanoTime() + 5_000_000_000L
            while (ok == null && System.nanoTime() < deadline) {
                Thread.sleep(10)
                Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            }
            assertEquals(true, ok)
            assertTrue(body.toString().contains("code_verifier=" + request.codeVerifier))
            assertFalse(body.toString().contains("client_secret"))
            login.finish(result) { assertFalse(it) }
            var authorized = false
            login.withAuthorization { authorized = it == "fixture" }
            assertTrue(authorized)
            login.logout()
            login.withAuthorization { authorized = it != null }
            assertFalse(authorized)
        }
    }

    @Test fun browserResultToDeviceReadbackAndLogout() {
        login().use { login ->
            val request = login.prepare()
            val response = AuthorizationResponse.Builder(request)
                .setAuthorizationCode("lab-code").setState(request.state).build()
            var ready: Boolean? = null
            login.finish(response.toIntent()) { ready = it }
            val limit = System.nanoTime() + 5_000_000_000L
            while (ready == null && System.nanoTime() < limit) {
                Thread.sleep(10)
                Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            }
            assertEquals(true, ready)
            val provider = object : PowerApi {
                var writes = 0
                override suspend fun devices(token: String): List<Device> {
                    check(token == "fixture")
                    return listOf(Device("demo-id", "DJI Power 1000 V2", true))
                }
                override suspend fun read(token: String, id: String): Snapshot {
                    check(token == "fixture" && id == "demo-id")
                    val data = Telemetry.decode("""{"host":{"battery":{"charge_pct":6750}}}""")
                    return Snapshot(id, writes.toLong(), System.currentTimeMillis() - 1000 + writes,
                        true, data, writes == 1)
                }
                override suspend fun setAc(token: String, id: String, on: Boolean, requestId: String): Receipt {
                    check(token == "fixture" && id == "demo-id" && on)
                    writes++
                    return Receipt(id,requestId,true)
                }
            }
            runBlocking {
                val session = CloudSession.connect(login, provider)
                val id = session.devices().single().id
                assertEquals(67.5,session.refresh(id)?.telemetry?.batteryPercent)
                val requestToConfirm = session.propose(id,true)!!
                assertEquals(0,provider.writes)
                assertEquals(Outcome.CONFIRMED,session.confirm(requestToConfirm))
                assertEquals(1,provider.writes)
                assertEquals(true,session.latest(id)?.acEnabled)
                login.logout()
                assertTrue(session.devices().isEmpty())
                assertNull(session.latest(id))
                assertNull(session.propose(id,false))
            }
        }
    }
}
