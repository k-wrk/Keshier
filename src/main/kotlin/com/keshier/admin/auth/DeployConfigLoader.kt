package com.keshier.admin.auth

import com.keshier.common.KeshierProperties
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import tools.jackson.databind.ObjectMapper
import java.nio.file.Files
import java.nio.file.Path

data class DeployJsonConfig(
    val dashboard: DeployDashboardSection? = null,
    val superadmin: DeploySuperadminSection? = null,
)

data class DeployDashboardSection(
    val enabled: Boolean? = null,
    val sessionTtlMinutes: Long? = null,
)

data class DeploySuperadminSection(
    val email: String? = null,
    val password: String? = null,
)

data class ResolvedDashboardConfig(
    val enabled: Boolean,
    val sessionTtlMinutes: Long,
    val superadminEmail: String?,
    val superadminPassword: String?,
    val source: String,
) {
    val isConfigured: Boolean
        get() = enabled && !superadminEmail.isNullOrBlank() && !superadminPassword.isNullOrBlank()
}

@Component
class DeployConfigLoader(
    private val props: KeshierProperties,
    private val objectMapper: ObjectMapper,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    val config: ResolvedDashboardConfig by lazy { load() }

    private fun load(): ResolvedDashboardConfig {
        val deployPathRaw = props.deployConfig?.trim()?.takeIf { it.isNotEmpty() }
        val jsonConfig: DeployJsonConfig? = if (deployPathRaw != null) {
            val cleanPath = deployPathRaw.removePrefix("file:")
            val path = Path.of(cleanPath)
            if (!Files.exists(path)) {
                throw IllegalStateException("KESHIER_DEPLOY_CONFIG file not found: $cleanPath")
            }
            val content = Files.readString(path)
            log.info("Loaded Keshier deploy configuration from {}", cleanPath)
            objectMapper.readValue(content, DeployJsonConfig::class.java)
        } else {
            null
        }

        val email = jsonConfig?.superadmin?.email?.trim()?.takeIf { it.isNotEmpty() }
            ?: props.dashboard.superadminEmail?.trim()?.takeIf { it.isNotEmpty() }

        val rawPassword = jsonConfig?.superadmin?.password?.trim()?.takeIf { it.isNotEmpty() }
            ?: props.dashboard.superadminPassword?.trim()?.takeIf { it.isNotEmpty() }
        val password = rawPassword?.let { resolveSecretValue(it) }

        val sessionTtlMinutes = (jsonConfig?.dashboard?.sessionTtlMinutes
            ?: props.dashboard.sessionTtlMinutes)
            .coerceIn(5L, 43_200L) // 5 minutes .. 30 days

        val explicitEnabled = jsonConfig?.dashboard?.enabled ?: props.dashboard.enabled
        val enabled = explicitEnabled ?: (!email.isNullOrBlank() && !password.isNullOrBlank())

        val source = when {
            jsonConfig != null -> "deploy-json"
            !email.isNullOrBlank() || !password.isNullOrBlank() -> "env"
            else -> "none"
        }

        return ResolvedDashboardConfig(
            enabled = enabled,
            sessionTtlMinutes = sessionTtlMinutes,
            superadminEmail = email?.lowercase(),
            superadminPassword = password,
            source = source,
        )
    }

    private fun resolveSecretValue(raw: String): String? =
        if (raw.startsWith("file:")) {
            val path = Path.of(raw.removePrefix("file:"))
            if (!Files.exists(path)) {
                throw IllegalStateException("Superadmin password secret file not found: $path")
            }
            Files.readString(path).trim().takeIf { it.isNotEmpty() }
        } else {
            raw
        }
}
