package com.dukaansaathi.order

import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import jakarta.persistence.Version
import org.springframework.data.jpa.repository.JpaRepository
import java.time.Instant
import java.util.UUID

enum class OrderStatus {
    PLACED, CONFIRMED, PACKED, ON_THE_WAY, DELIVERED, REJECTED, CANCELLED;

    val isOpen get() = this <= ON_THE_WAY

    /** Orders only move forward (steps may be skipped). Rejecting is possible until it is packed. */
    fun canBecome(next: OrderStatus) = isOpen && when (next) {
        CONFIRMED, PACKED, ON_THE_WAY, DELIVERED -> next > this
        REJECTED -> this == PLACED || this == CONFIRMED
        PLACED, CANCELLED -> false
    }
}

@Entity
@Table(name = "orders")
class Order(
    var distributorId: Long,
    var shopId: Long?,
    var requestId: UUID,
    var number: Int,
    var subtotal: Int,
    var gst: Int,
    var total: Int,
    var placedAt: Instant,
    @Enumerated(EnumType.STRING) var status: OrderStatus = OrderStatus.PLACED,
    @Version var version: Long = 0,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) var id: Long? = null,
)

/** Name and price are copied, so later catalogue changes never rewrite an old order. */
@Entity
@Table(name = "order_items")
class OrderItem(
    var orderId: Long,
    var productId: Long,
    var name: String,
    var packSize: String,
    var bundlePrice: Int,
    var peti: Int,
    var bundle: Int,
    var lineTotal: Int,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) var id: Long? = null,
)

@Entity
@Table(name = "order_events")
class OrderEvent(
    var orderId: Long,
    @Enumerated(EnumType.STRING) var status: OrderStatus,
    var at: Instant,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) var id: Long? = null,
)

interface OrderRepository : JpaRepository<Order, Long> {
    fun findByShopIdAndRequestId(shopId: Long, requestId: UUID): Order?
    fun findByShopIdOrderByIdDesc(shopId: Long): List<Order>
    fun findByDistributorIdOrderByIdDesc(distributorId: Long): List<Order>
    fun findByDistributorIdAndStatusOrderByIdDesc(distributorId: Long, status: OrderStatus): List<Order>
}

interface OrderItemRepository : JpaRepository<OrderItem, Long> {
    fun findByOrderIdOrderById(orderId: Long): List<OrderItem>
}

interface OrderEventRepository : JpaRepository<OrderEvent, Long> {
    fun findByOrderIdOrderById(orderId: Long): List<OrderEvent>
}
