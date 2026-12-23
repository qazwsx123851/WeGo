package com.wego.controller.web;

import com.wego.exception.ForbiddenException;
import com.wego.exception.ResourceNotFoundException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PagePartTest {

    @Test
    @DisplayName("a part that loads is what it is")
    void loaded() {
        assertThat(PagePart.orNull("the forecast", () -> "晴")).isEqualTo("晴");
    }

    @Test
    @DisplayName("a part that fails is left out: null, and the page goes on")
    void failed() {
        assertThat(PagePart.<String>orNull("the forecast", () -> {
            throw new IllegalStateException("upstream is down");
        })).isNull();
    }

    @Test
    @DisplayName("\"you may not see this\" and \"it is gone\" are not a missing part: they answer for the whole page")
    void refusedOrGone() {
        assertThatThrownBy(() -> PagePart.orNull("the settlement", () -> {
            throw new ForbiddenException("你沒有權限查看這個行程。");
        })).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> PagePart.orNull("the settlement", () -> {
            throw new ResourceNotFoundException("Trip", "x");
        })).isInstanceOf(ResourceNotFoundException.class);
    }
}
