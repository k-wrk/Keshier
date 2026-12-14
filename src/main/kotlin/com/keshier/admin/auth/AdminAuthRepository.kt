package com.keshier.admin.auth

import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID

data class AdminUserRecord(
    val id: UUID,
    val email: String,
    val passwordHash: String,
    val role: String,
    val active: Boolean,
    val createdAt: Instant,
    val updatedAt: Instant,
)

data class AuthenticatedAdmin(
    val userId: UUID,
    val email: String,
    val role: String,
)

@Repository
class AdminAuthRepository(private val jdbc: JdbcClient) {

    fun findUserByEmail(email: String): AdminUserRecord? =
        jdbc.sql(
            """
            SELECT id, email, password_hash, role, active, created_at, updated_at
            FROM admin_user
            WHERE email = :email
            """.trimIndent()
        )
            .param("email", email.lowercase())
            .query { rs, _ ->
                AdminUserRecord(
                    id = rs.getObject("id", UUID::class.java),
                    email = rs.getString("email"),
                    passwordHash = rs.getString("password_hash"),
                    role = rs.getString("role"),
                    active = rs.getBoolean("active"),
                    createdAt = rs.getTimestamp("created_at").toInstant(),
                    updatedAt = rs.getTimestamp("updated_at").toInstant(),
                )
            }
            .optional()
            .orElse(null)

    fun upsertSuperadmin(email: String, passwordHash: String): AdminUserRecord =
        jdbc.sql(
            """
            INSERT INTO admin_user (email, password_hash, role, active)
            VALUES (:email, :passwordHash, 'SUPERADMIN', true)
            ON CONFLICT (email) DO UPDATE
            SET password_hash = EXCLUDED.password_hash,
                role          = 'SUPERADMIN',
                active        = true,
                updated_at    = now()
            RETURNING id, email, password_hash, role, active, created_at, updated_at
            """.trimIndent()
        )
            .param("email", email.lowercase())
            .param("passwordHash", passwordHash)
            .query { rs, _ ->
                AdminUserRecord(
                    id = rs.getObject("id", UUID::class.java),
                    email = rs.getString("email"),
                    passwordHash = rs.getString("password_hash"),
                    role = rs.getString("role"),
                    active = rs.getBoolean("active"),
                    createdAt = rs.getTimestamp("created_at").toInstant(),
                    updatedAt = rs.getTimestamp("updated_at").toInstant(),
                )
            }
            .single()

    fun createSession(
        adminUserId: UUID,
        tokenHash: String,
        expiresAt: Instant,
        userAgent: String?,
        ipAddress: String?,
    ) {
        jdbc.sql(
            """
            INSERT INTO admin_session (admin_user_id, token_hash, expires_at, user_agent, ip_address)
            VALUES (:adminUserId, :tokenHash, :expiresAt, :userAgent, :ipAddress)
            """.trimIndent()
        )
            .param("adminUserId", adminUserId)
            .param("tokenHash", tokenHash)
            .param("expiresAt", Timestamp.from(expiresAt))
            .param("userAgent", userAgent?.take(512))
            .param("ipAddress", ipAddress?.take(128))
            .update()
    }

    fun findValidSessionByTokenHash(tokenHash: String, now: Instant = Instant.now()): AuthenticatedAdmin? =
        jdbc.sql(
            """
            SELECT u.id, u.email, u.role
            FROM admin_session s
            JOIN admin_user u ON u.id = s.admin_user_id
            WHERE s.token_hash = :tokenHash
              AND s.expires_at > :now
              AND u.active = true
            """.trimIndent()
        )
            .param("tokenHash", tokenHash)
            .param("now", Timestamp.from(now))
            .query { rs, _ ->
                AuthenticatedAdmin(
                    userId = rs.getObject("id", UUID::class.java),
                    email = rs.getString("email"),
                    role = rs.getString("role"),
                )
            }
            .optional()
            .orElse(null)

    fun touchSession(tokenHash: String) {
        jdbc.sql(
            """
            UPDATE admin_session
            SET last_seen_at = now()
            WHERE token_hash = :tokenHash
              AND last_seen_at < now() - interval '5 minutes'
            """.trimIndent()
        )
            .param("tokenHash", tokenHash)
            .update()
    }

    fun deleteSessionByTokenHash(tokenHash: String) {
        jdbc.sql("DELETE FROM admin_session WHERE token_hash = :tokenHash")
            .param("tokenHash", tokenHash)
            .update()
    }

    fun deleteAllSessionsForUser(adminUserId: UUID) {
        jdbc.sql("DELETE FROM admin_session WHERE admin_user_id = :adminUserId")
            .param("adminUserId", adminUserId)
            .update()
    }

    fun deleteExpiredSessions(now: Instant = Instant.now()): Int =
        jdbc.sql("DELETE FROM admin_session WHERE expires_at <= :now")
            .param("now", Timestamp.from(now))
            .update()
}
