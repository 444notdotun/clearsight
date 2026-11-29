package dev.clearsight.data.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import dev.clearsight.data.SqlTime;

@Repository
public class SandboxRepository {

    private final JdbcClient jdbc;

    public SandboxRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public record SandboxRow(String id, String tokenHash, Instant expiresAt, boolean releaseLocked) {
    }

    public void lockCreate() {
        jdbc.sql("""
                select 1 from (select pg_advisory_xact_lock(hashtext('clearsight-sandboxes'))) locked
                """)
                .query(Integer.class)
                .single();
    }

    public void insertSandbox(String id, String tokenHash, String ipHash, Instant expiresAt, Instant nextPollAt) {
        jdbc.sql("""
                insert into sandboxes (id, token_hash, creator_ip_hash, expires_at, next_poll_at)
                values (:id, :tokenHash, :ipHash, :expiresAt, :nextPollAt)
                """)
                .param("id", id)
                .param("tokenHash", tokenHash)
                .param("ipHash", ipHash)
                .param("expiresAt", SqlTime.offset(expiresAt))
                .param("nextPollAt", SqlTime.offset(nextPollAt))
                .update();
    }

    public int countActive(Instant now) {
        Long count = jdbc.sql("""
                select count(*) from sandboxes where expires_at > :now
                """)
                .param("now", SqlTime.offset(now))
                .query(Long.class)
                .single();
        return count.intValue();
    }

    public Optional<Instant> soonestExpiry(Instant now) {
        return jdbc.sql("""
                select min(expires_at) from sandboxes where expires_at > :now
                """)
                .param("now", SqlTime.offset(now))
                .query(Timestamp.class)
                .optional()
                .map(Timestamp::toInstant);
    }

    public Optional<SandboxRow> findByTokenHash(String tokenHash) {
        return jdbc.sql("""
                select id, token_hash, expires_at, release_locked
                from sandboxes where token_hash = :tokenHash
                """)
                .param("tokenHash", tokenHash)
                .query((rs, row) -> new SandboxRow(
                        rs.getString("id"),
                        rs.getString("token_hash"),
                        rs.getTimestamp("expires_at").toInstant(),
                        rs.getBoolean("release_locked")))
                .optional();
    }

    public Optional<SandboxRow> findById(String id) {
        return jdbc.sql("""
                select id, token_hash, expires_at, release_locked
                from sandboxes where id = :id
                """)
                .param("id", id)
                .query((rs, row) -> new SandboxRow(
                        rs.getString("id"),
                        rs.getString("token_hash"),
                        rs.getTimestamp("expires_at").toInstant(),
                        rs.getBoolean("release_locked")))
                .optional();
    }

    public List<String> dueIds(Instant now) {
        return jdbc.sql("""
                select id from sandboxes
                where expires_at > :now and next_poll_at <= :now
                order by next_poll_at
                """)
                .param("now", SqlTime.offset(now))
                .query(String.class)
                .list();
    }

    public void nudgePoll(String id, Instant when) {
        jdbc.sql("update sandboxes set next_poll_at = :when where id = :id")
                .param("when", SqlTime.offset(when))
                .param("id", id)
                .update();
    }

    public void schedulePoll(String id, Instant when, int failures, boolean releaseLocked) {
        jdbc.sql("""
                update sandboxes
                set next_poll_at = :when, poll_failures = :failures, release_locked = :locked
                where id = :id
                """)
                .param("when", SqlTime.offset(when))
                .param("failures", failures)
                .param("locked", releaseLocked)
                .param("id", id)
                .update();
    }

    public int pollFailures(String id) {
        return jdbc.sql("select poll_failures from sandboxes where id = :id")
                .param("id", id)
                .query(Integer.class)
                .single();
    }

    public void lockRelease(String id) {
        jdbc.sql("update sandboxes set release_locked = true where id = :id")
                .param("id", id)
                .update();
    }

    public boolean releaseLocked(String id) {
        return jdbc.sql("select release_locked from sandboxes where id = :id")
                .param("id", id)
                .query(Boolean.class)
                .single();
    }

    public void markExpired(String id, Instant now) {
        jdbc.sql("""
                update sandboxes set status = 'EXPIRED'
                where id = :id and expires_at <= :now and status <> 'EXPIRED'
                """)
                .param("id", id)
                .param("now", SqlTime.offset(now))
                .update();
    }

    public int deleteExpired(Instant now) {
        jdbc.sql("""
                update sandboxes set status = 'EXPIRED'
                where expires_at <= :now and status <> 'EXPIRED'
                """)
                .param("now", SqlTime.offset(now))
                .update();
        return jdbc.sql("delete from sandboxes where status = 'EXPIRED'").update();
    }
}
