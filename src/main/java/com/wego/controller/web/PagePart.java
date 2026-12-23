package com.wego.controller.web;

import com.wego.exception.ForbiddenException;
import com.wego.exception.ResourceNotFoundException;
import lombok.extern.slf4j.Slf4j;

import java.util.function.Supplier;

/**
 * A part of a page that the page can do without: the forecast above a day, one chart of
 * the statistics, a line of the overview. When it cannot be had the page is shown without
 * it (and says so where that matters) instead of failing whole.
 */
@Slf4j
final class PagePart {

    private PagePart() {
    }

    /**
     * Loads the part.
     *
     * @contract
     *   - pre: what names the part for the log: "the forecast for day 2 of trip …"
     *   - post: what source gives; null when it failed, with the failure and its stack
     *           trace in the log
     *   - throws: ForbiddenException and ResourceNotFoundException as they are: "you may
     *             not see this" and "it is gone" answer for the whole page, not for a part
     */
    static <T> T orNull(String what, Supplier<T> source) {
        try {
            return source.get();
        } catch (ForbiddenException | ResourceNotFoundException e) {
            throw e;
        } catch (RuntimeException e) {
            log.warn("Could not load {}; the page is shown without it", what, e);
            return null;
        }
    }
}
