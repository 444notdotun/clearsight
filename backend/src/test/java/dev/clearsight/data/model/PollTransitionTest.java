package dev.clearsight.data.model;

import dev.clearsight.service.impl.OrderPoller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

import dev.clearsight.data.model.Kobo;

class PollTransitionTest {

    @Test
    void exactNairaBecomesKobo() {
        assertThat(Kobo.fromNaira("186000.00")).isEqualTo(18_600_000L);
        assertThat(Kobo.fromNaira("155000.00")).isEqualTo(15_500_000L);
        assertThat(Kobo.fromNaira("232500.00")).isEqualTo(23_250_000L);
        assertThat(Kobo.formatNgn(18_600_000L)).isEqualTo("186,000.00");
    }

    @Test
    void fractionalKoboIsRejected() {
        assertThatThrownBy(() -> Kobo.fromNaira("186000.005"))
                .isInstanceOf(ArithmeticException.class);
    }

    @Test
    void newStatusTenAwaitsPaymentAndTwentyMeansBuyerMarkedPaid() {
        assertThat(PollTransition.project(null, true, 10).state()).isEqualTo(PollTransition.AWAITING_PAYMENT);
        assertThat(PollTransition.project(null, true, 20).state()).isEqualTo(PollTransition.BUYER_MARKED_PAID);
        assertThat(PollTransition.project(PollTransition.AWAITING_PAYMENT, true, 20).changed()).isTrue();
    }

    @Test
    void unparseableAmountStaysReviewAndIsNeverARoundedKoboState() {
        PollTransition.Decision decision = PollTransition.project(null, false, 10);
        assertThat(decision.state()).isEqualTo(PollTransition.REVIEW);
        assertThat(decision.reason()).isEqualTo(PollTransition.AMOUNT_UNPARSEABLE);
        assertThat(PollTransition.project(PollTransition.REVIEW, false, 10).changed()).isFalse();
    }

    @Test
    void releasedProjectionIsLeftAlone() {
        assertThat(PollTransition.project(PollTransition.RELEASED, true, 50).changed()).isFalse();
    }

    @Test
    void releasingSurvivesACompletedBybitStatus() {
        assertThat(PollTransition.project(PollTransition.RELEASING, true, 50).changed()).isFalse();
        assertThat(PollTransition.project(PollTransition.RELEASE_FAILED, true, 20).changed()).isFalse();
        assertThat(PollTransition.project(PollTransition.SAFE, true, 50).state())
                .isEqualTo(PollTransition.RELEASED_EXTERNALLY);
    }

    @Test
    void backoffGrowsAndCaps() {
        assertThat(OrderPoller.backoff(1)).hasSeconds(2);
        assertThat(OrderPoller.backoff(2)).hasSeconds(4);
        assertThat(OrderPoller.backoff(3)).hasSeconds(8);
        assertThat(OrderPoller.backoff(8)).hasSeconds(16);
    }
}
