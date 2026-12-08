package com.dukaansaathi.auth

import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Size
import org.springframework.http.HttpStatus
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

data class RenameRequest(@field:NotBlank @field:Size(max = 80) val shopName: String)
data class DeleteAccountRequest(@field:Pattern(regexp = PIN, message = "PIN is 6 digits") val pin: String)

@RestController
@RequestMapping("/api/me")
class AccountController(private val auth: AuthService, private val deletion: AccountDeletion) {
    @GetMapping
    fun me(@AuthenticationPrincipal caller: CurrentUser) = auth.user(caller.id).toResponse()

    @PatchMapping
    fun rename(@AuthenticationPrincipal caller: CurrentUser, @Valid @RequestBody body: RenameRequest) =
        auth.rename(caller.id, body.shopName).toResponse()

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun delete(@AuthenticationPrincipal caller: CurrentUser, @Valid @RequestBody body: DeleteAccountRequest) =
        deletion.delete(caller.id, body.pin)
}
