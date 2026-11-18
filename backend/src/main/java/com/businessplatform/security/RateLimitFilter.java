package com.businessplatform.security;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.bucket4j.Bucket;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** Stops one address from flooding the server before the request reaches the database. */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
class RateLimitFilter extends OncePerRequestFilter {

    private static final Duration WINDOW = Duration.ofMinutes(1);
    private static final Pattern SAFE_ADDRESS = Pattern.compile("^[0-9A-Fa-f:.]{2,45}$");
    private static final Set<String> SENSITIVE_PATHS = Set.of(PublicActions.PATHS);

    private final Cache<String, Bucket> buckets = Caffeine.newBuilder()
            .maximumSize(100_000)
            .expireAfterAccess(Duration.ofMinutes(10))
            .build();
    private final int sensitivePerMinute;
    private final int generalPerMinute;
    private final String clientIpHeader;

    RateLimitFilter(
            @Value("${platform.rate-limit.sensitive-per-minute:20}") int sensitivePerMinute,
            @Value("${platform.rate-limit.general-per-minute:600}") int generalPerMinute,
            @Value("${platform.rate-limit.client-ip-header:}") String clientIpHeader) {
        this.sensitivePerMinute = sensitivePerMinute;
        this.generalPerMinute = generalPerMinute;
        this.clientIpHeader = clientIpHeader;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var sensitive = HttpMethod.POST.matches(request.getMethod()) && SENSITIVE_PATHS.contains(request.getRequestURI());
        var capacity = sensitive ? sensitivePerMinute : generalPerMinute;
        var key = (sensitive ? "sensitive:" : "general:") + clientAddress(request);
        var bucket = buckets.get(key, ignored -> newBucket(capacity));
        var probe = bucket.tryConsumeAndReturnRemaining(1);
        if (probe.isConsumed()) {
            chain.doFilter(request, response);
            return;
        }
        var retryAfter = Math.max(1, TimeUnit.NANOSECONDS.toSeconds(probe.getNanosToWaitForRefill()) + 1);
        response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(retryAfter));
        ProblemResponse.write(response, 429, "RATE_LIMITED", "Hiciste demasiados intentos. Espera un momento.");
    }

    /** Only the last address is written by the trusted proxy; earlier ones come from the caller. */
    private String clientAddress(HttpServletRequest request) {
        if (!clientIpHeader.isBlank()) {
            var forwarded = request.getHeader(clientIpHeader);
            if (forwarded != null) {
                var last = forwarded.substring(forwarded.lastIndexOf(',') + 1).strip();
                if (SAFE_ADDRESS.matcher(last).matches()) {
                    return last;
                }
            }
        }
        return request.getRemoteAddr();
    }

    private static Bucket newBucket(int capacity) {
        return Bucket.builder().addLimit(limit -> limit.capacity(capacity).refillGreedy(capacity, WINDOW)).build();
    }
}
