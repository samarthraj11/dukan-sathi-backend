package com.dukaansaathi.telegram

import com.dukaansaathi.common.ApiException
import com.dukaansaathi.common.notFound
import com.dukaansaathi.distributor.Distributor
import com.dukaansaathi.distributor.DistributorRepository
import org.springframework.data.repository.findByIdOrNull
import org.springframework.http.HttpStatus
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import com.dukaansaathi.auth.CurrentUser
import java.security.SecureRandom

data class TelegramLink(val code: String, val link: String)
data class TelegramStatus(val linked: Boolean)

private const val CODE_CHARS = "abcdefghjkmnpqrstuvwxyz23456789"

/**
 * Connects a distributor to the bot: they open a link with a one-time code and press Start, and the
 * next [check] finds that message and keeps the chat. No public address is needed for this.
 */
@Service
class TelegramLinkService(private val telegram: TelegramClient, private val distributors: DistributorRepository) {
    private val random = SecureRandom()

    private fun requireBot() {
        if (!telegram.enabled) {
            throw ApiException(HttpStatus.SERVICE_UNAVAILABLE, "telegram_off", "Telegram alerts are not set up on this server")
        }
    }

    @Transactional
    fun start(distributorId: Long): TelegramLink {
        requireBot()
        val distributor = distributors.findByIdOrNull(distributorId) ?: throw notFound("Distributor")
        val code = (1..12).map { CODE_CHARS[random.nextInt(CODE_CHARS.length)] }.joinToString("")
        distributor.telegramLinkCode = code
        return TelegramLink(code, "https://t.me/${telegram.botUsername()}?start=$code")
    }

    @Transactional
    fun check(distributorId: Long): TelegramStatus {
        requireBot()
        val distributor = distributors.findByIdOrNull(distributorId) ?: throw notFound("Distributor")
        // With a webhook Telegram tells us about Start itself; without one (on a laptop) we look for it.
        if (telegram.webhookOn) return TelegramStatus(distributor.telegramChatId != null)
        val code = distributor.telegramLinkCode ?: return TelegramStatus(distributor.telegramChatId != null)
        val found = telegram.messages().lastOrNull { it.text.trim() == "/start $code" } ?: return TelegramStatus(distributor.telegramChatId != null)
        attach(distributor, found.chatId)
        return TelegramStatus(true)
    }

    /** The chat that pressed Start with this code now gets the distributor's orders. */
    @Transactional
    fun attach(code: String, chatId: Long): Boolean {
        val distributor = distributors.findByTelegramLinkCode(code) ?: return false
        attach(distributor, chatId)
        return true
    }

    private fun attach(distributor: Distributor, chatId: Long) {
        distributor.telegramChatId = chatId
        distributor.telegramLinkCode = null
        telegram.send(chatId, "Done. New orders for ${distributor.name} will be sent here, with buttons to update each order.")
    }
}

@RestController
@RequestMapping("/api/distributor/telegram")
class TelegramController(private val links: TelegramLinkService) {
    /** A link to open in Telegram; pressing Start there connects this distributor. */
    @PostMapping("/link")
    fun link(@AuthenticationPrincipal caller: CurrentUser) = links.start(caller.distributorId!!)

    @PostMapping("/check")
    fun check(@AuthenticationPrincipal caller: CurrentUser) = links.check(caller.distributorId!!)
}
