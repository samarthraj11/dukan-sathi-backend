package com.dukaansaathi.distributor

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.LockModeType
import jakarta.persistence.Table
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query

@Entity
@Table(name = "distributors")
class Distributor(
    var name: String,
    var phone: String,
    var nextOrderNumber: Int = 1001,
    // Filled by the database; change it there to give out a new PIN.
    @Column(insertable = false, updatable = false) var joinPin: String? = null,
    var telegramChatId: Long? = null,
    var telegramLinkCode: String? = null,
    // Added to every new shop automatically.
    var autoAdd: Boolean = false,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) var id: Long? = null,
)

enum class LinkStatus { PENDING, ACTIVE, REJECTED }

/** A shop's relationship with one distributor. The shop can order only while ACTIVE. */
@Entity
@Table(name = "shop_distributors")
class ShopLink(
    var shopId: Long,
    var distributorId: Long,
    @Enumerated(EnumType.STRING) var status: LinkStatus,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) var id: Long? = null,
)

interface DistributorRepository : JpaRepository<Distributor, Long> {
    fun findByPhone(phone: String): Distributor?
    fun findByAutoAddTrue(): List<Distributor>
    fun findByTelegramLinkCode(code: String): Distributor?
    fun findFirstByTelegramChatId(chatId: Long): Distributor?
    fun findTop200ByNameContainingIgnoreCaseOrderByName(name: String): List<Distributor>

    /** Locks the distributor so two orders can never get the same number. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from Distributor d where d.id = :id")
    fun lock(id: Long): Distributor?
}

interface ShopLinkRepository : JpaRepository<ShopLink, Long> {
    fun findByShopIdOrderById(shopId: Long): List<ShopLink>
    fun findByShopIdAndDistributorId(shopId: Long, distributorId: Long): ShopLink?
    fun findByDistributorIdAndStatusOrderById(distributorId: Long, status: LinkStatus): List<ShopLink>
}
