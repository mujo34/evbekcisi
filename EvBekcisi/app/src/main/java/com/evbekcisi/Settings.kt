package com.evbekcisi

import android.content.Context
import java.security.MessageDigest

/**
 * Tüm ayarlar SharedPreferences içinde tutulur.
 * Şifre düz metin olarak değil, SHA-256 özeti olarak saklanır.
 */
class Settings(context: Context) {

    companion object {
        const val LENS_BACK = 0
        const val LENS_FRONT = 1
        private const val DEFAULT_PIN = "1234"
    }

    private val sp = context.applicationContext
        .getSharedPreferences("evbekcisi", Context.MODE_PRIVATE)

    var lensFacing: Int
        get() = sp.getInt("lens", LENS_BACK)
        set(value) = sp.edit().putInt("lens", value).apply()

    var exitDelaySec: Int
        get() = sp.getInt("exit", 30)
        set(value) = sp.edit().putInt("exit", value).apply()

    var entryDelaySec: Int
        get() = sp.getInt("entry", 15)
        set(value) = sp.edit().putInt("entry", value).apply()

    var sensitivity: Int
        get() = sp.getInt("sens", 55)
        set(value) = sp.edit().putInt("sens", value).apply()

    var showPreview: Boolean
        get() = sp.getBoolean("preview", false)
        set(value) = sp.edit().putBoolean("preview", value).apply()

    var telegramToken: String
        get() = sp.getString("tg_token", "") ?: ""
        set(value) = sp.edit().putString("tg_token", value.trim()).apply()

    var telegramChatId: String
        get() = sp.getString("tg_chat", "") ?: ""
        set(value) = sp.edit().putString("tg_chat", value.trim()).apply()

    val pinLength: Int
        get() = sp.getInt("pin_len", 4)

    private val pinHash: String
        get() = sp.getString("pin_hash", "") ?: ""

    fun setPin(pin: String) {
        sp.edit()
            .putString("pin_hash", hash(pin))
            .putInt("pin_len", pin.length)
            .apply()
    }

    fun checkPin(pin: String): Boolean {
        val stored = pinHash
        if (stored.isEmpty()) return pin == DEFAULT_PIN
        return stored == hash(pin)
    }

    fun hasTelegram(): Boolean = telegramToken.isNotEmpty() && telegramChatId.isNotEmpty()

    private fun hash(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest(("evbekcisi:" + value).toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            if (v < 16) sb.append('0')
            sb.append(Integer.toHexString(v))
        }
        return sb.toString()
    }
}
