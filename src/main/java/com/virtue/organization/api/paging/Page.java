package com.virtue.organization.api.paging;

import java.util.List;

/**
 * A page of results and the cursor for the next one.
 *
 * <p>Cursor based rather than offset based: offsets skip or repeat rows when the
 * underlying data changes between pages, which for an audit-sensitive system is
 * a correctness problem rather than a cosmetic one.
 *
 * @param nextCursor null when this is the last page
 */
public record Page<T>(List<T> items, String nextCursor) {

    public static <T> Page<T> of(List<T> items, String nextCursor) {
        return new Page<>(items, nextCursor);
    }

    public static <T> Page<T> last(List<T> items) {
        return new Page<>(items, null);
    }
}
