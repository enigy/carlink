// Modifications by jrs04d (Carlink 4.05 contribution)
package com.carlink.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class BackgroundLogoConfigTest {
    @Test
    fun `ZR2 photo has its own saved choice alongside the existing Chevrolet scene`() {
        val photo = BackgroundLogoConfig.fromCode("zr2_storm_trail")
        assertEquals(BackgroundLogoConfig.ZR2_STORM_TRAIL, photo)
        assertEquals("ZR2 Storm Trail", photo.brandName)
        assertEquals(BackgroundLogoConfig.CHEVROLET, BackgroundLogoConfig.fromCode("chevrolet"))
    }

    @Test
    fun `only the GMC and Chevrolet forest scenes get the fog`() {
        assertEquals(
            setOf(BackgroundLogoConfig.GMC, BackgroundLogoConfig.CHEVROLET),
            BackgroundLogoConfig.entries.filter { it.showsFog }.toSet(),
        )
    }
}
