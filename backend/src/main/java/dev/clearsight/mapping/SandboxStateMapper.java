package dev.clearsight.mapping;

import java.util.List;

import dev.clearsight.data.model.Kobo;
import dev.clearsight.data.model.PollTransition;
import dev.clearsight.data.repository.BankCreditRepository;
import dev.clearsight.data.repository.OrderRepository;
import dev.clearsight.dto.response.OrderStateResponse;
import dev.clearsight.dto.response.SandboxStateResponse;
import dev.clearsight.dto.response.UnboundCreditResponse;

public final class SandboxStateMapper {

    private SandboxStateMapper() {
    }

    public static SandboxStateResponse toResponse(
            List<OrderRepository.StateOrder> orders,
            List<BankCreditRepository.Credit> unbound,
            boolean glassesPaired,
            java.time.Instant expiresAt) {
        List<OrderStateResponse> projected = orders.stream().map(SandboxStateMapper::order).toList();
        List<UnboundCreditResponse> credits = unbound.stream().map(SandboxStateMapper::credit).toList();
        return new SandboxStateResponse(projected, List.of(), credits, glassesPaired, expiresAt);
    }

    private static OrderStateResponse order(OrderRepository.StateOrder order) {
        return new OrderStateResponse(
                order.id(),
                order.id().substring(order.id().length() - 4),
                order.amountKobo() == null ? null : Kobo.formatNgn(order.amountKobo()),
                order.buyer(),
                order.bybitStatus(),
                order.state(),
                order.reason(),
                order.nameScore(),
                PollTransition.inRotation(order.state()),
                ScreenCopy.idFor(order.state(), order.reason(), false, false));
    }

    private static UnboundCreditResponse credit(BankCreditRepository.Credit credit) {
        return new UnboundCreditResponse(
                credit.reference(),
                credit.amountKobo(),
                credit.senderName(),
                credit.paidAt(),
                true);
    }
}
