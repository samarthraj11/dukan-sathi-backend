package com.dukaansaathi.distributor

import com.dukaansaathi.auth.CurrentUser
import com.dukaansaathi.auth.PIN
import com.dukaansaathi.auth.PinResetService
import jakarta.validation.Valid
import jakarta.validation.constraints.Pattern
import org.springframework.http.HttpStatus
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

data class JoinRequest(@field:Pattern(regexp = PIN, message = "PIN is 4 digits") val pin: String)
data class JoinPinResponse(val pin: String)

/** Shop side: my distributors, finding one by name and adding it with its PIN. */
@RestController
@RequestMapping("/api/distributors")
class MyDistributorsController(private val links: ShopLinkService) {
    @GetMapping
    fun mine(@AuthenticationPrincipal caller: CurrentUser) = links.mine(caller.id)

    @GetMapping("/search")
    fun search(@AuthenticationPrincipal caller: CurrentUser, @RequestParam(defaultValue = "") name: String) = links.search(caller.id, name)

    @PostMapping("/{distributorId}/join")
    fun join(
        @AuthenticationPrincipal caller: CurrentUser,
        @PathVariable distributorId: Long,
        @Valid @RequestBody body: JoinRequest,
    ) = links.join(caller.id, distributorId, body.pin)
}

/** The PIN a distributor hands to shops. */
@RestController
class JoinPinController(private val links: ShopLinkService) {
    @GetMapping("/api/distributor/join-pin")
    fun joinPin(@AuthenticationPrincipal caller: CurrentUser) = JoinPinResponse(links.joinPin(caller.distributorId!!))
}

/** Distributor side: the shops that added them. Rejecting one stops its orders. */
@RestController
@RequestMapping("/api/distributor/shops")
class DistributorShopsController(private val links: ShopLinkService, private val resets: PinResetService) {
    @GetMapping
    fun shops(
        @AuthenticationPrincipal caller: CurrentUser,
        @RequestParam(defaultValue = "ACTIVE") status: LinkStatus,
    ) = links.shops(caller.distributorId!!, status)

    /** For a shop that forgot its PIN: read the code out to them. It works once, for 15 minutes. */
    @PostMapping("/{shopId}/reset-code")
    fun resetCode(@AuthenticationPrincipal caller: CurrentUser, @PathVariable shopId: Long) =
        resets.issue(caller.distributorId!!, shopId)

    @PostMapping("/{shopId}/approve")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun approve(@AuthenticationPrincipal caller: CurrentUser, @PathVariable shopId: Long) =
        links.decide(caller.distributorId!!, shopId, LinkStatus.ACTIVE)

    @PostMapping("/{shopId}/reject")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun reject(@AuthenticationPrincipal caller: CurrentUser, @PathVariable shopId: Long) =
        links.decide(caller.distributorId!!, shopId, LinkStatus.REJECTED)
}
