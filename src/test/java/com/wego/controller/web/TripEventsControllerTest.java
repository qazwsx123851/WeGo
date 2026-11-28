package com.wego.controller.web;

import com.wego.domain.permission.PermissionChecker;
import com.wego.entity.User;
import com.wego.security.UserPrincipal;
import com.wego.service.TripEventHub;
import com.wego.service.TripListener;
import com.wego.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * @contract
 *   - tests: TripEventsController — who may listen, what a page is sent first, and the
 *            answers that end the listening for good
 */
@WebMvcTest(TripEventsController.class)
@ActiveProfiles("test")
@DisplayName("TripEventsController")
class TripEventsControllerTest {

    private static final String TAB = "0123456789abcdef";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private TripEventHub hub;

    @MockitoBean
    private PermissionChecker permissionChecker;

    @MockitoBean
    private UserService userService;

    private UUID tripId;
    private UUID userId;
    private UserPrincipal principal;

    @BeforeEach
    void setUp() {
        tripId = UUID.randomUUID();
        userId = UUID.randomUUID();
        principal = new UserPrincipal(User.builder()
                .id(userId).email("test@example.com").nickname("小明").provider("google").providerId("google-id")
                .build());
        when(hub.position(tripId)).thenReturn("k3f9-12");
    }

    private MockHttpServletRequestBuilder listen(String query) {
        return get("/trips/" + tripId + "/events" + query)
                .with(oauth2Login().oauth2User(principal))
                .accept(MediaType.TEXT_EVENT_STREAM);
    }

    private void admitted() {
        when(permissionChecker.canView(tripId, userId)).thenReturn(true);
        when(hub.subscribe(eq(tripId), eq(userId), any(), any()))
                .thenReturn(Optional.of(mock(TripEventHub.Subscription.class)));
    }

    @Test
    @DisplayName("a member is connected and told at once where the trip stands and how long to wait before connecting again")
    void connected() throws Exception {
        admitted();

        MvcResult result = mockMvc.perform(listen("?tab=" + TAB))
                .andExpect(request().asyncStarted())
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().string("X-Accel-Buffering", "no"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM))
                .andReturn();

        String sent = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(sent).matches("retry:[3-6]\\d{3}\nevent:hello\ndata:\\{\"at\":\"k3f9-12\"}\n\n");
        verify(hub).subscribe(eq(tripId), eq(userId), eq(TAB), any(TripListener.class));
    }

    @Test
    @DisplayName("what the hub tells the page afterwards is written as events; a beat is a comment")
    void events() throws Exception {
        admitted();
        MvcResult result = mockMvc.perform(listen("?tab=" + TAB)).andExpect(request().asyncStarted()).andReturn();
        ArgumentCaptor<TripListener> listener = ArgumentCaptor.forClass(TripListener.class);
        verify(hub).subscribe(eq(tripId), eq(userId), eq(TAB), listener.capture());
        int greeting = result.getResponse().getContentAsString(StandardCharsets.UTF_8).length();

        listener.getValue().changed("route", "阿哲", "k3f9-13");
        listener.getValue().beat();

        String sent = result.getResponse().getContentAsString(StandardCharsets.UTF_8).substring(greeting);
        assertThat(sent).startsWith("event:changed\ndata:{");
        assertThat(sent).contains("\"area\":\"route\"").contains("\"by\":\"阿哲\"").contains("\"at\":\"k3f9-13\"");
        assertThat(sent).endsWith("}\n\n:beat\n\n");
    }

    @Test
    @DisplayName("a tab's name that does not look like one is not passed on")
    void oddTab() throws Exception {
        admitted();

        for (String query : new String[] {"", "?tab=short", "?tab=has%20space%20in%20it", "?tab=%3Cscript%3E12345678"}) {
            mockMvc.perform(listen(query)).andExpect(request().asyncStarted());
        }

        verify(hub, org.mockito.Mockito.times(4)).subscribe(eq(tripId), eq(userId), isNull(), any());
        assertThat(TripEventsController.tabOf(TAB)).isEqualTo(TAB);
        assertThat(TripEventsController.tabOf("a".repeat(65))).isNull();
    }

    @Test
    @DisplayName("someone who may not see the trip gets 404, nothing is subscribed and the session is left alone")
    void notAMember() throws Exception {
        when(permissionChecker.canView(tripId, userId)).thenReturn(false);
        MockHttpSession session = new MockHttpSession();

        mockMvc.perform(listen("?tab=" + TAB).session(session))
                .andExpect(status().isNotFound())
                .andExpect(request().asyncNotStarted())
                .andExpect(content().string(""));

        verify(hub, never()).subscribe(any(), any(), any(), any());
        assertThat(Collections.list(session.getAttributeNames()))
                .as("no message is left for the next page")
                .noneMatch(name -> name.toLowerCase().contains("flash") || name.equals("error"));
    }

    @Test
    @DisplayName("a member with too many pages listening gets 204, which tells the browser not to try again")
    void tooMany() throws Exception {
        when(permissionChecker.canView(tripId, userId)).thenReturn(true);
        when(hub.subscribe(eq(tripId), eq(userId), any(), any())).thenReturn(Optional.empty());

        mockMvc.perform(listen("?tab=" + TAB))
                .andExpect(status().isNoContent())
                .andExpect(request().asyncNotStarted());
    }

    @Test
    @DisplayName("nobody signed in is sent to sign in, and nothing is subscribed")
    void signedOut() throws Exception {
        mockMvc.perform(get("/trips/" + tripId + "/events").accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(status().is3xxRedirection());

        verify(hub, never()).subscribe(any(), any(), any(), any());
    }
}
