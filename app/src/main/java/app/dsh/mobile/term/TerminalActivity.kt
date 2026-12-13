package app.dsh.mobile.term

import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import app.dsh.mobile.R

/**
 * 终端页：一台手机上的「真终端」。
 *
 * 它是 App 内唯一一个**非 WebView** 的功能页 —— 引擎仍跑在 WebView 里，
 * 但终端要的是原生绘制 + PTY 流式 IO，塞进 WebView 只会更慢更脆。
 *
 * 生命周期约定（2026-10-18）：
 *  - 会话由 [TerminalSessions] 单例托管，**旋转/改字号不重建进程**（configChanges 已声明）；
 *  - 用户按返回退出页面时，若还有滚动历史没到底先回到底部（一次），再退出；
 *  - 真正退出（finish）时关闭本页创建的全部会话，避免后台残留 shell。
 *
 * 入口：
 *  - 设置页 →「终端」；
 *  - 桌面图标（manifest 里 TerminalActivity 也注册了 LAUNCHER，作为独立终端 App）。
 *
 * 注：proot / Linux 发行版（含 `profile`/`distro` 意图、Linux 环境页入口）
 * 已于 2026-10-28 移除，现在只会开 Android 侧会话。
 */
class TerminalActivity : Activity() {

    private lateinit var termView: TerminalView
    private lateinit var extraKeys: TerminalExtraKeysView
    private lateinit var tabStrip: LinearLayout
    private lateinit var tabScroll: HorizontalScrollView
    private lateinit var tvTitle: TextView

    /** 本页创建的会话（不引用 TerminalSessions.all —— 别的页面可能也建过） */
    private val sessions = mutableListOf<TerminalSession>()
    private var active: TerminalSession? = null

    private val prefs by lazy { getSharedPreferences(DshAppPrefs.NAME, Context.MODE_PRIVATE) }

    override fun onResume() {
        super.onResume()
        app.dsh.mobile.engine.AppState.onResume(this)
    }

    override fun onPause() {
        app.dsh.mobile.engine.AppState.onPause(this)
        super.onPause()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Log.i(TAG, "onCreate task=${taskId}")
        setContentView(R.layout.activity_terminal)
        // 终端要长时间亮屏（编译、日志跟踪），且软键盘必须压缩布局而不是盖住终端
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)

        termView = findViewById(R.id.termView)
        extraKeys = findViewById(R.id.termExtraKeys)
        tabStrip = findViewById(R.id.termTabStrip)
        tabScroll = findViewById(R.id.termTabScroll)
        tvTitle = findViewById(R.id.tvTermTitle)
        extraKeys.target = termView
        extraKeys.onToggleKeyboard = { toggleKeyboard() }

        applyDisplayPrefs()
        // 双指缩放结束后把最终字号写进偏好（与菜单 +/- 同一个 key）
        termView.onFontSizeCommitted = { px -> persistFontPx(px) }
        wireTopBar()

        openSession()
    }

    // ── UI 装配 ────────────────────────────────────────────────────────────

    private fun wireTopBar() {
        findViewById<android.widget.ImageView>(R.id.btnTermBack).setOnClickListener { onBack() }
        findViewById<TextView>(R.id.btnTermNew).setOnClickListener { openSession() }
        findViewById<TextView>(R.id.btnTermMenu).setOnClickListener { showMenu() }
    }

    private fun applyDisplayPrefs() {
        val sp = prefs.getFloat(KEY_FONT_SP, TerminalView.DEFAULT_FONT_SP)
        termView.colorScheme = TerminalColorScheme.DARK
        termView.fontSizePx = sp * scaledDensity()
    }

    private fun scaledDensity(): Float = resources.displayMetrics.scaledDensity

    /** 字号落盘（sp）。双指缩放结束时由 TerminalView 回调，与菜单 +/- 共用一份偏好 */
    private fun persistFontPx(px: Float) {
        if (px <= 0f) return
        val sp = (px / scaledDensity())
            .coerceIn(TerminalView.MIN_FONT_SP, TerminalView.MAX_FONT_SP)
        prefs.edit().putFloat(KEY_FONT_SP, sp).apply()
    }

    // ── 会话 ───────────────────────────────────────────────────────────────

    private fun openSession() {
        val spec = ShellProfiles.androidSpec(this)
        val rows = if (termView.termRows > 0) termView.termRows else 24
        val cols = if (termView.termCols > 0) termView.termCols else 80
        val session = runCatching { TerminalSessions.create(spec, rows, cols) }.getOrNull()
        if (session == null) {
            toast(getString(R.string.terminal_create_failed))
            return
        }
        session.onUpdate = { s -> runOnUiThread { if (active === s) syncTitle() } }
        session.onExited = { s ->
            // 终端进程结束（exit / Ctrl-D / 崩溃）：自动关掉对应 tab；
            // 关掉最后一个 tab 时询问是否退出 App（v1.3.12）。
            runOnUiThread { closeSession(s, byExit = true) }
        }
        session.emulator.onTitle = { t -> runOnUiThread { if (active === session) tvTitle.text = t } }
        sessions += session
        attach(session)
    }

    private fun attach(session: TerminalSession) {
        active = session
        termView.attach(session)
        extraKeys.target = termView
        updateTabs()
        syncTitle()
        // 让 IME 直接可用：用户点进终端通常就是要打字
        // 长按终端内容 = 弹菜单（与右上角「⋮」同一个菜单）
        termView.onLongPress = { _, _ -> showMenu() }
        termView.post { termView.requestTerminalFocus() }
    }

    private fun syncTitle() {
        val s = active ?: return
        val base = s.spec.title.ifBlank { getString(R.string.terminal_title) }
        val osc = s.emulator.title
        tvTitle.text = if (osc.isNotBlank()) osc else base
    }

    private fun updateTabs() {
        tabStrip.removeAllViews()
        if (sessions.size <= 1) {
            tabScroll.visibility = android.view.View.GONE
            return
        }
        tabScroll.visibility = android.view.View.VISIBLE
        sessions.forEach { s ->
            val tv = TextView(this).apply {
                text = s.spec.title.ifBlank { "sh" }
                textSize = 12f
                setTextColor(if (s === active) 0xFF0B0F13.toInt() else 0xFFB8C2CE.toInt())
                setPadding(dp(12), dp(5), dp(12), dp(5))
                background = android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = dp(9).toFloat()
                    setColor(if (s === active) 0xFF7DD3FC.toInt() else 0xFF1E2731.toInt())
                }
                setOnClickListener { attach(s) }
                setOnLongClickListener {
                    confirmClose(s)
                    true
                }
            }
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
            lp.marginEnd = dp(6)
            tabStrip.addView(tv, lp)
        }
        // 选中项滚进可见区
        tabStrip.post { tabScroll.smoothScrollTo(maxOf(0, tabStrip.width - tabScroll.width), 0) }
    }

    private fun closeSession(s: TerminalSession, byExit: Boolean = false) {
        // 先出列表再 close：避免 close() 触发的 onExited 再次进来重复处理
        if (!sessions.remove(s)) return
        runCatching { s.close() }
        if (active === s) {
            active = null
            val next = sessions.lastOrNull()
            if (next != null) attach(next) else if (byExit) promptExitAfterLastSession() else finish()
        } else {
            updateTabs()
        }
    }

    /**
     * 最后一个终端因 exit 结束后：问用户是否退出 App。
     *  - 退出 App：结束终端页并清空任务栈（引擎前台服务按既有设计继续在后台跑）
     *  - 新建终端：立刻开一个同样 profile 的新会话，避免停在空白页
     */
    private fun promptExitAfterLastSession() {
        // 自绘弹窗（v1.3.13）：框架 AlertDialog 在部分 ROM（vivo/ColorOS）上会给
        // 按钮区叠一层半透明底，观感像「弹框透明」。这里整块内容都用实心背景，
        // 标题/正文/按钮全部自己画，窗口背景透明只留圆角实心卡片。
        val pad = dp(22)
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = getDrawable(R.drawable.bg_dialog_solid)
            setPadding(pad, dp(20), pad, dp(8))
        }
        fun label(text: String, size: Float, color: Int, bottom: Int = 0): TextView =
            TextView(this).apply {
                this.text = text
                textSize = size
                setTextColor(color)
                setPadding(0, 0, 0, bottom)
            }
        card.addView(label(getString(R.string.terminal_exit_confirm_title), 18f, 0xFFE8ECF2.toInt(), dp(10)))
        card.addView(label(getString(R.string.terminal_exit_confirm_message), 15f, 0xFFB8C2CE.toInt(), dp(6)))
        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.END
            setPadding(0, dp(14), 0, dp(6))
        }
        val dialog = Dialog(this)
        fun action(text: String, onClick: () -> Unit) {
            val tv = label(text, 15f, 0xFF7DD3FC.toInt())
            tv.setPadding(dp(14), dp(10), dp(14), dp(10))
            tv.isClickable = true
            // 不要系统焦点高亮框（某些 ROM 会在第一个可点项上画一块灰底）
            tv.isFocusable = false
            tv.setOnClickListener { dialog.dismiss(); onClick() }
            buttons.addView(tv)
        }
        action(getString(R.string.terminal_exit_confirm_new)) { openSession() }
        action(getString(R.string.terminal_exit_confirm_exit)) {
            closeAllAndFinish()
            finishAffinity()
        }
        card.addView(buttons)
        dialog.setContentView(card)
        dialog.setCancelable(false)
        dialog.window?.apply {
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
            addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(0.55f)
            setLayout(dp(300), android.view.WindowManager.LayoutParams.WRAP_CONTENT)
        }
        dialog.show()
    }

    private fun confirmClose(s: TerminalSession) {
        AlertDialog.Builder(this)
            .setTitle(R.string.terminal_close_session)
            .setMessage(s.spec.title)
            .setPositiveButton(R.string.terminal_close) { _, _ -> closeSession(s) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    // ── 菜单 ───────────────────────────────────────────────────────────────

    private fun showMenu() {
        val labels = mutableListOf<String>()
        val actions = mutableListOf<() -> Unit>()
        fun add(label: Int, act: () -> Unit) {
            labels += getString(label); actions += act
        }
        add(R.string.terminal_menu_new) { openSession() }
        add(R.string.terminal_menu_paste) { pasteFromClipboard() }
        add(R.string.terminal_menu_copy_all) { copyAll() }
        add(R.string.terminal_menu_clear) { active?.write("\u000c") }   // Ctrl+L：shell 清屏（TUI 里等同重绘）
        add(R.string.terminal_menu_share) { shareOutput() }
        add(R.string.terminal_menu_font_up) { bumpFont(+1f) }
        add(R.string.terminal_menu_font_down) { bumpFont(-1f) }
        add(R.string.terminal_menu_scroll_bottom) { termView.scrollToBottom() }
        add(R.string.terminal_menu_close) { active?.let { confirmClose(it) } }
        if (sessions.size > 1) add(R.string.terminal_menu_close_all) { closeAllAndFinish() }
        AlertDialog.Builder(this)
            .setTitle(R.string.terminal_menu)
            .setItems(labels.toTypedArray()) { _, i -> actions[i]() }
            .show()
    }

    private fun bumpFont(delta: Float) {
        val cur = prefs.getFloat(KEY_FONT_SP, TerminalView.DEFAULT_FONT_SP)
        val next = (cur + delta).coerceIn(TerminalView.MIN_FONT_SP, TerminalView.MAX_FONT_SP)
        if (next == cur) return
        prefs.edit().putFloat(KEY_FONT_SP, next).apply()
        // 字号变了 → 行列数变 → View 内部会 updateMetrics + resize PTY
        termView.fontSizePx = next * scaledDensity()
        termView.requestLayout()
    }

    private fun pasteFromClipboard() {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val text = cm.primaryClip?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)?.coerceToText(this)?.toString()
        if (text.isNullOrEmpty()) {
            toast(getString(R.string.terminal_clipboard_empty))
            return
        }
        termView.sendText(text)
    }

    /**
     * 复制整个缓冲（回滚 + 当前屏）。
     *
     * 不用 View 的选择态：Android 自绘终端的跨行选择/手柄是另一个量级的工程，
     * 而手机上「整段复制日志」是最常见诉求 —— 直接给全量文本更实用。
     */
    /** 分享终端全部输出（复用 copyAll 的文本拼装，包成 ACTION_SEND） */
    private fun shareOutput() {
        val text = buildAllOutput() ?: return
        if (text.isBlank()) return
        val send = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, text)
        runCatching { startActivity(Intent.createChooser(send, getString(R.string.terminal_menu_share))) }
    }

    private fun copyAll() {
        val text = buildAllOutput() ?: return
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("terminal", text))
        toast(getString(R.string.terminal_copied, text.length))
    }

    /** 把当前会话的 scrollback + 屏幕拼成纯文本（末尾空行折叠） */
    private fun buildAllOutput(): String? {
        val s = active ?: return null
        val e = s.emulator
        val sb = StringBuilder()
        for (r in 0 until e.scrollbackRows) {
            val line = StringBuilder()
            for (c in 0 until e.cols) {
                val cell = e.cellAt(r, c)
                if (cell.text.isEmpty()) continue   // 宽字符的第二格
                line.append(cell.text)
            }
            val trimmed = line.toString().trimEnd()
            // 末尾连续空行折叠：否则复制出来的东西后面拖几十个空行
            if (trimmed.isEmpty() && sb.isNotEmpty() && sb.last() == '\n') continue
            sb.append(trimmed).append('\n')
        }
        return sb.toString()
    }

    private fun closeAllAndFinish() {
        sessions.toList().forEach { runCatching { it.close() } }
        sessions.clear()
        active = null
        finish()
    }

    // ── 返回键 ─────────────────────────────────────────────────────────────

    /**
     * 实体键盘 ESC（v3.1-fix-3）。
     *
     * vivo OriginOS 的智能键盘等 ROM 会把实体 ESC 在系统层当 **BACK** 派发（官方宣传就是
     * 「ESC 一键返回」）。旧实现里这个 BACK 会走 [onBack] → `finish()`，于是用户在 vim/less
     * 里按 ESC 想退模式，结果整个终端页被关掉。这里在 Activity 最外层把「实体键盘来的
     * ESC/BACK」直接写成 0x1B 给 PTY：不管焦点在终端视图、按键条还是顶栏，都不会退出页面；
     * 导航栏/手势返回（`deviceId < 0`）不受影响，仍然正常退出。
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val keyCode = event.keyCode
        if (keyCode == KeyEvent.KEYCODE_ESCAPE || keyCode == KeyEvent.KEYCODE_BACK) {
            Log.i(TAG, "key code=$keyCode scan=${event.scanCode} source=${event.source} " +
                "device=${event.deviceId} action=${event.action} repeat=${event.repeatCount} flags=${event.flags}")
        }
        if (TerminalKeys.isPhysicalEscape(keyCode, event.source, event.deviceId)) {
            Log.i(TAG, "physical esc handled: code=$keyCode")
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                termView.sendKey(KeyEvent.KEYCODE_ESCAPE)
            }
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        onBack()
    }

    private fun onBack() {
        // 若正在回看历史，第一次返回先回到底部（与桌面终端一致的直觉）。

        // ⚠️ 2026-10-18 修 bug：这里原先写的是
        //     viewportTopRow < scrollbackRows - 1
        // 但视口顶行最大只到 `scrollbackRows - 屏幕行数`（maxTop），所以只要屏幕
        // 行数 > 1，这个条件**恒为真** —— 每次返回都只是 scrollToBottom()（贴底时
        // 还是空操作），finish() 永远走不到，表现就是「返回键点了没反应」。
        // 判据应改成 emulator 自己给的 scrolledBack（viewTop < maxTop）。
        val e = active?.emulator
        Log.i(TAG, "onBack scrolledBack=${e?.snapshot()?.scrolledBack} sessions=${sessions.size}")
        if (e != null && e.snapshot().scrolledBack) {
            termView.scrollToBottom()
            return
        }
        finish()
    }

    override fun onDestroy() {
        Log.i(TAG, "onDestroy finishing=$isFinishing sessions=${sessions.size}")
        if (isFinishing) {
            sessions.toList().forEach { runCatching { it.close() } }
            sessions.clear()
            active = null
        }
        super.onDestroy()
    }

    // ── 小工具 ─────────────────────────────────────────────────────────────

    private fun dp(v: Int): Int =
        (v * resources.displayMetrics.density).toInt()

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    /** 软键盘开/关；横屏下这是「看见输出」的唯一入口（见 TerminalExtraKeysView 注释） */
    private fun toggleKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
        if (imm.isActive(termView)) {
            imm.hideSoftInputFromWindow(termView.windowToken, 0)
            termView.clearFocus()
        } else {
            termView.requestTerminalFocus()
        }
    }

    /** 设置页偏好文件是 DshApp.PREFS_UI，这里复用同一份，避免两套界面偏好 */
    private object DshAppPrefs {
        const val NAME = "dsh_ui"
    }

    companion object {
        private const val TAG = "TermKey"
        private const val KEY_FONT_SP = "term_font_sp"

        fun intent(ctx: Context): Intent = Intent(ctx, TerminalActivity::class.java)
    }
}
