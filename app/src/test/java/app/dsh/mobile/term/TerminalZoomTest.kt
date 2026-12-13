package app.dsh.mobile.term

import org.junit.Assert.assertEquals
import org.junit.Test

/** 双指缩放换算（v3.1-fix-3）：拉开一倍字号翻倍、内收减半、越界钳住、非法输入保持原字号。 */
class TerminalZoomTest {

    private val minPx = 24f
    private val maxPx = 78f

    @Test
    fun spreadOutDoublesTheFont() {
        val px = TerminalZoom.fontPxForPinch(30f, 200f, 400f, minPx, maxPx)
        assertEquals(60f, px, 0.01f)
    }

    @Test
    fun pinchInHalvesTheFont() {
        val px = TerminalZoom.fontPxForPinch(60f, 400f, 200f, minPx, maxPx)
        assertEquals(30f, px, 0.01f)
    }

    @Test
    fun pinchBelowMinimumIsClamped() {
        val px = TerminalZoom.fontPxForPinch(40f, 400f, 100f, minPx, maxPx)
        assertEquals(minPx, px, 0.01f)
    }

    @Test
    fun clampsToMaximum() {
        val px = TerminalZoom.fontPxForPinch(30f, 100f, 1000f, minPx, maxPx)
        assertEquals(maxPx, px, 0.01f)
    }

    @Test
    fun clampsToMinimum() {
        val px = TerminalZoom.fontPxForPinch(30f, 100f, 1f, minPx, maxPx)
        assertEquals(minPx, px, 0.01f)
    }

    @Test
    fun degenerateSpanKeepsBaseFont() {
        assertEquals(30f, TerminalZoom.fontPxForPinch(30f, 0f, 200f, minPx, maxPx), 0.01f)
        assertEquals(30f, TerminalZoom.fontPxForPinch(30f, 200f, 0f, minPx, maxPx), 0.01f)
        // basePx 非法（0）时退回下限，避免把终端缩到 0 号字
        assertEquals(minPx, TerminalZoom.fontPxForPinch(0f, 200f, 400f, minPx, maxPx), 0.01f)
    }
}
