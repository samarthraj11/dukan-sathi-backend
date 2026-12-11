package com.dukaansaathi.telegram

import com.dukaansaathi.distributor.DistributorRepository
import com.dukaansaathi.order.OrderStatus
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

    fun placed(distributorId: Long, orderId: Long, text: String) {
        if (!telegram.enabled) {
            log.info("Order alert skipped: no TELEGRAM_BOT_TOKEN is set")
            return
        }
        worker.execute {
            try {
                val chat = distributors.findByIdOrNull(distributorId)?.telegramChatId
                if (chat == null) {
                    log.info("Order alert skipped: distributor {} has not linked Telegram", distributorId)
                    return@execute
                }
                sendWithRetries(chat, text, OrderButtons.after(orderId, OrderStatus.PLACED))
                log.info("Order alert sent to distributor {}", distributorId)
            } catch (e: Exception) {
                log.warn("Could not send the order alert", e)
            }
        }
    }

    // Telegram can be slow to answer or drop a connection now and then; a few tries make a missed alert rare.
    private fun sendWithRetries(chat: Long, text: String, buttons: List<List<TelegramButton>>) {
        repeat(ATTEMPTS - 1) { attempt ->
            try {
                return telegram.send(chat, text, buttons)
            } catch (e: Exception) {
                log.warn("Order alert attempt {} failed ({}), trying again", attempt + 1, e.javaClass.simpleName)
                Thread.sleep(1000L * (attempt + 1))
            }
        }
        telegram.send(chat, text, buttons)
    }

    private companion object {
        const val ATTEMPTS = 4
    }
}
