package com.businessplatform.event.adapter.in;

import com.businessplatform.identity.AuthenticatedPerson;
import com.businessplatform.team.BusinessAccess;
import java.util.UUID;
import org.springframework.http.MediaType;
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
    SseEmitter live(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId) {
        access.enter(person, businessId);
        return channel.open(businessId);
    }
}
