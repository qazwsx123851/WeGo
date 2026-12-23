package com.wego.controller.web;

import tools.jackson.databind.ObjectMapper;
import com.wego.dto.response.TripResponse;
import com.wego.entity.Role;
import com.wego.entity.User;
import com.wego.exception.ForbiddenException;
import com.wego.exception.ResourceNotFoundException;
import com.wego.service.TripService;
import com.wego.testsupport.TestUsers;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ConcurrentModel;
import org.springframework.ui.Model;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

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
    @DisplayName("closeSheet: the changed part is swapped in, and the message travels in the header as plain ASCII and reads back unchanged")
    void closeSheet_shouldRetargetAndWriteAnAsciiHeaderThatIsJson() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        String message = "已新增「換日圓」\\ \"quoted\"\n第二行";

        String answer = controller.closeSheet(response, message, "#todo-list", "todo/fragments :: board");

        assertThat(answer).isEqualTo("todo/fragments :: board");
        assertThat(response.getHeader("HX-Retarget")).isEqualTo("#todo-list");
        assertThat(response.getHeader("HX-Reswap")).isEqualTo("outerHTML");
        String header = response.getHeader("HX-Trigger");
        assertThat(header).matches("[\\x20-\\x7e]+");
        assertThat(new ObjectMapper().readTree(header).path(BaseWebController.SHEET_DONE_EVENT).path("message").asString())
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
        assertThat(new ObjectMapper().readTree(header).path(BaseWebController.NOTICE_EVENT).path("message").asString())
                .isEqualTo(message);
    }

    @Test
    @DisplayName("openSheet(…).over: htmx gets what is in the sheet alone; any other request the page, filled, with the sheet open")
    void sheetOverItsPage() {
        MockHttpServletRequest htmx = new MockHttpServletRequest();
        htmx.addHeader("HX-Request", "true");
        Model model = new ConcurrentModel();
        int[] filled = {0};

        String alone = controller.openSheet(model, "todo/fragments :: editor", "新增待辦", "/trips/1/todos")
                .over("todo/list", htmx, () -> filled[0]++);
        assertThat(alone).isEqualTo("todo/fragments :: editor");
        assertThat(filled[0]).isZero();

        String page = controller.openSheet(model, "todo/fragments :: editor", "新增待辦", "/trips/1/todos")
                .over("todo/list", new MockHttpServletRequest(), () -> filled[0]++);
        assertThat(page).isEqualTo("todo/list");
        assertThat(filled[0]).isEqualTo(1);
        assertThat(model.getAttribute("sheetView")).isEqualTo("todo/fragments :: editor");
        assertThat(model.getAttribute("sheetTitle")).isEqualTo("新增待辦");
        assertThat(model.getAttribute("sheetCloseHref")).isEqualTo("/trips/1/todos");
    }

    @Nested
    @DisplayName("openTrip: the person and the trip of the request, or the refusal")
    class OpenTheTrip {

        private final UUID tripId = UUID.randomUUID();
        private final User ming = TestUsers.user("小明");
        private final TripService trips = mock(TripService.class);

        OpenTheTrip() {
            controller.tripService = trips;
        }

        private TripResponse tripWith(Role mine) {
            TripResponse trip = new TripResponse();
            trip.setId(tripId);
            trip.setMembers(mine == null ? List.of() : List.of(
                    TripResponse.MemberSummary.builder().userId(ming.getId()).role(mine).build()));
            return trip;
        }

        @Test
        @DisplayName("nobody signed in is its own refusal, before any trip is asked for")
        void nobody() {
            assertThatThrownBy(() -> controller.openTrip(tripId, null)).isInstanceOf(SignInNeededException.class);
            verifyNoInteractions(trips);
        }

        @Test
        @DisplayName("no such trip and a trip one may not see are the same refusal")
        void unavailable() {
            when(trips.getTrip(tripId, ming.getId()))
                    .thenThrow(new ResourceNotFoundException("Trip", tripId.toString()))
                    .thenThrow(new ForbiddenException("no"))
                    .thenReturn(null);

            for (int i = 0; i < 3; i++) {
                assertThatThrownBy(() -> controller.openTrip(tripId, TestUsers.principal(ming)))
                        .isInstanceOf(TripUnavailableException.class);
            }
        }

        @Test
        @DisplayName("a failure to read the trip is not \"no such trip\": it goes on as it is")
        void failure() {
            when(trips.getTrip(tripId, ming.getId())).thenThrow(new IllegalStateException("database down"));

            assertThatThrownBy(() -> controller.openTrip(tripId, TestUsers.principal(ming)))
                    .isInstanceOf(IllegalStateException.class);
        }

        @Test
        @DisplayName("the trip opens with the person's place in it: an editor may edit and is not the owner")
        void editor() {
            when(trips.getTrip(tripId, ming.getId())).thenReturn(tripWith(Role.EDITOR));

            BaseWebController.OpenTrip open = controller.openTripToEdit(tripId, TestUsers.principal(ming), "/todos");

            assertThat(open.user()).isSameAs(ming);
            assertThat(open.tripId()).isEqualTo(tripId);
            assertThat(open.userId()).isEqualTo(ming.getId());
            assertThat(open.base()).isEqualTo("/trips/" + tripId);
            assertThat(open.canEdit()).isTrue();
            assertThat(open.isOwner()).isFalse();
        }

        @Test
        @DisplayName("a viewer, and someone who is not a member (a share link's reader), may open it; to edit, they are sent back and told why")
        void notToEdit() {
            when(trips.getTrip(tripId, ming.getId())).thenReturn(tripWith(Role.VIEWER), tripWith(Role.VIEWER), tripWith(null), tripWith(null));

            assertThat(controller.openTrip(tripId, TestUsers.principal(ming)).canEdit()).isFalse();
            assertThatThrownBy(() -> controller.openTripToEdit(tripId, TestUsers.principal(ming), "/todos"))
                    .isInstanceOfSatisfying(SentBackException.class, sent -> {
                        assertThat(sent.page()).isEqualTo("/trips/" + tripId + "/todos");
                        assertThat(sent.getMessage()).isEqualTo(BaseWebController.VIEW_ONLY);
                    });

            BaseWebController.OpenTrip reader = controller.openTrip(tripId, TestUsers.principal(ming));
            assertThat(reader.me()).isNull();
            assertThat(reader.canEdit()).isFalse();
            assertThatThrownBy(() -> controller.openTripToEdit(tripId, TestUsers.principal(ming), "/todos"))
                    .isInstanceOf(SentBackException.class);
        }

        @Test
        @DisplayName("the owner may edit and is the owner")
        void owner() {
            when(trips.getTrip(tripId, ming.getId())).thenReturn(tripWith(Role.OWNER));

            BaseWebController.OpenTrip open = controller.openTripToEdit(tripId, TestUsers.principal(ming), "/todos");

            assertThat(open.canEdit()).isTrue();
            assertThat(open.isOwner()).isTrue();
        }
    }
}
