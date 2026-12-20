package com.substrack.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests for [PredefinedService.notificationIcon].
 *
 * Regression guard for the bug where raw drawable keys ("ic_service_*")
 * leaked into notification titles instead of emoji prefixes.
 */
class PredefinedServiceNotificationIconTest {

    // 1. Blank input → empty string (no prefix)

    @Test
    fun blankInputReturnsEmptyString() {
        assertEquals("", PredefinedService.notificationIcon(""))
    }

    @Test
    fun whitespaceOnlyInputReturnsEmptyString() {
        assertEquals("", PredefinedService.notificationIcon("   "))
        assertEquals("", PredefinedService.notificationIcon("\t\n "))
    }

    // 2. Non-key input → passthrough (custom emoji or arbitrary custom string)

    @Test
    fun customEmojiIsPassedThroughUnchanged() {
        assertEquals("🎉", PredefinedService.notificationIcon("🎉"))
    }

    @Test
    fun nonPrefixedStringIsPassedThroughUnchanged() {
        assertEquals("my_custom_icon", PredefinedService.notificationIcon("my_custom_icon"))
    }

    // 3. Known ic_service_* keys → mapped emoji (exact values from iconEmojis map)

    @Test
    fun knownKeysMapToExactEmojis() {
        assertEquals("🎵", PredefinedService.notificationIcon("ic_service_spotify"))
        assertEquals("🎬", PredefinedService.notificationIcon("ic_service_netflix"))
        assertEquals("▶️", PredefinedService.notificationIcon("ic_service_youtube"))
        assertEquals("📦", PredefinedService.notificationIcon("ic_service_amazonprimevideo"))
        assertEquals("🏰", PredefinedService.notificationIcon("ic_service_apple"))
        assertEquals("🎧", PredefinedService.notificationIcon("ic_service_applepodcasts"))
        // New per-service keys
        assertEquals("🏰", PredefinedService.notificationIcon("ic_service_disneyplus"))
        assertEquals("☁️", PredefinedService.notificationIcon("ic_service_icloud"))
        assertEquals("🎮", PredefinedService.notificationIcon("ic_service_nintendoswitch"))
        assertEquals("🎵", PredefinedService.notificationIcon("ic_service_applemusic"))
        assertEquals("🎶", PredefinedService.notificationIcon("ic_service_youtubemusic"))
        assertEquals("✈️", PredefinedService.notificationIcon("ic_service_telegram"))
        assertEquals("💬", PredefinedService.notificationIcon("ic_service_discord"))
        assertEquals("🟢", PredefinedService.notificationIcon("ic_service_xboxgamepass"))
        assertEquals("☁️", PredefinedService.notificationIcon("ic_service_googleone"))
        assertEquals("📄", PredefinedService.notificationIcon("ic_service_microsoft365"))
        assertEquals("🎨", PredefinedService.notificationIcon("ic_service_adobecreativecloud"))
        assertEquals("📺", PredefinedService.notificationIcon("ic_service_appletv"))
    }

    // 4. Unknown ic_service_* key → generic fallback emoji

    @Test
    fun unknownServiceKeyReturnsFallbackEmoji() {
        assertEquals("🔔", PredefinedService.notificationIcon("ic_service_unknown"))
    }

    // 5. Exhaustive guard: no predefined service leaks a raw ic_service_* key

    @Test
    fun everyPredefinedServiceKeyResolvesToNonBlankNonRawValue() {
        val keys = PredefinedService.all
            .map { it.iconResourceName }
            .filter { it.isNotBlank() }
            .distinct()

        // Sanity: the predefined set should have all 24 distinct icon keys mapped.
        assertEquals(24, keys.size)

        for (key in keys) {
            val result = PredefinedService.notificationIcon(key)
            assertFalse(
                "notificationIcon($key) must not be blank",
                result.isBlank()
            )
            assertFalse(
                "notificationIcon($key) must not leak raw key: got '$result'",
                result.startsWith("ic_service_")
            )
        }
    }

    @Test
    fun exhaustivelyCoversAllDistinctKeysWithExpectedEmoji() {
        // Every distinct key must produce the exact emoji from the map,
        // i.e. none of them may hit the fallback.
        val expected: Map<String, String> = mapOf(
            "ic_service_netflix" to "🎬",
            "ic_service_spotify" to "🎵",
            "ic_service_youtube" to "▶️",
            "ic_service_amazonprimevideo" to "📦",
            "ic_service_hbo" to "📺",
            "ic_service_paramountplus" to "🏔️",
            "ic_service_hulu" to "📺",
            "ic_service_deezer" to "🎵",
            "ic_service_tidal" to "🎵",
            "ic_service_youtubemusic" to "🎶",
            "ic_service_telegram" to "✈️",
            "ic_service_discord" to "💬",
            "ic_service_twitch" to "🎮",
            "ic_service_steam" to "🎮",
            "ic_service_xboxgamepass" to "🟢",
            "ic_service_playstation" to "🎮",
            "ic_service_googleone" to "☁️",
            "ic_service_microsoft365" to "📄",
            "ic_service_adobecreativecloud" to "🎨",
            "ic_service_appletv" to "📺",
            // New per-service keys (previously shared legacy keys)
            "ic_service_disneyplus" to "🏰",
            "ic_service_icloud" to "☁️",
            "ic_service_nintendoswitch" to "🎮",
            "ic_service_applemusic" to "🎵"
        )

        val keys = PredefinedService.all
            .map { it.iconResourceName }
            .filter { it.isNotBlank() }
            .distinct()

        // The map must be exactly complete: no extra, no missing.
        assertEquals(expected.keys, keys.toSet())

        for (key in keys) {
            val result = PredefinedService.notificationIcon(key)
            assertTrue(
                "notificationIcon($key) should return mapped emoji '${expected[key]}' but got '$result'",
                result == expected[key]
            )
        }
    }
}