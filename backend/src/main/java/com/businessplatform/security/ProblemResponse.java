package com.businessplatform.security;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.MDC;
import org.springframework.http.MediaType;

/** Errors raised before a controller runs use the same shape as every other API error. */
final class ProblemResponse {

    private ProblemResponse() {}

    /** The code and detail are fixed texts from this module, never data sent by the client. */
    static void write(HttpServletResponse response, int status, String code, String detail) throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write("{\"status\":%d,\"code\":\"%s\",\"detail\":\"%s\",\"requestId\":\"%s\"}"
                .formatted(status, code, detail, MDC.get("requestId")));
    }
}
