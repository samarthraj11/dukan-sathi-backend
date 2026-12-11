package com.dukaansaathi.auth

import com.dukaansaathi.common.ErrorBody
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.annotation.web.invoke
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter
import org.springframework.web.filter.OncePerRequestFilter
import tools.jackson.databind.ObjectMapper

/** Who is calling. Controllers receive it with @AuthenticationPrincipal. */
data class CurrentUser(val id: Long, val role: Role, val distributorId: Long?)

fun HttpServletRequest.bearerToken(): String? =
    getHeader(HttpHeaders.AUTHORIZATION)?.takeIf { it.startsWith("Bearer ") }?.removePrefix("Bearer ")

// Not a bean, so it runs only inside the security chain.
private class TokenFilter(private val auth: AuthService) : OncePerRequestFilter() {
    override fun doFilterInternal(request: HttpServletRequest, response: HttpServletResponse, chain: FilterChain) {
        request.bearerToken()?.let(auth::userFor)?.let { user ->
            SecurityContextHolder.getContext().authentication = UsernamePasswordAuthenticationToken(
                CurrentUser(user.id!!, user.role, user.distributorId),
                null,
                listOf(SimpleGrantedAuthority("ROLE_${user.role}")),
            )
        }
        chain.doFilter(request, response)
    }
}

@Configuration
class SecurityConfig(private val json: ObjectMapper) {
    @Bean
    fun passwordEncoder(): PasswordEncoder = BCryptPasswordEncoder()

    @Bean
    fun filterChain(http: HttpSecurity, auth: AuthService): SecurityFilterChain {
        http {
            // Bearer tokens only, no cookies, so CSRF does not apply.
            csrf { disable() }
            sessionManagement { sessionCreationPolicy = SessionCreationPolicy.STATELESS }
            authorizeHttpRequests {
                authorize("/api/health", permitAll)
                authorize("/api/telegram/webhook", permitAll) // guarded by Telegram's secret header
                authorize("/privacy", permitAll)
                authorize("/delete-account", permitAll)
                authorize("/api/auth/status", permitAll)
                authorize("/api/auth/register", permitAll)
                authorize("/api/auth/login", permitAll)
                authorize("/api/auth/reset-pin", permitAll)
                authorize("/api/admin/**", permitAll) // guarded by X-Admin-Key in the controller
                authorize("/error", permitAll)
                authorize("/api/distributor/**", hasRole(Role.DISTRIBUTOR.name))
                authorize("/api/distributors/**", hasRole(Role.SHOP.name))
                authorize("/api/orders/**", hasRole(Role.SHOP.name))
                authorize(anyRequest, authenticated)
            }
            exceptionHandling {
                authenticationEntryPoint = org.springframework.security.web.AuthenticationEntryPoint { _, response, _ ->
                    write(response, 401, ErrorBody("signed_out", "Please log in again"))
                }
                accessDeniedHandler = org.springframework.security.web.access.AccessDeniedHandler { _, response, _ ->
                    write(response, 403, ErrorBody("not_allowed", "This account cannot do that"))
                }
            }
            addFilterBefore<UsernamePasswordAuthenticationFilter>(TokenFilter(auth))
        }
        return http.build()
    }

    private fun write(response: HttpServletResponse, status: Int, body: ErrorBody) {
        response.status = status
        response.contentType = MediaType.APPLICATION_JSON_VALUE
        response.writer.write(json.writeValueAsString(body))
    }
}
