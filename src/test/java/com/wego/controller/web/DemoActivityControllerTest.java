package com.wego.controller.web;

import com.wego.config.DemoWriteFilter;
import com.wego.config.SecurityConfig;
import com.wego.dto.response.ActivityResponse;
import com.wego.dto.response.WeatherForecast;
import com.wego.dto.response.WeatherResponse;
import com.wego.security.CustomOAuth2UserService;
import com.wego.service.DemoDataProvider;
import com.wego.service.RouteViewHelper;
import com.wego.service.WeatherService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import static com.wego.controller.web.LayoutAssertions.NAV_TRIP;
import static com.wego.controller.web.LayoutAssertions.usesPageLayout;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * Tests for {@link DemoActivityController}: the sample trip's route is the product's own
 * templates, rendered for a visitor who is not signed in.
 */
@WebMvcTest(DemoActivityController.class)
@Import({DemoDataProvider.class, SecurityConfig.class, DemoWriteFilter.class, RouteViewHelper.class, ViewerTime.class})
@ActiveProfiles("test")
@DisplayName("DemoActivityController")
class DemoActivityControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DemoDataProvider demoDataProvider;

    @MockitoBean
    private CustomOAuth2UserService customOAuth2UserService;

    @MockitoBean
    private WeatherService weatherService;

    private String body(org.springframework.test.web.servlet.ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString().replaceAll("\\s+", " ");
    }

    private DemoDataProvider today() {
        return demoDataProvider.on(LocalDate.now(ZoneId.of("Asia/Taipei")));
    }

    @Test
    @DisplayName("GET /demo/trip/activities - the product's route page on the sample trip's second day, which is today")
    void list_rendersTheProductTemplate() throws Exception {
        String page = body(mockMvc.perform(get("/demo/trip/activities"))
                .andExpect(status().isOk())
                .andExpect(view().name("activity/list"))
                .andExpect(usesPageLayout(NAV_TRIP, "activities"))
                .andExpect(model().attributeExists("trip", "route", "members"))
                .andExpect(model().attribute("isDemo", true))
                .andExpect(model().attribute("tripBase", "/demo/trip"))
                .andExpect(model().attribute("canEdit", true))
                .andExpect(model().attribute("canSort", false)));

        assertThat(page)
                .contains("data-page=\"route\"", "data-day=\"2\"", "今天", "data-testid=\"route-stop\"")
                // every link stays inside the demo
                .contains("href=\"/demo/trip/activities?day=1\"", "href=\"/demo/trip/activities/new?day=2\"")
                .contains("action=\"/demo/trip/recalculate-transport\"")
                .doesNotContain("/trips/")
                // the order of the sample trip cannot be changed
                .doesNotContain("<wego-sortable", "data-sortable-handle")
                // today's forecast is asked for from the demo's own address
                .contains("hx-get=\"/demo/trip/activities/weather?day=2\"");
    }

    @Test
    @DisplayName("GET ?day=1 with htmx - that day alone")
    void list_htmx_returnsTheDay() throws Exception {
        String fragment = body(mockMvc.perform(get("/demo/trip/activities").param("day", "1").header("HX-Request", "true"))
                .andExpect(status().isOk())
                .andExpect(view().name("activity/fragments :: day")));

        assertThat(fragment).contains("id=\"route-day\"", "data-day=\"1\"").doesNotContain("<html", "id=\"route-tabs\"");
    }

    @Test
    @DisplayName("GET /demo/trip/activities/{id} - the stop in the sheet: a fragment for htmx, the page with the sheet open otherwise")
    void detail() throws Exception {
        ActivityResponse stop = today().getAllDemoActivities().get(0);

        String fragment = body(mockMvc.perform(get("/demo/trip/activities/{id}", stop.getId()).header("HX-Request", "true"))
                .andExpect(status().isOk())
                .andExpect(view().name("activity/fragments :: detail")));
        assertThat(fragment)
                .contains("data-testid=\"stop-detail\"", stop.getPlace().getName())
                .contains("href=\"/demo/trip/activities/" + stop.getId() + "/edit\"")
                .doesNotContain("<html", "/trips/");

        String page = body(mockMvc.perform(get("/demo/trip/activities/{id}", stop.getId()))
                .andExpect(status().isOk())
                .andExpect(view().name("activity/list"))
                .andExpect(usesPageLayout(NAV_TRIP, "activities")));
        assertThat(page).contains("open=\"open\"", "data-day=\"" + stop.getDay() + "\"",
                "data-close-href=\"/demo/trip/activities?day=" + stop.getDay() + "\"");
    }

    @Test
    @DisplayName("GET /demo/trip/activities/{id} for a stop the sample trip does not have - 404")
    void detail_unknown_returns404() throws Exception {
        mockMvc.perform(get("/demo/trip/activities/{id}", UUID.fromString("ffffffff-ffff-ffff-ffff-ffffffffffff")))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("GET /demo/trip/activities/weather - the forecast fragment for htmx, a redirect otherwise")
    void weather() throws Exception {
        LocalDate date = LocalDate.now(ZoneId.of("Asia/Taipei"));
        WeatherForecast forecast = WeatherForecast.builder().date(date).condition("Clear").tempHigh(21).tempLow(12).build();
        when(weatherService.getWeatherForDate(anyDouble(), anyDouble(), any()))
                .thenReturn(WeatherResponse.forDate(35.7, 139.7, date, forecast));

        String fragment = body(mockMvc.perform(get("/demo/trip/activities/weather").param("day", "2").header("HX-Request", "true"))
                .andExpect(status().isOk())
                .andExpect(view().name("activity/fragments :: weather")));
        assertThat(fragment).contains("data-state=\"ready\"", "晴", "21°", "12°");

        when(weatherService.getWeatherForDate(anyDouble(), anyDouble(), any())).thenThrow(new IllegalStateException("down"));
        assertThat(body(mockMvc.perform(get("/demo/trip/activities/weather").param("day", "2").header("HX-Request", "true"))
                .andExpect(status().isOk()))).contains("data-state=\"none\"");

        mockMvc.perform(get("/demo/trip/activities/weather").param("day", "3"))
                .andExpect(redirectedUrl("/demo/trip/activities?day=3"));
    }

    @Test
    @DisplayName("the forms' addresses do not exist in the demo, and nothing can be written")
    void writes_areRefused() throws Exception {
        for (String address : List.of("/demo/trip/activities/optimize")) {
            // not a stop's id: there is no such page
            mockMvc.perform(get(address)).andExpect(status().is4xxClientError());
        }
        UUID stop = today().getAllDemoActivities().get(0).getId();
        mockMvc.perform(get("/demo/trip/activities/{id}/edit", stop)).andExpect(status().isNotFound());
        // "new" lands where a stop's id is expected: not a malformed request, just no such page
        mockMvc.perform(get("/demo/trip/activities/new")).andExpect(status().isNotFound())
                .andExpect(view().name("error/error"));
        mockMvc.perform(get("/demo/trip/activities/{id}/duplicate", stop)).andExpect(status().isNotFound());

        int refused = mockMvc.perform(post("/demo/trip/activities/reorder").param("day", "1").param("ids", stop.toString()).with(csrf()))
                .andReturn().getResponse().getStatus();
        assertThat(refused).isNotEqualTo(200);
    }
}
