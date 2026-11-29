package dev.clearsight.service;

import dev.clearsight.dto.request.GestureRequest;
import dev.clearsight.dto.response.GestureResponse;
import jakarta.servlet.http.HttpServletRequest;

public interface GestureService {
    GestureResponse handle(HttpServletRequest request, GestureRequest body);
}
