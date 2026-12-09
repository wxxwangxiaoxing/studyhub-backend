package com.studyhub.common.api;

import lombok.Getter;

import java.util.Collections;
import java.util.List;

/**
 * Unified cursor-based pagination payload for real-time feeds.
 */
@Getter
public class CursorPageResult<T> {

    private final String nextCursor;
    private final boolean hasMore;
    private final List<T> items;

    private CursorPageResult(String nextCursor, boolean hasMore, List<T> items) {
        this.nextCursor = nextCursor;
        this.hasMore = hasMore;
        this.items = items == null ? Collections.emptyList() : items;
    }

    public static <T> CursorPageResult<T> of(List<T> items, String nextCursor, boolean hasMore) {
        return new CursorPageResult<>(nextCursor, hasMore, items);
    }

    public static <T> CursorPageResult<T> empty() {
        return new CursorPageResult<>(null, false, Collections.emptyList());
    }
}
