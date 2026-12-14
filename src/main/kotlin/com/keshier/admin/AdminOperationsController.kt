package com.keshier.admin

import com.keshier.common.BadRequestException
import com.keshier.common.NotFoundException
import com.keshier.reconcile.ReconcileReport
import com.keshier.reconcile.ReconcileService
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

data class AdminCustomersResponse(
    val customers: List<AdminCustomerSummary>,
    val total: Long,
    val limit: Int,
    val offset: Int,
)

data class AdminSubscriptionsResponse(
    val subscriptions: List<AdminSubscriptionItem>,
    val total: Long,
    val limit: Int,
    val offset: Int,
)

data class AdminWebhooksResponse(
    val webhooks: List<AdminWebhookSummary>,
    val total: Long,
    val limit: Int,
    val offset: Int,
)

data class RetryWebhookResponse(
    val id: Long,
    val status: String,
)

@RestController
@RequestMapping("/v1/admin")
class AdminOperationsController(
    private val operationsRepository: AdminOperationsRepository,
    private val reconcileService: ReconcileService,
) {

    @GetMapping("/overview")
    fun overview(): AdminOverviewResponse = operationsRepository.getOverview()

    @GetMapping("/customers")
    fun listCustomers(
        @RequestParam(required = false) q: String?,
        @RequestParam(defaultValue = "25") limit: Int,
        @RequestParam(defaultValue = "0") offset: Int,
    ): AdminCustomersResponse {
        val safeLimit = limit.coerceIn(1, 100)
        val safeOffset = offset.coerceAtLeast(0)
        val page = operationsRepository.listCustomers(q, safeLimit, safeOffset)
        return AdminCustomersResponse(
            customers = page.items,
            total = page.total,
            limit = page.limit,
            offset = page.offset,
        )
    }

    @GetMapping("/customers/{customerId}")
    fun getCustomer(@PathVariable customerId: String): AdminCustomerDetailResponse =
        operationsRepository.getCustomerDetail(customerId)
            ?: throw NotFoundException("customer_not_found", "Customer not found: $customerId")

    @GetMapping("/subscriptions")
    fun listSubscriptions(
        @RequestParam(required = false) productKey: String?,
        @RequestParam(required = false) status: String?,
        @RequestParam(required = false) customerId: String?,
        @RequestParam(defaultValue = "25") limit: Int,
        @RequestParam(defaultValue = "0") offset: Int,
    ): AdminSubscriptionsResponse {
        val safeLimit = limit.coerceIn(1, 100)
        val safeOffset = offset.coerceAtLeast(0)
        val page = operationsRepository.listSubscriptions(productKey, status, customerId, safeLimit, safeOffset)
        return AdminSubscriptionsResponse(
            subscriptions = page.items,
            total = page.total,
            limit = page.limit,
            offset = page.offset,
        )
    }

    @GetMapping("/webhooks")
    fun listWebhooks(
        @RequestParam(required = false) status: String?,
        @RequestParam(required = false) providerAccountId: UUID?,
        @RequestParam(defaultValue = "25") limit: Int,
        @RequestParam(defaultValue = "0") offset: Int,
    ): AdminWebhooksResponse {
        val safeLimit = limit.coerceIn(1, 100)
        val safeOffset = offset.coerceAtLeast(0)
        val page = operationsRepository.listWebhooks(status, providerAccountId, safeLimit, safeOffset)
        return AdminWebhooksResponse(
            webhooks = page.items,
            total = page.total,
            limit = page.limit,
            offset = page.offset,
        )
    }

    @GetMapping("/webhooks/{id}")
    fun getWebhook(@PathVariable id: Long): AdminWebhookDetailResponse =
        operationsRepository.getWebhookDetail(id)
            ?: throw NotFoundException("webhook_not_found", "Webhook event not found: $id")

    @PostMapping("/webhooks/{id}/retry")
    fun retryWebhook(@PathVariable id: Long): RetryWebhookResponse {
        val existing = operationsRepository.getWebhookDetail(id)
            ?: throw NotFoundException("webhook_not_found", "Webhook event not found: $id")
        if (existing.status !in setOf("failed", "ignored")) {
            throw BadRequestException(
                "webhook_not_retryable",
                "Only failed or ignored webhook events can be retried (current status: ${existing.status})",
            )
        }
        operationsRepository.retryWebhook(id)
        return RetryWebhookResponse(id = id, status = "received")
    }

    @PostMapping("/reconcile")
    fun triggerReconcile(): ReconcileReport = reconcileService.reconcileAll()
}
