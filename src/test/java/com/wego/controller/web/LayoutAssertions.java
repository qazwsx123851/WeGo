package com.wego.controller.web;

import org.springframework.test.web.servlet.ResultMatcher;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesRegex;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;

/**
 * Assertions about the shared page layout (templates/fragments/layout.html).
 *
 * Every page is rendered inside that one layout. A page that stops using it loses the
 * skip link, the notification region and the navigation bar, so each web controller test
 * checks its pages with {@link #usesPageLayout(String, String)} — which also checks that
 * the page shows the right navigation bar with the right item marked as current — or, for a
 * page without navigation, {@link #usesPageLayout(String)}.
 */
final class LayoutAssertions {

    static final String NAV_GLOBAL = "global";
    static final String NAV_TRIP = "trip";
    static final String NAV_NONE = "none";

    private LayoutAssertions() {
    }

    /**
     * For a page without a navigation bar (landing, login, invitation, error pages).
     *
     * @contract
     *   - pre: nav is NAV_NONE
     *   - post: matcher passes when the response body is a page rendered by the shared
     *           layout, including the notification region, and has no navigation bar;
     *           and nothing in it would be refused by the Content-Security-Policy
     */
    static ResultMatcher usesPageLayout(String nav) {
        return content().string(allOf(
                containsString("<body data-testid=\"app-shell\""),
                containsString("data-nav=\"" + nav + "\""),
                containsString("data-nav-kind=\"" + nav + "\""),
                containsString("<script src=\"/js/dist/first-paint"),
                containsString("<wego-toast-region data-testid=\"toast-region\" id=\"toast-container\""),
                not(containsString("<wego-nav")),
                obeysContentSecurityPolicy(),
                usesNoRetiredLibrary()));
    }

    /**
     * What the Content-Security-Policy (SecurityConfig) refuses, checked in the markup: a
     * script that is not a file of this origin, an event-handler attribute, a style
     * element, a stylesheet or script from a CDN.
     *
     * @contract
     *   - post: matcher passes when every script element has a src that starts with "/",
     *           and the page has no inline handler, no style element and no CDN address
     */
    static org.hamcrest.Matcher<String> obeysContentSecurityPolicy() {
        return allOf(
                not(matchesRegex("(?s).*<script(?![^>]*\\ssrc=\"/)[\\s>].*")),
                not(matchesRegex("(?s).*<[a-z][^>]*\\son[a-z]+=\".*")),
                not(containsString("<style")),
                not(containsString("cdn.jsdelivr.net")),
                not(containsString("unpkg.com")));
    }

    /**
     * The libraries the pages no longer use (CLAUDE.md, "一定要守的"): animations, date
     * pickers and charts are the project's own CSS, elements and server-made SVG.
     *
     * @contract
     *   - post: matcher passes when the page names none of anime.js, flatpickr, Lottie and
     *           Chart.js, and draws on no canvas
     */
    static org.hamcrest.Matcher<String> usesNoRetiredLibrary() {
        return allOf(
                not(containsString("animejs")),
                not(containsString("flatpickr")),
                not(containsString("lottie")),
                not(containsString("chart.js")),
                not(containsString("<canvas")));
    }

    /**
     * For a page with a navigation bar.
     *
     * @contract
     *   - pre: nav is NAV_GLOBAL or NAV_TRIP; item is one of that bar's items
     *          (global: trips, expenses, documents, profile;
     *           trip: overview, activities, expenses, documents, todos)
     *   - post: matcher passes when the page is rendered by the shared layout, shows that
     *           navigation bar, `item` is the one and only current item, and <html> says
     *           which bar and item the page belongs to (read by the page transition script);
     *           and the assistant (its button in the header, its sheet) is on the page
     *           exactly when the bar is a trip's
     */
    static ResultMatcher usesPageLayout(String nav, String item) {
        return result -> {
            showsLayoutAndNav(nav, item).match(result);
            String body = result.getResponse().getContentAsString();
            int entries = countOf(body, "data-testid=\"chat-toggle\"");
            int sheets = countOf(body, "<wego-sheet id=\"assistant\"");
            int expected = NAV_TRIP.equals(nav) ? 1 : 0;
            if (entries != expected || sheets != expected) {
                throw new AssertionError("Expected " + expected + " assistant (its button in the header and its sheet) on a page with the "
                        + nav + " navigation, found " + entries + " button(s) and " + sheets + " sheet(s)");
            }
        };
    }

    /**
     * The layout and the bar alone, for a page that shows a trip's bar without being a
     * page of a trip (the component page, /dev/ui).
     *
     * @contract
     *   - pre: as usesPageLayout(nav, item)
     *   - post: as usesPageLayout(nav, item), without the rule about the assistant
     */
    static ResultMatcher showsLayoutAndNav(String nav, String item) {
        return result -> {
            content().string(allOf(
                    containsString("<body data-testid=\"app-shell\""),
                    containsString("data-nav=\"" + nav + "\""),
                    // Where the page is on its bar, for the direction of page transitions
                    // (js/first-paint.entry.js reads these before the first frame)
                    containsString("data-nav-kind=\"" + nav + "\""),
                    containsString("data-nav-item=\"" + item + "\""),
                    containsString("<script src=\"/js/dist/first-paint"),
                    containsString("<wego-toast-region data-testid=\"toast-region\" id=\"toast-container\""),
                    obeysContentSecurityPolicy(),
                    usesNoRetiredLibrary()))
                    .match(result);
            showsNav(nav, item).match(result);
        };
    }

    /**
     * @contract
     *   - pre: endpoint is where the page's assistant sends a question; demo says whether
     *          the page belongs to the demo trip
     *   - post: matcher passes when the assistant's sheet names that endpoint; in the demo
     *           it also carries the number of questions and has no search of the web, on a
     *           trip the other way round
     */
    static ResultMatcher showsAssistant(String endpoint, boolean demo) {
        return content().string(allOf(
                containsString("data-endpoint=\"" + endpoint + "\""),
                demo ? containsString("data-limit=\"3\"") : not(containsString("data-limit=")),
                demo ? not(containsString("data-testid=\"chat-search-toggle\"")) : containsString("data-testid=\"chat-search-toggle\"")));
    }

    /**
     * @contract
     *   - pre: kind is NAV_GLOBAL or NAV_TRIP; current is one of that bar's items
     *   - post: matcher passes when the page has exactly one navigation bar, of that kind,
     *           with every item of that kind, and aria-current="page" on `current` only
     */
    static ResultMatcher showsNav(String kind, String current) {
        return result -> {
            String html = result.getResponse().getContentAsString();
            List<String> expected = NAV_TRIP.equals(kind)
                    ? List.of("overview", "activities", "expenses", "documents", "todos")
                    : List.of("trips", "expenses", "documents", "profile");

            assertThat(countOf(html, "<wego-nav")).as("navigation bars on the page").isEqualTo(1);
            Matcher bar = NAV_BAR.matcher(html);
            assertThat(bar.find()).as("<nav> element of the navigation").isTrue();
            assertThat(bar.group())
                    .contains("data-testid=\"nav-" + kind + "\"")
                    .contains("aria-label=\"" + (NAV_TRIP.equals(kind) ? "行程內導覽" : "全站導覽") + "\"");

            List<String> items = new ArrayList<>();
            List<String> currentItems = new ArrayList<>();
            Matcher link = NAV_LINK.matcher(html);
            while (link.find()) {
                Matcher id = NAV_ITEM_ID.matcher(link.group());
                if (!id.find()) {
                    continue;
                }
                assertThat(id.group(1)).as("kind of the navigation item").isEqualTo(kind);
                items.add(id.group(2));
                if (link.group().contains("aria-current=\"page\"")) {
                    currentItems.add(id.group(2));
                }
            }
            assertThat(items).as("items of the %s navigation", kind).containsExactlyElementsOf(expected);
            assertThat(currentItems).as("current item of the %s navigation", kind).containsExactly(current);
        };
    }

    private static final Pattern NAV_BAR = Pattern.compile("<nav class=\"ui-nav__bar\"[^>]*>");
    private static final Pattern NAV_LINK = Pattern.compile("<a class=\"ui-nav__item\"[^>]*>");
    private static final Pattern NAV_ITEM_ID = Pattern.compile("data-testid=\"nav-(global|trip)-([a-z]+)\"");

    private static int countOf(String text, String part) {
        int count = 0;
        for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + part.length())) {
            count++;
        }
        return count;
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
