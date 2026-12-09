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
import java.time.Duration

data class TelegramMessage(val chatId: Long, val text: String)

/** The few Telegram Bot API calls we need. Everything is off while no bot token is set. */
@Component
class TelegramClient(@Value("\${dukaan.telegram-bot-token:}") private val token: String, private val json: ObjectMapper) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()

    val enabled get() = token.isNotBlank()

    fun botUsername(): String = call("getMe", emptyMap())["result"]["username"].asString()

    fun send(chatId: Long, text: String) {
        call("sendMessage", mapOf("chat_id" to chatId, "text" to text))
    }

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
