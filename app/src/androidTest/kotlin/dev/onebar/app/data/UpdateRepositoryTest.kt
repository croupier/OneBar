package dev.onebar.app.data

import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4

@RunWith(AndroidJUnit4::class)
class UpdateRepositoryTest {

    @Test
    fun `тег_без_v_и_ссылка_читаются_из_json`() {
        val body = """
            {"tag_name":"v0.16.0","name":"OneBar 0.16.0",
             "html_url":"https://github.com/croupier/OneBar/releases/tag/v0.16.0",
             "assets":[{"name":"OneBar-0.16.0.apk"}]}
        """.trimIndent()
        var opened: ReleaseConnection? = null
        val repository = DefaultUpdateRepository { url ->
            ReleaseConnection(body, URL(url)).also { opened = it }
        }

        val release = runBlocking { repository.latestRelease() }

        assertEquals("0.16.0", release.version)
        assertEquals("https://github.com/croupier/OneBar/releases/tag/v0.16.0", release.url)
        assertEquals("OneBar", opened!!.getRequestProperty("User-Agent"))
        // Проверка обновлений — фиксированный адрес без параметров: в URL нет ни устройства, ни запросов.
        assertFalse(opened!!.requestUrl.toString().contains("?"))
    }

    @Test
    fun `ответ_без_тега_считается_сбоем`() {
        val repository = DefaultUpdateRepository { ReleaseConnection("""{"upload_url":"https://uploads.example"}""") }

        try {
            runBlocking { repository.latestRelease() }
            fail("ответ без tag_name должен считаться сбоем")
        } catch (_: IOException) {
        }
    }

    private class ReleaseConnection(
        private val body: String,
        url: URL = URL("https://api.github.com/repos/croupier/OneBar/releases/latest"),
    ) : HttpURLConnection(url) {
        val requestUrl: URL get() = getURL()

        override fun connect() = Unit
        override fun disconnect() = Unit
        override fun usingProxy(): Boolean = false
        override fun getInputStream(): InputStream = ByteArrayInputStream(body.toByteArray(Charsets.UTF_8))
    }
}
