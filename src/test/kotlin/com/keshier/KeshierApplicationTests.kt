package com.keshier

import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.postgresql.PostgreSQLContainer
import kotlin.test.assertEquals

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class KeshierApplicationTests {

    companion object {
        @Container
        @ServiceConnection
        val postgres = PostgreSQLContainer("postgres:17-alpine")
    }

    @Autowired
    lateinit var jdbcClient: JdbcClient

    @Autowired
    lateinit var mockMvc: MockMvc

    @Test
    fun `context loads and flyway creates all mvp tables`() {
        val tables = jdbcClient.sql(
            """
            SELECT table_name
            FROM information_schema.tables
            WHERE table_schema = 'public'
              AND table_name <> 'flyway_schema_history'
            ORDER BY table_name
            """.trimIndent()
        ).query(String::class.java).list()

        assertEquals(
            listOf(
                "admin_session",
                "admin_user",
                "api_client",
                "customer",
                "customer_provider_ref",
                "idempotency_key",
                "plan",
                "plan_price",
                "product",
                "provider_account",
                "subscription",
                "webhook_event",
            ),
            tables,
        )
    }

    @Test
    fun `actuator health endpoint is publicly accessible`() {
        mockMvc.get("/actuator/health")
            .andExpect {
                status { isOk() }
                jsonPath("$.status") { value("UP") }
            }
    }
}
