package com.example

import android.graphics.Bitmap
import android.graphics.Color
import com.example.util.QrCodeUtils
import com.example.util.QrMatrixData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class QrCodeUtilsTest {

    private fun QrMatrixData.toTestBitmap(scale: Int = 6): Bitmap {
        val quietZone = 4
        val w = (width + quietZone * 2) * scale
        val h = (height + quietZone * 2) * scale
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.WHITE)
        for (y in 0 until height) {
            for (x in 0 until width) {
                if (this[x, y]) {
                    val startX = (x + quietZone) * scale
                    val startY = (y + quietZone) * scale
                    for (dy in 0 until scale) {
                        for (dx in 0 until scale) {
                            bitmap.setPixel(startX + dx, startY + dy, Color.BLACK)
                        }
                    }
                }
            }
        }
        return bitmap
    }

    @Test
    fun testEncodeAndDecodeVlessQrRoundTrip() {
        val sampleVless = "vless://7f5241f3-3a6d-4952-ba64-586745103a89@cdn.example.com:443?type=ws&security=tls&host=cdn.example.com&path=%2Fws#Germany%20CDN"
        val matrix = QrCodeUtils.encodeQrMatrix(sampleVless)
        assertNotNull(matrix)
        val decoded = QrCodeUtils.decodeQrFromBitmap(matrix!!.toTestBitmap())
        assertEquals(sampleVless, decoded)
    }

    @Test
    fun testEncodeAndDecodeSubscriptionUrlRoundTrip() {
        val sampleSub = "https://panel.netplusteam.ir:8000/sub/test-user-token"
        val matrix = QrCodeUtils.encodeQrMatrix(sampleSub)
        assertNotNull(matrix)
        val decoded = QrCodeUtils.decodeQrFromBitmap(matrix!!.toTestBitmap())
        assertEquals(sampleSub, decoded)
    }
}
