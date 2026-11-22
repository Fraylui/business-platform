package com.businessplatform.event;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/** Something that happened in a business. Its id grows with time, so consumers read in order. */
public record BusinessEvent(
        UUID id, String type, Instant occurredAt, String subjectType, UUID subjectId, UUID actorId, UUID branchId, Map<String, Object> payload) {}
