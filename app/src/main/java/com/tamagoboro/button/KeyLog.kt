package com.tamagoboro.button

import android.os.Handler
import android.os.Looper
import android.view.InputDevice
import android.view.KeyEvent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 画面とユーザー補助サービスの両方から書き込む、アプリ内だけのログ。
 * 同じプロセス内で共有するだけで、保存や送信はしない。
 */
object KeyLog {
    private const val MAX_LINES = 300

    private val lines = ArrayDeque<String>()
    private val listeners = mutableSetOf<() -> Unit>()
    private val main = Handler(Looper.getMainLooper())
    private val timeFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.JAPAN)

    fun add(text: String) {
        val line = "${timeFormat.format(Date())} $text"
        main.post {
            lines.addFirst(line)
            while (lines.size > MAX_LINES) lines.removeLast()
            listeners.forEach { it() }
        }
    }

    fun addKey(tag: String, e: KeyEvent) {
        val action = when (e.action) {
            KeyEvent.ACTION_DOWN -> "押"
            KeyEvent.ACTION_UP -> "離"
            else -> "他${e.action}"
        }
        val name = KeyEvent.keyCodeToString(e.keyCode)
        val repeat = if (e.repeatCount > 0) " 連続${e.repeatCount}" else ""
        val longPress = if (e.isLongPress) " 長押し" else ""
        add(
            "[$tag] $action $name (${e.keyCode}) scan=${e.scanCode}$repeat$longPress\n" +
                "      dev=${deviceName(e.deviceId)} src=${sourceName(e.source)}"
        )
    }

    fun snapshot(): String = lines.joinToString("\n")

    fun clear() {
        main.post {
            lines.clear()
            listeners.forEach { it() }
        }
    }

    fun addListener(l: () -> Unit) { listeners += l }
    fun removeListener(l: () -> Unit) { listeners -= l }

    fun deviceName(id: Int): String =
        InputDevice.getDevice(id)?.let { "${it.name}#$id" } ?: "?#$id"

    fun sourceName(source: Int): String {
        val names = mutableListOf<String>()
        val known = listOf(
            InputDevice.SOURCE_KEYBOARD to "KEYBOARD",
            InputDevice.SOURCE_DPAD to "DPAD",
            InputDevice.SOURCE_GAMEPAD to "GAMEPAD",
            InputDevice.SOURCE_JOYSTICK to "JOYSTICK",
            InputDevice.SOURCE_TOUCHSCREEN to "TOUCHSCREEN",
            InputDevice.SOURCE_TOUCHPAD to "TOUCHPAD",
            InputDevice.SOURCE_MOUSE to "MOUSE",
            InputDevice.SOURCE_STYLUS to "STYLUS",
            InputDevice.SOURCE_ROTARY_ENCODER to "ROTARY",
            InputDevice.SOURCE_TRACKBALL to "TRACKBALL",
        )
        for ((flag, label) in known) {
            if (source and flag == flag) names += label
        }
        return if (names.isEmpty()) "0x${source.toString(16)}" else names.joinToString("|")
    }
}
