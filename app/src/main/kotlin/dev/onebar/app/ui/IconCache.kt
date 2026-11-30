package dev.onebar.app.ui

import android.content.pm.PackageManager
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import dev.onebar.app.data.IconShape
import java.util.Collections

/**
 * Кэш растеризованных иконок: PackageManager и отрисовка адаптивных слоёв стоят 5–50 мс на
 * дешёвых CPU, поэтому в композиции остаётся только чтение кэша, а вся работа уводится на IO.
 * При первом появлении списка иконка показывается заглушкой и заменяется, как только дойдёт.
 */
internal object IconCache {
    private const val BITMAP_BYTES = 96 * 96 * 4
    private const val MAX_BYTES = 8 * 1024 * 1024

    private val appIcons = object : LruCache<String, ImageBitmap>(MAX_BYTES) {
        override fun sizeOf(key: String, value: ImageBitmap) = BITMAP_BYTES
    }

    /** Отрицательный результат тоже кэш: иначе отсутствующий обработчик дёргал бы PM повторно. */
    private val handlerIcons = Collections.synchronizedMap(mutableMapOf<String, HandlerIconEntry>())

    private class HandlerIconEntry(val icon: HandlerIcon?)

    private fun appKey(pkg: String, shape: IconShape) = "$pkg@${shape.ordinal}"

    fun peekApp(pkg: String, shape: IconShape): ImageBitmap? = appIcons.get(appKey(pkg, shape))

    /** Вызывать только вне главного потока: внутри getApplicationIcon и растеризация. */
    fun appIcon(pm: PackageManager, pkg: String, shape: IconShape): ImageBitmap? {
        val key = appKey(pkg, shape)
        appIcons.get(key)?.let { return it }
        val bitmap = runCatching { iconBitmap(pm.getApplicationIcon(pkg), shape) }.getOrNull() ?: return null
        appIcons.put(key, bitmap)
        return bitmap
    }

    fun peekHandler(key: String): HandlerIcon? = handlerIcons[key]?.icon

    fun hasHandler(key: String): Boolean = handlerIcons.containsKey(key)

    /** [loader] вызывается вне главного потока; его результат, включая null, остаётся в кэше. */
    fun handlerIcon(key: String, loader: () -> HandlerIcon?): HandlerIcon? {
        handlerIcons[key]?.let { return it.icon }
        val loaded = loader()
        handlerIcons[key] = HandlerIconEntry(loaded)
        return loaded
    }
}
