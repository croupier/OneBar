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
    private const val MAX_BYTES = 8 * 1024 * 1024

    /** Один кэш растров: иконки 96×96 и фотографии контактов считаются по фактическим байтам. */
    private val images = object : LruCache<String, ImageBitmap>(MAX_BYTES) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }

    /** Отрицательный результат тоже кэш: иначе отсутствующий обработчик дёргал бы PM повторно. */
    private val handlerIcons = Collections.synchronizedMap(mutableMapOf<String, HandlerIconEntry>())

    private class HandlerIconEntry(val icon: HandlerIcon?)

    private fun appKey(pkg: String, shape: IconShape) = "app:$pkg@${shape.ordinal}"

    fun peekApp(pkg: String, shape: IconShape): ImageBitmap? = images.get(appKey(pkg, shape))

    /** Вызывать только вне главного потока: внутри getApplicationIcon и растеризация. */
    fun appIcon(pm: PackageManager, pkg: String, shape: IconShape): ImageBitmap? {
        val key = appKey(pkg, shape)
        images.get(key)?.let { return it }
        val bitmap = runCatching { iconBitmap(pm.getApplicationIcon(pkg), shape) }.getOrNull() ?: return null
        images.put(key, bitmap)
        return bitmap
    }

    private fun photoKey(id: Long, px: Int) = "photo:$id@$px"

    fun peekPhoto(id: Long, px: Int): ImageBitmap? = images.get(photoKey(id, px))

    fun putPhoto(id: Long, px: Int, bitmap: ImageBitmap) {
        images.put(photoKey(id, px), bitmap)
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
