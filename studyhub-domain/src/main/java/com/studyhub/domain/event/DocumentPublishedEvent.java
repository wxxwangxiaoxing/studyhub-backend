package com.studyhub.domain.event;

import java.time.Instant;

/**
 * Emitted when a document is published or updated for local subscribers.
 */
public record DocumentPublishedEvent(
        String documentId,
        Long authorId,
        String title,
        String category,
        String attachmentKey,
        Long version,
        Instant occurredAt
) {
}
