package app.dsh.mobile

import android.app.Application
import app.dsh.mobile.engine.EngineSupervisor
import app.dsh.mobile.webview.JsAssets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class DshApp : Application() {

    /** 全局协程域：监督器生命周期独立于任何 Activity/Service */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** 全局唯一监督器单例，Activity 与 Service 共享状态 */
    lateinit var supervisor: EngineSupervisor
        private set

    override fun onCreate() {
        super.onCreate()
        processStartElapsed = android.os.SystemClock.elapsedRealtime()
        JsAssets.init(this)
        CoordAutoCalibrator.install(this)
        // 全局崩溃捕获 —— 用户反馈「进程异常退出」（1.2.97 升级后 ×2 人，
        // Android 16 未复现，疑为 Android 17 兼容问题）。没有现场日志无法定位，
        // 现在任何 Java 崩溃都会落盘 `filesDir/crash-last.txt`（时间、线程、堆栈），
        // 用户或支持把该文件发回来即可定位。若该文件为空，说明是 native 崩溃
        // （tombstone 在系统日志里，需 logcat 提供）。
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val f = java.io.File(filesDir, "crash-last.txt")
                f.writeText(
                    buildString {
                        appendLine("time: ${System.currentTimeMillis()}")
                        appendLine("thread: ${thread.name}")
                        appendLine(android.util.Log.getStackTraceString(throwable))
                    },
                )
                android.util.Log.e("DshApp", "crash captured -> ${f.absolutePath}")
            }
            prev?.uncaughtException(thread, throwable)
        }
        // WebView 远程调试（v1.3.61 起**默认开启**，用户要求方便 agent 调试）：
        // adb forward tcp:9222 localabstract:webview_devtools_remote_<pid> 后，
        // Chrome/Playwright 连 127.0.0.1:9222 就能量 DOM 与注入 CSS。
        // 需要关闭时在外部文件目录放 `webview-debug-off`：
        //   adb shell touch /sdcard/Android/data/com.termux/files/webview-debug-off
        // （旧的 `webview-debug` 开关文件仍被识别，只是不再必需。）
        runCatching {
            val optOut = getExternalFilesDir(null)?.let { java.io.File(it, "webview-debug-off") }
            if (optOut?.isFile != true) {
                android.webkit.WebView.setWebContentsDebuggingEnabled(true)
                android.util.Log.i("DshApp", "WebView remote debugging enabled (default; opt out: webview-debug-off)")
            }
        }
        // 每次启动都复查 Agent 侧产物（v1.3.24）：不是首次安装也要补齐缺失的门脚本、
        // 自述文档、dsh-mobile 助手与 dotfiles。后台线程做，避免阻塞首帧。
        Thread({
            runCatching { retireFeaturePreferences() }
            runCatching { app.dsh.mobile.engine.TermuxDotfiles.ensure(this) }
            // zsh 本体不在 APK 里（Termux pkg 包）；新设备上后台补装一次，否则终端回落 bash、
            // 用户看不到随包的 zshrc/高亮插件。失败退避 7 天，不阻塞首帧。
            runCatching { app.dsh.mobile.engine.TermuxDotfiles.ensureZsh(this) }
            runCatching { app.dsh.mobile.engine.EngineConfig.ensureAgentArtifacts(this) }
        }, "dsh-asset-sync").start()
        supervisor = EngineSupervisor(this)
    }

    private fun retireFeaturePreferences() {
        getSharedPreferences(PREFS_UI, MODE_PRIVATE).edit()
            .remove("lan_web_access").remove("lan_web_password").remove("lan_web_pw_pending")
            .remove("tts_on_complete").apply()
        getSharedPreferences("edge_tts", MODE_PRIVATE).edit().clear().apply()
        val notifications = getSystemService(android.app.NotificationManager::class.java)
        notifications?.cancel(0x0A12)
        if (android.os.Build.VERSION.SDK_INT >= 26) notifications?.deleteNotificationChannel("lan_web")
    }

    companion object {
        /** 进程启动时刻（elapsedRealtime），冷启动各阶段耗时都以它为基准 */
        @Volatile var processStartElapsed: Long = 0L

        /** 冷启动打点：统一 TAG，方便 `logcat -s DshColdStart` 看整条链路 */
        fun coldStart(stage: String) {
            val base = processStartElapsed
            val ms = if (base == 0L) -1L else android.os.SystemClock.elapsedRealtime() - base
            android.util.Log.i("DshColdStart", "+${ms}ms $stage")
        }

        /** 设置页 UI 偏好（页面缩放/横竖屏），与 SettingsActivity 共用 */
        const val PREFS_UI = "dsh_ui"
    }
}
