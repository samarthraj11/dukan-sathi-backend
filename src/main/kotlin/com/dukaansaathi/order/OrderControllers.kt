package com.dukaansaathi.order

import com.dukaansaathi.auth.CurrentUser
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

@RestController
@RequestMapping("/api/orders")
class ShopOrdersController(private val orders: OrderService) {
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    fun place(@AuthenticationPrincipal caller: CurrentUser, @Valid @RequestBody body: PlaceOrderRequest) =
        orders.place(caller.id, body)

    @GetMapping
    fun list(@AuthenticationPrincipal caller: CurrentUser) = orders.forShop(caller.id)

    @GetMapping("/{id}")
    fun detail(@AuthenticationPrincipal caller: CurrentUser, @PathVariable id: Long) =
        orders.detailForShop(caller.id, id)
}

@RestController
@RequestMapping("/api/distributor/orders")
class DistributorOrdersController(private val orders: OrderService) {
    @GetMapping
    fun inbox(@AuthenticationPrincipal caller: CurrentUser, @RequestParam status: OrderStatus? = null) =
        orders.forDistributor(caller.distributorId!!, status)

    @GetMapping("/{id}")
    fun detail(@AuthenticationPrincipal caller: CurrentUser, @PathVariable id: Long) =
        orders.detailForDistributor(caller.distributorId!!, id)

    @PostMapping("/{id}/status")
    fun move(@AuthenticationPrincipal caller: CurrentUser, @PathVariable id: Long, @RequestBody body: StatusRequest) =
        orders.move(caller.distributorId!!, id, body.status)
}
