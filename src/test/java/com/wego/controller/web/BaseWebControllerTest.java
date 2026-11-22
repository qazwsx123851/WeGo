package com.wego.controller.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("BaseWebController")
class BaseWebControllerTest {

    private final BaseWebController controller = new BaseWebController() { };

    @Test
    @DisplayName("isHtmx: only the header htmx sends counts")
    void isHtmx_shouldReadTheHeader() {
        MockHttpServletRequest htmx = new MockHttpServletRequest();
        htmx.addHeader("HX-Request", "true");
        MockHttpServletRequest other = new MockHttpServletRequest();
        other.addHeader("HX-Request", "false");

        assertThat(BaseWebController.isHtmx(htmx)).isTrue();
        assertThat(BaseWebController.isHtmx(other)).isFalse();
        assertThat(BaseWebController.isHtmx(new MockHttpServletRequest())).isFalse();
    }

    @Test
    @DisplayName("sheetDone: the message travels in the header as plain ASCII and reads back unchanged")
    void sheetDone_shouldWriteAnAsciiHeaderThatIsJson() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        String message = "已新增「換日圓」\\ \"quoted\"\n第二行";

        controller.sheetDone(response, message);

        String header = response.getHeader("HX-Trigger");
        assertThat(header).matches("[\\x20-\\x7e]+");
        assertThat(new ObjectMapper().readTree(header).path(BaseWebController.SHEET_DONE_EVENT).path("message").asText())
                .isEqualTo(message);
    }

    @Test
    @DisplayName("notice: the same way, under its own event, so the sheet stays open")
    void notice_shouldWriteAnAsciiHeaderThatIsJson() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        String message = "已把美香改成「檢視者」";

        controller.notice(response, message);

        String header = response.getHeader("HX-Trigger");
        assertThat(header).matches("[\\x20-\\x7e]+").doesNotContain(BaseWebController.SHEET_DONE_EVENT);
        assertThat(new ObjectMapper().readTree(header).path(BaseWebController.NOTICE_EVENT).path("message").asText())
                .isEqualTo(message);
    }
}
