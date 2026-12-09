package com.dukaansaathi.auth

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
import java.time.Instant

enum class Role { SHOP, DISTRIBUTOR }

@Entity
@Table(name = "users")
class User(
    var phone: String,
    var pinHash: String,
    @Enumerated(EnumType.STRING) var role: Role,
    var shopName: String? = null,
    var distributorId: Long? = null,
    var failedAttempts: Int = 0,
    var lockedUntil: Instant? = null,
    var joinFailedAttempts: Int = 0,
    var joinLockedUntil: Instant? = null,
    var resetCodeHash: String? = null,
    var resetExpiresAt: Instant? = null,
    var resetFailedAttempts: Int = 0,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) var id: Long? = null,
)

@Entity
@Table(name = "sessions")
class Session(
    @Id var tokenHash: String,
    var userId: Long,
    var expiresAt: Instant,
)

interface UserRepository : JpaRepository<User, Long> {
    fun existsByPhone(phone: String): Boolean
    fun findByPhone(phone: String): User?

    /** Locks the row so parallel wrong-PIN guesses are all counted. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.phone = :phone")
    fun lockByPhone(phone: String): User?

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :id")
    fun lockById(id: Long): User?
}

interface SessionRepository : JpaRepository<Session, String> {
    fun deleteByUserId(userId: Long)
}
