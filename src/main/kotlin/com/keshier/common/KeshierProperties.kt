package com.keshier.common

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties(prefix = "keshier")
data class KeshierProperties(
    val publicBaseUrl: String = "http://localhost:8080",
    val secretsPrefix: String = "KESHIER_SECRET_",
    val adminApiKey: String? = null,
    val deployConfig: String? = null,
    val dashboard: DashboardProperties = DashboardProperties(),
    val worker: WorkerProperties = WorkerProperties(),
    val reconcile: ReconcileProperties = ReconcileProperties(),
    val retention: RetentionProperties = RetentionProperties(),
    val idempotency: IdempotencyProperties = IdempotencyProperties(),
) {
    data class DashboardProperties(
        val enabled: Boolean? = null,
        val sessionTtlMinutes: Long = 480,
        val superadminEmail: String? = null,
        val superadminPassword: String? = null,
    )

    data class WorkerProperties(
        val enabled: Boolean = true,
        val pollDelayMs: Long = 2000,
        val batchSize: Int = 20,
        val maxAttempts: Int = 10,
    )

    data class ReconcileProperties(
        val enabled: Boolean = true,
        val cron: String = "0 0 4 * * *",
    )

    data class RetentionProperties(
        val enabled: Boolean = true,
        val webhookPayloadDays: Int = 60,
        val cron: String = "0 30 3 * * *",
    )

    data class IdempotencyProperties(
        val ttlHours: Long = 24,
    )
}
