package com.dukaansaathi.auth

import com.dukaansaathi.common.ApiException
import com.dukaansaathi.common.notFound
import com.dukaansaathi.distributor.LinkStatus
import com.dukaansaathi.distributor.ShopLinkRepository
import org.springframework.http.HttpStatus
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.security.SecureRandom
import java.time.Duration
import java.time.Instant

private const val CODE_DIGITS = 6
private val CODE_LIFE: Duration = Duration.ofMinutes(15)

data class ResetCode(val code: String, val validMinutes: Long)

/**
 * There is no OTP, so a shop that forgot its PIN is vouched for by a distributor it ordered from: the
 * distributor reads out a one-time code, and the shop types it with a new PIN.
 */
@Service
class PinResetService(
    private val users: UserRepository,
    private val links: ShopLinkRepository,
    private val sessions: SessionRepository,
    private val auth: AuthService,
    private val encoder: PasswordEncoder,
) {
    private val random = SecureRandom()

    /** A new code replaces any earlier one. Only a distributor the shop is added to can issue it. */
    @Transactional
    fun issue(distributorId: Long, shopId: Long): ResetCode {
        links.findByShopIdAndDistributorId(shopId, distributorId)?.takeIf { it.status == LinkStatus.ACTIVE } ?: throw notFound("Shop")
        val shop = users.lockById(shopId) ?: throw notFound("Shop")
        val code = random.nextInt(1, 1_000_000).toString().padStart(CODE_DIGITS, '0')
        shop.resetCodeHash = auth.hash(code)
        shop.resetExpiresAt = Instant.now().plus(CODE_LIFE)
        shop.resetFailedAttempts = 0
        return ResetCode(code, CODE_LIFE.toMinutes())
    }

    // A wrong code must still save the attempt count, so ApiException does not roll back.
    @Transactional(noRollbackFor = [ApiException::class])
    fun reset(phone: String, code: String, newPin: String): SignedIn {
        val user = users.lockByPhone(phone)?.takeIf { it.role == Role.SHOP } ?: throw badCode()
        val hash = user.resetCodeHash
        val expires = user.resetExpiresAt
        if (hash == null || expires == null || expires.isBefore(Instant.now())) {
            clear(user)
            throw badCode()
        }
        if (!encoder.matches(code, hash)) {
            user.resetFailedAttempts += 1
            if (user.resetFailedAttempts >= MAX_PIN_ATTEMPTS) clear(user)
            throw badCode()
        }
        clear(user)
        user.pinHash = auth.hash(newPin)
        user.failedAttempts = 0
        user.lockedUntil = null
        sessions.deleteByUserId(user.id!!) // every other phone is logged out
        return SignedIn(auth.newSession(user), user)
    }

    private fun clear(user: User) {
        user.resetCodeHash = null
        user.resetExpiresAt = null
        user.resetFailedAttempts = 0
    }

    // The same answer for every failure, so it never says which numbers exist.
    private fun badCode() = ApiException(HttpStatus.FORBIDDEN, "wrong_reset_code", "Wrong or expired code. Ask your distributor for a new one.")
}
