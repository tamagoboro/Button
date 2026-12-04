package com.tamagoboro.button

import android.accessibilityservice.AccessibilityService
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent

/**
 * アプリを閉じていても物理キーを記録するユーザー補助サービス。
 * onKeyEvent で false を返すので、キー本来の動作（音量変更など）は止めない。
 */
class KeyWatchService : AccessibilityService() {

    private var lastPackage: String? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        running = true
        KeyLog.add("[補助] サービス開始：ほかのアプリを使っている間のキーも記録します")
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        KeyLog.addKey("補助", event)
        return false
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        // ボタンを押したときにどのアプリが前面に出たかを記録（Magic Key の行き先確認用）
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == lastPackage) return
        lastPackage = pkg
        KeyLog.add("[補助] 前面のアプリ → $pkg")
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        running = false
        super.onDestroy()
    }

    companion object {
        @Volatile
        var running = false
            private set
    }
}
