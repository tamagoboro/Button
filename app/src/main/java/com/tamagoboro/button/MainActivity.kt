package com.tamagoboro.button

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Typeface
import android.hardware.input.InputManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var statusText: TextView
    private lateinit var logText: TextView
    private lateinit var swallowVolume: CheckBox
    private var lastMotionLog = 0L

    private val onLogChanged: () -> Unit = {
        logText.text = KeyLog.snapshot().ifEmpty { "（まだ何も押されていません）" }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(buildUi())
        KeyLog.addListener(onLogChanged)
        onLogChanged()
    }

    override fun onResume() {
        super.onResume()
        updateStatus()
    }

    override fun onDestroy() {
        KeyLog.removeListener(onLogChanged)
        super.onDestroy()
    }

    // ---- 入力の記録 ----

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        KeyLog.addKey("画面", event)
        val isVolume = event.keyCode == KeyEvent.KEYCODE_VOLUME_UP ||
            event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
        if (isVolume && swallowVolume.isChecked) return true
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        val masked = event.actionMasked
        if (masked == MotionEvent.ACTION_DOWN || masked == MotionEvent.ACTION_POINTER_DOWN) {
            val i = event.actionIndex
            KeyLog.add(
                "[画面] タッチ x=${event.getX(i).toInt()} y=${event.getY(i).toInt()} 指${event.pointerCount}本\n" +
                    "      dev=${KeyLog.deviceName(event.deviceId)} src=${KeyLog.sourceName(event.source)}"
            )
        }
        return super.dispatchTouchEvent(event)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        val now = System.currentTimeMillis()
        if (now - lastMotionLog > 300) {
            lastMotionLog = now
            KeyLog.add(
                "[画面] モーション action=${event.actionMasked}\n" +
                    "      dev=${KeyLog.deviceName(event.deviceId)} src=${KeyLog.sourceName(event.source)}"
            )
        }
        return super.dispatchGenericMotionEvent(event)
    }

    // ---- 画面 ----

    private fun buildUi(): View {
        val pad = dp(12)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        root.setOnApplyWindowInsetsListener { v, insets ->
            val (l, t, r, b) = if (Build.VERSION.SDK_INT >= 30) {
                val bars = insets.getInsets(WindowInsets.Type.systemBars())
                listOf(bars.left, bars.top, bars.right, bars.bottom)
            } else {
                @Suppress("DEPRECATION")
                listOf(
                    insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                    insets.systemWindowInsetRight, insets.systemWindowInsetBottom
                )
            }
            v.setPadding(pad + l, pad + t, pad + r, pad + b)
            insets
        }

        root.addView(TextView(this).apply {
            text = "物理キーを押すと、届いたコードが下に出ます。\n" +
                "Magic Key・ショルダートリガー・音量キーを順に試してください。"
            textSize = 14f
        })

        statusText = TextView(this).apply {
            textSize = 14f
            setPadding(0, dp(8), 0, dp(4))
        }
        root.addView(statusText)

        swallowVolume = CheckBox(this).apply {
            text = "この画面では音量を変えない（記録だけ）"
            isChecked = true
        }
        root.addView(swallowVolume)

        val row1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row1.addView(button("ユーザー補助を開く") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        row1.addView(button("入力デバイス一覧") { showDevices() })
        root.addView(row1)

        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row2.addView(button("ログをコピー") { copyLog() })
        row2.addView(button("クリア") { KeyLog.clear() })
        root.addView(row2)

        logText = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = 12f
            setTextIsSelectable(false)
            setPadding(0, dp(8), 0, 0)
        }
        root.addView(
            ScrollView(this).apply { addView(logText) },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        )
        return root
    }

    private fun button(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        // ボタンがキー入力（フォーカス移動）を奪わないようにする
        isFocusable = false
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
    }

    private fun updateStatus() {
        val enabled = isServiceEnabled()
        statusText.text = if (enabled) {
            "● バックグラウンド記録：ON（ほかのアプリ中のキーも記録）"
        } else {
            "○ バックグラウンド記録：OFF（この画面を開いている間だけ記録）\n" +
                "  ONにするには「ユーザー補助を開く」→「キー確認」。\n" +
                "  許可できないときは、アプリ情報の右上︙→「制限付き設定を許可」"
        }
    }

    private fun isServiceEnabled(): Boolean {
        val target = ComponentName(this, KeyWatchService::class.java).flattenToString()
        val list = Settings.Secure.getString(
            contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return list.split(':').any { it.equals(target, ignoreCase = true) }
    }

    private fun showDevices() {
        val im = getSystemService(InputManager::class.java)
        val text = im.inputDeviceIds.joinToString("\n\n") { id ->
            val d = InputDevice.getDevice(id)
            if (d == null) {
                "#$id（取得できず）"
            } else {
                "#$id ${d.name}\n" +
                    "  src=${KeyLog.sourceName(d.sources)}\n" +
                    "  vendor=${d.vendorId} product=${d.productId}" +
                    (if (d.isVirtual) " 仮想" else "") +
                    (if (Build.VERSION.SDK_INT >= 29 && d.isExternal) " 外部" else "")
            }
        }
        AlertDialog.Builder(this)
            .setTitle("入力デバイス一覧")
            .setMessage(text)
            .setPositiveButton("コピー") { _, _ -> copyText("入力デバイス一覧", text) }
            .setNegativeButton("閉じる", null)
            .show()
    }

    private fun copyLog() = copyText("キー確認ログ", KeyLog.snapshot())

    private fun copyText(label: String, text: String) {
        getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(this, "コピーしました", Toast.LENGTH_SHORT).show()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
