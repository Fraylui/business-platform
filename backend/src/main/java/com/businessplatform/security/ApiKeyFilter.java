package com.businessplatform.security;

import com.businessplatform.apikey.ApiClient;
import com.businessplatform.apikey.ApiKeyAuthenticator;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.bucket4j.Bucket;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Recognizes the key in "Authorization: Bearer dk_…" on the public API, and holds each key to its own request budget.
 * A missing, malformed, unknown or revoked key is answered the same way, so nothing is learned by guessing.
 */
class ApiKeyFilter extends OncePerRequestFilter {

    static final int PER_MINUTE = 120;
    private static final String BEARER = "Bearer ";

    private final ApiKeyAuthenticator keys;
    private final Cache<UUID, Bucket> budgets = Caffeine.newBuilder().expireAfterAccess(Duration.ofMinutes(10)).maximumSize(100_000).build();

    ApiKeyFilter(ApiKeyAuthenticator keys) {
        this.keys = keys;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws ServletException, IOException {
        var header = request.getHeader("Authorization");
        var client = header != null && header.startsWith(BEARER) ? keys.authenticate(header.substring(BEARER.length()).strip()) : Optional.<ApiClient>empty();
        if (client.isEmpty()) {
            ProblemResponse.write(response, 401, "API_KEY_INVALID", "La llave no es válida o fue revocada.");
            return;
        }
        var budget = budgets.get(client.get().keyId(), id -> Bucket.builder().addLimit(limit -> limit.capacity(PER_MINUTE).refillGreedy(PER_MINUTE, Duration.ofMinutes(1))).build());
        if (!budget.tryConsume(1)) {
            response.setHeader("Retry-After", "60");
            ProblemResponse.write(response, 429, "TOO_MANY_REQUESTS", "Demasiadas consultas con esta llave. Espera un minuto.");
            return;
        }
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(client.get(), null, List.of()));
        try {
            chain.doFilter(request, response);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
