package com.keshier.admin

import com.keshier.catalog.BillingInterval
import com.keshier.catalog.BillingModel
import com.keshier.catalog.CatalogRepository
import com.keshier.catalog.PlanFeatures
import com.keshier.catalog.Segment
import com.keshier.common.BadRequestException
import com.keshier.common.NotFoundException
import com.keshier.providers.ProviderRegistry
import com.keshier.security.ApiKeyHasher
import jakarta.validation.Valid
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Pattern
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import java.security.SecureRandom
import java.time.Instant
import java.util.UUID

data class CreateProviderAccountRequest(
    @field:NotBlank
    val provider: String,
    @field:NotBlank
    val key: String,
    @field:NotBlank
    val displayName: String,
    val country: String? = null,
    @field:NotBlank
    val secretRef: String,
)

data class ProviderAccountResponse(
    val id: UUID,
    val provider: String,
    val key: String,
    val displayName: String,
    val country: String?,
    val secretRef: String,
    val active: Boolean,
)

data class SupportedProviderResponse(
    val key: String,
    val capabilities: List<String>,
)

data class SupportedProvidersResponse(val providers: List<SupportedProviderResponse>)

data class ProviderAccountsResponse(val providerAccounts: List<ProviderAccountResponse>)

data class CreateProductRequest(
    @field:NotBlank
    @field:Pattern(regexp = "^[a-z0-9][a-z0-9_-]*$", message = "must be lowercase alphanumeric with hyphens or underscores")
    val key: String,
    @field:NotBlank
    val name: String,
)

data class ProductResponse(
    val id: UUID,
    val key: String,
    val name: String,
    val active: Boolean,
    val createdAt: Instant,
)

data class ProductsResponse(val products: List<ProductResponse>)

data class CreateApiClientRequest(
    @field:NotBlank
    val name: String,
)

data class CreatedApiClientResponse(
    val id: UUID,
    val productKey: String,
    val name: String,
    val keyPrefix: String,
    val apiKey: String,
    val active: Boolean,
    val createdAt: Instant,
)

data class ApiClientSummaryResponse(
    val id: UUID,
    val productKey: String,
    val name: String,
    val keyPrefix: String,
    val active: Boolean,
    val createdAt: Instant,
)

data class ApiClientsResponse(val apiClients: List<ApiClientSummaryResponse>)

data class CreatePlanRequest(
    @field:NotBlank
    val key: String,
    @field:NotBlank
    val name: String,
    @field:NotBlank
    val segment: String,
    @field:NotBlank
    val billingModel: String,
    val groupKey: String? = null,
    val features: PlanFeatures = PlanFeatures(),
    @field:Min(0)
    val pastDueGraceDays: Int = 0,
)

data class AdminPlanResponse(
    val id: UUID,
    val productKey: String,
    val key: String,
    val name: String,
    val segment: String,
    val billingModel: String,
    val groupKey: String?,
    val features: PlanFeatures,
    val pastDueGraceDays: Int,
    val active: Boolean,
)

data class AdminPlansResponse(val plans: List<AdminPlanResponse>)

data class CreatePlanPriceRequest(
    @field:NotBlank
    val provider: String,
    @field:NotBlank
    val providerAccountKey: String,
    @field:NotBlank
    val providerPriceId: String,
    @field:NotBlank
    @field:Pattern(regexp = "^[A-Za-z]{3}$", message = "must be a 3-letter ISO-4217 currency code")
    val currency: String,
    @field:NotBlank
    val interval: String,
    @field:Min(1)
    val intervalCount: Int = 1,
    @field:Min(0)
    val amountMinor: Long,
)

data class AdminPlanPriceResponse(
    val id: UUID,
    val planKey: String,
    val provider: String,
    val providerAccountId: UUID,
    val providerPriceId: String,
    val currency: String,
    val interval: String,
    val intervalCount: Int,
    val amountMinor: Long,
    val active: Boolean,
)

data class AdminPlanPricesResponse(val prices: List<AdminPlanPriceResponse>)

@RestController
@RequestMapping("/v1/admin")
class AdminController(
    private val adminRepository: AdminRepository,
    private val catalogRepository: CatalogRepository,
    private val providerRegistry: ProviderRegistry,
) {
    private val secureRandom = SecureRandom()
    private val allowedProviders = setOf("stripe", "paypal", "pagseguro")

    @GetMapping("/providers")
    fun listSupportedProviders(): SupportedProvidersResponse =
        SupportedProvidersResponse(
            providers = providerRegistry.listAll().map {
                SupportedProviderResponse(
                    key = it.key,
                    capabilities = it.capabilities.map { cap -> cap.name }.sorted(),
                )
            }
        )

    @PostMapping("/provider-accounts")
    @ResponseStatus(HttpStatus.CREATED)
    fun createProviderAccount(
        @Valid @RequestBody request: CreateProviderAccountRequest,
    ): ProviderAccountResponse {
        val normalizedProvider = request.provider.lowercase()
        if (normalizedProvider !in allowedProviders) {
            throw BadRequestException(
                "invalid_provider",
                "Invalid provider '${request.provider}'. Allowed: ${allowedProviders.joinToString(", ")}",
            )
        }
        val created = adminRepository.createProviderAccount(
            provider = normalizedProvider,
            key = request.key.trim(),
            displayName = request.displayName.trim(),
            country = request.country?.trim()?.takeIf { it.isNotEmpty() },
            secretRef = request.secretRef.trim(),
        )
        return ProviderAccountResponse(
            id = created.id,
            provider = created.provider,
            key = created.key,
            displayName = created.displayName,
            country = created.country,
            secretRef = created.secretRef,
            active = created.active,
        )
    }

    @GetMapping("/provider-accounts")
    fun listProviderAccounts(): ProviderAccountsResponse =
        ProviderAccountsResponse(
            providerAccounts = adminRepository.listProviderAccounts().map {
                ProviderAccountResponse(
                    id = it.id,
                    provider = it.provider,
                    key = it.key,
                    displayName = it.displayName,
                    country = it.country,
                    secretRef = it.secretRef,
                    active = it.active,
                )
            }
        )

    @PostMapping("/products")
    @ResponseStatus(HttpStatus.CREATED)
    fun createProduct(@Valid @RequestBody request: CreateProductRequest): ProductResponse {
        val created = adminRepository.createProduct(request.key.trim(), request.name.trim())
        return ProductResponse(
            id = created.id,
            key = created.key,
            name = created.name,
            active = created.active,
            createdAt = created.createdAt,
        )
    }

    @GetMapping("/products")
    fun listProducts(): ProductsResponse =
        ProductsResponse(
            products = adminRepository.listProducts().map {
                ProductResponse(
                    id = it.id,
                    key = it.key,
                    name = it.name,
                    active = it.active,
                    createdAt = it.createdAt,
                )
            }
        )

    @PostMapping("/products/{productKey}/api-clients")
    @ResponseStatus(HttpStatus.CREATED)
    fun createApiClient(
        @PathVariable productKey: String,
        @Valid @RequestBody request: CreateApiClientRequest,
    ): CreatedApiClientResponse {
        val product = requireProduct(productKey)
        val rawKey = generateApiKey()
        val keyPrefix = rawKey.take(12)
        val keyHash = ApiKeyHasher.sha256Hex(rawKey)
        val created = adminRepository.createApiClient(product.id, request.name.trim(), keyPrefix, keyHash)
        return CreatedApiClientResponse(
            id = created.id,
            productKey = product.key,
            name = created.name,
            keyPrefix = created.keyPrefix,
            apiKey = rawKey,
            active = created.active,
            createdAt = created.createdAt,
        )
    }

    @GetMapping("/products/{productKey}/api-clients")
    fun listApiClients(@PathVariable productKey: String): ApiClientsResponse {
        val product = requireProduct(productKey)
        return ApiClientsResponse(
            apiClients = adminRepository.listApiClients(product.id).map {
                ApiClientSummaryResponse(
                    id = it.id,
                    productKey = product.key,
                    name = it.name,
                    keyPrefix = it.keyPrefix,
                    active = it.active,
                    createdAt = it.createdAt,
                )
            }
        )
    }

    @DeleteMapping("/products/{productKey}/api-clients/{clientId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun revokeApiClient(
        @PathVariable productKey: String,
        @PathVariable clientId: UUID,
    ) {
        val product = requireProduct(productKey)
        val revoked = adminRepository.revokeApiClient(product.id, clientId)
        if (!revoked) {
            throw NotFoundException("api_client_not_found", "Active API client not found: $clientId")
        }
    }

    @PostMapping("/products/{productKey}/plans")
    @ResponseStatus(HttpStatus.CREATED)
    fun createPlan(
        @PathVariable productKey: String,
        @Valid @RequestBody request: CreatePlanRequest,
    ): AdminPlanResponse {
        val product = requireProduct(productKey)
        val segment = runCatching { Segment.valueOf(request.segment.uppercase()) }
            .getOrElse { throw BadRequestException("invalid_segment", "Invalid segment: ${request.segment}") }
        val billingModel = runCatching { BillingModel.fromDb(request.billingModel.lowercase()) }
            .getOrElse {
                throw BadRequestException("invalid_billing_model", "Invalid billingModel: ${request.billingModel}")
            }

        val created = adminRepository.createPlan(
            productId = product.id,
            key = request.key.trim(),
            name = request.name.trim(),
            segment = segment,
            billingModel = billingModel,
            groupKey = request.groupKey?.trim()?.takeIf { it.isNotEmpty() },
            features = request.features,
            pastDueGraceDays = request.pastDueGraceDays,
        )
        return AdminPlanResponse(
            id = created.id,
            productKey = product.key,
            key = created.key,
            name = created.name,
            segment = created.segment.name,
            billingModel = created.billingModel.dbValue,
            groupKey = created.groupKey,
            features = created.features,
            pastDueGraceDays = created.pastDueGraceDays,
            active = created.active,
        )
    }

    @GetMapping("/products/{productKey}/plans")
    fun listPlans(
        @PathVariable productKey: String,
        @RequestParam(defaultValue = "false") includeInactive: Boolean,
    ): AdminPlansResponse {
        val product = requireProduct(productKey)
        return AdminPlansResponse(
            plans = adminRepository.listPlansByProduct(product.id, includeInactive).map {
                AdminPlanResponse(
                    id = it.id,
                    productKey = product.key,
                    key = it.key,
                    name = it.name,
                    segment = it.segment.name,
                    billingModel = it.billingModel.dbValue,
                    groupKey = it.groupKey,
                    features = it.features,
                    pastDueGraceDays = it.pastDueGraceDays,
                    active = it.active,
                )
            }
        )
    }

    @GetMapping("/products/{productKey}/plans/{planKey}/prices")
    fun listPlanPrices(
        @PathVariable productKey: String,
        @PathVariable planKey: String,
    ): AdminPlanPricesResponse {
        val product = requireProduct(productKey)
        val plan = adminRepository.findPlanByProductAndKey(product.id, planKey)
            ?: throw NotFoundException("plan_not_found", "Plan not found: $planKey")
        return AdminPlanPricesResponse(
            prices = adminRepository.listPlanPrices(plan.id).map {
                AdminPlanPriceResponse(
                    id = it.id,
                    planKey = plan.key,
                    provider = it.provider,
                    providerAccountId = it.providerAccountId,
                    providerPriceId = it.providerPriceId,
                    currency = it.currency,
                    interval = it.interval.dbValue,
                    intervalCount = it.intervalCount,
                    amountMinor = it.amountMinor,
                    active = it.active,
                )
            }
        )
    }

    @PostMapping("/products/{productKey}/plans/{planKey}/prices")
    @ResponseStatus(HttpStatus.CREATED)
    fun createPlanPrice(
        @PathVariable productKey: String,
        @PathVariable planKey: String,
        @Valid @RequestBody request: CreatePlanPriceRequest,
    ): AdminPlanPriceResponse {
        val product = requireProduct(productKey)
        val plan = catalogRepository.findPlanByProductAndKey(product.id, planKey)
            ?: throw NotFoundException("plan_not_found", "Active plan not found: $planKey")

        val interval = runCatching { BillingInterval.fromDb(request.interval.lowercase()) }
            .getOrElse { throw BadRequestException("invalid_interval", "Invalid interval: ${request.interval}") }

        val providerAccount = catalogRepository.findActiveProviderAccount(
            provider = request.provider.lowercase(),
            key = request.providerAccountKey.trim(),
        ) ?: throw NotFoundException(
            "provider_account_not_found",
            "Active provider account not found: ${request.provider}/${request.providerAccountKey}",
        )

        val created = adminRepository.createPlanPrice(
            planId = plan.id,
            providerAccount = providerAccount,
            providerPriceId = request.providerPriceId.trim(),
            currency = request.currency.uppercase(),
            interval = interval,
            intervalCount = request.intervalCount,
            amountMinor = request.amountMinor,
        )
        return AdminPlanPriceResponse(
            id = created.id,
            planKey = plan.key,
            provider = created.provider,
            providerAccountId = created.providerAccountId,
            providerPriceId = created.providerPriceId,
            currency = created.currency,
            interval = created.interval.dbValue,
            intervalCount = created.intervalCount,
            amountMinor = created.amountMinor,
            active = created.active,
        )
    }

    @PatchMapping("/provider-accounts/{id}")
    fun updateProviderAccount(
        @PathVariable id: UUID,
        @Valid @RequestBody request: UpdateProviderAccountRequest,
    ): ProviderAccountResponse {
        val updated = adminRepository.updateProviderAccount(
            id = id,
            displayName = request.displayName?.trim()?.takeIf { it.isNotEmpty() },
            country = request.country?.trim()?.takeIf { it.isNotEmpty() },
            secretRef = request.secretRef?.trim()?.takeIf { it.isNotEmpty() },
            active = request.active,
        ) ?: throw NotFoundException("provider_account_not_found", "Provider account not found: $id")
        return ProviderAccountResponse(
            id = updated.id,
            provider = updated.provider,
            key = updated.key,
            displayName = updated.displayName,
            country = updated.country,
            secretRef = updated.secretRef,
            active = updated.active,
        )
    }

    @PatchMapping("/products/{productKey}")
    fun updateProduct(
        @PathVariable productKey: String,
        @Valid @RequestBody request: UpdateProductRequest,
    ): ProductResponse {
        val updated = adminRepository.updateProduct(
            key = productKey,
            name = request.name?.trim()?.takeIf { it.isNotEmpty() },
            active = request.active,
        ) ?: throw NotFoundException("product_not_found", "Product not found: $productKey")
        return ProductResponse(
            id = updated.id,
            key = updated.key,
            name = updated.name,
            active = updated.active,
            createdAt = updated.createdAt,
        )
    }

    @PatchMapping("/products/{productKey}/plans/{planKey}")
    fun updatePlan(
        @PathVariable productKey: String,
        @PathVariable planKey: String,
        @Valid @RequestBody request: UpdatePlanRequest,
    ): AdminPlanResponse {
        val product = requireProduct(productKey)
        val updated = adminRepository.updatePlan(
            productId = product.id,
            planKey = planKey,
            name = request.name?.trim()?.takeIf { it.isNotEmpty() },
            features = request.features,
            pastDueGraceDays = request.pastDueGraceDays,
            active = request.active,
        ) ?: throw NotFoundException("plan_not_found", "Plan not found: $planKey")
        return AdminPlanResponse(
            id = updated.id,
            productKey = product.key,
            key = updated.key,
            name = updated.name,
            segment = updated.segment.name,
            billingModel = updated.billingModel.dbValue,
            groupKey = updated.groupKey,
            features = updated.features,
            pastDueGraceDays = updated.pastDueGraceDays,
            active = updated.active,
        )
    }

    @PatchMapping("/products/{productKey}/plans/{planKey}/prices/{priceId}")
    fun updatePlanPrice(
        @PathVariable productKey: String,
        @PathVariable planKey: String,
        @PathVariable priceId: UUID,
        @Valid @RequestBody request: UpdatePlanPriceRequest,
    ): AdminPlanPriceResponse {
        val product = requireProduct(productKey)
        val plan = adminRepository.findPlanByProductAndKey(product.id, planKey)
            ?: throw NotFoundException("plan_not_found", "Plan not found: $planKey")

        val providerPriceId = request.providerPriceId?.let { raw ->
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) {
                throw BadRequestException("invalid_provider_price_id", "providerPriceId must not be blank")
            }
            trimmed
        }

        val interval = request.interval?.let { raw ->
            runCatching { BillingInterval.fromDb(raw.lowercase()) }
                .getOrElse { throw BadRequestException("invalid_interval", "Invalid interval: $raw") }
        }

        val updated = adminRepository.updatePlanPrice(
            planId = plan.id,
            priceId = priceId,
            providerPriceId = providerPriceId,
            currency = request.currency?.uppercase(),
            interval = interval,
            intervalCount = request.intervalCount,
            amountMinor = request.amountMinor,
            active = request.active,
        ) ?: throw NotFoundException("plan_price_not_found", "Plan price not found: $priceId")
        return AdminPlanPriceResponse(
            id = updated.id,
            planKey = plan.key,
            provider = updated.provider,
            providerAccountId = updated.providerAccountId,
            providerPriceId = updated.providerPriceId,
            currency = updated.currency,
            interval = updated.interval.dbValue,
            intervalCount = updated.intervalCount,
            amountMinor = updated.amountMinor,
            active = updated.active,
        )
    }

    @DeleteMapping("/products/{productKey}/plans/{planKey}/prices/{priceId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun deletePlanPrice(
        @PathVariable productKey: String,
        @PathVariable planKey: String,
        @PathVariable priceId: UUID,
    ) {
        val product = requireProduct(productKey)
        val plan = adminRepository.findPlanByProductAndKey(product.id, planKey)
            ?: throw NotFoundException("plan_not_found", "Plan not found: $planKey")
        val deleted = adminRepository.deletePlanPrice(plan.id, priceId)
        if (!deleted) {
            throw NotFoundException("plan_price_not_found", "Plan price not found: $priceId")
        }
    }

    private fun requireProduct(productKey: String) =
        adminRepository.findProductByKey(productKey)
            ?: throw NotFoundException("product_not_found", "Product not found: $productKey")

    private fun generateApiKey(): String {
        val bytes = ByteArray(24)
        secureRandom.nextBytes(bytes)
        return "ksh_" + bytes.joinToString("") { "%02x".format(it) }
    }
}

data class UpdateProviderAccountRequest(
    val displayName: String? = null,
    val country: String? = null,
    val secretRef: String? = null,
    val active: Boolean? = null,
)

data class UpdateProductRequest(
    val name: String? = null,
    val active: Boolean? = null,
)

data class UpdatePlanRequest(
    val name: String? = null,
    val features: PlanFeatures? = null,
    @field:Min(0)
    val pastDueGraceDays: Int? = null,
    val active: Boolean? = null,
)

data class UpdatePlanPriceRequest(
    val providerPriceId: String? = null,
    @field:Pattern(regexp = "^[A-Za-z]{3}$", message = "must be a 3-letter ISO-4217 currency code")
    val currency: String? = null,
    val interval: String? = null,
    @field:Min(1)
    val intervalCount: Int? = null,
    @field:Min(0)
    val amountMinor: Long? = null,
    val active: Boolean? = null,
)
