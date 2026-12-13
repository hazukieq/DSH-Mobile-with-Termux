package app.dsh.mobile.term

import android.view.InputDevice
import android.view.KeyEvent

/**
 * 终端按键语义（纯函数，便于 JVM 单测）。
 *
 * ## 背景：实体 ESC 键为什么变成了「退出终端页」
 *
 * `Generic.kl` 里 ESC（scan code 1）确实映射成 `KEYCODE_ESCAPE`，但 Android 9 之后不少
 * ROM（vivo OriginOS 的「智能键盘」就是典型：官方宣传「独立 ESC 键一键返回」）在系统层把
 * 实体 ESC 直接当 **BACK** 派发。`TerminalActivity` 原来对 BACK 走 `onBackPressed()` →
 * 回看历史或 `finish()`，于是用户按 ESC 想给 vim/less 发 ES C，结果整个终端页被关掉。
 *
 * 判据：**来自实体键盘设备的 BACK 就是 ESC**；导航栏/手势返回的 BACK（`deviceId < 0`，
 * 系统注入）仍然保持「退出页面」的语义。实体键盘上若真有独立返回键，在终端里也按 ESC
 * 处理（顶栏的返回按钮与手势返回都还能退出页面）。
 */
object TerminalKeys {

    /**
     * @param keyCode `KeyEvent.getKeyCode()`
     * @param source  `KeyEvent.getSource()`
     * @param deviceId `KeyEvent.getDeviceId()`（`-1` = 系统注入，不是实体键盘）
     */
    fun isPhysicalEscape(keyCode: Int, source: Int, deviceId: Int): Boolean {
        if (keyCode == KeyEvent.KEYCODE_ESCAPE) return true
        if (keyCode != KeyEvent.KEYCODE_BACK) return false
        // SOURCE_KEYBOARD = SOURCE_CLASS_BUTTON | 0x100（不是单个 bit），必须按位包含判断：
        // 触摸屏(0x1002)/鼠标(0x2002)/手柄(0x401) 的 source 与它按位与都不等于它本身。
        val fromKeyboard = (source and InputDevice.SOURCE_KEYBOARD) == InputDevice.SOURCE_KEYBOARD
        return fromKeyboard && deviceId >= 0
    }

}
