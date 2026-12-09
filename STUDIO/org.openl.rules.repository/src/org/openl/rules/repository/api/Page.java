package org.openl.rules.repository.api;

import java.util.Objects;

/**
 * Vanilla implementation of pagination that requires {@code page} and {@code size} parameters. Page offset is
 * auto-calculated from {@code page * size}.
 *
 * @author Vladyslav Pikus
 * @see Offset
 */
public final class Page extends Pageable {

    private final int pageNumber;

    private Page(int page, int size) {
        super(size);
        if (page < 0) {
            throw new IllegalArgumentException("Page number must be greater or equal 0.");
        }
        this.pageNumber = page;
    }

    /**
     * Returns the page to be returned.
     *
     * @return page number
     */
    @Override
    public int getPageNumber() {
        return pageNumber;
    }

    /**
     * Returns the offset to be taken according to the underlying page and page size.
     *
     * <p>An offset larger than {@link Integer#MAX_VALUE} is {@link Integer#MAX_VALUE}, past the end of any data.
     *
     * @return data offset
     */
    @Override
    public int getOffset() {
        return (int) Math.min((long) pageNumber * getPageSize(), Integer.MAX_VALUE);
    }

    public static Page of(int page, int pageSize) {
        return new Page(page, pageSize);
    }

    @Override
    public boolean equals(Object o) {
        return this == o || o instanceof Page page1 && super.equals(o) && pageNumber == page1.pageNumber;
    }

    @Override
    public int hashCode() {
        return Objects.hash(super.hashCode(), pageNumber);
    }
}
