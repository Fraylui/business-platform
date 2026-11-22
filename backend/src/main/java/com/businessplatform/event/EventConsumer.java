package com.businessplatform.event;

import java.util.UUID;

/**
 * Something that reacts to events, such as the rules engine. It must tolerate seeing an event twice (after a crash
 * between handling and saving the cursor): use the event id to skip repeats.
 */
public interface EventConsumer {

    /** A stable, lowercase name with dashes; it keys the consumer's reading position in every business. */
    String name();

    void handle(UUID businessId, BusinessEvent event);
}
