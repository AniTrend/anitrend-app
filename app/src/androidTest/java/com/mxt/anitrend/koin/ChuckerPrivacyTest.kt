@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction")

package com.mxt.anitrend.koin

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chuckerteam.chucker.api.ChuckerInterceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import java.net.InetAddress
import java.net.ServerSocket
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class ChuckerPrivacyTest {
    @Test
    fun credentialsAreRedactedInRecordedHeadersWithoutChangingHttpTraffic() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val interceptor = GlobalContext.get().get<ChuckerInterceptor>()
        val executor = Executors.newSingleThreadExecutor()
        val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        server.soTimeout = 10_000
        val url = "http://127.0.0.1:${server.localPort}/uat-${UUID.randomUUID()}"
        val received = executor.submit<Map<String, String>> {
            server.accept().use { socket ->
                socket.soTimeout = 10_000
                val reader = socket.getInputStream().bufferedReader(Charsets.ISO_8859_1)
                reader.readLine()
                val headers = mutableMapOf<String, String>()
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isEmpty()) break
                    val separator = line.indexOf(':')
                    if (separator > 0) {
                        headers[line.substring(0, separator).lowercase(Locale.ROOT)] = line.substring(separator + 1).trim()
                    }
                }
                socket.getOutputStream().write(
                    (
                        "HTTP/1.1 200 OK\r\n" +
                            "Set-Cookie: session=synthetic-response; HttpOnly\r\n" +
                            "X-UAT-Visible: response-visible\r\n" +
                            "Content-Length: 2\r\nConnection: close\r\n\r\nOK"
                        ).toByteArray(Charsets.ISO_8859_1),
                )
                headers
            }
        }
        try {
            val request = Request.Builder()
                .url(url)
                .header("authorization", "Bearer synthetic-token")
                .header("COOKIE", "session=synthetic-request")
                .header("Proxy-Authorization", "Basic synthetic-proxy")
                .header("X-UAT-Visible", "request-visible")
                .build()
            val client = OkHttpClient.Builder()
                .addInterceptor(interceptor)
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(10, TimeUnit.SECONDS)
                .build()
            client.newCall(request).execute().use { response ->
                assertEquals(200, response.code)
                assertEquals("session=synthetic-response; HttpOnly", response.header("Set-Cookie"))
                assertEquals("OK", response.body.string())
            }
            val wireHeaders = received.get(10, TimeUnit.SECONDS)
            assertEquals("Bearer synthetic-token", wireHeaders["authorization"])
            assertEquals("session=synthetic-request", wireHeaders["cookie"])
            assertEquals("Basic synthetic-proxy", wireHeaders["proxy-authorization"])
            assertEquals("request-visible", wireHeaders["x-uat-visible"])

            val (requestHeaders, responseHeaders) = awaitRecordedHeaders(context, url)
            val recordedRequest = parseHeaders(requestHeaders)
            val recordedResponse = parseHeaders(responseHeaders)
            assertEquals("**", recordedRequest["authorization"])
            assertEquals("**", recordedRequest["cookie"])
            assertEquals("**", recordedRequest["proxy-authorization"])
            assertEquals("request-visible", recordedRequest["x-uat-visible"])
            assertEquals("**", recordedResponse["set-cookie"])
            assertEquals("response-visible", recordedResponse["x-uat-visible"])
        } finally {
            server.close()
            executor.shutdownNow()
            val path = context.getDatabasePath("chucker.db")
            if (path.exists()) {
                SQLiteDatabase.openDatabase(path.path, null, SQLiteDatabase.OPEN_READWRITE).use { database ->
                    val tableExists = database.rawQuery(
                        "SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = 'transactions'",
                        null,
                    ).use { it.moveToFirst() }
                    if (tableExists) database.delete("transactions", "url = ?", arrayOf(url))
                }
            }
        }
    }

    private fun awaitRecordedHeaders(context: Context, url: String): Pair<String, String> {
        val deadline = SystemClock.elapsedRealtime() + 10_000
        do {
            val path = context.getDatabasePath("chucker.db")
            if (path.exists()) {
                val headers = SQLiteDatabase.openDatabase(path.path, null, SQLiteDatabase.OPEN_READONLY).use { database ->
                    val tableExists = database.rawQuery(
                        "SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = 'transactions'",
                        null,
                    ).use { it.moveToFirst() }
                    if (!tableExists) {
                        null
                    } else {
                        database.rawQuery(
                            "SELECT requestHeaders, responseHeaders FROM transactions WHERE url = ? ORDER BY id DESC LIMIT 1",
                            arrayOf(url),
                        ).use { cursor ->
                            if (cursor.moveToFirst() && !cursor.isNull(0) && !cursor.isNull(1)) {
                                cursor.getString(0) to cursor.getString(1)
                            } else {
                                null
                            }
                        }
                    }
                }
                if (headers != null) return headers
            }
            SystemClock.sleep(50)
        } while (SystemClock.elapsedRealtime() < deadline)
        throw AssertionError("Chucker did not record the synthetic request and response headers")
    }

    private fun parseHeaders(json: String): Map<String, String> {
        val entries = JSONArray(json)
        return (0 until entries.length()).associate { index ->
            val header = entries.getJSONObject(index)
            header.getString("name").lowercase(Locale.ROOT) to header.getString("value")
        }
    }
}
