package com.wego.controller.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What the error page says for each status.
 */
class ErrorPageTest {

    @ParameterizedTest
    @CsvSource({
            "400, 這個網址打不開",
            "401, 要先登入",
            "403, 你沒有這一頁的權限",
            "404, 找不到這一頁",
            "405, 這個網址不能直接開啟",
            "418, 這一頁打不開",
            "500, 我們這邊出了問題",
            "502, 現在連不上",
            "503, 現在連不上",
            "504, 現在連不上",
            "599, 我們這邊出了問題"
    })
    @DisplayName("each status says what happened")
    void of_status_shouldSayWhatHappened(int status, String title) {
        ErrorPage page = ErrorPage.of(status, "GET", "/trips");

        assertThat(page.status()).isEqualTo(status);
        assertThat(page.title()).isEqualTo(title);
        assertThat(page.text()).isNotBlank();
    }

    @Test
    @DisplayName("the statuses a person can tell apart have different words")
    void of_statuses_shouldNotShareATitle() {
        Set<String> titles = new HashSet<>();
        for (int status : List.of(400, 401, 403, 404, 405, 500, 503)) {
            titles.add(ErrorPage.of(status, "GET", "/trips").title());
        }

        assertThat(titles).hasSize(7);
    }

    @Test
    @DisplayName("only 401 leads to signing in")
    void of_signIn_shouldBeOnlyFor401() {
        assertThat(ErrorPage.of(401, "GET", "/trips").signIn()).isTrue();
        for (int status : List.of(400, 403, 404, 405, 500, 503)) {
            assertThat(ErrorPage.of(status, "GET", "/trips").signIn()).isFalse();
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {500, 502, 503, 504})
    @DisplayName("a failure on our side of a page that was being read can be tried again")
    void of_serverFailureOfGet_shouldOfferRetry(int status) {
        assertThat(ErrorPage.of(status, "GET", "/trips/1/expenses").retryHref()).isEqualTo("/trips/1/expenses");
        assertThat(ErrorPage.of(status, "get", "/trips").retryHref()).isEqualTo("/trips");
    }

    @Test
    @DisplayName("trying again is not offered for a mistake in the request, a change, or an unknown method")
    void of_others_shouldNotOfferRetry() {
        assertThat(ErrorPage.of(404, "GET", "/trips/1").retryHref()).isNull();
        assertThat(ErrorPage.of(403, "GET", "/trips/1").retryHref()).isNull();
        assertThat(ErrorPage.of(500, "POST", "/trips/1/todos").retryHref()).isNull();
        assertThat(ErrorPage.of(500, "DELETE", "/trips/1").retryHref()).isNull();
        assertThat(ErrorPage.of(500, null, "/trips").retryHref()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"//evil.example/path", "https://evil.example", "trips", "/\\evil.example", ""})
    @DisplayName("trying again never leads off this site")
    void of_pathNotOnThisSite_shouldNotOfferRetry(String path) {
        assertThat(ErrorPage.of(500, "GET", path).retryHref()).isNull();
    }

    @Test
    @DisplayName("a missing path gives no way to try again")
    void of_noPath_shouldNotOfferRetry() {
        assertThat(ErrorPage.of(500, "GET", null).retryHref()).isNull();
    }

    @Test
    @DisplayName("an action the app refused says so, without a way to try again")
    void refused_shouldSayTheActionWasNotDone() {
        ErrorPage page = ErrorPage.refused();

        assertThat(page.status()).isEqualTo(400);
        assertThat(page.title()).isEqualTo("這個動作沒有完成");
        assertThat(page.retryHref()).isNull();
        assertThat(page.signIn()).isFalse();
        assertThat(page.title()).isNotEqualTo(ErrorPage.of(400, "GET", "/trips").title());
    }
}
