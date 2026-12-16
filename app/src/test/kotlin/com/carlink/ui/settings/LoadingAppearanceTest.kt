// Adapted from jrs04d's appearance controls test.
package com.carlink.ui.settings

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1920dp-h960dp-land")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LoadingAppearanceTest {
    @get:Rule val compose = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test fun controlsPersistWithoutChangingProjection() {
        val before = AppearanceStore(context).flow.value
        compose.setContent { MaterialTheme { AppearanceOptions() } }
        compose.onNodeWithText("100%").assertIsSelected()
        compose.onNodeWithText("My logo").assertDoesNotExist()
        compose.onNodeWithText("75%").performClick().assertIsSelected()
        compose.onNodeWithText("50%").performClick().assertIsSelected()
        compose.onNodeWithText("Hidden").performClick().assertIsSelected()
        compose.onNodeWithText("Startup animations").performClick()
        compose.onNodeWithText("Blur settings background").performClick()
        compose.runOnIdle {
            assertEquals(LoadingAppearance(Brightness.DIM, false, false, Mark.NONE), LoadingAppearanceStore(context).state)
            assertEquals(before, AppearanceStore(context).flow.value)
        }
    }

    @Test fun missingFilesAndOldValuesFallBack() {
        context
            .getSharedPreferences("appearance403", Context.MODE_PRIVATE)
            .edit()
            .putString("light", "old")
            .putString("mark", "CUSTOM")
            .commit()
        val store = LoadingAppearanceStore(context)
        assertEquals(LoadingAppearance(), store.state)
        assertFalse(BackgroundLogoConfig.IMPORTED.available(store.has(false)))
        assertNull(store.load(true, 128))
        assertTrue(BackgroundLogoConfig.ZR2_STORM_TRAIL.available(false))
        assertEquals(com.carlink.R.drawable.loading_bg_zr2_storm_trail, BackgroundLogoConfig.ZR2_STORM_TRAIL.drawableRes)
    }

    @Test fun existingPrivateImagesDecodeAndBadImagesAreSafe() {
        val image = Bitmap.createBitmap(120, 48, Bitmap.Config.ARGB_8888)
        for (name in listOf("loading-photo.png", "loading-logo.png")) {
            File(context.filesDir, name).outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        val store = LoadingAppearanceStore(context)
        assertTrue(store.has(true))
        assertTrue(BackgroundLogoConfig.IMPORTED.available(store.has(false)))
        assertEquals(120, store.load(true, 800)?.width)
        assertEquals(60, store.load(false, 60)?.width)
        File(context.filesDir, "loading-photo.png").writeText("invalid")
        assertNull(store.load(false, 60))
        assertTrue(LoadingAppearanceStore.sampleSize(2000, 30000, 2400) >= 4)
    }
}
