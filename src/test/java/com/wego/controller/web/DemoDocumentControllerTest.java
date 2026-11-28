package com.wego.controller.web;

import com.wego.config.DemoWriteFilter;
import com.wego.config.SecurityConfig;
import com.wego.dto.response.DocumentResponse;
import com.wego.security.CustomOAuth2UserService;
import com.wego.service.DemoDataProvider;
import com.wego.service.DocumentViewHelper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import static com.wego.controller.web.LayoutAssertions.NAV_TRIP;
import static com.wego.controller.web.LayoutAssertions.usesPageLayout;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * Tests for {@link DemoDocumentController}: the sample trip's documents are the product's
 * own page, rendered for a visitor who is not signed in, with sample files this
 * application serves itself.
 */
@WebMvcTest(DemoDocumentController.class)
@Import({DemoDataProvider.class, SecurityConfig.class, DemoWriteFilter.class, DocumentViewHelper.class, ViewerTime.class})
@ActiveProfiles("test")
@DisplayName("DemoDocumentController")
class DemoDocumentControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DemoDataProvider demoDataProvider;

    @MockitoBean
    private CustomOAuth2UserService customOAuth2UserService;

    private List<DocumentResponse> documents() {
        return demoDataProvider.on(LocalDate.now(ZoneId.of("Asia/Taipei"))).getDemoDocuments();
    }

    private String body(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString().replaceAll("\\s+", " ");
    }

    @Test
    @DisplayName("GET /demo/trip/documents - the product's page with the sample documents under their stops")
    void page_rendersTheProductTemplate() throws Exception {
        ResultActions result = mockMvc.perform(get("/demo/trip/documents"))
                .andExpect(status().isOk())
                .andExpect(view().name("document/list"))
                .andExpect(usesPageLayout(NAV_TRIP, "documents"))
                .andExpect(model().attribute("isDemo", true))
                .andExpect(model().attribute("tripBase", "/demo/trip"));
        String page = body(result);

        DocumentViewHelper.Board board = (DocumentViewHelper.Board) result.andReturn().getModelAndView().getModel().get("board");
        assertThat(board.count()).isEqualTo(4);
        assertThat(board.groups()).extracting(DocumentViewHelper.Group::title)
                .containsExactly("出發前", "第 1 天", "渋谷 Sky 展望台", "teamLab Borderless");

        assertThat(page)
                .contains("data-page=\"documents\"", "data-demo", ">4 份文件<")
                .contains(">電子機票 TPE–NRT<", ">飯店訂房確認<", ">渋谷 Sky 入場券<", ">teamLab 門票<")
                // every link stays inside the demo; the way to upload is shown and asks to sign in (js/lib/demo.js)
                .contains("href=\"/demo/trip/documents/new\"", "href=\"/demo/trip/documents/" + documents().get(0).getId() + "\"")
                .contains("data-testid=\"nav-trip-documents\"")
                .doesNotContain("/trips/", "data-demo-cta");
    }

    @Test
    @DisplayName("the trip's navigation leads to the document page, not to a sign-in prompt")
    void nav_leadsToThePage() throws Exception {
        String page = body(mockMvc.perform(get("/demo/trip/documents")).andExpect(status().isOk()));

        assertThat(page).containsPattern("<a class=\"ui-nav__item\" href=\"/demo/trip/documents\"[^>]*data-testid=\"nav-trip-documents\"[^>]*aria-current=\"page\"");
    }

    @Test
    @DisplayName("GET /demo/trip/documents/{id} - htmx: a sample document in the sheet, shown from a file this application serves; no delete")
    void detail_fragment() throws Exception {
        DocumentResponse ticket = documents().get(2);

        String sheet = body(mockMvc.perform(get("/demo/trip/documents/" + ticket.getId()).header("HX-Request", "true"))
                .andExpect(status().isOk())
                .andExpect(view().name(DocumentWebController.DETAIL_FRAGMENT))
                .andExpect(model().attribute("canDelete", false)));

        assertThat(sheet.trim())
                .startsWith("<div class=\"grid gap-4\" data-testid=\"document-detail\" data-sheet-title=\"渋谷 Sky 入場券\"")
                .contains("<img src=\"/images/demo/shibuya-sky-ticket.png\"", "data-testid=\"document-detail-place\">渋谷 Sky 展望台（")
                .contains("href=\"/images/demo/shibuya-sky-ticket.png\" target=\"_blank\"")
                .doesNotContain("document-delete", "<html", "/trips/");
    }

    @Test
    @DisplayName("GET /demo/trip/documents/{id} - opened directly: the page with the sheet open; a PDF in a frame")
    void detail_direct() throws Exception {
        DocumentResponse flight = documents().get(0);

        String page = body(mockMvc.perform(get("/demo/trip/documents/" + flight.getId()))
                .andExpect(status().isOk())
                .andExpect(view().name("document/list"))
                .andExpect(model().attribute("sheetView", DocumentWebController.DETAIL_FRAGMENT))
                .andExpect(model().attribute("sheetCloseHref", "/demo/trip/documents")));

        assertThat(page).contains("id=\"document-list\"", "data-src=\"/images/demo/eticket.pdf\"");
    }

    @Test
    @DisplayName("an id that is not a sample document: 404")
    void detail_unknown() throws Exception {
        mockMvc.perform(get("/demo/trip/documents/" + UUID.randomUUID())).andExpect(status().isNotFound());
        mockMvc.perform(get("/demo/trip/documents/new")).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("every sample document's file exists, with the size the page says it has")
    void sampleFilesExist() throws Exception {
        for (DocumentResponse doc : documents()) {
            ClassPathResource file = new ClassPathResource("static" + doc.getFileUrl());
            assertThat(file.exists()).as(doc.getFileUrl()).isTrue();
            assertThat(file.contentLength()).as(doc.getFileUrl()).isEqualTo(doc.getFileSize());
        }
    }

    @Test
    @DisplayName("every sample document's stop is one of the sample trip's stops")
    void sampleStopsExist() {
        DemoDataProvider demo = demoDataProvider.on(LocalDate.now(ZoneId.of("Asia/Taipei")));
        for (DocumentResponse doc : demo.getDemoDocuments()) {
            if (doc.getRelatedActivityId() != null) {
                assertThat(demo.getAllDemoActivities()).as(doc.getDescription())
                        .anyMatch(stop -> stop.getId().equals(doc.getRelatedActivityId()));
                assertThat(doc.getRelatedActivityName()).isNotBlank();
            }
        }
    }

    @Test
    @DisplayName("nothing can be written: the upload form's address does not exist, and a post is refused")
    void nothingIsWritten() throws Exception {
        mockMvc.perform(get("/demo/trip/documents/new")).andExpect(status().is4xxClientError());
        mockMvc.perform(multipart("/demo/trip/documents").with(csrf())).andExpect(status().is3xxRedirection());
        mockMvc.perform(post("/demo/trip/documents/" + documents().get(0).getId() + "/delete").with(csrf()))
                .andExpect(status().is3xxRedirection());
    }
}
