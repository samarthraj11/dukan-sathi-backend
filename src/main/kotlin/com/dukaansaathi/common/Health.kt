package com.dukaansaathi.common

import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController

data class Health(val status: String)

/** For an uptime monitor to call. It touches the database too, which keeps a free Supabase project from pausing. */
@RestController
class HealthController(private val jdbc: JdbcTemplate) {
    @GetMapping("/api/health")
    fun health(): Health {
        jdbc.queryForObject("select 1", Int::class.java)
        return Health("ok")
    }
}
