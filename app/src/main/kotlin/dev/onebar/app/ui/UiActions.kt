package dev.onebar.app.ui

import dev.onebar.app.data.ContactEntry
import dev.onebar.app.data.LaunchableApp

/**
 * Скоростная ветка: колбэки строк передаём через стабильные держатели. Лямбда, созданная
 * на каждой реконпозиции, лишает Compose права пропустить строку, и на Redmi любая запись
 * в состояние пересобирает все видимые ряды. Держатель создаётся один раз в remember,
 * поля обновляются при композиции, а строка зовёт их в момент клика.
 */
class AppUiActions {
    var onOpen: (LaunchableApp) -> Unit = {}
    var onMenu: (LaunchableApp) -> Unit = {}
}

internal class ContactsUiActions(val swipeRows: SwipeRowController) {
    var smsIcon: HandlerIcon? = null
    var callIcon: HandlerIcon? = null
    var onRequestPermission: () -> Unit = {}
    var onSms: (ContactEntry) -> Unit = {}
    var onCall: (ContactEntry) -> Unit = {}
    var onOpen: (ContactEntry) -> Unit = {}
    var onMenu: (ContactEntry) -> Unit = {}
}

internal class WebUiActions(val swipeRows: SwipeRowController) {
    var onPick: (String) -> Unit = {}
    var onSearch: (WebEngine, String) -> Unit = { _, _ -> }
}
