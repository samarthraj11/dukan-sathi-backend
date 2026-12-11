package com.dukaansaathi.telegram

import com.dukaansaathi.common.ApiException
import com.dukaansaathi.distributor.DistributorRepository
import com.dukaansaathi.order.OrderService
import com.dukaansaathi.order.OrderStatus
import org.slf4j.LoggerFactory
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.event.EventListener
import org.springframework.http.ResponseEntity
import org.springframework.stereotype.Component
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RestController
import tools.jackson.databind.JsonNode
import java.security.MessageDigest

/** What Telegram tells us: someone pressed Start with a link code, or tapped a button under an order. */
@Component
class TelegramBot(
    private val telegram: TelegramClient,
    private val distributors: DistributorRepository,
    private val links: TelegramLinkService,
    private val orders: OrderService,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    /** Tells Telegram where to send updates, every start, so a new address or token needs no manual step. */
    @EventListener(ApplicationReadyEvent::class)
    fun registerWebhook() {
        if (!telegram.webhookOn) return
        try {
            telegram.registerWebhook()
            log.info("Telegram webhook is set")
        } catch (e: Exception) {
            log.warn("Could not set the Telegram webhook", e)
        }
    }

    fun handle(update: JsonNode) {
        val message = update["message"]
        val text = message?.get("text")?.asString()?.trim()
        if (message != null && text != null && text.startsWith("/start ")) {
            links.attach(text.removePrefix("/start ").trim(), message["chat"]["id"].asLong())
        }
        update["callback_query"]?.let(::tapped)
    }

    private fun tapped(tap: JsonNode) {
        val id = tap["id"].asString()
        val data = tap["data"]?.asString()?.split(":")
        val message = tap["message"]
        if (data == null || data.size != 3 || data[0] != "o" || message == null) return reply(id, "That button is out of date")
        val chat = message["chat"]["id"].asLong()
        val distributor = distributors.findFirstByTelegramChatId(chat) ?: return reply(id, "This chat is not linked to a distributor")
        val next = OrderStatus.entries.firstOrNull { it.name == data[2] } ?: return reply(id, "That button is out of date")
        val orderId = data[1].toLongOrNull() ?: return reply(id, "That button is out of date")

        val detail = try {
            orders.move(distributor.id!!, orderId, next)
        } catch (e: ApiException) {
            return reply(id, if (e.code == "bad_status") "This order cannot move to that step now" else "Order not found")
        } catch (e: Exception) {
            log.warn("Could not update the order from Telegram", e)
            return reply(id, "Could not update. Try again.")
        }
        val status = detail.order.status
        val body = message["text"]?.asString().orEmpty().substringBefore("\n\n$STATUS_MARK")
        try {
            telegram.edit(chat, message["message_id"].asLong(), "$body\n\n$STATUS_MARK${OrderButtons.label(status)}", OrderButtons.after(orderId, status))
        } catch (e: Exception) {
            log.warn("Could not rewrite the order message", e)
        }
        reply(id, "Marked ${OrderButtons.label(status).lowercase()}")
    }

    private fun reply(callbackId: String, note: String) {
        try {
            telegram.answer(callbackId, note)
        } catch (e: Exception) {
            log.warn("Could not answer the button tap", e)
        }
    }
}

@RestController
class TelegramWebhookController(private val telegram: TelegramClient, private val bot: TelegramBot) {
    @PostMapping("/api/telegram/webhook")
    fun receive(
        @RequestHeader("X-Telegram-Bot-Api-Secret-Token", required = false) secret: String?,
        @RequestBody update: JsonNode,
    ): ResponseEntity<Void> {
        val expected = telegram.webhookSecret
        if (!telegram.enabled || secret == null || !MessageDigest.isEqual(secret.toByteArray(), expected.toByteArray())) {
            return ResponseEntity.status(403).build()
        }
        // Always answer 200 once it is really Telegram, or it keeps resending the same update.
        runCatching { bot.handle(update) }.onFailure { LoggerFactory.getLogger(javaClass).warn("Telegram update failed", it) }
        return ResponseEntity.ok().build()
    }
}
