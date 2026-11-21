package com.wego.controller.web;

import org.springframework.test.web.servlet.ResultMatcher;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;

/**
 * Assertions about the shared page layout (templates/fragments/layout.html).
 *
 * Every page is rendered inside that one layout. A page that stops using it loses the
 * skip link, the notification region and the navigation bar, so each web controller test
 * checks its pages with {@link #usesPageLayout(String)}.
 */
final class LayoutAssertions {

    static final String NAV_GLOBAL = "global";
    static final String NAV_TRIP = "trip";
    static final String NAV_NONE = "none";

    private LayoutAssertions() {
    }

    /**
     * @contract
     *   - pre: nav is one of NAV_GLOBAL, NAV_TRIP, NAV_NONE
     *   - post: matcher passes when the response body is a page rendered by the shared
     *           layout with that navigation kind, including the notification region
     */
    static ResultMatcher usesPageLayout(String nav) {
        return content().string(allOf(
                containsString("<body data-testid=\"app-shell\""),
                containsString("data-nav=\"" + nav + "\""),
                containsString("<wego-toast-region data-testid=\"toast-region\" id=\"toast-container\"")));
    }

    /** Flash values used by tests that check a page displays the server's messages. */
    static final String SAMPLE_SUCCESS = "測試用的成功訊息";
    static final String SAMPLE_ERROR = "測試用的錯誤訊息";

    /**
     * @contract
     *   - pre: the request carried SAMPLE_SUCCESS and SAMPLE_ERROR as `success` and `error`
     *   - post: matcher passes when the page shows both in the notification region
     */
    static ResultMatcher showsServerMessages() {
        return content().string(allOf(
                containsString("data-server-message=\"success\""),
                containsString("data-testid=\"toast-title\">" + SAMPLE_SUCCESS + "</span>"),
                containsString("data-server-message=\"error\""),
                containsString("data-testid=\"toast-title\">" + SAMPLE_ERROR + "</span>")));
    }

    /**
     * For pages that display the message in their own place (serverMessages=false).
     *
     * @contract
     *   - post: matcher passes when the notification region holds no server message,
     *           so the message is not shown twice
     */
    static ResultMatcher leavesServerMessagesToThePage() {
        return content().string(not(containsString("data-server-message=")));
    }
}
