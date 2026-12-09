package com.dukaansaathi.telegram

import com.dukaansaathi.distributor.DistributorRepository
import org.slf4j.LoggerFactory
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Component
import java.util.concurrent.Executors

/** Tells a distributor on Telegram that an order came in. A failure here never affects the order. */
@Component
class OrderAlerts(private val telegram: TelegramClient, private val distributors: DistributorRepository) {
    private val log = LoggerFactory.getLogger(javaClass)

    // One background thread, so a slow Telegram never holds up the shop's request.
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "order-alerts").apply { isDaemon = true } }

    fun placed(distributorId: Long, text: String) {
        if (!telegram.enabled) return
        worker.execute {
            try {
                val chat = distributors.findByIdOrNull(distributorId)?.telegramChatId ?: return@execute
                telegram.send(chat, text)
            } catch (e: Exception) {
                log.warn("Could not send the order alert: {}", e.message)
            }
        }
    }
}
