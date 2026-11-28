package com.wego.controller.web;

import com.wego.config.DemoWriteFilter;
import com.wego.config.SecurityConfig;
import com.wego.security.CustomOAuth2UserService;
import com.wego.service.DemoDataProvider;
import com.wego.service.TodoViewHelper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static com.wego.controller.web.LayoutAssertions.NAV_TRIP;
import static com.wego.controller.web.LayoutAssertions.usesPageLayout;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@WebMvcTest(DemoTodoController.class)
@Import({DemoDataProvider.class, SecurityConfig.class, DemoWriteFilter.class, TodoViewHelper.class, ViewerTime.class})
@ActiveProfiles("test")
@DisplayName("DemoTodoController")
class DemoTodoControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CustomOAuth2UserService customOAuth2UserService;

    @Test
    @DisplayName("GET /demo/trip/todos - the product's todo page with the demo trip's todos")
    void listDemoTodos_rendersTheProductTemplate() throws Exception {
        String page = mockMvc.perform(get("/demo/trip/todos"))
                .andExpect(status().isOk())
                .andExpect(view().name("todo/list"))
                .andExpect(usesPageLayout(NAV_TRIP, "todos"))
                .andExpect(model().attributeExists("trip", "board", "members"))
                .andExpect(model().attribute("isDemo", true))
                .andExpect(model().attribute("tripBase", "/demo/trip"))
                .andExpect(model().attribute("canEdit", true))
                .andExpect(model().attribute("isOwner", false))
                .andReturn().getResponse().getContentAsString().replaceAll("\\s+", " ");

        assertThat(page)
                .contains("data-testid=\"todo-row\"")
                // every link and every form stays inside the demo
                .contains("href=\"/demo/trip/todos/new\"", "action=\"/demo/trip/todos/")
                .doesNotContain("/trips/")
                // the page says what it is, and the script that answers writes is switched on
                .contains("data-demo=\"true\"", "data-testid=\"demo-note\"", "這是範例行程", "data-testid=\"demo-signup\"");
    }

    @Test
    @DisplayName("POST /demo/trip/todos/{id}/status - nothing is written: a plain form is sent to sign in")
    void writeToDemo_plainForm_redirectsToLogin() throws Exception {
        mockMvc.perform(post("/demo/trip/todos/{id}/status", "00000000-0000-0000-0000-000000000001")
                        .param("status", "COMPLETED").with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(DemoWriteFilter.LOGIN_URL));
    }

    @Test
    @DisplayName("POST under /demo with htmx - 200, the page stays, and the sign-in prompt is asked for")
    void writeToDemo_htmx_asksForThePrompt() throws Exception {
        mockMvc.perform(post("/demo/trip/todos").param("title", "訂機票").header("HX-Request", "true").with(csrf()))
                .andExpect(status().isOk())
                .andExpect(header().string("HX-Trigger", DemoWriteFilter.PROMPT_EVENT))
                .andExpect(header().string("HX-Reswap", "none"))
                .andExpect(content().string(""));
    }

    @Test
    @DisplayName("GET /demo/trip/todos/new - there is no form to open in the demo: 404")
    void demoHasNoFormAddress() throws Exception {
        mockMvc.perform(get("/demo/trip/todos/new"))
                .andExpect(status().isNotFound());
    }
}
