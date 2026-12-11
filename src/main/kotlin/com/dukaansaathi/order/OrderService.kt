package com.dukaansaathi.order

import org.springframework.transaction.support.TransactionSynchronizationManager
import org.springframework.transaction.support.TransactionSynchronization
import com.dukaansaathi.telegram.OrderAlerts
import com.dukaansaathi.telegram.OrderButtons
import com.dukaansaathi.telegram.STATUS_MARK
import com.dukaansaathi.auth.UserRepository
import com.dukaansaathi.catalogue.ProductRepository
import com.dukaansaathi.catalogue.Stock
import com.dukaansaathi.common.badRequest
import com.dukaansaathi.common.conflict
import com.dukaansaathi.common.notFound
import com.dukaansaathi.distributor.DistributorRepository
import com.dukaansaathi.distributor.ShopLinkService
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant

@Service
class OrderService(
    private val orders: OrderRepository,
    private val items: OrderItemRepository,
    private val events: OrderEventRepository,
    private val products: ProductRepository,
    private val distributors: DistributorRepository,
    private val users: UserRepository,
    private val links: ShopLinkService,
    private val alerts: OrderAlerts,
) {
    @Transactional
    fun place(shopId: Long, request: PlaceOrderRequest): OrderDetail {
        links.requireActive(shopId, request.distributorId)
        val distributor = distributors.lock(request.distributorId) ?: throw notFound("Distributor")
        orders.findByShopIdAndRequestId(shopId, request.requestId)?.let { return detail(it) }

        val wanted = request.items.filter { it.peti > 0 || it.bundle > 0 }
        if (wanted.isEmpty()) throw badRequest("empty_order", "Add something to the order first")
        if (wanted.map { it.productId }.toSet().size != wanted.size) {
            throw badRequest("duplicate_item", "Each product can appear only once")
        }
        val catalogue = products.findByDistributorIdAndActiveTrueOrderById(request.distributorId).associateBy { it.id!! }
        val lines = wanted.map { line ->
            val product = catalogue[line.productId] ?: throw badRequest("unknown_product", "A product is no longer sold")
            if (product.stock == Stock.OUT) throw conflict("out_of_stock", "${product.name} is out of stock")
            product to line
        }
        val now = Instant.now()
        val order = orders.save(
            Order(request.distributorId, shopId, request.requestId, distributor.nextOrderNumber++, now),
        )
        items.saveAll(
            lines.map { (product, line) ->
                OrderItem(order.id!!, product.id!!, product.name, product.packSize, line.peti, line.bundle)
            },
        )
        events.save(OrderEvent(order.id!!, OrderStatus.PLACED, now))
        val message = alertText(order, shopId, lines.map { (product, line) -> Triple(product.name, product.packSize, line) })
        // Sent only once the order is really saved.
        TransactionSynchronizationManager.registerSynchronization(object : TransactionSynchronization {
            override fun afterCommit() = alerts.placed(order.distributorId, order.id!!, message)
        })
        return detail(order)
    }

    private fun alertText(order: Order, shopId: Long, lines: List<Triple<String, String, OrderLineRequest>>): String {
        val shop = users.findByIdOrNull(shopId)
        val who = listOfNotNull(shop?.shopName?.takeIf { it.isNotBlank() }, shop?.phone).joinToString(", ")
        val rows = lines.joinToString("\n") { (name, size, line) ->
            "• $name $size: " + listOfNotNull(
                line.peti.takeIf { it > 0 }?.let { "$it peti" },
                line.bundle.takeIf { it > 0 }?.let { "$it bundle" },
            ).joinToString(", ")
        }
        val pcs = lines.sumOf { (_, _, line) -> pieces(line.peti, line.bundle) }
        return "New order #${order.number} from $who\n\n$rows\n\nTotal: $pcs pcs\n\n$STATUS_MARK${OrderButtons.label(OrderStatus.PLACED)}"
    }

    @Transactional(readOnly = true)
    fun forShop(shopId: Long) = summaries(orders.findByShopIdOrderByIdDesc(shopId))

    @Transactional(readOnly = true)
    fun forDistributor(distributorId: Long, status: OrderStatus?) = summaries(
        if (status == null) orders.findByDistributorIdOrderByIdDesc(distributorId)
        else orders.findByDistributorIdAndStatusOrderByIdDesc(distributorId, status),
    )

    // Someone else's order answers "not found", so ids reveal nothing.
    @Transactional(readOnly = true)
    fun detailForShop(shopId: Long, orderId: Long) =
        detail(orders.findByIdOrNull(orderId)?.takeIf { it.shopId == shopId } ?: throw notFound("Order"))

    @Transactional(readOnly = true)
    fun detailForDistributor(distributorId: Long, orderId: Long) = detail(owned(distributorId, orderId))

    @Transactional
    fun move(distributorId: Long, orderId: Long, next: OrderStatus): OrderDetail {
        val order = owned(distributorId, orderId)
        if (order.status == next) return detail(order)
        if (!order.status.canBecome(next)) {
            throw conflict("bad_status", "A ${order.status} order cannot become $next")
        }
        order.status = next
        events.save(OrderEvent(order.id!!, next, Instant.now()))
        return detail(order)
    }

    @Transactional
    fun cancelOpenOrders(shopId: Long) {
        orders.findByShopIdOrderByIdDesc(shopId).filter { it.status.isOpen }.forEach {
            it.status = OrderStatus.CANCELLED
            events.save(OrderEvent(it.id!!, OrderStatus.CANCELLED, Instant.now()))
        }
        orders.flush()
    }

    private fun owned(distributorId: Long, orderId: Long) =
        orders.findByIdOrNull(orderId)?.takeIf { it.distributorId == distributorId } ?: throw notFound("Order")

    private fun summaries(found: List<Order>): List<OrderSummary> {
        val sellers = distributors.findAllById(found.map { it.distributorId }.toSet()).associateBy { it.id!! }
        val shops = users.findAllById(found.mapNotNull { it.shopId }.toSet()).associateBy { it.id!! }
        val pcs = items.findByOrderIdIn(found.map { it.id!! })
            .groupBy { it.orderId }
            .mapValues { (_, lines) -> lines.sumOf { pieces(it.peti, it.bundle) } }
        return found.map {
            val shop = it.shopId?.let(shops::get)
            OrderSummary(
                it.id!!, it.number, it.distributorId, sellers.getValue(it.distributorId).name,
                shop?.shopName, shop?.phone, it.status, pcs[it.id] ?: 0, it.placedAt,
            )
        }
    }

    private fun detail(order: Order): OrderDetail {
        val lines = items.findByOrderIdOrderById(order.id!!)
        // The app draws each pack from its code; it is null if the product was deleted since.
        val codes = products.findAllById(lines.map { it.productId }.toSet()).associate { it.id!! to it.code }
        return OrderDetail(
            summaries(listOf(order)).single(),
            lines.map { OrderLine(it.productId, codes[it.productId], it.name, it.packSize, it.peti, it.bundle, pieces(it.peti, it.bundle)) },
            events.findByOrderIdOrderById(order.id!!).map { OrderStep(it.status, it.at) },
        )
    }
}
