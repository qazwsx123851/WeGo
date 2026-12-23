package com.wego.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Text")
class TextTest {

    @Test
    @DisplayName("blankToNull: a field left empty is no value; anything else loses the white space around it")
    void blankToNull() {
        assertThat(Text.blankToNull(null)).isNull();
        assertThat(Text.blankToNull("")).isNull();
        assertThat(Text.blankToNull(" \t\n")).isNull();
        assertThat(Text.blankToNull("  拉麵 一蘭  ")).isEqualTo("拉麵 一蘭");
    }
}
