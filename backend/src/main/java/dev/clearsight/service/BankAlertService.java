package dev.clearsight.service;

import dev.clearsight.dto.request.SendBankCreditRequest;
import dev.clearsight.dto.response.SendBankCreditResponse;
import jakarta.servlet.http.HttpServletRequest;

public interface BankAlertService {
    SendBankCreditResponse send(HttpServletRequest request, String sandboxId, SendBankCreditRequest body);

    SendBankCreditResponse send(String sandboxId, String senderName, Long amountKobo, String narration, String resendOf);
}
