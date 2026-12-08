package com.dukaansaathi.distributor

import com.dukaansaathi.auth.UserRepository
import com.dukaansaathi.common.ApiException
import com.dukaansaathi.common.notFound
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

data class MyDistributor(val id: Long, val name: String, val phone: String, val status: LinkStatus)
data class LinkedShop(val shopId: Long, val shopName: String?, val phone: String, val status: LinkStatus)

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

    /** Asking again after a rejection reopens the request; asking twice changes nothing. */
    @Transactional
    fun request(shopId: Long, distributorPhone: String): MyDistributor {
        val distributor = distributors.findByPhone(distributorPhone)
            ?: throw ApiException(HttpStatus.NOT_FOUND, "no_distributor", "No distributor uses this number yet")
        val link = links.findByShopIdAndDistributorId(shopId, distributor.id!!)
            ?: links.save(ShopLink(shopId, distributor.id!!, LinkStatus.PENDING))
        if (link.status == LinkStatus.REJECTED) link.status = LinkStatus.PENDING
        return distributor.forShop(link.status)
    }

    fun requireActive(shopId: Long, distributorId: Long) {
        if (links.findByShopIdAndDistributorId(shopId, distributorId)?.status != LinkStatus.ACTIVE) {
            throw ApiException(HttpStatus.FORBIDDEN, "not_approved", "This distributor has not approved you yet")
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
