package com.studyhub.common.api;

import lombok.Getter;

import java.util.Collections;
import java.util.List;

/**
 * Unified paginated response payload.
 */
@Getter
public class PageResult<T> {

    private final int page;
    private final int size;
    private final long total;
    private final int totalPages;
    private final boolean hasNext;
    private final List<T> items;

    private PageResult(int page, int size, long total, List<T> items) {
        this.page = page;
        this.size = size;
        this.total = Math.max(0L, total);
        this.totalPages = size <= 0 ? 0 : (int) Math.ceil((double) this.total / size);
        this.hasNext = page < this.totalPages;
        this.items = items == null ? Collections.emptyList() : items;
    }

    public static <T> PageResult<T> of(List<T> items, long total, PageQuery query) {
        int safePage = query == null ? PageQuery.DEFAULT_PAGE : query.clampPage();
        int safeSize = query == null ? PageQuery.DEFAULT_SIZE : query.clampSize();
        return new PageResult<>(safePage, safeSize, total, items);
    }

    public static <T> PageResult<T> of(List<T> items, long total, int page, int size) {
        int safePage = Math.max(PageQuery.DEFAULT_PAGE, page);
        int safeSize = Math.min(PageQuery.MAX_SIZE, Math.max(1, size));
        return new PageResult<>(safePage, safeSize, total, items);
    }

    public static <T> PageResult<T> empty(PageQuery query) {
        return of(Collections.emptyList(), 0L, query);
    }
}
