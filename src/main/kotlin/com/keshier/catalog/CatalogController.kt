package com.keshier.catalog

import com.keshier.common.BadRequestException
import com.keshier.security.ProductAccessGuard
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

data class PlansResponse(val plans: List<PlanDto>)

data class PlanDto(
    val key: String,
    val name: String,
    val segment: String,
    val billingModel: String,
    val features: PlanFeatures,
    val prices: List<PlanPriceDto>,
)

data class PlanPriceDto(
    val id: UUID,
    val currency: String,
    val interval: String,
    val intervalCount: Int,
    val amountMinor: Long,
    val provider: String,
)

@RestController
@RequestMapping("/v1/products/{product}/plans")
class CatalogController(
    private val catalogRepository: CatalogRepository,
    private val accessGuard: ProductAccessGuard,
) {

    @GetMapping
    fun listPlans(
        @PathVariable product: String,
        @RequestParam(required = false) segment: String?,
        @RequestParam(required = false) currency: String?,
        @RequestParam(required = false) interval: String?,
    ): PlansResponse {
        val client = accessGuard.requireProductAccess(product)

        val parsedSegment = segment?.let {
            runCatching { Segment.valueOf(it.uppercase()) }
                .getOrElse { throw BadRequestException("invalid_segment", "Invalid segment: $segment") }
        }
        val parsedInterval = interval?.let {
            runCatching { BillingInterval.fromDb(it.lowercase()) }
                .getOrElse { throw BadRequestException("invalid_interval", "Invalid interval: $interval") }
        }

        val plans = catalogRepository.findActivePlansByProduct(client.productId, parsedSegment)
        val pricesByPlan = catalogRepository
            .findActivePricesForPlans(plans.map { it.id }, currency, parsedInterval)
            .groupBy { it.planId }

        val dtos = plans.mapNotNull { plan ->
            val prices = pricesByPlan[plan.id].orEmpty()
            if ((currency != null || parsedInterval != null) && prices.isEmpty()) {
                null
            } else {
                PlanDto(
                    key = plan.key,
                    name = plan.name,
                    segment = plan.segment.name,
                    billingModel = plan.billingModel.dbValue,
                    features = plan.features,
                    prices = prices.map { p ->
                        PlanPriceDto(
                            id = p.id,
                            currency = p.currency,
                            interval = p.interval.dbValue,
                            intervalCount = p.intervalCount,
                            amountMinor = p.amountMinor,
                            provider = p.provider,
                        )
                    },
                )
            }
        }

        return PlansResponse(plans = dtos)
    }
}
