package local;

import com.businessplatform.category.PaidExtras;
import com.businessplatform.category.domain.BusinessCapability;
import jakarta.servlet.Filter;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.UUID;
import org.springframework.core.Ordered;
import org.springframework.http.HttpStatus;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * What the internal panel will do once it exists, available only in the local server that browser journeys use. It
 * lives in the test sources, outside the scanned packages, so it never ships, never shows in tests, and it answers only
 * to this same computer.
 */
@RestController
public class LocalTools {

    private final PaidExtras extras;

    public LocalTools(PaidExtras extras) {
        this.extras = extras;
    }

    @PostMapping("/local/businesses/{businessId}/extras/{extra}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void grant(@PathVariable UUID businessId, @PathVariable BusinessCapability extra, HttpServletRequest request) {
        if (!"127.0.0.1".equals(request.getRemoteAddr()) && !"0:0:0:0:0:0:0:1".equals(request.getRemoteAddr())) {
            throw new IllegalStateException("Local tools answer only to this computer");
        }
        extras.grant(businessId, extra, UUID.randomUUID());
    }

    /** Lets /local/** through the platform's closed-by-default security, before every other chain. */
    public record OpenLocalPaths() implements SecurityFilterChain, Ordered {

        @Override
        public boolean matches(HttpServletRequest request) {
            return request.getRequestURI().startsWith("/local/");
        }

        @Override
        public List<Filter> getFilters() {
            return List.of();
        }

        @Override
        public int getOrder() {
            return Ordered.HIGHEST_PRECEDENCE;
        }
    }
}
