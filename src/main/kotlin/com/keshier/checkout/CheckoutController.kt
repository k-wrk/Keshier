package com.keshier.checkout

import com.keshier.catalog.BillingInterval
import com.keshier.catalog.BillingModel
import com.keshier.catalog.CatalogRepository
import com.keshier.common.BadRequestException
import com.keshier.common.NotFoundException
import com.keshier.customers.CustomerRepository
import com.keshier.customers.CustomerService
import com.keshier.providers.Capability
import com.keshier.providers.CheckoutRequest
import com.keshier.providers.ProviderRegistry
import com.keshier.security.ProductAccessGuard
import jakarta.validation.Valid
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import org.springframework.stereotype.Service
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

data class CreateCheckoutSessionRequest(
    @field:NotBlank
    val planKey: String,
    @field:NotBlank
    val interval: String,
    @field:NotBlank
    val currency: String,
    @field:Min(1)
    val quantity: Int = 1,
    @field:NotBlank
    val successUrl: String,
    @field:NotBlank
    val cancelUrl: String,
    val provider: String? = null,
)

data class CheckoutSessionResponse(
    val url: String,
)

@Service
class CheckoutService(
    private val catalogRepository: CatalogRepository,
    private val customerService: CustomerService,
    private val customerRepository: CustomerRepository,
    private val providerRegistry: ProviderRegistry,
) {

    fun createCheckoutSession(
        productId: UUID,
        customerId: String,
        request: CreateCheckoutSessionRequest,
    ): CheckoutSessionResponse {
        val customer = customerService.getById(customerId)

        val plan = catalogRepository.findPlanByProductAndKey(productId, request.planKey)
            ?: throw NotFoundException("plan_not_found", "Active plan not found: ${request.planKey}")

        val interval = runCatching { BillingInterval.fromDb(request.interval.lowercase()) }
            .getOrElse { throw BadRequestException("invalid_interval", "Invalid interval: ${request.interval}") }

        val candidatePrices = catalogRepository.findActivePricesForPlans(
            planIds = listOf(plan.id),
            currency = request.currency,
            interval = interval,
            provider = request.provider,
        )

        val price = candidatePrices.firstOrNull()
            ?: throw NotFoundException(
                "plan_price_not_found",
                "No active price for plan '${plan.key}' (${request.currency}/${request.interval}" +
                    (request.provider?.let { "/$it" } ?: "") + ")",
            )

        val account = catalogRepository.findProviderAccountById(price.providerAccountId)
            ?: throw IllegalStateException("ProviderAccount not found: ${price.providerAccountId}")

        val provider = providerRegistry.get(account.provider)
        if (Capability.HOSTED_CHECKOUT !in provider.capabilities) {
            throw BadRequestException(
                "capability_not_supported",
                "Provider '${provider.key}' does not support hosted checkout",
            )
        }
        if ((plan.billingModel == BillingModel.PER_SEAT || request.quantity > 1) &&
            Capability.SEATS !in provider.capabilities
        ) {
            throw BadRequestException(
                "capability_not_supported",
                "Provider '${provider.key}' does not support per-seat billing",
            )
        }

        val providerCustomerId = customerRepository.findProviderRef(customer.id, account.id)?.providerCustomerId
            ?: run {
                val created = provider.ensureCustomer(account, customer)
                customerRepository.saveProviderRef(customer.id, account.id, created.providerCustomerId)
                created.providerCustomerId
            }

        val link = provider.createCheckout(
            account = account,
            request = CheckoutRequest(
                customerId = customer.id,
                providerCustomerId = providerCustomerId,
                providerPriceId = price.providerPriceId,
                quantity = if (plan.billingModel == BillingModel.PER_SEAT) request.quantity else 1,
                successUrl = request.successUrl,
                cancelUrl = request.cancelUrl,
                metadata = mapOf(
                    "keshier_plan_key" to plan.key,
                    "keshier_product_id" to productId.toString(),
                ),
            ),
        )

        return CheckoutSessionResponse(url = link.url)
    }
}

@RestController
@RequestMapping("/v1/products/{product}/customers/{customerId}/checkout-sessions")
class CheckoutController(
    private val checkoutService: CheckoutService,
    private val accessGuard: ProductAccessGuard,
) {

    @PostMapping
    fun createCheckoutSession(
        @PathVariable product: String,
        @PathVariable customerId: String,
        @Valid @RequestBody request: CreateCheckoutSessionRequest,
    ): CheckoutSessionResponse {
        val client = accessGuard.requireProductAccess(product)
        return checkoutService.createCheckoutSession(client.productId, customerId, request)
    }
}
