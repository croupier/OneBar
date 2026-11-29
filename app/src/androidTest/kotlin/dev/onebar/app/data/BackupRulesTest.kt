package dev.onebar.app.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.onebar.app.R
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.xmlpull.v1.XmlPullParser

/**
 * Правила резервного копирования читаются скомпилированными из res/xml: тест ловит и опечатку в
 * пути, и случайное удаление исключения, которое вернёт персональные данные в облако.
 */
@RunWith(AndroidJUnit4::class)
class BackupRulesTest {

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun `legacy_backup_исключает_журнал_и_избранное`() {
        assertExcluded(R.xml.backup_rules, "full-backup-content")
    }

    @Test
    fun `облачный_backup_и_перенос_исключают_журнал_и_избранное`() {
        assertExcluded(R.xml.data_extraction_rules, "cloud-backup")
        assertExcluded(R.xml.data_extraction_rules, "device-transfer")
    }

    /** Пути исключений внутри одной цели копирования; домен у файлов один — file. */
    private fun assertExcluded(resource: Int, target: String) {
        val parser = context.resources.getXml(resource)
        var inside = false
        val paths = mutableListOf<String>()
        while (parser.eventType != XmlPullParser.END_DOCUMENT) {
            when (parser.eventType) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    target -> inside = true
                    "exclude" -> if (inside) {
                        assertEquals("file", parser.getAttributeValue(null, "domain"))
                        paths += parser.getAttributeValue(null, "path")
                    }
                }

                XmlPullParser.END_TAG -> if (parser.name == target) inside = false
            }
            parser.next()
        }
        assertEquals(EXCLUDED, paths)
    }

    private companion object {
        /** Журнал названий и номеров контактов плюс избранное с их lookupKey. */
        val EXCLUDED = listOf(
            "datastore/history.preferences_pb",
            "datastore/history.preferences_pb.tmp",
            "datastore/favorites.preferences_pb",
            "datastore/favorites.preferences_pb.tmp",
        )
    }
}
