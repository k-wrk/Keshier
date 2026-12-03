package com.keshier.admin.auth

import com.keshier.common.ForbiddenException
import com.keshier.common.TooManyRequestsException
import com.keshier.common.UnauthorizedException
import com.keshier.security.ApiKeyHasher
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Service
import java.security.SecureRandom
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.concurrent.ConcurrentHashMap

data class LoginResult(
    val rawToken: String,
    val email: String,
    val role: String,
    val expiresAt: Instant,
    val ttlSeconds: Long,
)

@Service
class AdminAuthService(
    private val deployConfigLoader: DeployConfigLoader,
    private val adminAuthRepository: AdminAuthRepository,
    private val passwordEncoder: PasswordEncoder,
) {
    private val secureRandom = SecureRandom()
    private val dummyHash: String by lazy { passwordEncoder.encode("keshier-dummy-timing-guard")!! }
    private val failedAttempts = ConcurrentHashMap<String, MutableList<Instant>>()

    companion object {
        const val SESSION_COOKIE_NAME = "keshier_admin_session"
        const val CSRF_HEADER_NAME = "X-Requested-With"
        const val CSRF_HEADER_VALUE = "KeshierDashboard"
        private const val MAX_FAILED_ATTEMPTS = 10
        private const val WINDOW_MINUTES = 5L
    }

    fun isDashboardEnabled(): Boolean = deployConfigLoader.config.isConfigured

    fun login(
        email: String,
        password: String,
        userAgent: String?,
        ipAddress: String?,
    ): LoginResult {
        val cfg = deployConfigLoader.config
        if (!cfg.isConfigured) {
            throw ForbiddenException("dashboard_disabled", "Admin dashboard login is disabled")
        }

        val normalizedEmail = email.trim().lowercase()
        val rateLimitKey = "${ipAddress ?: "unknown"}:$normalizedEmail"
        checkRateLimit(rateLimitKey)

        val user = adminAuthRepository.findUserByEmail(normalizedEmail)
        val valid = if (user != null && user.active) {
            passwordEncoder.matches(password, user.passwordHash)
        } else {
            passwordEncoder.matches(password, dummyHash)
            false
        }

        if (!valid || user == null) {
            recordFailure(rateLimitKey)
            throw UnauthorizedException("invalid_credentials", "Invalid email or password")
        }

        failedAttempts.remove(rateLimitKey)

        val rawToken = generateSessionToken()
        val tokenHash = ApiKeyHasher.sha256Hex(rawToken)
        val ttlSeconds = cfg.sessionTtlMinutes * 60L
        val expiresAt = Instant.now().plus(ttlSeconds, ChronoUnit.SECONDS)

        adminAuthRepository.createSession(
            adminUserId = user.id,
            tokenHash = tokenHash,
            expiresAt = expiresAt,
            userAgent = userAgent,
            ipAddress = ipAddress,
        )

        return LoginResult(
            rawToken = rawToken,
            email = user.email,
            role = user.role,
            expiresAt = expiresAt,
            ttlSeconds = ttlSeconds,
        )
    }

    fun authenticateSession(rawToken: String): AuthenticatedAdmin? {
        if (rawToken.isBlank()) return null
        val tokenHash = ApiKeyHasher.sha256Hex(rawToken)
        val admin = adminAuthRepository.findValidSessionByTokenHash(tokenHash) ?: return null
        adminAuthRepository.touchSession(tokenHash)
        return admin
    }

    fun logout(rawToken: String?) {
        if (rawToken.isNullOrBlank()) return
        val tokenHash = ApiKeyHasher.sha256Hex(rawToken)
        adminAuthRepository.deleteSessionByTokenHash(tokenHash)
    }

    @Scheduled(cron = "0 15 * * * *")
    fun purgeExpiredSessions() {
        adminAuthRepository.deleteExpiredSessions()
    }

    private fun generateSessionToken(): String {
        val bytes = ByteArray(32)
        secureRandom.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun checkRateLimit(key: String) {
        val cutoff = Instant.now().minus(WINDOW_MINUTES, ChronoUnit.MINUTES)
        val attempts = failedAttempts[key] ?: return
        synchronized(attempts) {
            attempts.removeIf { it.isBefore(cutoff) }
            if (attempts.size >= MAX_FAILED_ATTEMPTS) {
                throw TooManyRequestsException(
                    "too_many_login_attempts",
                    "Too many failed login attempts. Please try again in a few minutes.",
                )
            }
        }
    }

    private fun recordFailure(key: String) {
        val now = Instant.now()
        val cutoff = now.minus(WINDOW_MINUTES, ChronoUnit.MINUTES)
        val attempts = failedAttempts.computeIfAbsent(key) { mutableListOf() }
        synchronized(attempts) {
            attempts.removeIf { it.isBefore(cutoff) }
            attempts.add(now)
        }
    }
}
