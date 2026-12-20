package com.substrack.data

/**
 * Predefined service with a display name and icon (drawable resource name) for quick subscription creation.
 */
sealed class PredefinedService(
    val name: String,
    val iconResourceName: String
) {
    // ── Streaming / Entertainment ────────────────────────────────────────────────

    object Netflix : PredefinedService("Netflix", "ic_service_netflix")
    object Spotify : PredefinedService("Spotify", "ic_service_spotify")
    object YouTube : PredefinedService("YouTube", "ic_service_youtube")
    object AmazonPrimeVideo : PredefinedService("Amazon Prime Video", "ic_service_amazonprimevideo")
    object DisneyPlus : PredefinedService("Disney+", "ic_service_disneyplus")
    object HBOmax : PredefinedService("HBO Max", "ic_service_hbo")
    object ParamountPlus : PredefinedService("Paramount+", "ic_service_paramountplus")
    object Hulu : PredefinedService("Hulu", "ic_service_hulu")

    // ── Music / Audio ────────────────────────────────────────────────────────────

    object AppleMusic : PredefinedService("Apple Music", "ic_service_applemusic")
    object Deezer : PredefinedService("Deezer", "ic_service_deezer")
    object Tidal : PredefinedService("Tidal", "ic_service_tidal")
    object YouTubeMusic : PredefinedService("YouTube Music", "ic_service_youtubemusic")

    // ── Messaging / Social ────────────────────────────────────────────────────────

    object TelegramPremium : PredefinedService("Telegram Premium", "ic_service_telegram")
    object DiscordNitro : PredefinedService("Discord Nitro", "ic_service_discord")
    object TwitchTurbo : PredefinedService("Twitch Turbo", "ic_service_twitch")

    // ── Gaming / Entertainment Platforms ──────────────────────────────────────────

    object Steam : PredefinedService("Steam", "ic_service_steam")
    object XboxGamePass : PredefinedService("Xbox Game Pass", "ic_service_xboxgamepass")
    object PlayStationPlus : PredefinedService("PlayStation Plus", "ic_service_playstation")
    object NintendoSwitchOnline : PredefinedService("Nintendo Switch Online", "ic_service_nintendoswitch")

    // ── Cloud / Productivity ─────────────────────────────────────────────────────

    object GoogleOne : PredefinedService("Google One", "ic_service_googleone")
    object IcloudPlus : PredefinedService("iCloud+", "ic_service_icloud")
    object Microsoft365 : PredefinedService("Microsoft 365", "ic_service_microsoft365")
    object AdobeCreativeCloud : PredefinedService("Adobe Creative Cloud", "ic_service_adobecreativecloud")
    object AppleTVPlus : PredefinedService("Apple TV+", "ic_service_appletv")

    // ── Custom / Other ───────────────────────────────────────────────────────────

    /**
     * The "Other" entry lets the user pick any name (and optionally a custom icon).
     */
    object Other : PredefinedService("Other", "")

    companion object {
        val all: List<PredefinedService> = listOf(
            Netflix, Spotify, YouTube, AmazonPrimeVideo, DisneyPlus, HBOmax, ParamountPlus, Hulu,
            AppleMusic, Deezer, Tidal, YouTubeMusic,
            TelegramPremium, DiscordNitro, TwitchTurbo,
            Steam, XboxGamePass, PlayStationPlus, NintendoSwitchOnline,
            GoogleOne, IcloudPlus, Microsoft365, AdobeCreativeCloud, AppleTVPlus,
            Other
        )

        /**
         * Returns the PredefinedService matching [name], or null if none matches exactly.
         */
        fun fromName(name: String): PredefinedService? {
            return all.find { it.name.equals(name, ignoreCase = true) }
        }

        /**
         * Checks if an icon string refers to a predefined service (drawable resource name).
         * Custom emoji icons return false.
         */
        fun isPredefinedIcon(icon: String): Boolean {
            return icon.startsWith("ic_service_")
        }

        private const val ICON_KEY_PREFIX = "ic_service_"
        private const val FALLBACK_EMOJI = "🔔"

        /**
         * Emoji for predefined service icon keys. Legacy keys (e.g. ic_service_apple,
         * ic_service_applepodcasts, ic_service_steam) are kept for backward compatibility
         * with existing DB records, so the mapping remains approximate for old data.
         */
        private val iconEmojis: Map<String, String> = mapOf(
            "ic_service_netflix" to "🎬",
            "ic_service_spotify" to "🎵",
            "ic_service_youtube" to "▶️",
            "ic_service_amazonprimevideo" to "📦",
            "ic_service_apple" to "🏰",
            "ic_service_hbo" to "📺",
            "ic_service_paramountplus" to "🏔️",
            "ic_service_hulu" to "📺",
            "ic_service_applepodcasts" to "🎧",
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
            "ic_service_disneyplus" to "🏰",
            "ic_service_icloud" to "☁️",
            "ic_service_nintendoswitch" to "🎮",
            "ic_service_applemusic" to "🎵"
        )

        /**
         * Convert an icon field value into a human-friendly emoji prefix for notifications.
         * - blank input → "" (no prefix)
         * - custom emoji (not an ic_service_* key) → unchanged passthrough
         * - known ic_service_* key → its emoji
         * - unknown ic_service_* key → generic fallback emoji
         */
        fun notificationIcon(icon: String): String {
            if (icon.isBlank()) return ""
            if (!icon.startsWith(ICON_KEY_PREFIX)) return icon
            return iconEmojis[icon] ?: FALLBACK_EMOJI
        }
    }
}
