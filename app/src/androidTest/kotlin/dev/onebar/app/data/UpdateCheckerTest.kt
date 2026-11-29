package dev.onebar.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UpdateCheckerTest {

    private lateinit var preferences: SharedPreferences
    private var clock = 1_700_000_000_000L

    @Before
    fun clearPreferences() {
        preferences = InstrumentationRegistry.getInstrumentation().targetContext
            .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
        preferences.edit().clear().commit()
    }

    @Test
    fun `выключенная_проверка_не_ходит_в_сеть`() = runBlocking {
        val repository = CountingRepository(ReleaseInfo("0.16.0", URL))
        val checker = checker(repository)

        assertNull(checker.pendingRelease())
        assertEquals(0, repository.asked)
    }

    @Test
    fun `новый_релиз_показывается_раз_в_сутки`() = runBlocking {
        val repository = CountingRepository(ReleaseInfo("0.16.0", URL))
        val checker = checker(repository).apply { setCheckEnabled(true) }

        assertEquals(ReleaseInfo("0.16.0", URL), checker.pendingRelease())
        assertNull(checker.pendingRelease())
        clock += DAY_MS - 1
        assertNull(checker.pendingRelease())
        clock += 1
        assertEquals(ReleaseInfo("0.16.0", URL), checker.pendingRelease())
        assertEquals(2, repository.asked)
    }

    @Test
    fun `установленная_и_более_старая_версии_молчат`() = runBlocking {
        val same = checker(CountingRepository(ReleaseInfo("0.15.3", URL))).apply { setCheckEnabled(true) }
        assertNull(same.pendingRelease())

        val repository = CountingRepository(ReleaseInfo("0.14.9", URL))
        clock += DAY_MS
        val older = checker(repository).apply { setCheckEnabled(true) }
        assertNull(older.pendingRelease())
        assertEquals(1, repository.asked)
    }

    @Test
    fun `известный_номер_не_напоминать_а_следующий_напомнить`() = runBlocking {
        val repository = CountingRepository(ReleaseInfo("0.16.0", URL))
        val checker = checker(repository).apply { setCheckEnabled(true) }

        assertEquals("0.16.0", checker.pendingRelease()?.version)
        checker.suppress("0.16.0")
        clock += DAY_MS
        assertNull(checker.pendingRelease())

        repository.release = ReleaseInfo("0.17.0", URL)
        clock += DAY_MS
        assertEquals("0.17.0", checker.pendingRelease()?.version)
    }

    @Test
    fun `сетевой_сбой_молчит_но_сутки_всё_равно_отсчитывает`() = runBlocking {
        val repository = CountingRepository(failure = IOException("offline"))
        val checker = checker(repository).apply { setCheckEnabled(true) }

        assertNull(checker.pendingRelease())
        assertNull(checker.pendingRelease())
        assertEquals("промах тоже стоит суток", 1, repository.asked)
    }

    @Test
    fun `неизвестная_своя_версия_ни_чего_не_показывает`() = runBlocking {
        val repository = CountingRepository(ReleaseInfo("0.16.0", URL))
        val checker = DefaultUpdateChecker(preferences, repository, currentVersion = "", now = { clock })
            .apply { setCheckEnabled(true) }

        assertNull(checker.pendingRelease())
        assertEquals(0, repository.asked)
    }

    private fun checker(repository: UpdateRepository) =
        DefaultUpdateChecker(preferences, repository, currentVersion = "0.15.3", now = { clock })

    private class CountingRepository(
        var release: ReleaseInfo? = null,
        private val failure: Exception? = null,
    ) : UpdateRepository {
        var asked = 0

        override suspend fun latestRelease(): ReleaseInfo {
            asked++
            failure?.let { throw it }
            return release ?: ReleaseInfo("0.0.0", "https://github.com/croupier/OneBar/releases")
        }
    }

    private companion object {
        const val PREFERENCES_NAME = "update-checker-test"
        const val URL = "https://github.com/croupier/OneBar/releases/tag/v0.16.0"
        const val DAY_MS = 24 * 60 * 60 * 1_000L
    }
}
