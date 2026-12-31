package com.evbekcisi

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Telegram Bot API üzerinden fotoğraf ve metin gönderimi.
 * Sunucu gerekmez: kendi botunuzun token'ı ve sohbet kimliği yeterli.
 */
object TelegramClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(90, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .build()

    fun sendPhoto(token: String, chatId: String, file: File, caption: String): Boolean {
        if (token.isBlank() || chatId.isBlank() || !file.exists()) return false
        return try {
            val body = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("chat_id", chatId)
                .addFormDataPart("caption", caption)
                .addFormDataPart("photo", file.name, file.asRequestBody("image/jpeg".toMediaType()))
                .build()
            val request = Request.Builder()
                .url("https://api.telegram.org/bot" + token + "/sendPhoto")
                .post(body)
                .build()
            client.newCall(request).execute().use { it.isSuccessful }
        } catch (ignored: Throwable) {
            false
        }
    }

    fun sendMessage(token: String, chatId: String, text: String): Boolean {
        if (token.isBlank() || chatId.isBlank()) return false
        return try {
            val body = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("chat_id", chatId)
                .addFormDataPart("text", text)
                .build()
            val request = Request.Builder()
                .url("https://api.telegram.org/bot" + token + "/sendMessage")
                .post(body)
                .build()
            client.newCall(request).execute().use { it.isSuccessful }
        } catch (ignored: Throwable) {
            false
        }
    }
}
