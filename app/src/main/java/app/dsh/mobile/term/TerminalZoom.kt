package app.dsh.mobile.term

/**
 * 双指缩放的字号换算（纯函数，便于 JVM 单测）。
 *
 * 以手势开始时的「两指间距」和「字号」为基准做线性换算：两指拉开一倍 → 字号翻倍。
 * 结果钳在菜单 +/- 同一套边界内（[TerminalView.MIN_FONT_SP]–[TerminalView.MAX_FONT_SP]
 * 换算出的 px），所以缩放不会把终端推到不可用的字号。
 */
object TerminalZoom {

    fun fontPxForPinch(
        basePx: Float,
        baseSpan: Float,
        span: Float,
        minPx: Float,
        maxPx: Float,
    ): Float {
        if (basePx <= 0f) return minPx
        if (baseSpan <= 0f || span <= 0f) return basePx
        val target = basePx * (span / baseSpan)
        return target.coerceIn(minPx, maxPx)
    }
}
