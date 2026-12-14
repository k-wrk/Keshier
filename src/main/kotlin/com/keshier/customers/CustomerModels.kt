package com.keshier.customers

import jakarta.validation.constraints.Email
import jakarta.validation.constraints.NotBlank
import java.time.Instant
import java.util.UUID

data class Customer(
    val id: String,
    val email: String,
    val name: String?,
    val taxId: String?,
    val country: String?,
    val createdAt: Instant,
    val updatedAt: Instant,
)

data class CustomerProviderRef(
    val customerId: String,
    val providerAccountId: UUID,
    val providerCustomerId: String,
)

data class CreateCustomerRequest(
    @field:NotBlank
    @field:Email
    val email: String,
    val name: String? = null,
    val taxId: String? = null,
    val country: String? = null,
)

data class UpdateCustomerRequest(
    @field:Email
    val email: String? = null,
    val name: String? = null,
    val taxId: String? = null,
    val country: String? = null,
)

data class CustomerResponse(
    val id: String,
    val email: String,
    val name: String?,
    val taxId: String?,
    val country: String?,
    val createdAt: Instant,
    val updatedAt: Instant,
) {
    companion object {
        fun from(c: Customer) = CustomerResponse(
            id = c.id,
            email = c.email,
            name = c.name,
            taxId = c.taxId,
            country = c.country,
            createdAt = c.createdAt,
            updatedAt = c.updatedAt,
        )
    }
}
