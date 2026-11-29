package dev.clearsight.service.impl;

import dev.clearsight.data.repository.BankCreditRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import dev.clearsight.data.repository.AuditLog;
import dev.clearsight.data.repository.OrderRepository;
import dev.clearsight.service.CreditBindingService;
import dev.clearsight.service.Rules;
import dev.clearsight.data.repository.SandboxRepository;

@Service
public class CreditBinderImpl implements CreditBindingService {

    private final BankCreditRepository credits;
    private final OrderRepository orders;
    private final Rules rules;
    private final AuditLog audit;
    private final SandboxRepository sandboxes;
    private final ObjectMapper json;

    public CreditBinderImpl(
            BankCreditRepository credits,
            OrderRepository orders,
            Rules rules,
            AuditLog audit,
            SandboxRepository sandboxes,
            ObjectMapper json) {
        this.credits = credits;
        this.orders = orders;
        this.rules = rules;
        this.audit = audit;
        this.sandboxes = sandboxes;
        this.json = json;
    }

    @Transactional
    public void bind(UUID creditId) {
        if (!credits.markProcessed(creditId)) {
            return;
        }
        BankCreditRepository.Credit credit = credits.find(creditId).orElseThrow();
        List<OrderRepository.Candidate> candidates = orders.candidates(credit.sandboxId());
        List<OrderRepository.Candidate> exact = candidates.stream()
                .filter(order -> order.amountKobo() != null && order.amountKobo() == credit.amountKobo())
                .toList();
        if (exact.size() > 1) {
            for (OrderRepository.Candidate order : exact) {
                orders.markAmbiguous(credit.sandboxId(), order.id());
                audit(credit.sandboxId(), order.id(), "AMBIGUOUS_AMOUNT");
            }
            return;
        }
        OrderRepository.Candidate chosen = exact.size() == 1 ? exact.get(0) : withinTenPercent(candidates, credit.amountKobo());
        if (chosen == null) {
            return;
        }
        credits.bind(credit.id(), chosen.id());
        boolean reused = credits.reused(credit.sandboxId(), credit.id(), credit.reference(), credit.sessionId());
        RulesEngine.Verdict verdict;
        try {
            verdict = rules.evaluate(new RulesEngine.Input(
                    credit.amountKobo(),
                    chosen.amountKobo(),
                    credit.senderName(),
                    chosen.buyer(),
                    reused,
                    credit.paidAt(),
                    chosen.createdAt(),
                    credit.narration()));
        } catch (RuntimeException ex) {
            verdict = RulesEngine.Verdict.error();
        }
        if (verdict.rulesError()) {
            sandboxes.lockRelease(credit.sandboxId());
        }
        orders.applyVerdict(
                credit.sandboxId(),
                chosen.id(),
                verdict.outcome(),
                verdict.reason(),
                BigDecimal.valueOf(verdict.nameThousandths()).movePointLeft(3).setScale(3, RoundingMode.HALF_UP));
        orders.saveVerdict(credit.sandboxId(), chosen.id(), credit.id(), verdict);
        ObjectNode data = json.createObjectNode();
        data.put("outcome", verdict.outcome());
        data.put("reason", verdict.reason());
        data.put("reference", credit.reference());
        audit.append(credit.sandboxId(), chosen.id(), "SYSTEM", "VERDICT", data);
    }

    private OrderRepository.Candidate withinTenPercent(List<OrderRepository.Candidate> candidates, long paid) {
        List<OrderRepository.Candidate> close = new ArrayList<>();
        for (OrderRepository.Candidate order : candidates) {
            if (order.bybitStatus() != 20 || order.amountKobo() == null || order.amountKobo() == 0) {
                continue;
            }
            double gap = Math.abs(paid - order.amountKobo()) / (double) order.amountKobo();
            if (gap <= 0.10) {
                close.add(order);
            }
        }
        return close.size() == 1 ? close.get(0) : null;
    }

    private void audit(String sandboxId, String orderId, String reason) {
        ObjectNode data = json.createObjectNode();
        data.put("reason", reason);
        audit.append(sandboxId, orderId, "SYSTEM", "AMBIGUOUS_AMOUNT", data);
    }
}
