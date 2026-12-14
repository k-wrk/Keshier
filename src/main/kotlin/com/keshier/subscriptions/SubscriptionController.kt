package com.keshier.subscriptions

import com.keshier.catalog.BillingModel
import com.keshier.catalog.CatalogRepository
import com.keshier.common.BadRequestException
import com.keshier.common.NotFoundException
import com.keshier.customers.CustomerService
import com.keshier.providers.Capability
import com.keshier.providers.ProviderRegistry
import com.keshier.providers.SubscriptionStatus
import com.keshier.security.ProductAccessGuard
import jakarta.validation.Valid
import org.springframework.stereotype.Service
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@Service
class SubscriptionService(
    private val subscriptionRepository: SubscriptionRepository,
    private val subscriptionSyncService: SubscriptionSyncService,
    private val catalogRepository: CatalogRepository,
    private val customerService: CustomerService,
    private val providerRegistry: ProviderRegistry,
) {

    fun list(productId: UUID, customerId: String, status: String?): List<SubscriptionWithPlan> {
        customerService.getById(customerId)
        val parsedStatus = status?.let {
            runCatching { SubscriptionStatus.fromDb(it.lowercase()) }
                .getOrElse { throw BadRequestException("invalid_status", "Invalid status: $status") }
        }
        return subscriptionRepository.findWithPlanByProductAndCustomer(productId, customerId, parsedStatus)
    }

    fun cancel(productId: UUID, customerId: String, subscriptionId: UUID, atPeriodEnd: Boolean): SubscriptionWithPlan {
        val item = loadOwnedSubscription(productId, customerId, subscriptionId)
        val account = catalogRepository.findProviderAccountById(item.subscription.providerAccountId)
            ?: throw IllegalStateException("ProviderAccount not found: ${item.subscription.providerAccountId}")
        val provider = providerRegistry.get(account.provider)

        provider.cancelSubscription(account, item.subscription.providerRef, atPeriodEnd)
        val snapshot = provider.fetchSubscription(account, item.subscription.providerRef)
        subscriptionSyncService.syncSnapshot(account, snapshot)

        return loadOwnedSubscription(productId, customerId, subscriptionId)
    }

    fun resume(productId: UUID, customerId: String, subscriptionId: UUID): SubscriptionWithPlan {
        val item = loadOwnedSubscription(productId, customerId, subscriptionId)
        val account = catalogRepository.findProviderAccountById(item.subscription.providerAccountId)
            ?: throw IllegalStateException("ProviderAccount not found: ${item.subscription.providerAccountId}")
        val provider = providerRegistry.get(account.provider)

        provider.resumeSubscription(account, item.subscription.providerRef)
        val snapshot = provider.fetchSubscription(account, item.subscription.providerRef)
        subscriptionSyncService.syncSnapshot(account, snapshot)

        return loadOwnedSubscription(productId, customerId, subscriptionId)
    }

    fun updateQuantity(
        productId: UUID,
        customerId: String,
        subscriptionId: UUID,
        quantity: Int,
    ): SubscriptionWithPlan {
        val item = loadOwnedSubscription(productId, customerId, subscriptionId)
        if (item.billingModel != BillingModel.PER_SEAT) {
            throw BadRequestException(
                "not_per_seat_plan",
                "Quantity can only be updated on per_seat plans (plan '${item.planKey}' is '${item.billingModel.dbValue}')",
            )
        }
        val account = catalogRepository.findProviderAccountById(item.subscription.providerAccountId)
            ?: throw IllegalStateException("ProviderAccount not found: ${item.subscription.providerAccountId}")
        val provider = providerRegistry.get(account.provider)
        if (Capability.SEATS !in provider.capabilities) {
            throw BadRequestException(
                "capability_not_supported",
                "Provider '${provider.key}' does not support updating seats",
            )
        }

        provider.updateQuantity(account, item.subscription.providerRef, quantity)
        val snapshot = provider.fetchSubscription(account, item.subscription.providerRef)
        subscriptionSyncService.syncSnapshot(account, snapshot)

        return loadOwnedSubscription(productId, customerId, subscriptionId)
    }

    private fun loadOwnedSubscription(
        productId: UUID,
        customerId: String,
        subscriptionId: UUID,
    ): SubscriptionWithPlan =
        subscriptionRepository.findWithPlanById(subscriptionId, productId, customerId)
            ?: throw NotFoundException("subscription_not_found", "Subscription not found: $subscriptionId")
}

@RestController
@RequestMapping("/v1/products/{product}/customers/{customerId}")
class SubscriptionController(
    private val subscriptionService: SubscriptionService,
    private val entitlementService: EntitlementService,
    private val customerService: CustomerService,
    private val accessGuard: ProductAccessGuard,
) {

    @GetMapping("/subscriptions")
    fun listSubscriptions(
        @PathVariable product: String,
        @PathVariable customerId: String,
        @RequestParam(required = false) status: String?,
    ): SubscriptionsResponse {
        val client = accessGuard.requireProductAccess(product)
        val subs = subscriptionService.list(client.productId, customerId, status)
        return SubscriptionsResponse(subscriptions = subs.map { SubscriptionDto.from(it) })
    }

    @PostMapping("/subscriptions/{id}/cancel")
    fun cancelSubscription(
        @PathVariable product: String,
        @PathVariable customerId: String,
        @PathVariable id: UUID,
        @RequestBody(required = false) request: CancelSubscriptionRequest?,
    ): SubscriptionDto {
        val client = accessGuard.requireProductAccess(product)
        val atPeriodEnd = request?.atPeriodEnd ?: true
        return SubscriptionDto.from(subscriptionService.cancel(client.productId, customerId, id, atPeriodEnd))
    }

    @PostMapping("/subscriptions/{id}/resume")
    fun resumeSubscription(
        @PathVariable product: String,
        @PathVariable customerId: String,
        @PathVariable id: UUID,
    ): SubscriptionDto {
        val client = accessGuard.requireProductAccess(product)
        return SubscriptionDto.from(subscriptionService.resume(client.productId, customerId, id))
    }

    @PatchMapping("/subscriptions/{id}")
    fun updateSubscription(
        @PathVariable product: String,
        @PathVariable customerId: String,
        @PathVariable id: UUID,
        @Valid @RequestBody request: UpdateSubscriptionRequest,
    ): SubscriptionDto {
        val client = accessGuard.requireProductAccess(product)
        return SubscriptionDto.from(
            subscriptionService.updateQuantity(client.productId, customerId, id, request.quantity)
        )
    }

    @GetMapping("/entitlements")
    fun getEntitlements(
        @PathVariable product: String,
        @PathVariable customerId: String,
    ): EntitlementsResponse {
        val client = accessGuard.requireProductAccess(product)
        customerService.getById(customerId)
        return entitlementService.getEntitlements(client.productId, customerId)
    }
}
