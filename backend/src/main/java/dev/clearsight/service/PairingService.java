package dev.clearsight.service;

import dev.clearsight.data.repository.DeviceSessions;
import dev.clearsight.dto.request.ConfirmPairingRequest;
import dev.clearsight.dto.response.ConfirmPairingResponse;
import dev.clearsight.dto.response.PairingStatusResponse;
import dev.clearsight.dto.response.StartPairingResponse;
import jakarta.servlet.http.HttpServletRequest;

public interface PairingService {
    StartPairingResponse start(HttpServletRequest request);

    PairingStatusResponse poll(String pairingId);

    ConfirmPairingResponse confirm(HttpServletRequest request, String sandboxId, ConfirmPairingRequest body);

    DeviceSessions.Session requireSession(HttpServletRequest request);
}
