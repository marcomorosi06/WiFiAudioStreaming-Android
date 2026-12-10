/*
 * Copyright (c) 2026 Marco Morosi
 *
 * Licensed under the EUPL, Version 1.2 or - as soon they will be approved by
 * the European Commission - subsequent versions of the EUPL (the "Licence");
 * You may not use this work except in compliance with the Licence.
 * You may obtain a copy of the Licence at:
 *
 * https://joinup.ec.europa.eu/software/page/eupl
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the Licence is distributed on an "AS IS" basis,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the Licence for the specific language governing permissions and
 * limitations under the Licence.
 */
package com.cuscus.wifiaudiostreaming

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The splash icons in the app's colours and in black and white must stay the
 * same animation as the one in the wallpaper colours: only the two colour
 * references may differ.
 * Gradle runs unit tests from the module folder, so the paths are relative
 * to app/.
 */
class SplashIconVariantsTest {

    private fun body(name: String): String {
        val text = File("src/main/res/drawable-v31/$name").readText()
        // Drop the XML declaration and the leading comment, keep the drawable.
        return text.substring(text.indexOf("<animated-vector"))
    }

    @Test
    fun monoVariantDiffersOnlyInColours() {
        val wallpaper = body("splash_icon_animated.xml")
        val mono = body("splash_icon_animated_mono.xml")
        assertTrue(mono.contains("@color/splash_mono_accent"))
        assertTrue(mono.contains("@color/splash_mono_icon_bg"))
        assertEquals(
            wallpaper,
            mono.replace("@color/splash_mono_icon_bg", "@color/splash_icon_bg")
                .replace("@color/splash_mono_accent", "@color/splash_accent")
        )
    }

    @Test
    fun appVariantDiffersOnlyInColours() {
        val wallpaper = body("splash_icon_animated.xml")
        val app = body("splash_icon_animated_app.xml")
        assertTrue(app.contains("@color/splash_app_accent"))
        assertTrue(app.contains("@color/splash_app_icon_bg"))
        assertEquals(
            wallpaper,
            app.replace("@color/splash_app_icon_bg", "@color/splash_icon_bg")
                .replace("@color/splash_app_accent", "@color/splash_accent")
        )
    }
}
