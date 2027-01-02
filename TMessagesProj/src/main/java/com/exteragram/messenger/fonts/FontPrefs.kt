/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.fonts

import okhttp3.OkHttpClient
import org.telegram.messenger.MessagesController
import tw.nekomimi.nekogram.NekoConfig
import java.util.concurrent.TimeUnit

enum class FontMode(val prefId: Int) {
    BUILT_IN(0),
    SYSTEM(1),
    CUSTOM(2);

    companion object {
        fun fromPrefId(id: Int): FontMode = entries.firstOrNull { it.prefId == id } ?: BUILT_IN
    }
}

private const val KEY_FONT_MODE = "custom_font_mode"
private const val KEY_CUSTOM_FONT_ID = "custom_font_id"

@Volatile
private var fontPrefsLoaded = false

@Volatile
private var cachedFontMode: FontMode = FontMode.BUILT_IN

@Volatile
private var cachedCustomFontId: String? = null

private fun ensureFontPrefsLoaded() {
    if (fontPrefsLoaded) return
    synchronized(FontHttpClient) {
        if (fontPrefsLoaded) return
        val prefs = MessagesController.getGlobalMainSettings()
        cachedFontMode = if (prefs.contains(KEY_FONT_MODE)) {
            FontMode.fromPrefId(prefs.getInt(KEY_FONT_MODE, FontMode.BUILT_IN.prefId))
        } else if (NekoConfig.typeface.Bool()) {
            FontMode.SYSTEM
        } else {
            FontMode.BUILT_IN
        }
        cachedCustomFontId = prefs.getString(KEY_CUSTOM_FONT_ID, null)
        fontPrefsLoaded = true
    }
}

var fontMode: FontMode
    get() {
        ensureFontPrefsLoaded()
        return cachedFontMode
    }
    set(value) {
        ensureFontPrefsLoaded()
        cachedFontMode = value
        MessagesController.getGlobalMainSettings().edit()
            .putInt(KEY_FONT_MODE, value.prefId)
            .apply()
        val system = value == FontMode.SYSTEM
        if (NekoConfig.typeface.Bool() != system) {
            NekoConfig.typeface.setConfigBool(system)
        }
    }

var customFontId: String?
    get() {
        ensureFontPrefsLoaded()
        return cachedCustomFontId
    }
    set(value) {
        ensureFontPrefsLoaded()
        cachedCustomFontId = value
        val editor = MessagesController.getGlobalMainSettings().edit()
        if (value == null) {
            editor.remove(KEY_CUSTOM_FONT_ID)
        } else {
            editor.putString(KEY_CUSTOM_FONT_ID, value)
        }
        editor.apply()
    }

internal object FontHttpClient {
    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .build()
    }
}
