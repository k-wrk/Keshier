package com.keshier.customers

import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.util.UUID

@Repository
class CustomerRepository(private val jdbc: JdbcClient) {

    fun findById(id: String): Customer? =
        jdbc.sql("SELECT id, email, name, tax_id, country, created_at, updated_at FROM customer WHERE id = :id")
            .param("id", id)
            .query { rs, _ -> mapCustomer(rs) }
            .optional()
            .orElse(null)

    fun findByEmail(emailLower: String): Customer? =
        jdbc.sql("SELECT id, email, name, tax_id, country, created_at, updated_at FROM customer WHERE email = :email")
            .param("email", emailLower)
            .query { rs, _ -> mapCustomer(rs) }
            .optional()
            .orElse(null)

    /**
     * Idempotent insert by normalized lowercase email. If a customer with the same email
     * already exists, returns the existing record without modifying its ULID.
     */
    fun createOrGetByEmail(
        id: String,
        emailLower: String,
        name: String?,
        taxId: String?,
        country: String?,
    ): Customer {
        jdbc.sql(
            """
            INSERT INTO customer (id, email, name, tax_id, country)
            VALUES (:id, :email, :name, :taxId, :country)
            ON CONFLICT (email) DO NOTHING
            """.trimIndent()
        )
            .param("id", id)
            .param("email", emailLower)
            .param("name", name)
            .param("taxId", taxId)
            .param("country", country)
            .update()

        return findByEmail(emailLower)
            ?: throw IllegalStateException("Customer could not be loaded after upsert: $emailLower")
    }

    fun update(
        id: String,
        emailLower: String,
        name: String?,
        taxId: String?,
        country: String?,
    ): Customer? =
        jdbc.sql(
            """
            UPDATE customer
            SET email = :email,
                name = :name,
                tax_id = :taxId,
                country = :country,
                updated_at = now()
            WHERE id = :id
            RETURNING id, email, name, tax_id, country, created_at, updated_at
            """.trimIndent()
        )
            .param("id", id)
            .param("email", emailLower)
            .param("name", name)
            .param("taxId", taxId)
            .param("country", country)
            .query { rs, _ -> mapCustomer(rs) }
            .optional()
            .orElse(null)

    fun findProviderRef(customerId: String, providerAccountId: UUID): CustomerProviderRef? =
        jdbc.sql(
            """
            SELECT customer_id, provider_account_id, provider_customer_id
            FROM customer_provider_ref
            WHERE customer_id = :customerId AND provider_account_id = :providerAccountId
            """.trimIndent()
        )
            .param("customerId", customerId)
            .param("providerAccountId", providerAccountId)
            .query { rs, _ ->
                CustomerProviderRef(
                    customerId = rs.getString("customer_id"),
                    providerAccountId = rs.getObject("provider_account_id", UUID::class.java),
                    providerCustomerId = rs.getString("provider_customer_id"),
                )
            }
            .optional()
            .orElse(null)

    fun findCustomerIdByProviderRef(providerAccountId: UUID, providerCustomerId: String): String? =
        jdbc.sql(
            """
            SELECT customer_id
            FROM customer_provider_ref
            WHERE provider_account_id = :providerAccountId AND provider_customer_id = :providerCustomerId
            """.trimIndent()
        )
            .param("providerAccountId", providerAccountId)
            .param("providerCustomerId", providerCustomerId)
            .query(String::class.java)
            .optional()
            .orElse(null)

    fun saveProviderRef(customerId: String, providerAccountId: UUID, providerCustomerId: String) {
        jdbc.sql(
            """
            INSERT INTO customer_provider_ref (customer_id, provider_account_id, provider_customer_id)
            VALUES (:customerId, :providerAccountId, :providerCustomerId)
            ON CONFLICT (customer_id, provider_account_id) DO NOTHING
            """.trimIndent()
        )
            .param("customerId", customerId)
            .param("providerAccountId", providerAccountId)
            .param("providerCustomerId", providerCustomerId)
            .update()
    }

    private fun mapCustomer(rs: ResultSet): Customer =
        Customer(
            id = rs.getString("id"),
            email = rs.getString("email"),
            name = rs.getString("name"),
            taxId = rs.getString("tax_id"),
            country = rs.getString("country"),
            createdAt = rs.getTimestamp("created_at").toInstant(),
            updatedAt = rs.getTimestamp("updated_at").toInstant(),
        )
}
