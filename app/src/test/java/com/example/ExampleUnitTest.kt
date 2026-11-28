package com.example

import com.example.ui.theme.OrcaTokens
import com.example.ui.theme.createOrcaTypography
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class ExampleUnitTest {
    @Test
    fun testOrcaTokens_areDefinedCorrectly() {
        assertNotNull(OrcaTokens.BgVoid)
        assertNotNull(OrcaTokens.VioletNeon)
        assertNotNull(OrcaTokens.CyanNeon)
        assertNotNull(OrcaTokens.MintNeon)
        assertNotNull(OrcaTokens.RoseNeon)
    }

    @Test
    fun testTypography_createsValidStyles() {
        val enTypo = createOrcaTypography(isPersian = false)
        val faTypo = createOrcaTypography(isPersian = true)

        assertNotNull(enTypo.displayLarge)
        assertNotNull(faTypo.displayLarge)
        assertEquals(34f, enTypo.displayLarge.fontSize.value, 0.01f)
    }
}
