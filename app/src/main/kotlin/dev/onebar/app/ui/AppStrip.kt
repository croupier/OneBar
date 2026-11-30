package dev.onebar.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.onebar.app.data.LaunchableApp

private const val APP_STRIP_ITEMS = 4

/**
 * Скоростная ветка: автоцикл со смещением на 40 dp убран — animateScrollBy по LazyRow
 * каждые 10 с гонял пересборку видимых плиток с иконками. Полоса статична, жесты живы.
 */
@Composable
fun AppAutoStrip(
    apps: List<LaunchableApp>,
    favoritePackages: Set<String>,
    actions: AppUiActions,
    modifier: Modifier = Modifier,
) {
    if (apps.isEmpty()) return
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val gap = (
            (maxWidth - AppRowStart - AppRowEndInset - AppItemWidth * APP_STRIP_ITEMS) /
                (APP_STRIP_ITEMS - 1)
            ).coerceAtLeast(0.dp)
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("apps-strip"),
            contentPadding = PaddingValues(start = AppRowStart, end = 0.dp),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items(apps, key = { it.packageName }) { app ->
                AppItem(
                    app = app,
                    favorite = app.packageName in favoritePackages,
                    actions = actions,
                    slotTag = "app-strip-slot-${app.packageName}",
                )
            }
        }
    }
}
