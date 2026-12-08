package com.dukaansaathi.distributor

import com.dukaansaathi.auth.CurrentUser
import com.dukaansaathi.auth.PhoneRequest
import jakarta.validation.Valid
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

/** Shop side: my distributors and asking to join one. */
@RestController
@RequestMapping("/api/distributors")
class MyDistributorsController(private val links: ShopLinkService) {
    @GetMapping
    fun mine(@AuthenticationPrincipal caller: CurrentUser) = links.mine(caller.id)

    @PostMapping("/requests")
    @ResponseStatus(HttpStatus.CREATED)
    fun request(@AuthenticationPrincipal caller: CurrentUser, @Valid @RequestBody body: PhoneRequest) =
        links.request(caller.id, body.phone)
}

/** Distributor side: who wants to order, and approving them. */
@RestController
@RequestMapping("/api/distributor/shops")
class DistributorShopsController(private val links: ShopLinkService) {
    @GetMapping
    fun shops(
        @AuthenticationPrincipal caller: CurrentUser,
        @RequestParam(defaultValue = "PENDING") status: LinkStatus,
    ) = links.shops(caller.distributorId!!, status)

    @PostMapping("/{shopId}/approve")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun approve(@AuthenticationPrincipal caller: CurrentUser, @PathVariable shopId: Long) =
        links.decide(caller.distributorId!!, shopId, LinkStatus.ACTIVE)

    @PostMapping("/{shopId}/reject")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun reject(@AuthenticationPrincipal caller: CurrentUser, @PathVariable shopId: Long) =
        links.decide(caller.distributorId!!, shopId, LinkStatus.REJECTED)
}
