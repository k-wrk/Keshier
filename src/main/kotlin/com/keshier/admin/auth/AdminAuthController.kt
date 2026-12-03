package com.keshier.admin.auth

import com.keshier.common.KeshierProperties
import com.keshier.security.AdminAuthenticationToken
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import jakarta.validation.Valid
import jakarta.validation.constraints.Email
import jakarta.validation.constraints.NotBlank
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseCookie
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import java.time.Duration
import java.time.Instant

data class AdminLoginRequest(
    @field:NotBlank
    @field:Email
    val email: String,
    @field:NotBlank
    val password: String,
)

data class AdminLoginResponse(
    val email: String,
    val role: String,
    val expiresAt: Instant,
)

data class AdminStatusResponse(
    val dashboardEnabled: Boolean,
)

data class AdminMeResponse(
    val email: String,
    val role: String,
    val authMethod: String,
)

@RestController
@RequestMapping("/v1/admin/auth")
class AdminAuthController(
    private val adminAuthService: AdminAuthService,
    private val props: KeshierProperties,
) {

    @GetMapping("/status")
    fun status(): AdminStatusResponse =
        AdminStatusResponse(dashboardEnabled = adminAuthService.isDashboardEnabled())

    @PostMapping("/login")
    fun login(
        @Valid @RequestBody request: AdminLoginRequest,
        httpRequest: HttpServletRequest,
        httpResponse: HttpServletResponse,
    ): AdminLoginResponse {
        val result = adminAuthService.login(
            email = request.email,
            password = request.password,
            userAgent = httpRequest.getHeader("User-Agent"),
            ipAddress = extractClientIp(httpRequest),
        )

        val cookie = ResponseCookie.from(AdminAuthService.SESSION_COOKIE_NAME, result.rawToken)
            .httpOnly(true)
            .secure(isSecureCookie(httpRequest))
            .sameSite("Lax")
            .path("/")
            .maxAge(Duration.ofSeconds(result.ttlSeconds))
            .build()
        httpResponse.addHeader(HttpHeaders.SET_COOKIE, cookie.toString())

        return AdminLoginResponse(
            email = result.email,
            role = result.role,
            expiresAt = result.expiresAt,
        )
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun logout(
        httpRequest: HttpServletRequest,
        httpResponse: HttpServletResponse,
    ) {
        val rawToken = httpRequest.cookies
            ?.firstOrNull { it.name == AdminAuthService.SESSION_COOKIE_NAME }
            ?.value
        adminAuthService.logout(rawToken)

        val clearCookie = ResponseCookie.from(AdminAuthService.SESSION_COOKIE_NAME, "")
            .httpOnly(true)
            .secure(isSecureCookie(httpRequest))
            .sameSite("Lax")
            .path("/")
            .maxAge(Duration.ZERO)
            .build()
        httpResponse.addHeader(HttpHeaders.SET_COOKIE, clearCookie.toString())
    }

    @GetMapping("/me")
    fun me(): AdminMeResponse {
        val auth = SecurityContextHolder.getContext().authentication as AdminAuthenticationToken
        return AdminMeResponse(
            email = auth.email,
            role = auth.role,
            authMethod = auth.authMethod,
        )
    }

    private fun isSecureCookie(request: HttpServletRequest): Boolean =
        props.publicBaseUrl.startsWith("https://", ignoreCase = true) || request.isSecure

    private fun extractClientIp(request: HttpServletRequest): String? =
        request.getHeader("X-Forwarded-For")?.split(",")?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
            ?: request.remoteAddr
}
