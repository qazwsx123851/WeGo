package com.wego.controller.web;

import com.wego.dto.request.CreateDocumentRequest;
import com.wego.dto.response.ActivityResponse;
import com.wego.dto.response.DocumentResponse;
import com.wego.dto.response.PlaceResponse;
import com.wego.dto.response.TripResponse;
import com.wego.entity.Role;
import com.wego.entity.User;
import com.wego.exception.ForbiddenException;
import com.wego.exception.ResourceNotFoundException;
import com.wego.exception.ValidationException;
import com.wego.security.UserPrincipal;
import com.wego.service.ActivityService;
import com.wego.service.DocumentService;
import com.wego.service.DocumentViewHelper;
import com.wego.service.TripService;
import com.wego.service.UserService;
import com.wego.service.external.StorageException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import static com.wego.controller.web.LayoutAssertions.NAV_TRIP;
import static com.wego.controller.web.LayoutAssertions.usesPageLayout;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * Tests for {@link DocumentWebController}: the document page, the upload form and a
 * document's details in the page's sheet, uploading and deleting.
 *
 * Every test renders the real templates, so a fragment that does not fit what the
 * controller puts in the model fails here.
 */
@WebMvcTest(DocumentWebController.class)
@Import({DocumentViewHelper.class, ViewerTime.class})
@ActiveProfiles("test")
@DisplayName("DocumentWebController")
class DocumentWebControllerTest {

    private static final ZoneId TAIPEI = ZoneId.of("Asia/Taipei");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserService userService;

    @MockitoBean
    private TripService tripService;

    @MockitoBean
    private DocumentService documentService;

    @MockitoBean
    private ActivityService activityService;

    private UUID userId;
    private UUID otherId;
    private UUID tripId;
    private UserPrincipal testPrincipal;
    private LocalDate day;
    private ActivityResponse temple;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();
        otherId = UUID.randomUUID();
        tripId = UUID.randomUUID();

        User testUser = User.builder()
                .id(userId)
                .email("test@example.com")
                .nickname("小明")
                .avatarUrl("https://example.com/avatar.jpg")
                .provider("google")
                .providerId("google-id")
                .build();
        testPrincipal = new UserPrincipal(testUser);

        day = LocalDate.now(TAIPEI);
        temple = ActivityResponse.builder().id(UUID.randomUUID()).tripId(tripId).day(2).sortOrder(0)
                .startTime(LocalTime.of(10, 0)).place(PlaceResponse.builder().name("淺草寺").build()).build();
        when(activityService.getActivitiesByTrip(tripId, userId)).thenReturn(List.of(temple));
        as(Role.EDITOR);
    }

    /** The signed-in person's role on the trip; 美香 is the other member. */
    private void as(Role role) {
        TripResponse trip = TripResponse.builder()
                .id(tripId)
                .title("Tokyo Trip")
                .startDate(day.minusDays(1))
                .endDate(day.plusDays(2))
                .baseCurrency("JPY")
                .members(List.of(
                        TripResponse.MemberSummary.builder().userId(userId).nickname("小明").role(role).build(),
                        TripResponse.MemberSummary.builder().userId(otherId).nickname("美香")
                                .role(role == Role.OWNER ? Role.EDITOR : Role.OWNER).build()))
                .build();
        when(tripService.getTrip(tripId, userId)).thenReturn(trip);
    }

    private SecurityMockMvcRequestPostProcessors.OAuth2LoginRequestPostProcessor oidcLogin() {
        return SecurityMockMvcRequestPostProcessors.oauth2Login().oauth2User(testPrincipal);
    }

    private String body(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString().replaceAll("\\s+", " ");
    }

    private String page() {
        return "/trips/" + tripId + "/documents";
    }

    private MockHttpServletRequestBuilder htmx(MockHttpServletRequestBuilder request) {
        return request.header("HX-Request", "true").with(oidcLogin()).with(csrf());
    }

    private MockHttpServletRequestBuilder plain(MockHttpServletRequestBuilder request) {
        return request.with(oidcLogin()).with(csrf());
    }

    private String sheetDoneMessage(MvcResult result) throws Exception {
        String trigger = result.getResponse().getHeader("HX-Trigger");
        assertThat(trigger).isNotNull().contains(BaseWebController.SHEET_DONE_EVENT).isASCII();
        return new com.fasterxml.jackson.databind.ObjectMapper().readTree(trigger)
                .get(BaseWebController.SHEET_DONE_EVENT).get("message").asText();
    }

    private DocumentResponse doc(String name, String file, String mime, Integer relatedDay, UUID stopId, UUID by) {
        return DocumentResponse.builder().id(UUID.randomUUID()).tripId(tripId).description(name).originalFileName(file)
                .fileName(UUID.randomUUID() + ".bin").mimeType(mime).fileSize(1_258_291).category("tickets")
                .relatedDay(relatedDay).relatedActivityId(stopId).uploadedBy(by).uploadedByName(by.equals(userId) ? "小明" : "美香")
                .createdAt(Instant.parse("2026-04-01T02:00:00Z")).build();
    }

    private void has(DocumentResponse... documents) {
        when(documentService.getDocumentsByTrip(tripId, userId, false)).thenReturn(List.of(documents));
    }

    private MockMultipartFile pdf() {
        return new MockMultipartFile("file", "eticket.pdf", "application/pdf", "%PDF-1.4 sample".getBytes());
    }

    private MockMultipartHttpServletRequestBuilder upload(MockMultipartFile file) {
        MockMultipartHttpServletRequestBuilder request = multipart(page());
        return file != null ? request.file(file) : request;
    }

    @Nested
    @DisplayName("GET /documents")
    class PageTests {

        @Test
        @DisplayName("an open page asking again (X-WeGo-Refresh) gets the list and the summary, not a page")
        void page_refresh() throws Exception {
            has(doc("電子機票", "eticket.pdf", "application/pdf", null, null, userId));

            ResultActions result = mockMvc.perform(get(page()).with(oidcLogin()).header("X-WeGo-Refresh", "1"))
                    .andExpect(status().isOk())
                    .andExpect(view().name(DocumentWebController.UPDATE_FRAGMENT));

            assertThat(body(result))
                    .contains("id=\"document-list\"", "電子機票", "hx-swap-oob=\"true\"")
                    .contains("data-live-area=\"documents route\"", "data-live-href=\"" + page() + "\"")
                    .doesNotContain("<html");
        }

        @Test
        @DisplayName("the documents under the stop or day they are needed at, with the count and the space used")
        void page_listsByPlace() throws Exception {
            DocumentResponse flight = doc("電子機票", "eticket.pdf", "application/pdf", null, null, userId);
            DocumentResponse hotel = doc("訂房確認", "hotel.pdf", "application/pdf", 1, null, otherId);
            DocumentResponse ticket = doc(null, "sensoji.png", "image/png", null, temple.getId(), userId);
            has(ticket, hotel, flight);

            ResultActions result = mockMvc.perform(get(page()).with(oidcLogin()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("document/list"))
                    .andExpect(usesPageLayout(NAV_TRIP, "documents"))
                    .andExpect(model().attribute("canEdit", true))
                    .andExpect(model().attribute("tripBase", "/trips/" + tripId));
            String page = body(result);

            assertThat(page)
                    .contains("data-page=\"documents\"", "id=\"document-summary\"", "id=\"document-list\"")
                    .contains("data-testid=\"document-count\">3 份文件<", ">已用 3.6 MB，上限 100 MB<")
                    .containsSubsequence("data-group=\"before\"", ">出發前<", ">電子機票<",
                            "data-group=\"day-1\"", ">第 1 天<", ">訂房確認<",
                            "data-group=\"stop-" + temple.getId() + "\"", ">淺草寺<", ">sensoji.png<")
                    .contains(">PDF　1.2 MB　美香上傳<", ">圖片　1.2 MB　小明上傳<")
                    .contains("href=\"" + page() + "/" + flight.getId() + "\"", "data-sheet-link=\"true\"")
                    .contains("href=\"" + page() + "/new\"", "data-testid=\"document-upload-open\"")
                    .doesNotContain("data-testid=\"empty-state\"", "data-testid=\"document-space-warning\"", "data-fresh")
                    .doesNotContain("lottie", "document-list.js", "location.reload", "onclick=");
        }

        @Test
        @DisplayName("nothing yet, for someone who may edit: the empty state leads to the upload form; no summary")
        void page_empty_editor() throws Exception {
            has();

            String page = body(mockMvc.perform(get(page()).with(oidcLogin())).andExpect(status().isOk()));

            assertThat(page)
                    .contains("data-testid=\"empty-state\"", ">還沒有文件<", "data-testid=\"document-upload-first\"")
                    .contains("id=\"document-summary\" class=\"doc-sum\" data-testid=\"document-summary\" data-count=\"0\"")
                    .doesNotContain("data-testid=\"document-count\"", "data-testid=\"document-group\"");
        }

        @Test
        @DisplayName("someone who can only look: no way to upload, and the empty state says who can")
        void page_viewer() throws Exception {
            as(Role.VIEWER);
            has();

            String page = body(mockMvc.perform(get(page()).with(oidcLogin()))
                    .andExpect(status().isOk())
                    .andExpect(model().attribute("canEdit", false)));

            assertThat(page)
                    .contains(">行程的編輯者上傳文件之後，會出現在這裡。<")
                    .doesNotContain("data-testid=\"document-upload-open\"", "data-testid=\"document-upload-first\"", "/documents/new");
        }

        @Test
        @DisplayName("the space is nearly used up: the page says so")
        void page_nearlyFull() throws Exception {
            DocumentResponse big = doc("掃描檔", "scan.pdf", "application/pdf", null, null, userId);
            big.setFileSize(85L * 1024 * 1024);
            has(big);

            String page = body(mockMvc.perform(get(page()).with(oidcLogin())).andExpect(status().isOk()));

            assertThat(page).contains("data-testid=\"document-space-warning\">空間快滿了<", ">已用 85 MB，上限 100 MB<");
        }

        @Test
        @DisplayName("a trip that does not exist or is not the person's: back to the trips with a message")
        void page_tripNotFound() throws Exception {
            when(tripService.getTrip(tripId, userId)).thenReturn(null);

            mockMvc.perform(get(page()).with(oidcLogin()))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/trips"))
                    .andExpect(flash().attribute("error", BaseWebController.TRIP_NOT_FOUND));
        }

        @Test
        @DisplayName("not signed in: to the sign-in page")
        void page_notSignedIn() throws Exception {
            mockMvc.perform(get(page())).andExpect(status().is3xxRedirection());
        }
    }

    @Nested
    @DisplayName("GET /documents/new")
    class NewTests {

        @Test
        @DisplayName("htmx: the form alone — the file, a name, the category, when it is needed; the messages the script may show")
        void new_htmx_fragment() throws Exception {
            String form = body(mockMvc.perform(htmx(get(page() + "/new")))
                    .andExpect(status().isOk())
                    .andExpect(view().name(DocumentWebController.FORM_FRAGMENT)));

            assertThat(form.trim())
                    .startsWith("<div class=\"grid gap-4\" data-testid=\"document-upload-box\" data-sheet-title=\"上傳文件\"")
                    .contains("method=\"post\" enctype=\"multipart/form-data\"", "data-upload-form", "action=\"" + page() + "\"")
                    .contains("type=\"file\" id=\"document-file\" name=\"file\"",
                            "accept=\".pdf,.jpg,.jpeg,.png,.heic,application/pdf,image/jpeg,image/png,image/heic\"")
                    .contains("aria-describedby=\"document-file-hint document-file-msg\" required=\"required\">")
                    .contains("id=\"document-file-msg\" data-testid=\"document-file-error\"></p>")
                    .contains("name=\"description\"", "maxlength=\"100\"")
                    .containsPattern("name=\"category\"[^>]*value=\"other\"[^>]*checked")
                    .contains("<option value=\"\" selected=\"selected\">出發前，不指定哪一天</option>")
                    .contains("<option value=\"day:2\">這一天，不指定哪一站</option>",
                            "<option value=\"stop:" + temple.getId() + "\">10:00　淺草寺</option>")
                    .contains("data-msg-none=\"" + DocumentWebController.NO_FILE + "\"",
                            "data-msg-large=\"" + DocumentWebController.TOO_LARGE + "\"",
                            "data-msg-format=\"" + DocumentWebController.WRONG_FORMAT + "\"",
                            "data-msg-failed=\"" + DocumentWebController.NOT_STORED + "\"")
                    .contains("data-upload-status hidden", "<progress", "name=\"_csrf\"")
                    .doesNotContain("<html", "data-invalid", "hx-post");
        }

        @Test
        @DisplayName("from a stop: that stop is chosen")
        void new_fromAStop() throws Exception {
            String form = body(mockMvc.perform(htmx(get(page() + "/new").param("activityId", temple.getId().toString())))
                    .andExpect(status().isOk()));

            assertThat(form)
                    .contains("<option value=\"stop:" + temple.getId() + "\" selected=\"selected\">10:00　淺草寺</option>")
                    .contains("<option value=\"\">出發前，不指定哪一天</option>");
        }

        @Test
        @DisplayName("opened directly: the page, with the form in the sheet already open")
        void new_direct_pageWithSheet() throws Exception {
            has();

            String page = body(mockMvc.perform(get(page() + "/new").with(oidcLogin()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("document/list"))
                    .andExpect(usesPageLayout(NAV_TRIP, "documents"))
                    .andExpect(model().attribute("sheetView", DocumentWebController.FORM_FRAGMENT))
                    .andExpect(model().attribute("sheetCloseHref", page())));

            assertThat(page).contains("id=\"document-list\"", "data-testid=\"document-upload-form\"", "上傳文件");
        }

        @Test
        @DisplayName("someone who can only look: back to the page, told why")
        void new_viewer() throws Exception {
            as(Role.VIEWER);

            mockMvc.perform(get(page() + "/new").with(oidcLogin()))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl(page()))
                    .andExpect(flash().attribute("error", DocumentWebController.VIEW_ONLY));
        }

        @Test
        @DisplayName("a trip that does not exist: back to the trips with a message")
        void new_tripNotFound() throws Exception {
            when(tripService.getTrip(tripId, userId)).thenReturn(null);

            mockMvc.perform(get(page() + "/new").with(oidcLogin()))
                    .andExpect(redirectedUrl("/trips"))
                    .andExpect(flash().attribute("error", BaseWebController.TRIP_NOT_FOUND));
        }
    }

    @Nested
    @DisplayName("POST /documents")
    class UploadTests {

        @Test
        @DisplayName("htmx: stored with its name, category and stop; the answer is the list with the new document marked, and the summary")
        void upload_htmx() throws Exception {
            DocumentResponse saved = doc("淺草寺門票", "eticket.pdf", "application/pdf", null, temple.getId(), userId);
            when(documentService.uploadDocument(eq(tripId), eq(userId), any(), any())).thenReturn(saved);
            has(saved);

            MvcResult result = mockMvc.perform(htmx(upload(pdf())
                            .param("description", "  淺草寺門票 ")
                            .param("category", "tickets")
                            .param("where", "stop:" + temple.getId())))
                    .andExpect(status().isOk())
                    .andExpect(view().name(DocumentWebController.UPDATE_FRAGMENT))
                    .andExpect(header().string("HX-Retarget", "#document-list"))
                    .andExpect(header().string("HX-Reswap", "outerHTML"))
                    .andReturn();

            ArgumentCaptor<CreateDocumentRequest> sent = ArgumentCaptor.forClass(CreateDocumentRequest.class);
            verify(documentService).uploadDocument(eq(tripId), eq(userId), any(), sent.capture());
            assertThat(sent.getValue().getDescription()).isEqualTo("淺草寺門票");
            assertThat(sent.getValue().getCategory()).isEqualTo("tickets");
            assertThat(sent.getValue().getRelatedActivityId()).isEqualTo(temple.getId());
            assertThat(sent.getValue().getRelatedDay()).isNull();

            assertThat(sheetDoneMessage(result)).isEqualTo("已上傳：淺草寺門票");
            String answer = result.getResponse().getContentAsString().replaceAll("\\s+", " ");
            assertThat(answer.trim()).startsWith("<section id=\"document-list\"");
            assertThat(answer)
                    .contains("data-id=\"" + saved.getId() + "\"", "data-fresh=\"true\"")
                    .contains("id=\"document-summary\"", "hx-swap-oob=\"true\"", ">1 份文件<")
                    .doesNotContain("<html");
        }

        @Test
        @DisplayName("nothing typed: no name (the file's is used), category other, before the trip")
        void upload_defaults() throws Exception {
            DocumentResponse saved = doc(null, "eticket.pdf", "application/pdf", null, null, userId);
            when(documentService.uploadDocument(eq(tripId), eq(userId), any(), any())).thenReturn(saved);
            has(saved);

            MvcResult result = mockMvc.perform(htmx(upload(pdf()))).andExpect(status().isOk()).andReturn();

            ArgumentCaptor<CreateDocumentRequest> sent = ArgumentCaptor.forClass(CreateDocumentRequest.class);
            verify(documentService).uploadDocument(eq(tripId), eq(userId), any(), sent.capture());
            assertThat(sent.getValue().getDescription()).isNull();
            assertThat(sent.getValue().getCategory()).isEqualTo("other");
            assertThat(sent.getValue().getRelatedActivityId()).isNull();
            assertThat(sent.getValue().getRelatedDay()).isNull();
            assertThat(sheetDoneMessage(result)).isEqualTo("已上傳：eticket.pdf");
        }

        @Test
        @DisplayName("a day of the trip is kept; a stop of another trip, or a category that is not one, is not")
        void upload_whereAndCategory() throws Exception {
            DocumentResponse saved = doc("a", "eticket.pdf", "application/pdf", 3, null, userId);
            when(documentService.uploadDocument(eq(tripId), eq(userId), any(), any())).thenReturn(saved);
            has(saved);

            mockMvc.perform(htmx(upload(pdf()).param("where", "day:3").param("category", "<b>")))
                    .andExpect(status().isOk());
            mockMvc.perform(htmx(upload(pdf()).param("where", "stop:" + UUID.randomUUID()).param("category", "receipts")))
                    .andExpect(status().isOk());

            ArgumentCaptor<CreateDocumentRequest> sent = ArgumentCaptor.forClass(CreateDocumentRequest.class);
            verify(documentService, org.mockito.Mockito.times(2)).uploadDocument(eq(tripId), eq(userId), any(), sent.capture());
            assertThat(sent.getAllValues().get(0).getRelatedDay()).isEqualTo(3);
            assertThat(sent.getAllValues().get(0).getCategory()).isEqualTo("other");
            assertThat(sent.getAllValues().get(1).getRelatedActivityId()).isNull();
            assertThat(sent.getAllValues().get(1).getRelatedDay()).isNull();
            assertThat(sent.getAllValues().get(1).getCategory()).isEqualTo("receipts");
        }

        @Test
        @DisplayName("without htmx: a redirect to the page with the message")
        void upload_plain() throws Exception {
            DocumentResponse saved = doc("電子機票", "eticket.pdf", "application/pdf", null, null, userId);
            when(documentService.uploadDocument(eq(tripId), eq(userId), any(), any())).thenReturn(saved);

            mockMvc.perform(plain(upload(pdf()).param("description", "電子機票")))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl(page()))
                    .andExpect(flash().attribute("success", "已上傳：電子機票"));
        }

        @Test
        @DisplayName("no file, or an empty one: 200 and the form again with the message at the file; what was typed is kept; nothing is stored")
        void upload_noFile() throws Exception {
            for (MockMultipartFile file : new MockMultipartFile[] {null,
                    new MockMultipartFile("file", "empty.pdf", "application/pdf", new byte[0])}) {
                String form = body(mockMvc.perform(htmx(upload(file)
                                .param("description", "成田特快車票")
                                .param("category", "tickets")
                                .param("where", "day:2")))
                        .andExpect(status().isOk())
                        .andExpect(view().name(DocumentWebController.FORM_FRAGMENT))
                        .andExpect(header().doesNotExist("HX-Trigger")));

                assertThat(form)
                        .contains("class=\"ui-file\" data-invalid=\"true\"", "aria-invalid=\"true\"")
                        .contains("role=\"alert\" id=\"document-file-msg\" data-testid=\"document-file-error\">" + DocumentWebController.NO_FILE + "<")
                        .contains("value=\"成田特快車票\"", "<option value=\"day:2\" selected=\"selected\">")
                        .containsPattern("name=\"category\"[^>]*value=\"tickets\"[^>]*checked");
            }
            verify(documentService, never()).uploadDocument(any(), any(), any(), any());
        }

        @Test
        @DisplayName("a name that is too long: said at the name; nothing is stored")
        void upload_nameTooLong() throws Exception {
            String form = body(mockMvc.perform(htmx(upload(pdf()).param("description", "票".repeat(101))))
                    .andExpect(status().isOk())
                    .andExpect(view().name(DocumentWebController.FORM_FRAGMENT)));

            assertThat(form).contains(DocumentWebController.NAME_TOO_LONG).doesNotContain("class=\"ui-file\" data-invalid");
            verify(documentService, never()).uploadDocument(any(), any(), any(), any());
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource({
                "EMPTY_FILE, 請選一個檔案。",
                "FILE_TOO_LARGE, 這個檔案超過 10 MB，請壓縮或換一個檔案。",
                "UNSUPPORTED_FORMAT, 只能上傳 PDF、JPG、PNG、HEIC。",
                "INVALID_FILE_CONTENT, 檔案的內容和它的格式不符，請確認檔案沒有損壞，或換一個檔案。",
                "STORAGE_LIMIT_EXCEEDED, 這個行程的文件空間（100 MB）放不下這個檔案，請先刪掉用不到的文件。",
                "FILE_READ_ERROR, 檔案沒有傳上去，請再試一次。",
        })
        @DisplayName("the service refuses the file: the form again, with words of our own for each reason")
        void upload_refused(String code, String message) throws Exception {
            when(documentService.uploadDocument(eq(tripId), eq(userId), any(), any()))
                    .thenThrow(new ValidationException(code, "internal wording that must not be shown"));

            String form = body(mockMvc.perform(htmx(upload(pdf()).param("description", "電子機票")))
                    .andExpect(status().isOk())
                    .andExpect(view().name(DocumentWebController.FORM_FRAGMENT))
                    .andExpect(header().doesNotExist("HX-Trigger")));

            assertThat(form)
                    .contains("data-testid=\"document-file-error\">" + message + "<", "value=\"電子機票\"")
                    .doesNotContain("internal wording");
        }

        @Test
        @DisplayName("the storage does not take it: the form again, asking to try again")
        void upload_storageFailed() throws Exception {
            when(documentService.uploadDocument(eq(tripId), eq(userId), any(), any()))
                    .thenThrow(StorageException.uploadFailed("503 from the bucket"));

            String form = body(mockMvc.perform(htmx(upload(pdf())))
                    .andExpect(status().isOk())
                    .andExpect(view().name(DocumentWebController.FORM_FRAGMENT)));

            assertThat(form)
                    .contains("data-testid=\"document-file-error\">" + DocumentWebController.NOT_STORED + "<")
                    // Not "503" alone: the page carries random ids, and one in a few hundred has those digits
                    .doesNotContain("from the bucket");
        }

        @Test
        @DisplayName("refused without htmx: the page with the form in the sheet, not a redirect that loses what was typed")
        void upload_refused_plain() throws Exception {
            has();

            String page = body(mockMvc.perform(plain(upload(null).param("description", "電子機票")))
                    .andExpect(status().isOk())
                    .andExpect(view().name("document/list"))
                    .andExpect(model().attribute("sheetView", DocumentWebController.FORM_FRAGMENT)));

            assertThat(page).contains(DocumentWebController.NO_FILE, "value=\"電子機票\"");
        }

        @Test
        @DisplayName("someone who may not edit: 403")
        void upload_forbidden() throws Exception {
            when(documentService.uploadDocument(eq(tripId), eq(userId), any(), any()))
                    .thenThrow(new ForbiddenException("no"));

            mockMvc.perform(htmx(upload(pdf()))).andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("without the CSRF token: 403, nothing stored")
        void upload_noCsrf() throws Exception {
            mockMvc.perform(upload(pdf()).with(oidcLogin())).andExpect(status().isForbidden());

            verify(documentService, never()).uploadDocument(any(), any(), any(), any());
        }
    }

    @Nested
    @DisplayName("GET /documents/{id}")
    class DetailTests {

        @Test
        @DisplayName("htmx: an image is shown in the sheet, with what it is, where it is needed and who uploaded it")
        void detail_image() throws Exception {
            DocumentResponse ticket = doc("淺草寺門票", "sensoji.png", "image/png", null, temple.getId(), userId);
            when(documentService.getDocument(tripId, ticket.getId(), userId)).thenReturn(ticket);
            when(documentService.getDownloadUrl(tripId, ticket.getId(), userId))
                    .thenReturn("https://abc.supabase.co/storage/v1/object/sign/docs/x.png?token=t");

            String sheet = body(mockMvc.perform(htmx(get(page() + "/" + ticket.getId())))
                    .andExpect(status().isOk())
                    .andExpect(view().name(DocumentWebController.DETAIL_FRAGMENT))
                    .andExpect(model().attribute("canDelete", true)));

            assertThat(sheet.trim())
                    .startsWith("<div class=\"grid gap-4\" data-testid=\"document-detail\" data-sheet-title=\"淺草寺門票\"")
                    .contains("<img src=\"https://abc.supabase.co/storage/v1/object/sign/docs/x.png?token=t\" alt=\"淺草寺門票的內容\"")
                    .contains("data-testid=\"document-detail-file\">sensoji.png<", ">圖片　1.2 MB<", ">票券<")
                    .contains("data-testid=\"document-detail-place\">淺草寺（", "data-testid=\"document-detail-uploaded\">小明，2026/04/01<")
                    .contains("target=\"_blank\" rel=\"noopener\" data-testid=\"document-open\"")
                    .contains("hx-post=\"" + page() + "/" + ticket.getId() + "/delete\"", "hx-confirm=\"刪除這份文件？\"", "data-confirm-danger")
                    .doesNotContain("<iframe", "document-preview-none", "<html");
        }

        @Test
        @DisplayName("a PDF: a frame for the page's script to fill, passed over by the Tab key, and what to do where it stays empty")
        void detail_pdf() throws Exception {
            DocumentResponse flight = doc("電子機票", "eticket.pdf", "application/pdf", null, null, userId);
            when(documentService.getDocument(tripId, flight.getId(), userId)).thenReturn(flight);
            when(documentService.getDownloadUrl(tripId, flight.getId(), userId)).thenReturn("https://abc.supabase.co/x.pdf?token=t");

            String sheet = body(mockMvc.perform(htmx(get(page() + "/" + flight.getId()))).andExpect(status().isOk()));

            assertThat(sheet)
                    .contains("<iframe hidden tabindex=\"-1\" data-testid=\"document-preview-pdf\" title=\"電子機票的內容\""
                            + " data-src=\"https://abc.supabase.co/x.pdf?token=t\"></iframe>")
                    .contains(">這裡沒辦法直接顯示這份 PDF，用下面的按鈕開啟。<", "href=\"https://abc.supabase.co/x.pdf?token=t\"")
                    .contains("data-testid=\"document-detail-place\">出發前<")
                    .doesNotContain("<img", "iframe src=");
        }

        @Test
        @DisplayName("a format the page cannot show: it says so and offers the file")
        void detail_noPreview() throws Exception {
            DocumentResponse photo = doc("收據", "IMG_0012.HEIC", "image/heic", null, null, userId);
            when(documentService.getDocument(tripId, photo.getId(), userId)).thenReturn(photo);
            when(documentService.getDownloadUrl(tripId, photo.getId(), userId)).thenReturn("https://abc.supabase.co/x.heic?token=t");

            String sheet = body(mockMvc.perform(htmx(get(page() + "/" + photo.getId()))).andExpect(status().isOk()));

            assertThat(sheet)
                    .contains("data-testid=\"document-preview-none\"", ">這種檔案沒辦法在這裡直接看，用下面的按鈕開啟。<",
                            "href=\"https://abc.supabase.co/x.heic?token=t\"")
                    .doesNotContain("<img", "<iframe");
        }

        @Test
        @DisplayName("the storage gives no address a browser can open, or fails: the file comes through this server")
        void detail_throughTheServer() throws Exception {
            DocumentResponse flight = doc("電子機票", "eticket.pdf", "application/pdf", null, null, userId);
            when(documentService.getDocument(tripId, flight.getId(), userId)).thenReturn(flight);
            String own = "/api/trips/" + tripId + "/documents/" + flight.getId() + "/preview";

            when(documentService.getDownloadUrl(tripId, flight.getId(), userId)).thenReturn("mock://storage/docs/x.pdf?token=mock");
            assertThat(body(mockMvc.perform(htmx(get(page() + "/" + flight.getId()))).andExpect(status().isOk())))
                    .contains("data-src=\"" + own + "\"", "href=\"" + own + "\"")
                    .doesNotContain("mock://");

            when(documentService.getDownloadUrl(tripId, flight.getId(), userId)).thenThrow(StorageException.fileNotFound("x"));
            assertThat(body(mockMvc.perform(htmx(get(page() + "/" + flight.getId()))).andExpect(status().isOk())))
                    .contains("data-src=\"" + own + "\"");
        }

        @Test
        @DisplayName("deleting is offered to whoever uploaded it and to the owner, not to another editor")
        void detail_whoMayDelete() throws Exception {
            DocumentResponse theirs = doc("訂房確認", "hotel.pdf", "application/pdf", 1, null, otherId);
            when(documentService.getDocument(tripId, theirs.getId(), userId)).thenReturn(theirs);
            when(documentService.getDownloadUrl(tripId, theirs.getId(), userId)).thenReturn("https://abc.supabase.co/x.pdf");

            assertThat(body(mockMvc.perform(htmx(get(page() + "/" + theirs.getId())))
                    .andExpect(model().attribute("canDelete", false))))
                    .doesNotContain("document-delete");

            as(Role.OWNER);
            assertThat(body(mockMvc.perform(htmx(get(page() + "/" + theirs.getId())))
                    .andExpect(model().attribute("canDelete", true))))
                    .contains("data-testid=\"document-delete\"");
        }

        @Test
        @DisplayName("opened directly: the page, with the document in the sheet already open")
        void detail_direct() throws Exception {
            DocumentResponse flight = doc("電子機票", "eticket.pdf", "application/pdf", null, null, userId);
            when(documentService.getDocument(tripId, flight.getId(), userId)).thenReturn(flight);
            when(documentService.getDownloadUrl(tripId, flight.getId(), userId)).thenReturn("https://abc.supabase.co/x.pdf");
            has(flight);

            String page = body(mockMvc.perform(get(page() + "/" + flight.getId()).with(oidcLogin()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("document/list"))
                    .andExpect(usesPageLayout(NAV_TRIP, "documents"))
                    .andExpect(model().attribute("sheetView", DocumentWebController.DETAIL_FRAGMENT))
                    .andExpect(model().attribute("sheetTitle", "電子機票"))
                    .andExpect(model().attribute("sheetCloseHref", page())));

            assertThat(page).contains("id=\"document-list\"", "data-testid=\"document-detail\"");
        }

        @Test
        @DisplayName("a document that is not on this trip: 404")
        void detail_notFound() throws Exception {
            UUID gone = UUID.randomUUID();
            when(documentService.getDocument(tripId, gone, userId))
                    .thenThrow(ResourceNotFoundException.withCode("DOCUMENT_NOT_FOUND", "檔案不存在"));

            mockMvc.perform(htmx(get(page() + "/" + gone))).andExpect(status().isNotFound());
        }
    }

    @Nested
    @DisplayName("POST /documents/{id}/delete")
    class DeleteTests {

        @Test
        @DisplayName("htmx: deleted; the answer is the list without it and the summary")
        void delete_htmx() throws Exception {
            DocumentResponse flight = doc("電子機票", "eticket.pdf", "application/pdf", null, null, userId);
            when(documentService.getDocument(tripId, flight.getId(), userId)).thenReturn(flight);
            has();

            MvcResult result = mockMvc.perform(htmx(post(page() + "/" + flight.getId() + "/delete")))
                    .andExpect(status().isOk())
                    .andExpect(view().name(DocumentWebController.UPDATE_FRAGMENT))
                    .andExpect(header().string("HX-Retarget", "#document-list"))
                    .andExpect(header().string("HX-Reswap", "outerHTML"))
                    .andReturn();

            verify(documentService).deleteDocument(tripId, flight.getId(), userId);
            assertThat(sheetDoneMessage(result)).isEqualTo("已刪除：電子機票");
            assertThat(result.getResponse().getContentAsString())
                    .contains("data-testid=\"empty-state\"", "hx-swap-oob=\"true\"")
                    .doesNotContain("data-fresh");
        }

        @Test
        @DisplayName("without htmx: a redirect to the page with the message")
        void delete_plain() throws Exception {
            DocumentResponse flight = doc(null, "eticket.pdf", "application/pdf", null, null, userId);
            when(documentService.getDocument(tripId, flight.getId(), userId)).thenReturn(flight);

            mockMvc.perform(plain(post(page() + "/" + flight.getId() + "/delete")))
                    .andExpect(redirectedUrl(page()))
                    .andExpect(flash().attribute("success", "已刪除：eticket.pdf"));
        }

        @Test
        @DisplayName("someone who neither uploaded it nor owns the trip: 403")
        void delete_forbidden() throws Exception {
            DocumentResponse theirs = doc("訂房確認", "hotel.pdf", "application/pdf", 1, null, otherId);
            when(documentService.getDocument(tripId, theirs.getId(), userId)).thenReturn(theirs);
            doThrow(new ForbiddenException("no")).when(documentService).deleteDocument(tripId, theirs.getId(), userId);

            mockMvc.perform(htmx(post(page() + "/" + theirs.getId() + "/delete"))).andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("a document that is gone: 404, nothing deleted")
        void delete_notFound() throws Exception {
            UUID gone = UUID.randomUUID();
            when(documentService.getDocument(tripId, gone, userId))
                    .thenThrow(ResourceNotFoundException.withCode("DOCUMENT_NOT_FOUND", "檔案不存在"));

            mockMvc.perform(htmx(post(page() + "/" + gone + "/delete"))).andExpect(status().isNotFound());
            verify(documentService, never()).deleteDocument(any(), any(), any());
        }
    }
}
