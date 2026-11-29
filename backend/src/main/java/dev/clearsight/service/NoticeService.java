package dev.clearsight.service;

import java.time.Instant;

import dev.clearsight.data.model.GlassesOrder;
import dev.clearsight.data.repository.DeviceSessions;

public interface NoticeService {
    enum Result {
        SENT, IGNORED
    }

    Result send(DeviceSessions.Session session, GlassesOrder order, Instant now);
}
