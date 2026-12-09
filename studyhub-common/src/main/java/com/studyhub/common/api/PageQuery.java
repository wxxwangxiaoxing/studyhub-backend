package com.studyhub.common.api;

import lombok.Getter;
import lombok.Setter;

/**
 * Unified pagination query parameters with safe bounds clamping.
 */
@Getter
@Setter
public class PageQuery {

    public static final int DEFAULT_PAGE = 1;
    public static final int DEFAULT_SIZE = 10;
    public static final int MAX_SIZE = 50;

    private int page = DEFAULT_PAGE;
    private int size = DEFAULT_SIZE;
    private String sortBy;
    private String sortOrder = "DESC";

    public int clampPage() {
        return Math.max(DEFAULT_PAGE, page);
    }

    public int clampSize() {
        return Math.min(MAX_SIZE, Math.max(1, size));
    }

    public int getOffset() {
        return (clampPage() - 1) * clampSize();
    }

    public boolean isAsc() {
        return "ASC".equalsIgnoreCase(sortOrder);
    }
}
