package com.dukaansaathi.order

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

private const val MAX_ORDER_RUPEES = 10_000_000L

@Service
class OrderService(
    private val orders: OrderRepository,
    private val items: OrderItemRepository,
    private val events: OrderEventRepository,
    private val products: ProductRepository,
    private val distributors: DistributorRepository,
    private val users: UserRepository,
    private val links: ShopLinkService,
) {
    /** Prices come from the catalogue here; the app never sends an amount. */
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
        // Summed as Long so a silly quantity cannot overflow into a small or negative bill.
        val amount = lines.sumOf { (product, line) -> product.bundlePrice.toLong() * bundles(line.peti, line.bundle) }
        if (amount > MAX_ORDER_RUPEES) throw badRequest("too_large", "This order is too large. Please split it.")
        val subtotal = amount.toInt()
        val gst = gstOn(subtotal)

        val now = Instant.now()
        val order = orders.save(
            Order(request.distributorId, shopId, request.requestId, distributor.nextOrderNumber++, subtotal, gst, subtotal + gst, now),
        )
        items.saveAll(
            lines.map { (product, line) ->
                OrderItem(
                    order.id!!, product.id!!, product.name, product.packSize, product.bundlePrice,
                    line.peti, line.bundle, product.bundlePrice * bundles(line.peti, line.bundle),
                )
            },
        )
        events.save(OrderEvent(order.id!!, OrderStatus.PLACED, now))
        return detail(order)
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
        return found.map {
            val shop = it.shopId?.let(shops::get)
            OrderSummary(
                it.id!!, it.number, it.distributorId, sellers.getValue(it.distributorId).name,
                shop?.shopName, shop?.phone, it.status, it.total, it.placedAt,
            )
        }
    }

    private fun detail(order: Order) = OrderDetail(
        summaries(listOf(order)).single(),
        order.subtotal,
        order.gst,
        items.findByOrderIdOrderById(order.id!!).map {
            OrderLine(
                it.productId, it.name, it.packSize, it.bundlePrice, it.peti, it.bundle,
                bundles(it.peti, it.bundle) * PCS_PER_BUNDLE, it.lineTotal,
            )
        },
        events.findByOrderIdOrderById(order.id!!).map { OrderStep(it.status, it.at) },
    )
}
