package com.dukaansaathi.catalogue

import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.springframework.data.jpa.repository.JpaRepository

enum class Stock { IN, LOW, OUT }

/** [code] is a stable key such as "marie35" that the app uses to pick the pack drawing. */
@Entity
@Table(name = "products")
class Product(
    var distributorId: Long,
    var code: String,
    var name: String,
    var packSize: String,
    var bundlePrice: Int,
    @Enumerated(EnumType.STRING) var stock: Stock = Stock.IN,
    var stockLeft: Int? = null,
    var offer: String? = null,
    var active: Boolean = true,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) var id: Long? = null,
)

interface ProductRepository : JpaRepository<Product, Long> {
    fun findByDistributorIdOrderById(distributorId: Long): List<Product>
    fun findByDistributorIdAndActiveTrueOrderById(distributorId: Long): List<Product>
    fun existsByDistributorIdAndCode(distributorId: Long, code: String): Boolean
}
