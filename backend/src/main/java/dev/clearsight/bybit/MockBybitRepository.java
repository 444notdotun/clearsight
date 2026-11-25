package dev.clearsight.bybit;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import dev.clearsight.jdbc.SqlTime;
import dev.clearsight.money.Kobo;
import dev.clearsight.order.PollTransition;
import dev.clearsight.sandbox.DemoFixtures;

@Repository
public class MockBybitRepository {

    private final JdbcClient jdbc;
    private final AtomicInteger finishAttempts = new AtomicInteger();

    public MockBybitRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void noteFinishAttempt() {
        finishAttempts.incrementAndGet();
    }

    public int finishAttempts() {
        return finishAttempts.get();
    }

    public void resetFinishAttempts() {
        finishAttempts.set(0);
    }

    public record MockOrder(
            String orderId,
            int side,
            String tokenId,
            String currencyId,
            String price,
            String quantity,
            String amount,
            int status,
            String buyerRealName,
            String sellerRealName,
            Instant createDate) {
    }

    public void insertFixture(String sandboxId, DemoFixtures.Fixture fixture, Instant createdAt) {
        jdbc.sql("""
                insert into mock_bybit_orders (
                    sandbox_id, order_id, side, token_id, currency_id, price, quantity, amount,
                    status, buyer_real_name, seller_real_name, create_date)
                values (
                    :sandboxId, :orderId, 1, 'USDT', 'NGN', '1550', :quantity, :amount,
                    :status, :buyer, :seller, :createdAt)
                """)
                .param("sandboxId", sandboxId)
                .param("orderId", fixture.orderId())
                .param("quantity", fixture.quantity())
                .param("amount", fixture.amount())
                .param("status", fixture.status())
                .param("buyer", fixture.buyer())
                .param("seller", DemoFixtures.SELLER)
                .param("createdAt", SqlTime.offset(createdAt))
                .update();
    }

    public void insertCustom(String sandboxId, String orderId, String buyer, String quantity, String amount, Instant createdAt) {
        jdbc.sql("""
                insert into mock_bybit_orders (
                    sandbox_id, order_id, side, token_id, currency_id, price, quantity, amount,
                    status, buyer_real_name, seller_real_name, create_date)
                values (
                    :sandboxId, :orderId, 1, 'USDT', 'NGN', '1550', :quantity, :amount,
                    10, :buyer, :seller, :createdAt)
                """)
                .param("sandboxId", sandboxId)
                .param("orderId", orderId)
                .param("quantity", quantity)
                .param("amount", amount)
                .param("buyer", buyer)
                .param("seller", DemoFixtures.SELLER)
                .param("createdAt", SqlTime.offset(createdAt))
                .update();
    }

    public List<MockOrder> listOpen(String sandboxId) {
        return jdbc.sql("""
                select order_id, side, token_id, currency_id, price, quantity, amount, status,
                       buyer_real_name, seller_real_name, create_date
                from mock_bybit_orders
                where sandbox_id = :sandboxId and status in (10, 20, 30)
                order by order_id
                """)
                .param("sandboxId", sandboxId)
                .query((rs, row) -> map(rs))
                .list();
    }

    public Optional<MockOrder> find(String sandboxId, String orderId) {
        return jdbc.sql("""
                select order_id, side, token_id, currency_id, price, quantity, amount, status,
                       buyer_real_name, seller_real_name, create_date
                from mock_bybit_orders
                where sandbox_id = :sandboxId and order_id = :orderId
                """)
                .param("sandboxId", sandboxId)
                .param("orderId", orderId)
                .query((rs, row) -> map(rs))
                .optional();
    }

    public int countOrders(String sandboxId) {
        Long count = jdbc.sql("select count(*) from mock_bybit_orders where sandbox_id = :sandboxId")
                .param("sandboxId", sandboxId)
                .query(Long.class)
                .single();
        return count.intValue();
    }

    public int updateStatus(String sandboxId, String orderId, int status) {
        return jdbc.sql("""
                update mock_bybit_orders set status = :status
                where sandbox_id = :sandboxId and order_id = :orderId
                """)
                .param("status", status)
                .param("sandboxId", sandboxId)
                .param("orderId", orderId)
                .update();
    }

    public boolean insertMessage(String sandboxId, String orderId, String msgUuid, String message) {
        int inserted = jdbc.sql("""
                insert into mock_bybit_messages (sandbox_id, order_id, msg_uuid, message)
                values (:sandboxId, :orderId, :msgUuid, :message)
                on conflict (sandbox_id, msg_uuid) do nothing
                """)
                .param("sandboxId", sandboxId)
                .param("orderId", orderId)
                .param("msgUuid", msgUuid)
                .param("message", message)
                .update();
        return inserted == 1;
    }

    public int countMessages(String sandboxId, String msgUuid) {
        Long count = jdbc.sql("""
                select count(*) from mock_bybit_messages
                where sandbox_id = :sandboxId and msg_uuid = :msgUuid
                """)
                .param("sandboxId", sandboxId)
                .param("msgUuid", msgUuid)
                .query(Long.class)
                .single();
        return count.intValue();
    }

    public void seedReleasedProjection(String sandboxId, DemoFixtures.Fixture fixture) {
        long kobo = Kobo.fromNaira(fixture.amount());
        String raw = """
                {"demo":true,"simulated":true,"seeded":true,"amount":"%s"}
                """.formatted(fixture.amount());
        jdbc.sql("""
                insert into orders (
                    sandbox_id, id, side, token_id, quantity, amount_kobo, currency_id,
                    buyer_real_name, seller_real_name, bybit_status, bybit_created_at,
                    state, state_reason, screen_version, raw)
                values (
                    :sandboxId, :id, 1, 'USDT', :quantity, :kobo, 'NGN',
                    :buyer, :seller, :status, :createdAt,
                    :state, null, 1, cast(:raw as jsonb))
                """)
                .param("sandboxId", sandboxId)
                .param("id", fixture.orderId())
                .param("quantity", fixture.quantity())
                .param("kobo", kobo)
                .param("buyer", fixture.buyer())
                .param("seller", DemoFixtures.SELLER)
                .param("status", fixture.status())
                .param("createdAt", SqlTime.offset(fixture.createdAt()))
                .param("state", PollTransition.RELEASED)
                .param("raw", raw)
                .update();
    }

    private static MockOrder map(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new MockOrder(
                rs.getString("order_id"),
                rs.getInt("side"),
                rs.getString("token_id"),
                rs.getString("currency_id"),
                rs.getString("price"),
                rs.getString("quantity"),
                rs.getString("amount"),
                rs.getInt("status"),
                rs.getString("buyer_real_name"),
                rs.getString("seller_real_name"),
                rs.getTimestamp("create_date").toInstant());
    }
}
