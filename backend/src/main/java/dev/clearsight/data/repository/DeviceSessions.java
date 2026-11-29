package dev.clearsight.data.repository;

import java.time.Instant;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import dev.clearsight.data.SqlTime;

@Repository
public class DeviceSessions {

    private final JdbcClient jdbc;

    public DeviceSessions(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public record Session(
            String tokenHash,
            String sandboxId,
            String focusOrderId,
            int version,
            Integer focusScreenVersion,
            Instant pressStartedAt,
            Instant armedUntil,
            String armedOrderId,
            Integer armedScreenVersion,
            boolean revoked) {
    }

    public Optional<Session> find(String tokenHash) {
        return jdbc.sql("""
                select token_hash, sandbox_id, focus_order_id, version, focus_screen_version,
                       press_started_at, armed_until, armed_order_id, armed_screen_version, revoked_at
                from device_sessions where token_hash = :hash
                """)
                .param("hash", tokenHash)
                .query((rs, row) -> new Session(
                        rs.getString("token_hash"),
                        rs.getString("sandbox_id"),
                        rs.getString("focus_order_id"),
                        rs.getInt("version"),
                        (Integer) rs.getObject("focus_screen_version"),
                        instant(rs.getTimestamp("press_started_at")),
                        instant(rs.getTimestamp("armed_until")),
                        rs.getString("armed_order_id"),
                        (Integer) rs.getObject("armed_screen_version"),
                        rs.getTimestamp("revoked_at") != null))
                .optional();
    }

    public void insert(String tokenHash, String sandboxId, String focusOrderId, Integer screenVersion, Instant now) {
        jdbc.sql("""
                insert into device_sessions (token_hash, sandbox_id, focus_order_id, version, focus_screen_version, created_at)
                values (:hash, :sandboxId, :focus, 1, :screenVersion, :now)
                """)
                .param("hash", tokenHash)
                .param("sandboxId", sandboxId)
                .param("focus", focusOrderId, java.sql.Types.VARCHAR)
                .param("screenVersion", screenVersion, java.sql.Types.INTEGER)
                .param("now", SqlTime.offset(now))
                .update();
    }

    public void revokeLive(String sandboxId, Instant now) {
        jdbc.sql("""
                update device_sessions set revoked_at = :now
                where sandbox_id = :sandboxId and revoked_at is null
                """)
                .param("now", SqlTime.offset(now))
                .param("sandboxId", sandboxId)
                .update();
    }

    public boolean hasLive(String sandboxId) {
        Long count = jdbc.sql("""
                select count(*) from device_sessions
                where sandbox_id = :sandboxId and revoked_at is null
                """)
                .param("sandboxId", sandboxId)
                .query(Long.class)
                .single();
        return count > 0;
    }

    public void focusLive(String sandboxId, String orderId, int screenVersion) {
        jdbc.sql("""
                update device_sessions
                set focus_order_id = :orderId,
                    focus_screen_version = :screenVersion,
                    version = version + 1,
                    armed_until = null,
                    armed_order_id = null,
                    armed_screen_version = null,
                    press_started_at = null
                where sandbox_id = :sandboxId and revoked_at is null
                """)
                .param("orderId", orderId)
                .param("screenVersion", screenVersion)
                .param("sandboxId", sandboxId)
                .update();
    }

    public void focus(String tokenHash, String orderId, int screenVersion) {
        jdbc.sql("""
                update device_sessions
                set focus_order_id = :orderId,
                    focus_screen_version = :screenVersion,
                    version = version + 1,
                    armed_until = null,
                    armed_order_id = null,
                    armed_screen_version = null,
                    press_started_at = null
                where token_hash = :hash
                """)
                .param("orderId", orderId)
                .param("screenVersion", screenVersion)
                .param("hash", tokenHash)
                .update();
    }

    public void arm(String tokenHash, String orderId, int screenVersion, Instant until) {
        jdbc.sql("""
                update device_sessions
                set armed_until = :until,
                    armed_order_id = :orderId,
                    armed_screen_version = :screenVersion,
                    version = version + 1
                where token_hash = :hash
                """)
                .param("until", SqlTime.offset(until))
                .param("orderId", orderId)
                .param("screenVersion", screenVersion)
                .param("hash", tokenHash)
                .update();
    }

    public void clearArm(String tokenHash) {
        jdbc.sql("""
                update device_sessions
                set armed_until = null, armed_order_id = null, armed_screen_version = null, version = version + 1
                where token_hash = :hash
                """)
                .param("hash", tokenHash)
                .update();
    }

    public void press(String tokenHash, Instant at) {
        jdbc.sql("update device_sessions set press_started_at = :at where token_hash = :hash")
                .param("at", SqlTime.offset(at))
                .param("hash", tokenHash)
                .update();
    }

    public void clearPress(String tokenHash) {
        jdbc.sql("update device_sessions set press_started_at = null where token_hash = :hash")
                .param("hash", tokenHash)
                .update();
    }

    public void noteScreen(String tokenHash, int screenVersion) {
        jdbc.sql("""
                update device_sessions
                set version = version + 1, focus_screen_version = :screenVersion
                where token_hash = :hash
                """)
                .param("screenVersion", screenVersion)
                .param("hash", tokenHash)
                .update();
    }

    public Optional<Focus> firstOpen(String sandboxId) {
        return jdbc.sql("""
                select id, screen_version from orders
                where sandbox_id = :sandboxId
                  and state not in ('CLOSED', 'RELEASED', 'RELEASED_EXTERNALLY')
                order by id
                limit 1
                """)
                .param("sandboxId", sandboxId)
                .query((rs, row) -> new Focus(rs.getString("id"), rs.getInt("screen_version")))
                .optional();
    }

    public record Focus(String orderId, int screenVersion) {
    }

    private static Instant instant(java.sql.Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
    }
}
