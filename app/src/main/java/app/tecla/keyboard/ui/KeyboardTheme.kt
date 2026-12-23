package app.tecla.keyboard.ui

import android.content.Context
import android.content.res.Configuration
import app.tecla.keyboard.settings.ThemeChoice

/** iPhone-like keyboard colors (ARGB). */
data class KeyboardTheme(
    val background: Int,
    val key: Int,
    val functionKey: Int,
    val keyText: Int,
    val shadow: Int,
    val accent: Int,
    val accentText: Int,
    val hint: Int,
    /** Accent marks in key corners: brighter than other hints so they are easy to tell apart. */
    val accentHint: Int
) {
    companion object {
        /** The colors for a theme setting; "system" follows the phone's dark mode. */
        fun of(choice: ThemeChoice, context: Context): KeyboardTheme = when (choice) {
            ThemeChoice.BLACKOUT -> BLACKOUT
            ThemeChoice.DARK -> DARK
            ThemeChoice.LIGHT -> LIGHT
            ThemeChoice.SYSTEM -> {
                val night = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
                if (night == Configuration.UI_MODE_NIGHT_YES) BLACKOUT else LIGHT
            }
        }

        /** Pure black background with dark keys; the default theme. */
        val BLACKOUT = KeyboardTheme(
            background = 0xFF000000.toInt(),
            key = 0xFF1C1C1E.toInt(),
            functionKey = 0xFF0E0E0F.toInt(),
            keyText = 0xFFFFFFFF.toInt(),
            shadow = 0xFF000000.toInt(),
            accent = 0xFF0A84FF.toInt(),
            accentText = 0xFFFFFFFF.toInt(),
            hint = 0xFF8E8E93.toInt(),
            accentHint = 0xFFD1D1D6.toInt()
        )

        val LIGHT = KeyboardTheme(
            background = 0xFFD1D4DA.toInt(),
            key = 0xFFFFFFFF.toInt(),
            functionKey = 0xFFABB0BC.toInt(),
            keyText = 0xFF000000.toInt(),
            shadow = 0xFF898A8D.toInt(),
            accent = 0xFF007AFF.toInt(),
            accentText = 0xFFFFFFFF.toInt(),
            hint = 0x99000000.toInt(),
            accentHint = 0xCC000000.toInt()
        )

        val DARK = KeyboardTheme(
            background = 0xFF232325.toInt(),
            key = 0xFF636366.toInt(),
            functionKey = 0xFF3A3A3C.toInt(),
            keyText = 0xFFFFFFFF.toInt(),
            shadow = 0xFF000000.toInt(),
            accent = 0xFF0A84FF.toInt(),
            accentText = 0xFFFFFFFF.toInt(),
            hint = 0xB3FFFFFF.toInt(),
            accentHint = 0xE6FFFFFF.toInt()
        )
    }
}
