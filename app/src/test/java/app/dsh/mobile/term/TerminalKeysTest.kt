package app.dsh.mobile.term

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 实体 ESC 判定（v3.1-fix-3）。
 *
 * 背景：vivo OriginOS 的智能键盘把实体 ESC 在系统层当 BACK 派发，旧实现直接
 * `onBackPressed()` → finish()，用户按 ESC 就把整个终端页关掉。这里用纯整数入参
 * 锁住语义，防止后续重构又把它接回「退出页面」。
 */
class TerminalKeysTest {

    private val keyBack = 4          // KeyEvent.KEYCODE_BACK
    private val keyEscape = 111      // KeyEvent.KEYCODE_ESCAPE
    private val keySpace = 62        // KeyEvent.KEYCODE_SPACE
    private val sourceKeyboard = 0x00000101 // InputDevice.SOURCE_KEYBOARD

    @Test
    fun escapeKeyIsAlwaysPhysicalEscape() {
        // 系统注入的 ESC（deviceId -1）也是 ESC，照常喂 PTY
        assertTrue(TerminalKeys.isPhysicalEscape(keyEscape, sourceKeyboard, 5))
        assertTrue(TerminalKeys.isPhysicalEscape(keyEscape, 0, -1))
    }

    @Test
    fun backFromKeyboardDeviceActsAsEscape() {
        // 实体键盘 ESC → ROM 报成 BACK：deviceId 指向真实设备
        assertTrue(TerminalKeys.isPhysicalEscape(keyBack, sourceKeyboard, 5))
        assertTrue(TerminalKeys.isPhysicalEscape(keyBack, sourceKeyboard, 0))
    }

    @Test
    fun systemBackStaysBack() {
        // 导航栏/手势返回是系统注入（deviceId < 0）：仍然退出页面
        assertFalse(TerminalKeys.isPhysicalEscape(keyBack, sourceKeyboard, -1))
        assertFalse(TerminalKeys.isPhysicalEscape(keyBack, sourceKeyboard, -2))
    }

    @Test
    fun backFromNonKeyboardSourceStaysBack() {
        assertFalse(TerminalKeys.isPhysicalEscape(keyBack, 0x00001002, 5)) // SOURCE_TOUCHSCREEN
        assertFalse(TerminalKeys.isPhysicalEscape(keyBack, 0x00002002, 5)) // SOURCE_MOUSE
        assertFalse(TerminalKeys.isPhysicalEscape(keyBack, 0x00000401, 5)) // SOURCE_GAMEPAD
        assertFalse(TerminalKeys.isPhysicalEscape(keyBack, 0x00000001, 5)) // 仅 class BUTTON 位
        assertFalse(TerminalKeys.isPhysicalEscape(keyBack, 0, 5))
    }

    @Test
    fun otherKeysAreNotEscape() {
        assertFalse(TerminalKeys.isPhysicalEscape(keySpace, sourceKeyboard, 5))
        assertFalse(TerminalKeys.isPhysicalEscape(0, sourceKeyboard, 5))
    }
}
