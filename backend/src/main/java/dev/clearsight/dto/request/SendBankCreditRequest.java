package dev.clearsight.dto.request;

import jakarta.validation.constraints.Size;

public record SendBankCreditRequest(
        @Size(max = 80) String senderName,
        Long amountKobo,
        String narration,
        String resendOfReference) {
}
