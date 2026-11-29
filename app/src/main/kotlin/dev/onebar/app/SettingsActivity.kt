package dev.onebar.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatDelegate
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.onebar.app.data.DefaultHistoryStore
import dev.onebar.app.data.DefaultUpdateChecker
import dev.onebar.app.data.IconShape
import dev.onebar.app.data.KeyboardStartup
import dev.onebar.app.data.LanguageOption
import dev.onebar.app.data.toLocales
import dev.onebar.app.ui.SettingsScreen
import dev.onebar.app.ui.isSystemIconShapeAvailable
import dev.onebar.app.ui.theme.OneBarTheme
import dev.onebar.app.ui.theme.toNightMode

class SettingsActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val history = DefaultHistoryStore(applicationContext)
        val searchPreferences = (application as OneBarApplication).searchPreferencesStore
        val analytics = (application as OneBarApplication).usageAnalytics
        val updateChecker = DefaultUpdateChecker(applicationContext)
        enableEdgeToEdge()
        val appearanceStore = (application as OneBarApplication).appearanceStore
        val firstRunLanguage = intent.getBooleanExtra(EXTRA_FIRST_RUN_LANGUAGE, false) &&
            appearanceStore.requiresLanguageSelection
        setContent {
            val theme by appearanceStore.theme.collectAsStateWithLifecycle()
            var checkUpdates by remember { mutableStateOf(updateChecker.checkEnabled) }
            val keyboardStartup by appearanceStore.keyboardStartup.collectAsStateWithLifecycle()
            val iconShape by appearanceStore.iconShape.collectAsStateWithLifecycle()
            val systemIconShapeAvailable = remember { isSystemIconShapeAvailable() }
            val searchOptions by searchPreferences.options.collectAsStateWithLifecycle()
            OneBarTheme(theme = theme) {
                val saveHistory by history.saveHistory.collectAsStateWithLifecycle(initialValue = true)
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    SettingsScreen(
                        onBack = { if (!firstRunLanguage) finish() },
                        initialLanguageSelection = firstRunLanguage,
                        language = currentLanguage(),
                        theme = theme,
                        keyboardStartup = keyboardStartup,
                        iconShape = iconShape,
                        systemIconShapeAvailable = systemIconShapeAvailable,
                        onLanguageChange = {
                            appearanceStore.completeLanguageSelection()
                            AppCompatDelegate.setApplicationLocales(it.toLocales())
                            if (firstRunLanguage) {
                                startActivity(
                                    Intent(this, MainActivity::class.java)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
                                )
                                finish()
                            }
                        },
                        onThemeChange = {
                            appearanceStore.setTheme(it)
                            AppCompatDelegate.setDefaultNightMode(it.toNightMode())
                        },
                        onKeyboardStartupChange = appearanceStore::setKeyboardStartup,
                        onIconShapeChange = appearanceStore::setIconShape,
                        initialSearchOptions = searchOptions,
                        onSearchOptionsChange = searchPreferences::setOptions,
                        saveHistory = saveHistory,
                        onSaveHistory = { enabled -> history.setSaveHistory(enabled) },
                        onClearHistory = { history.clearQueries() },
                        analyticsEnabled = analytics.isEnabled,
                        analyticsAvailable = analytics.isConfigured,
                        onAnalyticsChange = analytics::setEnabled,
                        checkUpdates = checkUpdates,
                        onCheckUpdatesChange = { enabled ->
                            updateChecker.setCheckEnabled(enabled)
                            checkUpdates = enabled
                        },
                        onSend = ::sendFeedback,
                    )
                }
            }
        }
    }

    private fun sendFeedback(message: String) {
        try {
            startActivity(feedbackIntent(this, message))
        } catch (_: ActivityNotFoundException) {
            try {
                startActivity(
                    Intent.createChooser(
                        feedbackShareIntent(this, message),
                        getString(R.string.settings_feedback_share_title),
                    ),
                )
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(this, R.string.settings_feedback_no_mail_app, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun currentLanguage(): LanguageOption {
        val locales = AppCompatDelegate.getApplicationLocales()
        if (locales.isEmpty()) return LanguageOption.SYSTEM
        return when (locales.get(0)?.language) {
            "ru" -> LanguageOption.RUSSIAN
            "en" -> LanguageOption.ENGLISH
            else -> LanguageOption.SYSTEM
        }
    }

    companion object {
        const val EXTRA_FIRST_RUN_LANGUAGE = "first_run_language"
    }
}

internal fun feedbackIntent(context: Context, message: String): Intent {
    val email = context.getString(R.string.settings_email)
    // Часть почтовых клиентов игнорирует extras у SENDTO; selector оставляет выбор только среди почты.
    return Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        selector = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))
        putExtra(Intent.EXTRA_EMAIL, arrayOf(email))
        putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.settings_feedback_subject))
        putExtra(Intent.EXTRA_TEXT, feedbackBody(context, message))
    }
}

internal fun feedbackShareIntent(context: Context, message: String): Intent {
    val email = context.getString(R.string.settings_email)
    val body = buildString {
        appendLine(context.getString(R.string.settings_feedback_share_recipient, email))
        appendLine()
        append(feedbackBody(context, message))
    }
    return Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.settings_feedback_subject))
        putExtra(Intent.EXTRA_TEXT, body)
    }
}

private fun feedbackBody(context: Context, message: String): String {
    val versionName = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    val debug = context.getString(
        R.string.settings_debug,
        versionName.ifBlank { "—" },
        Build.MANUFACTURER,
        Build.MODEL,
        Build.VERSION.RELEASE,
        Build.VERSION.SDK_INT,
    )
    return buildString {
        if (message.isNotBlank()) {
            appendLine(message.trim())
            appendLine()
        }
        appendLine(context.getString(R.string.settings_feedback_notice))
        appendLine()
        append(debug)
    }
}
