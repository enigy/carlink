package com.carlink.ui.settings

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ArtworkFilesTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val folder = context.cacheDir

    @Test fun namedFilesFollowVolumePriority() {
        val usb = File(folder, "usb").apply { mkdirs() }
        val folders = listOf(usb, folder)
        File(folder, "logo.png").createNewFile()
        val preferred = File(usb, "logo.jpg").apply { createNewFile() }
        assertEquals(preferred, ArtworkFiles.find(folders, "logo"))
        assertNull(ArtworkFiles.find(folders, "background"))
    }

    @Test fun resizeTransparencyAndPrivateCopy() {
        val source = File(folder, "logo.png")
        val image = Bitmap.createBitmap(2048, 800, Bitmap.Config.ARGB_8888)
        image.eraseColor(0x6600ff00)
        source.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val logo = ArtworkFiles.decode(source, true)
        assertEquals(1024, logo.width)
        assertEquals(400, logo.height)
        assertEquals(0x66, logo.getPixel(0, 0) ushr 24)
        val store = LoadingAppearanceStore(context)
        assertTrue(ArtworkFiles.write(store.file(true), logo) { true })
        source.delete()
        assertEquals(1024, store.load(true, 1024)?.width)
        store.set(store.state.copy(mark = Mark.CUSTOM, size = LogoSize.LARGE))
        assertEquals(store.state, LoadingAppearanceStore(context).state)
    }

    @Test fun invalidSourceAndMovingVehiclePreserveSavedCopy() {
        val source = File(folder, "background.jpg").apply { writeText("invalid") }
        assertTrue(runCatching { ArtworkFiles.decode(source, false) }.isFailure)
        val target = File(folder, "saved.png").apply { writeText("old") }
        val image = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888)
        assertFalse(ArtworkFiles.write(target, image) { false })
        assertFalse(ArtworkFiles.write(target, null) { false })
        assertEquals("old", target.readText())
        assertTrue(ArtworkFiles.write(target, image) { true })
        assertEquals(10, ArtworkFiles.decode(target, false).height)
        assertTrue(ArtworkFiles.write(target, null) { true })
        assertFalse(target.exists())
    }
}
