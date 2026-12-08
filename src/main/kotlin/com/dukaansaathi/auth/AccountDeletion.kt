package com.dukaansaathi.auth

import com.dukaansaathi.common.ApiException
import com.dukaansaathi.common.notFound
import com.dukaansaathi.order.OrderService
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class AccountDeletion(
    private val auth: AuthService,
    private val users: UserRepository,
    private val orders: OrderService,
) {
    /**
     * Removes the shop's number, name, PIN, logins and distributor links. Past orders stay in the
     * distributor's books with no shop attached; open ones are cancelled.
     */
    @Transactional(noRollbackFor = [ApiException::class])
    fun delete(userId: Long, pin: String) {
        val user = users.lockByPhone(auth.user(userId).phone) ?: throw notFound("User")
        if (user.role != Role.SHOP) {
            throw ApiException(HttpStatus.FORBIDDEN, "not_allowed", "Contact us to close a distributor account")
        }
        auth.checkPin(user, pin)
        orders.cancelOpenOrders(userId)
        users.delete(user)
    }
}
