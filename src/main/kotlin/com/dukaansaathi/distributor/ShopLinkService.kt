package com.dukaansaathi.distributor

import com.dukaansaathi.auth.LOCK_FOR
import com.dukaansaathi.auth.MAX_PIN_ATTEMPTS
import com.dukaansaathi.auth.UserRepository
import com.dukaansaathi.common.ApiException
import com.dukaansaathi.common.notFound
import org.springframework.data.repository.findByIdOrNull
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant

data class MyDistributor(val id: Long, val name: String, val phone: String, val status: LinkStatus)
data class FoundDistributor(val id: Long, val name: String, val phoneEnding: String, val added: Boolean)
data class LinkedShop(val shopId: Long, val shopName: String?, val phone: String, val status: LinkStatus)

private const val MIN_SEARCH = 2

@Service
class ShopLinkService(
    private val distributors: DistributorRepository,
    private val links: ShopLinkRepository,
    private val users: UserRepository,
) {
    @Transactional(readOnly = true)
    fun mine(shopId: Long): List<MyDistributor> {
        val found = links.findByShopIdOrderById(shopId)
        val byId = distributors.findAllById(found.map { it.distributorId }).associateBy { it.id!! }
        return found.map { byId.getValue(it.distributorId).forShop(it.status) }
    }

    @Transactional(readOnly = true)
    fun search(shopId: Long, name: String): List<FoundDistributor> {
        val query = name.trim()
        if (query.length < MIN_SEARCH) return emptyList()
        val added = links.findByShopIdOrderById(shopId).filter { it.status == LinkStatus.ACTIVE }.map { it.distributorId }.toSet()
        return distributors.findTop20ByNameContainingIgnoreCaseOrderByName(query)
            .map { FoundDistributor(it.id!!, it.name, it.phone.takeLast(4), it.id in added) }
    }

    // A wrong PIN must still save the attempt count, so ApiException does not roll back.
    @Transactional(noRollbackFor = [ApiException::class])
    fun join(shopId: Long, distributorId: Long, pin: String): MyDistributor {
        val shop = users.lockById(shopId) ?: throw notFound("User")
        val distributor = distributors.findByIdOrNull(distributorId) ?: throw notFound("Distributor")
        val link = links.findByShopIdAndDistributorId(shopId, distributorId)
        if (link?.status == LinkStatus.REJECTED) {
            throw ApiException(HttpStatus.FORBIDDEN, "blocked", "This distributor has stopped orders from your shop")
        }
        if (link?.status == LinkStatus.ACTIVE) return distributor.forShop(LinkStatus.ACTIVE)

        val now = Instant.now()
        if (shop.joinLockedUntil?.isAfter(now) == true) {
            throw ApiException(HttpStatus.TOO_MANY_REQUESTS, "locked", "Too many wrong PINs. Try again in 15 minutes.")
        }
        if (distributor.joinPin != pin) {
            shop.joinFailedAttempts += 1
            if (shop.joinFailedAttempts >= MAX_PIN_ATTEMPTS) {
                shop.joinFailedAttempts = 0
                shop.joinLockedUntil = now.plus(LOCK_FOR)
            }
            throw ApiException(HttpStatus.FORBIDDEN, "wrong_join_pin", "Wrong PIN. Ask your distributor.")
        }
        shop.joinFailedAttempts = 0
        if (link == null) links.save(ShopLink(shopId, distributorId, LinkStatus.ACTIVE)) else link.status = LinkStatus.ACTIVE
        return distributor.forShop(LinkStatus.ACTIVE)
    }

    fun joinPin(distributorId: Long): String =
        distributors.findByIdOrNull(distributorId)?.joinPin ?: throw notFound("Distributor")

    fun requireActive(shopId: Long, distributorId: Long) {
        if (links.findByShopIdAndDistributorId(shopId, distributorId)?.status != LinkStatus.ACTIVE) {
            throw ApiException(HttpStatus.FORBIDDEN, "not_approved", "Add this distributor with their PIN first")
        }
    }

    @Transactional(readOnly = true)
    fun shops(distributorId: Long, status: LinkStatus): List<LinkedShop> {
        val found = links.findByDistributorIdAndStatusOrderById(distributorId, status)
        val byId = users.findAllById(found.map { it.shopId }).associateBy { it.id!! }
        return found.map {
            val shop = byId.getValue(it.shopId)
            LinkedShop(it.shopId, shop.shopName, shop.phone, it.status)
        }
    }

    @Transactional
    fun decide(distributorId: Long, shopId: Long, status: LinkStatus) {
        val link = links.findByShopIdAndDistributorId(shopId, distributorId) ?: throw notFound("Shop")
        link.status = status
    }

    private fun Distributor.forShop(status: LinkStatus) = MyDistributor(id!!, name, phone, status)
}
