package local;

import com.businessplatform.category.PaidExtras;
import com.businessplatform.category.PaidExtra;
import com.businessplatform.team.BranchCapacity;
import jakarta.servlet.Filter;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.UUID;
import org.springframework.core.Ordered;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Shortcuts for browser journeys, available only in the local server that browser journeys use. It
 * lives in the test sources, outside the scanned packages, so it never ships, never shows in tests, and it answers only
 * to this same computer.
 */
@RestController
public class LocalTools {

    private final PaidExtras extras;
    private final JdbcTemplate control;
    private final BranchCapacity branches;

    public LocalTools(PaidExtras extras, JdbcTemplate control, BranchCapacity branches) {
        this.branches = branches;
        this.extras = extras;
        this.control = control;
    }

    /** Makes a platform operator of a registered phone, with two-step verification counted as on, for the panel journey. */
    @PostMapping("/local/operators/{phone}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void operator(@PathVariable String phone, HttpServletRequest request) {
        requireLocal(request);
        var personId = control.queryForObject("SELECT id FROM person WHERE phone = ?", UUID.class, phone);
        control.update("INSERT INTO platform_operator (person_id) VALUES (?) ON CONFLICT DO NOTHING", personId);
        control.update("INSERT INTO two_step_secret (person_id, encrypted_secret, confirmed_at) VALUES (?, '\\x00'::bytea, now()) ON CONFLICT DO NOTHING", personId);
    }

    private static void requireLocal(HttpServletRequest request) {
        if (!"127.0.0.1".equals(request.getRemoteAddr()) && !"0:0:0:0:0:0:0:1".equals(request.getRemoteAddr())) {
            throw new IllegalStateException("Local tools answer only to this computer");
        }
    }

    @PostMapping("/local/businesses/{businessId}/extras/{extra}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void grant(@PathVariable UUID businessId, @PathVariable PaidExtra extra, HttpServletRequest request) {
        requireLocal(request);
        extras.grant(businessId, extra, UUID.randomUUID());
    }

    @PostMapping("/local/businesses/{businessId}/branches/{count}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void allowBranches(@PathVariable UUID businessId, @PathVariable int count, HttpServletRequest request) {
        requireLocal(request);
        branches.setAllowed(businessId, count);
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
