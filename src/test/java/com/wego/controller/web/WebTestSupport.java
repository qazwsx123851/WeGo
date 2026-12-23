package com.wego.controller.web;

import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.ResultMatcher;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What the tests of the pages read from an answer.
 */
final class WebTestSupport {

    private WebTestSupport() {
    }

    /**
     * @contract
     *   - post: the response body with runs of whitespace collapsed to one space, so a
     *           line break inside a tag does not matter to what a test looks for
     */
    static String body(ResultActions result) throws Exception {
        return body(result.andReturn());
    }

    /** The same, of an answer already taken. */
    static String body(MvcResult result) throws Exception {
        return result.getResponse().getContentAsString().replaceAll("\\s+", " ");
    }

    /**
     * The message the page shows when the sheet closes.
     *
     * @contract
     *   - pre: the answer carries HX-Trigger with BaseWebController.SHEET_DONE_EVENT
     *   - post: that event's message; fails when the header is missing or is not plain
     *           ASCII (a header cannot carry anything else: the message is escaped JSON)
     */
    static String sheetDoneMessage(MvcResult result) throws Exception {
        String header = result.getResponse().getHeader("HX-Trigger");
        assertThat(header).as("HX-Trigger").isNotNull().matches("[\\x20-\\x7e]+");
        return new ObjectMapper().readTree(header).path(BaseWebController.SHEET_DONE_EVENT).path("message").asString();
    }

    /**
     * The person was sent back to a page of theirs and told why.
     *
     * @contract
     *   - post: passes when the answer leads to page — a redirect, or for an htmx request
     *           a 200 whose HX-Redirect names it — and the `error` message for that page
     *           is reason
     */
    static ResultMatcher sentBack(String page, String reason) {
        return result -> {
            String told = result.getResponse().getHeader("HX-Redirect");
            if (told != null) {
                assertThat(result.getResponse().getStatus()).as("status of an htmx answer").isEqualTo(200);
                assertThat(told).as("HX-Redirect").isEqualTo(page);
            } else {
                assertThat(result.getResponse().getStatus()).as("status").isEqualTo(302);
                assertThat(result.getResponse().getRedirectedUrl()).as("redirect").isEqualTo(page);
            }
            assertThat(result.getFlashMap().get("error")).as("the message for the page").isEqualTo(reason);
        };
    }
}
