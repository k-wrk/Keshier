package com.keshier.common

import org.springframework.core.env.Environment
import org.springframework.stereotype.Component
import java.nio.file.Files
import java.nio.file.Path

/**
 * Resolves provider secrets referenced by `provider_account.secret_ref` from environment
 * variables (or mounted files via `file:/path`), keeping credentials out of Git and the DB.
 *
 * Example: for `secretRef = "STRIPE_MAIN"` and `suffix = "API_KEY"`, looks up
 * `KESHIER_SECRET_STRIPE_MAIN_API_KEY`.
 */
interface SecretResolver {
    fun resolve(secretRef: String, suffix: String): String
}

@Component
class EnvSecretResolver(
    private val env: Environment,
    private val props: KeshierProperties,
) : SecretResolver {

    override fun resolve(secretRef: String, suffix: String): String {
        val normalizedRef = secretRef.uppercase().replace(Regex("[^A-Z0-9]+"), "_")
        val envKey = "${props.secretsPrefix}${normalizedRef}_${suffix.uppercase()}"
        val raw = env.getProperty(envKey)
            ?: System.getenv(envKey)
            ?: throw IllegalStateException("Missing required secret: $envKey")

        return if (raw.startsWith("file:")) {
            Files.readString(Path.of(raw.removePrefix("file:"))).trim()
        } else {
            raw.trim()
        }
    }
}
