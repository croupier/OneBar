package dev.onebar.app.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateVersionTest {

    @Test
    fun `младший разряд не сравнивается как текст`() {
        assertTrue(isNewerVersion("0.15.0", "0.9.0"))
        assertFalse(isNewerVersion("0.9.0", "0.15.0"))
        assertTrue(isNewerVersion("1.0.0", "0.99.99"))
    }

    @Test
    fun `равные и пустые номера не считают обновлением`() {
        assertFalse(isNewerVersion("0.15.3", "0.15.3"))
        assertFalse(isNewerVersion("0.15", "0.15.0"))
        assertFalse(isNewerVersion("", "0.15.3"))
        assertFalse(isNewerVersion("0.15.3", ""))
    }

    @Test
    fun `префикс v и суффиксы не мешают сравнению`() {
        assertTrue(isNewerVersion("v0.16.0", "0.15.3"))
        assertTrue(isNewerVersion("0.16.0-beta", "0.15.3"))
        assertFalse(isNewerVersion("0.15.3-beta", "0.15.3"))
    }
}
