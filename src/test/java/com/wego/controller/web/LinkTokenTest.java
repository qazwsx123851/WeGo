package com.wego.controller.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("LinkToken: what can be the token of an invite or share link")
class LinkTokenTest {

    @Test
    @DisplayName("URL-safe Base64, up to 64 characters")
    void valid() {
        assertThat(LinkToken.looksValid("Ab3_-xYz")).isTrue();
        assertThat(LinkToken.looksValid("a".repeat(64))).isTrue();
    }

    @Test
    @DisplayName("nothing, too long, or with any other character is not a token")
    void invalid() {
        assertThat(LinkToken.looksValid(null)).isFalse();
        assertThat(LinkToken.looksValid("")).isFalse();
        assertThat(LinkToken.looksValid("a".repeat(65))).isFalse();
        assertThat(LinkToken.looksValid("abc/../def")).isFalse();
        assertThat(LinkToken.looksValid("abc def")).isFalse();
        assertThat(LinkToken.looksValid("abc<script>")).isFalse();
        assertThat(LinkToken.looksValid("abc\n")).isFalse();
    }
}
