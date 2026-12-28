package io.github.powerlite.cloud

import android.app.Instrumentation
import android.net.Uri
import android.os.Bundle
import android.util.Base64
import kotlinx.coroutines.*
import net.openid.appauth.AppAuthConfiguration
import net.openid.appauth.AuthorizationResponse
import net.openid.appauth.AuthorizationService
import org.json.JSONObject
import java.net.URL
import java.security.KeyStore
import java.security.cert.CertificateFactory
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory

/** Test APK only. An isolated server, synthetic identity, and a virtual AC load. */
class LoopbackCheck : Instrumentation() {
    private lateinit var args: Bundle

    override fun onCreate(arguments: Bundle) {
        super.onCreate(arguments)
        args = arguments
        start()
    }

    override fun onStart() {
        val result = Bundle()
        val status = try {
            val port = requireNotNull(args.getString("port")).toInt()
            require(port in 1024..65535)
            val cert = Base64.decode(requireNotNull(args.getString("cert")), Base64.DEFAULT)
            val server = Fixture(port, cert)
            runBlocking { withTimeout(25000) { verify(server, result) } }
            result.putString("check", "PASS")
            0
        } catch (e: Exception) {
            result.putString("check", "FAIL " + e.javaClass.simpleName)
            result.putString("location", e.stackTrace.firstOrNull { it.className.startsWith("io.github.powerlite") }.toString())
            -1
        }
        finish(status, result)
    }

    private suspend fun verify(server: Fixture, result: Bundle) {
        val appAuth = AppAuthConfiguration.Builder().setConnectionBuilder { uri ->
            server.connect(uri.toString())
        }.build()
        val registration = Registration(
            Uri.parse(server.base + "/authorize"), Uri.parse(server.base + "/token"),
            Uri.parse("https://test.invalid/return"), "power-lite-lab", setOf("virtual-device")
        )
        val login = withContext(Dispatchers.Main) {
            BrowserLogin(registration, AuthorizationService(targetContext, appAuth))
        }
        try {
            result.putString("stage", "test grant")
            val request = login.prepare()
            // The harness replaces browser interaction. The redirect is never followed off-device.
            val redirect = server.connect(request.toUri().toString()).let { conn ->
                try {
                    check(conn.responseCode == 302)
                    Uri.parse(requireNotNull(conn.getHeaderField("Location")))
                } finally { conn.disconnect() }
            }
            check(redirect.buildUpon().clearQuery().build() == registration.callback)
            val callback = AuthorizationResponse.Builder(request).fromUri(redirect).build().toIntent()
            result.putString("stage", "authorization code exchange")
            val approved = CompletableDeferred<Boolean>()
            withContext(Dispatchers.Main) { login.finish(callback) { approved.complete(it) } }
            check(approved.await())

            result.putString("stage", "device discovery and initial read")
            val session = CloudSession.connect(login, server)
            val id = session.devices().single().id
            check(id == "virtual")
            val first = requireNotNull(session.refresh(id))
            check(first.telemetry?.batteryPercent == 62.5 && first.acEnabled == false)
            result.putString("stage", "virtual AC and readback")
            val expected = when (args.getString("scenario")) {
                "normal" -> Outcome.CONFIRMED
                "refused" -> Outcome.REFUSED
                "nochange" -> Outcome.UNKNOWN
                else -> error("Invalid test case")
            }
            val proposal = requireNotNull(session.propose(id, true))
            val outcome = session.confirm(proposal)
            result.putString("outcome", outcome.name)
            check(outcome == expected)
            check(session.confirm(proposal) == Outcome.STALE)
            login.logout()
            check(session.devices().isEmpty() && session.latest(id) == null)
            result.putString("stage", "logged out")
        } finally {
            withContext(NonCancellable + Dispatchers.Main) { login.close() }
        }
    }

    private class Fixture(port: Int, cert: ByteArray) : PowerApi {
        val base = "https://127.0.0.1:$port"
        private val sockets = SSLContext.getInstance("TLS").apply {
            val store = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
                load(null)
                setCertificateEntry("fixture", CertificateFactory.getInstance("X.509")
                    .generateCertificate(cert.inputStream()))
            }
            val trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            trust.init(store)
            init(null, trust.trustManagers, null)
        }.socketFactory

        fun connect(url: String): HttpsURLConnection {
            require(url.startsWith("$base/"))
            return (URL(url).openConnection(java.net.Proxy.NO_PROXY) as HttpsURLConnection).apply {
                sslSocketFactory = sockets
                instanceFollowRedirects = false
                connectTimeout = 3000
                readTimeout = 3000
            }
        }

        private fun call(token: String, path: String, body: JSONObject? = null): JSONObject {
            val conn = connect(base + path)
            try {
                conn.setRequestProperty("Authorization", "Bearer $token")
                if (body != null) {
                    conn.requestMethod = "POST"
                    conn.doOutput = true
                    conn.setRequestProperty("Content-Type", "application/json")
                    conn.outputStream.use { it.write(body.toString().toByteArray()) }
                }
                check(conn.responseCode == 200)
                return JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            } finally { conn.disconnect() }
        }

        override suspend fun devices(token: String): List<Device> {
            val devices = call(token, "/devices").getJSONArray("items")
            return List(devices.length()) { i ->
                val d = devices.getJSONObject(i)
                Device(d.getString("id"), d.getString("model"), d.getBoolean("write"))
            }
        }

        override suspend fun read(token: String, id: String): Snapshot {
            require(id == "virtual")
            val r = call(token, "/status")
            return Snapshot(r.getString("id"), r.getLong("seq"), r.getLong("time"),
                r.getBoolean("online"), Telemetry.decode(r.toString()), r.getBoolean("ac"))
        }

        override suspend fun setAc(token: String, id: String, on: Boolean, requestId: String): Receipt {
            require(id == "virtual")
            val r = call(token, "/ac", JSONObject().put("id",id).put("on",on).put("key",requestId))
            return Receipt(r.getString("id"), r.getString("key"), r.getBoolean("accepted"))
        }
    }
}
