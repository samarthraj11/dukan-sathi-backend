package com.dukaansaathi.auth

import com.dukaansaathi.common.ApiException
import com.dukaansaathi.common.conflict
import com.dukaansaathi.common.notFound
import com.dukaansaathi.distributor.DistributorRepository
import com.dukaansaathi.distributor.LinkStatus
import com.dukaansaathi.distributor.ShopLink
import com.dukaansaathi.distributor.ShopLinkRepository
import org.springframework.data.repository.findByIdOrNull
import org.springframework.http.HttpStatus
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Duration
import java.time.Instant
import java.util.Base64

const val MAX_PIN_ATTEMPTS = 5
val LOCK_FOR: Duration = Duration.ofMinutes(15)
private val SESSION_LIFE: Duration = Duration.ofDays(180)

data class SignedIn(val token: String, val user: User)

@Service
class AuthService(
    private val users: UserRepository,
    private val distributors: DistributorRepository,
    private val links: ShopLinkRepository,
    private val sessions: SessionRepository,
    private val encoder: PasswordEncoder,
) {
    private val random = SecureRandom()

    fun isRegistered(phone: String) = users.existsByPhone(phone)

    /** Any new number becomes a shop. Distributor numbers are created by the platform team. */
    @Transactional
    fun register(phone: String, pin: String, shopName: String?): SignedIn {
        if (users.existsByPhone(phone)) throw conflict("already_registered", "This number already has a PIN. Log in.")
        // Kept free for the distributor's own account.
        if (distributors.findByPhone(phone) != null) {
            throw conflict("distributor_number", "This is a distributor's number. Contact us to log in.")
        }
        val user = users.save(User(phone, hash(pin), Role.SHOP, shopName?.trim()?.ifEmpty { null }))
        // The default distributor is there from the first screen, without typing its PIN.
        distributors.findByAutoAddTrue().forEach { links.save(ShopLink(user.id!!, it.id!!, LinkStatus.ACTIVE)) }
        return SignedIn(newSession(user), user)
    }

    // A wrong PIN must still save the attempt count, so ApiException does not roll back.
    @Transactional(noRollbackFor = [ApiException::class])
    fun login(phone: String, pin: String): SignedIn {
        val user = users.lockByPhone(phone) ?: throw wrongPin()
        checkPin(user, pin)
        return SignedIn(newSession(user), user)
    }

    @Transactional
    fun logout(token: String) = sessions.deleteById(sha256(token))

    /** Returns the signed-in user for a bearer token, or null. */
    @Transactional(readOnly = true)
    fun userFor(token: String): User? {
        val session = sessions.findByIdOrNull(sha256(token)) ?: return null
        if (session.expiresAt.isBefore(Instant.now())) return null
        return users.findByIdOrNull(session.userId)
    }

    fun user(id: Long): User = users.findByIdOrNull(id) ?: throw notFound("User")

    @Transactional
    fun rename(id: Long, shopName: String): User = user(id).also { it.shopName = shopName.trim() }

    /** Checks the PIN, counting failures and locking the account after too many. */
    fun checkPin(user: User, pin: String) {
        val now = Instant.now()
        if (user.lockedUntil?.isAfter(now) == true) {
            throw ApiException(HttpStatus.TOO_MANY_REQUESTS, "locked", "Too many wrong PINs. Try again in 15 minutes.")
        }
        if (!encoder.matches(pin, user.pinHash)) {
            user.failedAttempts += 1
            if (user.failedAttempts >= MAX_PIN_ATTEMPTS) {
                user.failedAttempts = 0
                user.lockedUntil = now.plus(LOCK_FOR)
            }
            throw wrongPin()
        }
        user.failedAttempts = 0
        user.lockedUntil = null
    }

    fun hash(pin: String): String = encoder.encode(pin)!!

    private fun wrongPin() = ApiException(HttpStatus.UNAUTHORIZED, "wrong_pin", "Wrong number or PIN")

    fun newSession(user: User): String {
        val bytes = ByteArray(32).also(random::nextBytes)
        val token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        sessions.save(Session(sha256(token), user.id!!, Instant.now().plus(SESSION_LIFE)))
        return token
    }

    private fun sha256(value: String) =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).toHexString()
}
