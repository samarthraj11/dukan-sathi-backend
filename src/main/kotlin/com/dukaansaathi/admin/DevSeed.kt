package com.dukaansaathi.admin

import com.dukaansaathi.catalogue.Product
import com.dukaansaathi.catalogue.ProductRepository
import com.dukaansaathi.catalogue.Stock
import com.dukaansaathi.distributor.DistributorRepository
import org.springframework.boot.ApplicationArguments
import org.springframework.boot.ApplicationRunner
import org.springframework.context.annotation.Profile
import org.springframework.stereotype.Component

/** Local test data (profile "dev" only). */
@Component
@Profile("dev")
class DevSeed(
    private val onboarding: OnboardingService,
    private val distributors: DistributorRepository,
    private val products: ProductRepository,
) : ApplicationRunner {
    override fun run(args: ApplicationArguments) {
        if (distributors.findByPhone(PHONE) != null) return
        val id = onboarding.onboard("Vaishnavi Entp", PHONE, "123456")
        fun item(code: String, name: String, size: String, left: Int? = null, offer: String? = null) =
            Product(id, code, name, size, if (left == null) Stock.IN else Stock.LOW, left, offer)
        products.saveAll(
            listOf(
                item("marie70", "Dream Marie", "70 g"),
                item("marie35", "Dream Marie", "35 g", offer = "10+1 free"),
                item("crackers", "Hamara Crackers", "33 g"),
                item("butter", "Butter Gold Plus", "31 g"),
                item("milki", "Milki Bite", "36 g", left = 4),
                item("orange", "Orange Cream", "29 g"),
                item("elaichi", "Elaichi Cream", "29 g"),
                item("choco", "Choco Cream", "29 g"),
                item("mango", "Mango Cream", "31 g"),
                item("strawberry", "Strawberry Cream", "29 g"),
                item("bnw", "Black & White", "31 g"),
                item("chococake", "Choco Cake", "30 g"),
                item("fruitcake", "Fruit Cake", "32 g", left = 3),
            ),
        )
    }

    private companion object {
        const val PHONE = "9000000001"
    }
}
