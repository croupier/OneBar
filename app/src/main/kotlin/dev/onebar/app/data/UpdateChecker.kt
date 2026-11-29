package dev.onebar.app.data

import android.content.Context
import android.content.SharedPreferences

/**
 * Решение «показать обновление или молчать» вынесено из экрана, чтобы его можно было проверить
 * без сети и без Compose. Пользователь включает проверку сам; без разрешения запросов нет.
 */
interface UpdateChecker {
    val checkEnabled: Boolean

    fun setCheckEnabled(enabled: Boolean)

    /** Релиз, о котором стоит сказать сейчас; null — показывать нечего. */
    suspend fun pendingRelease(): ReleaseInfo?

    /** Версию больше не напоминаем, пока не выйдет следующая. */
    fun suppress(version: String)
}

class DefaultUpdateChecker(
    private val preferences: SharedPreferences,
    private val repository: UpdateRepository,
    private val currentVersion: String,
    private val now: () -> Long = System::currentTimeMillis,
) : UpdateChecker {

    override val checkEnabled: Boolean
        get() = preferences.getBoolean(KEY_ENABLED, false)

    override fun setCheckEnabled(enabled: Boolean) {
        preferences.edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    override suspend fun pendingRelease(): ReleaseInfo? {
        // Без собственного номера сравнивать не с чем: молчим, не расходуя запрос.
        if (!checkEnabled || currentVersion.isBlank()) return null
        val timestamp = now()
        if (timestamp - preferences.getLong(KEY_LAST_CHECK, 0L) < CHECK_INTERVAL_MS) return null
        val release = runCatching { repository.latestRelease() }.getOrNull()
        // Отметку ставим и при неудаче: без сети экран не должен дёргать GitHub на каждом запуске.
        preferences.edit().putLong(KEY_LAST_CHECK, timestamp).apply()
        if (release == null) return null
        if (!isNewerVersion(release.version, currentVersion)) return null
        return release.takeUnless { it.version == preferences.getString(KEY_SUPPRESSED, null) }
    }

    override fun suppress(version: String) {
        preferences.edit().putString(KEY_SUPPRESSED, version).apply()
    }

    companion object {
        private const val PREFERENCES_NAME = "update_check"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_LAST_CHECK = "last_check"
        private const val KEY_SUPPRESSED = "suppressed"
        private const val CHECK_INTERVAL_MS = 24 * 60 * 60 * 1_000L

        operator fun invoke(context: Context, repository: UpdateRepository = DefaultUpdateRepository()): UpdateChecker {
            val packageInfo = runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }
            return DefaultUpdateChecker(
                preferences = context.applicationContext
                    .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE),
                repository = repository,
                currentVersion = packageInfo.getOrNull()?.versionName.orEmpty(),
            )
        }
    }
}
