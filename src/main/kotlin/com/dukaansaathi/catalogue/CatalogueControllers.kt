package com.dukaansaathi.catalogue

import com.dukaansaathi.auth.CurrentUser
import com.dukaansaathi.common.conflict
import com.dukaansaathi.common.notFound
import com.dukaansaathi.distributor.ShopLinkService
import jakarta.validation.Valid
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import org.springframework.data.repository.findByIdOrNull
import org.springframework.http.HttpStatus
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

data class ProductResponse(
    val id: Long,
    val code: String,
    val name: String,
    val size: String,
    val bundlePrice: Int,
    val stock: Stock,
    val left: Int?,
    val offer: String?,
    val active: Boolean,
)

data class ProductRequest(
    @field:NotBlank @field:Size(max = 40) val code: String,
    @field:NotBlank @field:Size(max = 80) val name: String,
    @field:NotBlank @field:Size(max = 20) val size: String,
    @field:Min(1) @field:Max(100_000) val bundlePrice: Int,
    val stock: Stock = Stock.IN,
    @field:Min(0) val left: Int? = null,
    @field:Size(max = 60) val offer: String? = null,
    val active: Boolean = true,
)

private fun Product.toResponse() =
    ProductResponse(id!!, code, name, packSize, bundlePrice, stock, stockLeft, offer, active)

@RestController
class CatalogueController(private val products: ProductRepository, private val links: ShopLinkService) {
    @GetMapping("/api/distributors/{distributorId}/products")
    fun forShop(@AuthenticationPrincipal caller: CurrentUser, @PathVariable distributorId: Long): List<ProductResponse> {
        links.requireActive(caller.id, distributorId)
        return products.findByDistributorIdAndActiveTrueOrderById(distributorId).map { it.toResponse() }
    }

    @GetMapping("/api/distributor/products")
    fun own(@AuthenticationPrincipal caller: CurrentUser) =
        products.findByDistributorIdOrderById(caller.distributorId!!).map { it.toResponse() }

    @PostMapping("/api/distributor/products")
    @ResponseStatus(HttpStatus.CREATED)
    fun add(@AuthenticationPrincipal caller: CurrentUser, @Valid @RequestBody body: ProductRequest): ProductResponse {
        val distributorId = caller.distributorId!!
        if (products.existsByDistributorIdAndCode(distributorId, body.code)) {
            throw conflict("duplicate_code", "A product with this code already exists")
        }
        val product = Product(distributorId, body.code, body.name, body.size, body.bundlePrice)
        return products.save(product.apply(body)).toResponse()
    }

    /** Changes price, stock or offer without a new app release. The code never changes. */
    @PutMapping("/api/distributor/products/{id}")
    @Transactional
    fun update(
        @AuthenticationPrincipal caller: CurrentUser,
        @PathVariable id: Long,
        @Valid @RequestBody body: ProductRequest,
    ): ProductResponse {
        val product = products.findByIdOrNull(id)?.takeIf { it.distributorId == caller.distributorId }
            ?: throw notFound("Product")
        return product.apply(body).toResponse()
    }

    private fun Product.apply(body: ProductRequest) = also {
        name = body.name
        packSize = body.size
        bundlePrice = body.bundlePrice
        stock = body.stock
        stockLeft = body.left
        offer = body.offer
        active = body.active
    }
}
