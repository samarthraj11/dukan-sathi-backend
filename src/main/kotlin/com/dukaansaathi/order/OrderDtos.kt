package com.dukaansaathi.order

import jakarta.validation.Valid
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotEmpty
import jakarta.validation.constraints.Size
import java.time.Instant
import java.util.UUID

data class OrderLineRequest(
    val productId: Long,
    @field:Min(0) @field:Max(500) val peti: Int = 0,
    @field:Min(0) @field:Max(500) val bundle: Int = 0,
)

/**
 * [requestId] is made up by the app once per order. Sending the same one again (after a dropped
 * connection) returns the first order instead of creating a second.
 */
data class PlaceOrderRequest(
    val distributorId: Long,
    val requestId: UUID,
    @field:NotEmpty @field:Size(max = 100) val items: List<@Valid OrderLineRequest>,
)

data class StatusRequest(val status: OrderStatus)

data class OrderSummary(
    val id: Long,
    val number: Int,
    val distributorId: Long,
    val distributorName: String,
    val shopName: String?,
    val shopPhone: String?,
    val status: OrderStatus,
    val total: Int,
    val placedAt: Instant,
)

data class OrderLine(
    val productId: Long,
    val name: String,
    val size: String,
    val bundlePrice: Int,
    val peti: Int,
    val bundle: Int,
    val pcs: Int,
    val lineTotal: Int,
)

data class OrderStep(val status: OrderStatus, val at: Instant)

data class OrderDetail(
    val order: OrderSummary,
    val subtotal: Int,
    val gst: Int,
    val items: List<OrderLine>,
    val history: List<OrderStep>,
)
