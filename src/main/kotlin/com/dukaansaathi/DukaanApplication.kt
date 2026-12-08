package com.dukaansaathi

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration

// Login is our own phone + PIN, so Spring's generated default user is switched off.
@SpringBootApplication(exclude = [UserDetailsServiceAutoConfiguration::class])
class DukaanApplication

fun main(args: Array<String>) {
    runApplication<DukaanApplication>(*args)
}
