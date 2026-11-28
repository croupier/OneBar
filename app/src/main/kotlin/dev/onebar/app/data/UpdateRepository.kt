package dev.onebar.app.data

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/** Последний опубликованный релиз: номер без префикса «v» и страница релиза. */
data class ReleaseInfo(val version: String, val url: String)

/** Отдельный интерфейс, чтобы экран поиска тестировался без сети. */
interface UpdateRepository {
    /** Бросает сетевую ошибку наружу — решение о молчании принимает [UpdateChecker]. */
    suspend fun latestRelease(): ReleaseInfo
}

class DefaultUpdateRepository internal constructor(
    private val openConnection: (String) -> HttpURLConnection,
) : UpdateRepository {

    constructor() : this({ url -> URL(url).openConnection() as HttpURLConnection })

    override suspend fun latestRelease(): ReleaseInfo {
        val connection = openConnection(ENDPOINT).apply {
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            requestMethod = "GET"
            // GitHub отдаёт 403 без User-Agent; персональных данных в запросе нет.
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "application/vnd.github+json")
        }
        return try {
            coroutineScope {
                // disconnect() будит блокирующее чтение, если корутину отменили при закрытии экрана.
                val cancellation = launch(start = CoroutineStart.UNDISPATCHED) {
                    try {
                        awaitCancellation()
                    } finally {
                        connection.disconnect()
                    }
                }
                try {
                    withContext(Dispatchers.IO) {
                        val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                            val builder = StringBuilder()
                            var total = 0
                            while (total <= MAX_RESPONSE_CHARS) {
                                val buffer = CharArray(minOf(4_096, MAX_RESPONSE_CHARS + 1 - total))
                                val count = reader.read(buffer)
                                if (count < 0) break
                                builder.append(buffer, 0, count)
                                total += count
                            }
                            if (total > MAX_RESPONSE_CHARS) null else builder.toString()
                        }
                        ensureActive()
                        parse(body ?: throw java.io.IOException("ответ обрезан"))
                    }
                } finally {
                    cancellation.cancel()
                }
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun parse(body: String): ReleaseInfo {
        val json = JSONObject(body)
        val tag = json.optString("tag_name")
        val url = json.optString("html_url")
        if (tag.isBlank() || url.isBlank()) throw java.io.IOException("в ответе нет tag_name или html_url")
        return ReleaseInfo(tag.removePrefix("v").trim(), url)
    }

    private companion object {
        const val ENDPOINT = "https://api.github.com/repos/croupier/OneBar/releases/latest"
        const val USER_AGENT = "OneBar"
        const val TIMEOUT_MS = 3_000
        const val MAX_RESPONSE_CHARS = 64 * 1024
    }
}

/**
 * Номера сравниваем по числам: 0.15.3 новее 0.9.0, а 0.15.0 — новее 0.15. Суффиксы («-beta»)
 * и нечисловой текст отбрасываем, иначе «v0.16.0-beta» не сравнится с «0.15.3».
 */
internal fun isNewerVersion(candidate: String, current: String): Boolean {
    val newer = versionParts(candidate)
    val running = versionParts(current)
    // Без хотя бы одной цифры с любой стороны сравнивать нечего: считаем, что обновления нет.
    if (newer.isEmpty() || running.isEmpty()) return false
    for (index in 0 until maxOf(newer.size, running.size)) {
        val left = newer.getOrElse(index) { 0 }
        val right = running.getOrElse(index) { 0 }
        if (left != right) return left > right
    }
    return false
}

private fun versionParts(version: String): List<Int> = version.lowercase(Locale.ROOT)
    .removePrefix("v")
    .split('.', '-', '+', '_')
    .takeWhile { it.isNotEmpty() && it.all(Char::isDigit) }
    .map { it.toInt() }
