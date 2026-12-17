package com.substrack.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppLanguageTest {

    @Test
    fun `stored value round trips for all languages`() {
        for (language in AppLanguage.values()) {
            val stored = AppLanguage.storedValue(language)
            assertEquals(language, AppLanguage.fromStoredValue(stored))
        }
    }

    @Test
    fun `unknown stored values fall back to SYSTEM`() {
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromStoredValue(null))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromStoredValue(""))
        assertEquals(AppLanguage.DE, AppLanguage.fromStoredValue("de"))
        assertEquals(AppLanguage.PL, AppLanguage.fromStoredValue("pl"))
        assertEquals(AppLanguage.IT, AppLanguage.fromStoredValue("it"))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromStoredValue("SYSTEM"))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromStoredValue("en ")) // with trailing space
    }

    @Test
    fun `selectable contains SYSTEM and all supported languages`() {
        assertEquals(listOf(AppLanguage.SYSTEM, AppLanguage.EN, AppLanguage.CS, AppLanguage.DE, AppLanguage.PL, AppLanguage.HU, AppLanguage.IT), AppLanguage.selectable)
    }

    @Test
    fun `locale mapping is correct`() {
        assertNull(AppLanguage.SYSTEM.locale())
        assertEquals("en", AppLanguage.EN.locale()?.language)
        assertEquals("cs", AppLanguage.CS.locale()?.language)
        assertEquals("CZ", AppLanguage.CS.locale()?.country)
        assertEquals("de", AppLanguage.DE.locale()?.language)
        assertEquals("DE", AppLanguage.DE.locale()?.country)
        assertEquals("pl", AppLanguage.PL.locale()?.language)
        assertEquals("PL", AppLanguage.PL.locale()?.country)
        assertEquals("it", AppLanguage.IT.locale()?.language)
        assertEquals("IT", AppLanguage.IT.locale()?.country)
    }
}
