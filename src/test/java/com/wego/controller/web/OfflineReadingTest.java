package com.wego.controller.web;

import com.wego.config.FeatureFlags;
import com.wego.entity.User;
import com.wego.security.UserPrincipal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.ModelAndView;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * @contract
 *   - tests: OfflineReading — which answers are marked as keepable on the reader's
 *            device, and when the layout is told to register the service worker
 */
@DisplayName("OfflineReading")
class OfflineReadingTest {

    private static final String TRIP = "/trips/0b7e0d3a-5c1f-4a53-9f0e-2f1c6a7d8e90";

    private final UUID userId = UUID.randomUUID();
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @AfterEach
    void signOut() {
        SecurityContextHolder.clearContext();
    }

    private static OfflineReading reading(boolean on) {
        return new OfflineReading(new FeatureFlags(true, on, true));
    }

    private void signIn() {
        UserPrincipal principal = new UserPrincipal(User.builder().id(userId).email("ada@example.com").nickname("Ada").build());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
    }

    private ModelAndView handle(OfflineReading reading, String method, String path, ModelAndView view) {
        reading.postHandle(new MockHttpServletRequest(method, path), response, new Object(), view);
        return view;
    }

    @ParameterizedTest
    @ValueSource(strings = {"/trips", TRIP, TRIP + "/activities", TRIP + "/activities/5", TRIP + "/expenses/statistics",
        TRIP + "/activities/weather"})
    @DisplayName("a trip's page, a part of one, and the list of trips may be kept: marked with a name for the reader")
    void keepable(String path) {
        signIn();

        ModelAndView view = handle(reading(true), "GET", path, new ModelAndView("trip/view"));

        assertThat(response.getHeader(OfflineReading.HEADER)).isEqualTo(OfflineReading.ownerOf(userId));
        assertThat(view.getModel()).containsEntry("offlineWorker", "/sw.js");
    }

    @ParameterizedTest
    @ValueSource(strings = {"/trips/create", TRIP + "/edit", TRIP + "/todos/new", TRIP + "/activities/5/edit",
        TRIP + "/activities/5/duplicate", TRIP + "/activities/optimize", TRIP + "/documents/upload",
        "/profile", "/expenses", "/documents", "/"})
    @DisplayName("a form, and a page that is no trip's, are not kept — but the page still registers the worker")
    void notKeepable(String path) {
        signIn();

        ModelAndView view = handle(reading(true), "GET", path, new ModelAndView("some/view"));

        assertThat(response.getHeader(OfflineReading.HEADER)).isNull();
        assertThat(view.getModel()).containsEntry("offlineWorker", "/sw.js");
    }

    @Test
    @DisplayName("a page with a message meant to be seen once is not kept")
    void flashMessage() {
        signIn();

        handle(reading(true), "GET", TRIP + "/todos", new ModelAndView("todo/list").addObject("success", "已新增待辦"));
        assertThat(response.getHeader(OfflineReading.HEADER)).isNull();

        handle(reading(true), "GET", TRIP + "/todos", new ModelAndView("todo/list").addObject("error", "找不到這項待辦"));
        assertThat(response.getHeader(OfflineReading.HEADER)).isNull();
    }

    @Test
    @DisplayName("only a GET answered 200 is kept: not the answer to a form, not an error")
    void onlyGoodGets() {
        signIn();

        handle(reading(true), "POST", TRIP + "/todos", new ModelAndView("todo/fragments :: board-update"));
        assertThat(response.getHeader(OfflineReading.HEADER)).isNull();

        response.setStatus(422);
        handle(reading(true), "GET", TRIP + "/todos", new ModelAndView("todo/list"));
        assertThat(response.getHeader(OfflineReading.HEADER)).isNull();
    }

    @Test
    @DisplayName("a redirect, and an answer without a view, are left alone")
    void noView() {
        signIn();

        ModelAndView redirect = handle(reading(true), "GET", TRIP, new ModelAndView("redirect:/trips"));
        assertThat(redirect.getModel()).isEmpty();
        reading(true).postHandle(new MockHttpServletRequest("GET", TRIP), response, new Object(), null);
        handle(reading(true), "GET", TRIP, new ModelAndView());

        assertThat(response.getHeader(OfflineReading.HEADER)).isNull();
    }

    @Test
    @DisplayName("nobody signed in: nothing is kept and no worker is registered")
    void visitor() {
        ModelAndView nobody = handle(reading(true), "GET", "/trips", new ModelAndView("trip/list"));
        assertThat(nobody.getModel()).isEmpty();

        SecurityContextHolder.getContext().setAuthentication(new AnonymousAuthenticationToken(
                "key", "anonymousUser", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS")));
        ModelAndView anonymous = handle(reading(true), "GET", "/trips", new ModelAndView("trip/list"));
        assertThat(anonymous.getModel()).isEmpty();

        assertThat(response.getHeader(OfflineReading.HEADER)).isNull();
    }

    @Test
    @DisplayName("turned off: nothing is marked and the layout is not told about a worker")
    void turnedOff() {
        signIn();

        ModelAndView view = handle(reading(false), "GET", TRIP, new ModelAndView("trip/view"));

        assertThat(response.getHeader(OfflineReading.HEADER)).isNull();
        assertThat(view.getModel()).isEmpty();
    }

    @Test
    @DisplayName("the name for a reader is the same every time, differs between people, and does not contain the id")
    void owner() {
        UUID other = UUID.randomUUID();

        assertThat(OfflineReading.ownerOf(userId)).isEqualTo(OfflineReading.ownerOf(userId)).matches("[0-9a-f]{24}");
        assertThat(OfflineReading.ownerOf(userId)).isNotEqualTo(OfflineReading.ownerOf(other));
        assertThat(userId.toString().replace("-", "")).doesNotContain(OfflineReading.ownerOf(userId).substring(0, 12));
    }
}
