package com.dukaansaathi.auth

import jakarta.servlet.http.HttpServletRequest
import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Size
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

const val PHONE = "[6-9][0-9]{9}"
const val PIN = "[0-9]{4}"

data class PhoneRequest(@field:Pattern(regexp = PHONE, message = "Enter a 10 digit mobile number") val phone: String)

data class PinRequest(
    @field:Pattern(regexp = PHONE, message = "Enter a 10 digit mobile number") val phone: String,
    @field:Pattern(regexp = PIN, message = "PIN is 4 digits") val pin: String,
)

data class RegisterRequest(
    @field:Pattern(regexp = PHONE, message = "Enter a 10 digit mobile number") val phone: String,
    @field:Pattern(regexp = PIN, message = "PIN is 4 digits") val pin: String,
    @field:Size(max = 80) val shopName: String? = null,
)

data class ResetPinRequest(
    @field:Pattern(regexp = PHONE, message = "Enter a 10 digit mobile number") val phone: String,
    @field:Pattern(regexp = "[0-9]{6}", message = "The code is 6 digits") val code: String,
    @field:Pattern(regexp = PIN, message = "PIN is 4 digits") val pin: String,
)

data class StatusResponse(val registered: Boolean)
data class UserResponse(val id: Long, val phone: String, val role: Role, val shopName: String?, val distributorId: Long?)
data class AuthResponse(val token: String, val user: UserResponse)

fun User.toResponse() = UserResponse(id!!, phone, role, shopName, distributorId)
private fun SignedIn.toResponse() = AuthResponse(token, user.toResponse())

@RestController
@RequestMapping("/api/auth")
class AuthController(private val auth: AuthService, private val resets: PinResetService) {
    @PostMapping("/status")
    fun status(@Valid @RequestBody body: PhoneRequest) = StatusResponse(auth.isRegistered(body.phone))

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    fun register(@Valid @RequestBody body: RegisterRequest) =
        auth.register(body.phone, body.pin, body.shopName).toResponse()

    @PostMapping("/login")
    fun login(@Valid @RequestBody body: PinRequest) = auth.login(body.phone, body.pin).toResponse()

    /** Sets a new PIN with the code a distributor gave, and signs in. */
    @PostMapping("/reset-pin")
    fun resetPin(@Valid @RequestBody body: ResetPinRequest) = resets.reset(body.phone, body.code, body.pin).toResponse()

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun logout(request: HttpServletRequest) {
        request.bearerToken()?.let(auth::logout)
    }
}
