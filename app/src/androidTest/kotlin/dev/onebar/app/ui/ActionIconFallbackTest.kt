package dev.onebar.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.onebar.app.R
import dev.onebar.app.ui.theme.OneBarTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Когда обработчик СМС или звонка не найден, плитка остаётся векторной заглушкой. Она обязана
 * растягиваться подложкой так же, как брендовые бейджи Я/G, иначе два действия ведут себя по-разному.
 */
@RunWith(AndroidJUnit4::class)
class ActionIconFallbackTest {

    @get:Rule
    val ui = createComposeRule()

    private val reveal = mutableFloatStateOf(0f)

    @Test
    fun `заглушка_действия_имеет_подложку_на_весь_тайл`() {
        showFallback()

        assertPlateMatchesTile()
    }

    @Test
    fun `подложка_заглушки_растётся_вместе_с_тайлом`() {
        showFallback()
        val rest = bounds(TILE).width

        // Второе setContent правило не принимает: протяжку меняем состоянием внутри той же композиции.
        ui.runOnIdle { reveal.floatValue = 0.5f }
        ui.waitUntil(TIMEOUT_MS) { bounds(TILE).width > rest }
        assertTrue(
            "подложка тянется вместе с тайлом",
            bounds(PLATE).width > rest,
        )

        assertPlateMatchesTile()
    }

    private fun showFallback() {
        ui.setContent {
            OneBarTheme {
                CompositionLocalProvider(
                    LocalSwipeReveal provides reveal.floatValue,
                    LocalSwipeRowWidth provides 360.dp,
                ) {
                    Box {
                        ActionIcon(
                            handler = null,
                            fallbackIcon = painterResource(R.drawable.ic_sms),
                            contentDescription = "СМС",
                            onClick = {},
                            modifier = Modifier.testTag(TILE),
                            caption = "СМС",
                            plateModifier = Modifier.testTag(PLATE),
                        )
                    }
                }
            }
        }
    }

    private fun assertPlateMatchesTile() {
        val tile = bounds(TILE)
        val plate = bounds(PLATE)
        assertEquals(tile.width, plate.width, 1f)
        assertEquals(tile.height, plate.height, 1f)
    }

    private fun bounds(tag: String): Rect =
        ui.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    private companion object {
        const val TILE = "fallback-tile"
        const val PLATE = "fallback-plate"
        const val TIMEOUT_MS = 5_000L
    }
}
