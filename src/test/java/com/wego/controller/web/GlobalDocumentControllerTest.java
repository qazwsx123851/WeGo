package com.wego.controller.web;

import com.wego.dto.DocumentFilter;
import com.wego.dto.response.DocumentWithTripResponse;
import com.wego.dto.response.GlobalDocumentOverviewResponse;
import com.wego.dto.response.TripSummary;
import com.wego.entity.User;
import com.wego.security.UserPrincipal;
import com.wego.service.DocumentViewHelper;
import com.wego.service.GlobalDocumentService;
import com.wego.service.TripService;
import com.wego.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Pageable;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static com.wego.controller.web.LayoutAssertions.NAV_GLOBAL;
import static com.wego.controller.web.LayoutAssertions.usesPageLayout;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * Tests for GlobalDocumentController: the document page across trips, rendered.
 */
@WebMvcTest(GlobalDocumentController.class)
@Import(DocumentViewHelper.class)
@ActiveProfiles("test")
class GlobalDocumentControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private UserService userService;

    @MockBean
    private TripService tripService;

    @MockBean
    private GlobalDocumentService globalDocumentService;

    private UUID userId;
    private UUID tokyo;
    private UserPrincipal testPrincipal;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();
        tokyo = UUID.randomUUID();
        testPrincipal = new UserPrincipal(User.builder()
                .id(userId)
                .email("test@example.com")
                .nickname("Test User")
                .provider("google")
                .providerId("google-id")
                .build());
    }

    private RequestPostProcessor oauth2Login() {
        return SecurityMockMvcRequestPostProcessors.oauth2Login().oauth2User(testPrincipal);
    }

    private String body(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString().replaceAll("\\s+", " ");
    }

    private DocumentWithTripResponse doc(UUID id, String name) {
        return DocumentWithTripResponse.builder().id(id).description(name).originalFileName("file.pdf")
                .mimeType("application/pdf").fileSize(1024 * 1024).category("tickets")
                .tripId(tokyo).tripTitle("東京四天").uploadedByName("小美").build();
    }

    private void holds(List<DocumentWithTripResponse> shown, long total) {
        when(globalDocumentService.getOverview(eq(userId), any(), any(Pageable.class)))
                .thenReturn(GlobalDocumentOverviewResponse.builder().documents(shown).totalDocuments(total)
                        .totalStorageBytes(total * 1024 * 1024).build());
        when(globalDocumentService.getUserTripsWithDocuments(userId)).thenReturn(total == 0 ? List.of()
                : List.of(TripSummary.builder().id(tokyo).title("東京四天").documentCount(total).build()));
    }

    @Test
    @DisplayName("GET /documents: a trip's documents under its name; each leads to the trip's document page")
    void showDocumentOverview_listsByTrip() throws Exception {
        UUID ticket = UUID.randomUUID();
        holds(List.of(doc(ticket, "機票")), 1);

        ResultActions result = mockMvc.perform(get("/documents").with(oauth2Login()))
                .andExpect(status().isOk())
                .andExpect(view().name("document/global-overview"))
                .andExpect(usesPageLayout(NAV_GLOBAL, "documents"));
        String page = body(result);

        assertThat(page).contains("data-ui=\"v3\"").contains("data-page=\"all-documents\"");
        assertThat(page).contains("1 份文件，共 1 MB");
        assertThat(page).contains("href=\"/trips/" + tokyo + "/documents\"");
        assertThat(page).contains("href=\"/trips/" + tokyo + "/documents/" + ticket + "\"");
        assertThat(page).contains("機票").contains("PDF　1 MB　小美上傳");
        assertThat(page).contains("data-testid=\"document-search-form\"");
        assertThat(page).doesNotContain("data-testid=\"document-shelf-more\"").doesNotContain("data-testid=\"empty-state\"");
    }

    @Test
    @DisplayName("GET /documents: a trip with more than a few shows the latest and a link to the rest")
    void showDocumentOverview_linksToTheRest() throws Exception {
        List<DocumentWithTripResponse> many = new ArrayList<>();
        for (int i = 1; i <= 8; i++) {
            many.add(doc(UUID.randomUUID(), "文件 " + i));
        }
        holds(many, 8);

        String page = body(mockMvc.perform(get("/documents").with(oauth2Login())).andExpect(status().isOk()));

        assertThat(page).contains("文件 5").doesNotContain("文件 6");
        assertThat(page).contains("data-testid=\"document-shelf-more\"").contains("看全部 8 份");
    }

    @Test
    @DisplayName("GET /documents?search=: the term reaches the service trimmed; the page says what was found")
    void showDocumentOverview_search() throws Exception {
        holds(List.of(doc(UUID.randomUUID(), "機票")), 6);

        String page = body(mockMvc.perform(get("/documents").param("search", "  機票 ").with(oauth2Login()))
                .andExpect(status().isOk()));

        ArgumentCaptor<DocumentFilter> filter = ArgumentCaptor.forClass(DocumentFilter.class);
        verify(globalDocumentService).getOverview(eq(userId), filter.capture(), any(Pageable.class));
        assertThat(filter.getValue().getSearch()).isEqualTo("機票");
        assertThat(filter.getValue().getTripId()).isNull();

        assertThat(page).contains("「機票」找到 1 份").contains("data-testid=\"document-filter-clear\"");
        assertThat(page).contains("value=\"機票\"").contains("1 份符合");
        assertThat(page).doesNotContain("data-testid=\"document-overview-summary\"");
    }

    @Test
    @DisplayName("GET /documents?search=: nothing matches: said so, with the way back to everything")
    void showDocumentOverview_searchFindsNothing() throws Exception {
        holds(List.of(), 6);

        String page = body(mockMvc.perform(get("/documents").param("search", "護照").with(oauth2Login()))
                .andExpect(status().isOk()));

        assertThat(page).contains("「護照」找到 0 份").contains("找不到符合的文件")
                .contains("data-testid=\"document-search-clear\"");
        assertThat(page).doesNotContain("data-testid=\"document-shelf\"");
    }

    @Test
    @DisplayName("GET /documents?search=: a blank term is no search; a very long one is cut")
    void showDocumentOverview_searchTerm() throws Exception {
        holds(List.of(), 0);

        mockMvc.perform(get("/documents").param("search", "   ").with(oauth2Login())).andExpect(status().isOk());
        mockMvc.perform(get("/documents").param("search", "長".repeat(150)).with(oauth2Login())).andExpect(status().isOk());

        ArgumentCaptor<DocumentFilter> filter = ArgumentCaptor.forClass(DocumentFilter.class);
        verify(globalDocumentService, org.mockito.Mockito.times(2)).getOverview(eq(userId), filter.capture(), any(Pageable.class));
        assertThat(filter.getAllValues().get(0).getSearch()).isNull();
        assertThat(filter.getAllValues().get(1).getSearch()).hasSize(GlobalDocumentController.SEARCH_MAX);
    }

    @Test
    @DisplayName("GET /documents: no documents anywhere: the empty state, and no search")
    void showDocumentOverview_empty() throws Exception {
        holds(List.of(), 0);

        String page = body(mockMvc.perform(get("/documents").with(oauth2Login())).andExpect(status().isOk()));

        assertThat(page).contains("data-testid=\"empty-state\"").contains("還沒有文件")
                .contains("data-testid=\"document-overview-trips\"");
        assertThat(page).doesNotContain("data-testid=\"document-search-form\"");
    }

    @Test
    @DisplayName("GET /documents: signing in is required")
    void showDocumentOverview_notAuthenticated_shouldRedirect() throws Exception {
        mockMvc.perform(get("/documents"))
                .andExpect(status().is3xxRedirection());
    }
}
