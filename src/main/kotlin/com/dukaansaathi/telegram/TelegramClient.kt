package com.dukaansaathi.telegram

import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.security.MessageDigest
import java.time.Duration

data class TelegramMessage(val chatId: Long, val text: String)

/** One button under a message. [data] comes back to us when it is tapped. */
data class TelegramButton(val text: String, val data: String)

/** The few Telegram Bot API calls we need. Everything is off while no bot token is set. */
@Component
class TelegramClient(
    @Value("\${dukaan.telegram-bot-token:}") private val token: String,
    @Value("\${dukaan.public-url:}") private val publicUrl: String,
    private val json: ObjectMapper,
) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()

    val enabled get() = token.isNotBlank()

    /** Telegram calls us (a webhook) only where the server knows its own public address, e.g. on Render. */
    val webhookOn get() = enabled && publicUrl.isNotBlank()

    /** Proves a call to the webhook really comes from Telegram; derived from the token, so nothing more to configure. */
    val webhookSecret: String
        get() = MessageDigest.getInstance("SHA-256").digest("dukaan-webhook:$token".toByteArray())
            .joinToString("") { "%02x".format(it) }

    fun registerWebhook() {
        call("setWebhook", mapOf(
            "url" to publicUrl.trimEnd('/') + "/api/telegram/webhook",
            "secret_token" to webhookSecret,
            "allowed_updates" to listOf("message", "callback_query"),
        ))
    }

    fun botUsername(): String = call("getMe", emptyMap())["result"]["username"].asString()

    fun send(chatId: Long, text: String, buttons: List<List<TelegramButton>> = emptyList()) {
        call("sendMessage", mapOf("chat_id" to chatId, "text" to text) + keyboard(buttons))
    }

    /** Rewrites a message we sent, with new buttons (none removes them). */
    fun edit(chatId: Long, messageId: Long, text: String, buttons: List<List<TelegramButton>> = emptyList()) {
        call("editMessageText", mapOf("chat_id" to chatId, "message_id" to messageId, "text" to text) + keyboard(buttons))
    }

    /** Stops the spinner on a tapped button and shows a short note. */
    fun answer(callbackId: String, note: String = "") {
        call("answerCallbackQuery", mapOf("callback_query_id" to callbackId, "text" to note))
    }

    private fun keyboard(buttons: List<List<TelegramButton>>): Map<String, Any> =
        mapOf("reply_markup" to mapOf("inline_keyboard" to buttons.map { row -> row.map { mapOf("text" to it.text, "callback_data" to it.data) } }))

    /** Messages people sent to the bot that it has not been told to forget (Telegram keeps them for 24 hours). */
    fun messages(): List<TelegramMessage> =
        call("getUpdates", mapOf("timeout" to 0))["result"].mapNotNull { update ->
            val message = update["message"] ?: return@mapNotNull null
            val text = message["text"]?.asString() ?: return@mapNotNull null
            TelegramMessage(message["chat"]["id"].asLong(), text)
        }

    private fun call(method: String, body: Map<String, Any>): JsonNode {
        val request = HttpRequest.newBuilder(URI.create("https://api.telegram.org/bot$token/$method"))
            .timeout(Duration.ofSeconds(10))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)))
            .build()
        val response = http.send(request, HttpResponse.BodyHandlers.ofString())
        if (response.statusCode() !in 200..299) {
            // Never log the URL: it contains the token.
            log.warn("Telegram {} failed with status {}", method, response.statusCode())
            error("Telegram $method failed")
        }
        return json.readTree(response.body())
    }
}
