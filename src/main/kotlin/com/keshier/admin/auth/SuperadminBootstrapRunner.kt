package com.keshier.admin.auth

import org.slf4j.LoggerFactory
import org.springframework.boot.ApplicationArguments
import org.springframework.boot.ApplicationRunner
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Component

@Configuration
class PasswordEncoderConfig {
    @Bean
    fun passwordEncoder(): PasswordEncoder = BCryptPasswordEncoder()
}

@Component
class SuperadminBootstrapRunner(
    private val deployConfigLoader: DeployConfigLoader,
    private val adminAuthRepository: AdminAuthRepository,
    private val passwordEncoder: PasswordEncoder,
) : ApplicationRunner {

    private val log = LoggerFactory.getLogger(javaClass)

    override fun run(args: ApplicationArguments) {
        val cfg = deployConfigLoader.config
        if (!cfg.isConfigured) {
            log.info("Keshier Admin Dashboard login is disabled (no superadmin configured or dashboard.enabled=false)")
            return
        }

        val email = cfg.superadminEmail!!
        val rawOrHashedPassword = cfg.superadminPassword!!
        val isPreHashed = isBcryptHash(rawOrHashedPassword)

        val existing = adminAuthRepository.findUserByEmail(email)
        val passwordUnchanged = when {
            existing == null -> false
            isPreHashed -> existing.passwordHash == rawOrHashedPassword
            else -> passwordEncoder.matches(rawOrHashedPassword, existing.passwordHash)
        }

        if (existing != null && passwordUnchanged && existing.active && existing.role == "SUPERADMIN") {
            log.info("Keshier Superadmin '{}' already up to date (source={})", email, cfg.source)
            return
        }

        val finalHash = if (isPreHashed) rawOrHashedPassword else passwordEncoder.encode(rawOrHashedPassword)!!
        val saved = adminAuthRepository.upsertSuperadmin(email, finalHash)

        if (existing != null && !passwordUnchanged) {
            adminAuthRepository.deleteAllSessionsForUser(saved.id)
            log.info(
                "Updated Keshier Superadmin '{}' password from {} and invalidated previous sessions",
                email,
                cfg.source,
            )
        } else {
            log.info("Bootstrapped Keshier Superadmin '{}' (source={})", email, cfg.source)
        }
    }

    private fun isBcryptHash(value: String): Boolean =
        (value.startsWith("\$2a\$") || value.startsWith("\$2b\$") || value.startsWith("\$2y\$")) && value.length >= 59
}
