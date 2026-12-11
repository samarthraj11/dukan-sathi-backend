package com.dukaansaathi.telegram

import com.dukaansaathi.order.OrderStatus

/** The line at the end of an order message that shows where the order stands. */
const val STATUS_MARK = "Status: "

/** The buttons a distributor sees under an order, and what they are called. */
object OrderButtons {
    fun label(status: OrderStatus) = when (status) {
        OrderStatus.PLACED -> "Placed"
        OrderStatus.CONFIRMED -> "Confirmed"
        OrderStatus.PACKED -> "Packed"
        OrderStatus.ON_THE_WAY -> "On the way"
        OrderStatus.DELIVERED -> "Delivered"
        OrderStatus.REJECTED -> "Rejected"
        OrderStatus.CANCELLED -> "Cancelled by the shop"
    }

    private fun buttonName(status: OrderStatus) = when (status) {
        OrderStatus.CONFIRMED -> "Confirm"
        OrderStatus.REJECTED -> "Reject"
        else -> label(status)
    }

    /** Only the steps that make sense next; a finished order has none. */
    fun after(orderId: Long, status: OrderStatus): List<List<TelegramButton>> {
        val next = when (status) {
            OrderStatus.PLACED -> listOf(OrderStatus.CONFIRMED, OrderStatus.REJECTED)
            OrderStatus.CONFIRMED -> listOf(OrderStatus.PACKED, OrderStatus.REJECTED)
            OrderStatus.PACKED -> listOf(OrderStatus.ON_THE_WAY)
            OrderStatus.ON_THE_WAY -> listOf(OrderStatus.DELIVERED)
            else -> emptyList()
        }
        return if (next.isEmpty()) emptyList() else listOf(next.map { TelegramButton(buttonName(it), "o:$orderId:${it.name}") })
    }
}
