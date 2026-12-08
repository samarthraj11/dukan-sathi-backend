package com.dukaansaathi.admin

import com.dukaansaathi.catalogue.Product
import com.dukaansaathi.catalogue.ProductRepository
import com.dukaansaathi.catalogue.Stock
import com.dukaansaathi.distributor.DistributorRepository
import org.springframework.boot.ApplicationArguments
import org.springframework.boot.ApplicationRunner
import org.springframework.context.annotation.Profile
import org.springframework.stereotype.Component

/** Local test data (profile "dev" only). Prices are placeholders, like in the app. */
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
        fun item(code: String, name: String, size: String, price: Int, left: Int? = null, offer: String? = null) =
            Product(id, code, name, size, price, if (left == null) Stock.IN else Stock.LOW, left, offer)
        products.saveAll(
            listOf(
                item("marie70", "Dream Marie", "70 g", 120),
                item("marie35", "Dream Marie", "35 g", 60, offer = "10+1 free"),
                item("crackers", "Hamara Crackers", "33 g", 60),
                item("butter", "Butter Gold Plus", "31 g", 60),
                item("milki", "Milki Bite", "36 g", 60, left = 4),
                item("orange", "Orange Cream", "29 g", 60),
                item("elaichi", "Elaichi Cream", "29 g", 60),
                item("choco", "Choco Cream", "29 g", 60),
                item("mango", "Mango Cream", "31 g", 60),
                item("strawberry", "Strawberry Cream", "29 g", 60),
                item("bnw", "Black & White", "31 g", 60),
                item("chococake", "Choco Cake", "30 g", 120),
                item("fruitcake", "Fruit Cake", "32 g", 120, left = 3),
            ),
        )
    }

    private companion object {
        const val PHONE = "9000000001"
    }
}
