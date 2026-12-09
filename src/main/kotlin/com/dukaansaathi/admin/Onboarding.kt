package com.dukaansaathi.admin

import com.dukaansaathi.auth.AuthService
import com.dukaansaathi.auth.PHONE
import com.dukaansaathi.auth.PIN
import com.dukaansaathi.auth.Role
import com.dukaansaathi.auth.User
import com.dukaansaathi.auth.UserRepository
import com.dukaansaathi.common.ApiException
import com.dukaansaathi.common.conflict
import com.dukaansaathi.common.notFound
import com.dukaansaathi.distributor.Distributor
import com.dukaansaathi.distributor.DistributorRepository
import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Size
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import java.security.MessageDigest

data class OnboardRequest(
    @field:NotBlank @field:Size(max = 80) val name: String,
    @field:Pattern(regexp = PHONE, message = "Enter a 10 digit mobile number") val phone: String,
    @field:Pattern(regexp = PIN, message = "PIN is 4 digits") val pin: String,
)

data class OnboardResponse(val distributorId: Long)
data class SessionResponse(val token: String)

@Service
class OnboardingService(
    private val distributors: DistributorRepository,
    private val users: UserRepository,
    private val auth: AuthService,
) {
    // The first PIN is set here, so nobody can claim a distributor's number from the app.
    @Transactional
    fun onboard(name: String, phone: String, pin: String): Long {
        if (users.existsByPhone(phone)) throw conflict("phone_in_use", "This number already has an account")
        val distributor = distributors.save(Distributor(name.trim(), phone))
        users.save(User(phone, auth.hash(pin), Role.DISTRIBUTOR, distributorId = distributor.id))
        return distributor.id!!
    }

    /** A login for a distributor without its PIN, for the platform team's scripts. */
    @Transactional
    fun sessionFor(phone: String): String {
        val user = users.findByPhone(phone)?.takeIf { it.role == Role.DISTRIBUTOR } ?: throw notFound("Distributor")
        return auth.newSession(user)
    }
}

/** For the platform team only. */
@RestController
class AdminController(
    private val onboarding: OnboardingService,
    @Value("\${dukaan.admin-key}") private val adminKey: String,
) {
    @PostMapping("/api/admin/distributors")
    @ResponseStatus(HttpStatus.CREATED)
    fun onboard(
        @RequestHeader("X-Admin-Key", required = false) key: String?,
        @Valid @RequestBody body: OnboardRequest,
    ): OnboardResponse {
        requireAdmin(key)
        return OnboardResponse(onboarding.onboard(body.name, body.phone, body.pin))
    }

    /** Signs in as a distributor, so scripts need only the admin key and the distributor's number. */
    @PostMapping("/api/admin/distributors/{phone}/session")
    fun session(@RequestHeader("X-Admin-Key", required = false) key: String?, @PathVariable phone: String): SessionResponse {
        requireAdmin(key)
        return SessionResponse(onboarding.sessionFor(phone))
    }

    private fun requireAdmin(key: String?) {
        if (adminKey.isBlank() || key == null || !MessageDigest.isEqual(key.toByteArray(), adminKey.toByteArray())) {
            throw ApiException(HttpStatus.FORBIDDEN, "not_allowed", "Admin key required")
        }
    }
}
