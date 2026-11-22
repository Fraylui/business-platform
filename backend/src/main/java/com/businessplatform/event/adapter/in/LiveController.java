package com.businessplatform.event.adapter.in;

import com.businessplatform.identity.AuthenticatedPerson;
import com.businessplatform.team.BusinessAccess;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/v1/businesses/{businessId}")
class LiveController {

    private final BusinessAccess access;
    private final LiveChannel channel;

    LiveController(BusinessAccess access, LiveChannel channel) {
        this.access = access;
        this.channel = channel;
    }

    /** A stream of "something changed" signals for the screens of one business; only its members may listen. */
    @GetMapping(path = "/live", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    ResponseEntity<SseEmitter> live(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId) {
        access.enter(person, businessId);
        // Proxies must pass each signal on at once: "no-transform" keeps compressors from holding the stream back,
        // and nginx reads X-Accel-Buffering.
        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, "no-cache, no-transform")
                .header("X-Accel-Buffering", "no")
                .body(channel.open(businessId));
    }
}
