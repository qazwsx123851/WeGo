package com.wego.controller.web;

import com.wego.dto.response.ActivityResponse;
import com.wego.dto.response.TripResponse;
import com.wego.dto.response.WeatherResponse;
import com.wego.exception.ResourceNotFoundException;
import com.wego.service.DemoDataProvider;
import com.wego.service.RouteViewHelper;
import com.wego.service.WeatherService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * The route of the sample trip, for visitors who are not signed in.
 *
 * The same templates and the same view helper as {@link ActivityWebController}; only where
 * the stops come from differs. There is nothing to write to: the forms' addresses do not
 * exist here, and the page answers a tap on one with the sign-in prompt (js/lib/demo.js).
 *
 * @contract
 *   - pre: none (no sign-in)
 *   - post: the order of the stops cannot be changed (no handles)
 *   - calls: DemoDataProvider, RouteViewHelper, WeatherService
 */
@Controller
@RequestMapping("/demo/trip/activities")
@RequiredArgsConstructor
@Slf4j
public class DemoActivityController extends DemoWebController {

    private final DemoDataProvider demoDataProvider;
    private final RouteViewHelper routeViewHelper;
    private final WeatherService weatherService;
    private final ViewerTime viewerTime;

    /**
     * The route page, showing one day.
     *
     * @contract
     *   - post: the day asked for, brought into the trip's days; without one, today's day
     *           (the sample trip is always on its second day)
     *   - post: an htmx request (the day tabs) gets the day alone
     */
    @GetMapping
    public String listDemoActivities(@RequestParam(required = false) String day,
                                     HttpServletRequest request,
                                     Model model) {
        LocalDate today = viewerTime.today(request);
        DemoDataProvider demo = demoDataProvider.on(today);
        addRoute(demo, parseDay(day), today, model);
        return isHtmx(request) ? ActivityWebController.DAY_FRAGMENT : ActivityWebController.LIST_VIEW;
    }

    /**
     * A stop's details, in the sheet.
     *
     * @contract
     *   - post: 404 for a stop the sample trip does not have
     *   - post: the list underneath shows the stop's day
     */
    @GetMapping("/{activityId}")
    public String showDemoStop(@PathVariable UUID activityId,
                               HttpServletRequest request,
                               Model model) {
        LocalDate today = viewerTime.today(request);
        DemoDataProvider demo = demoDataProvider.on(today);
        ActivityResponse stop = demo.getActivity(activityId)
                .orElseThrow(() -> new ResourceNotFoundException("Activity", activityId.toString()));
        TripResponse trip = demo.getDemoTrip();
        RouteViewHelper.StopDetail detail = routeViewHelper.detail(trip, stop, demo.getAllDemoActivities(),
                demo.getDemoExpenses().stream().filter(expense -> activityId.equals(expense.getActivityId())).toList(),
                TRIP_BASE);
        addDemoTrip(model, trip);
        model.addAttribute("stop", detail);
        model.addAttribute("sheetView", ActivityWebController.DETAIL_FRAGMENT);
        model.addAttribute("sheetTitle", detail.name());
        model.addAttribute("sheetCloseHref", detail.listHref());
        if (isHtmx(request)) {
            return ActivityWebController.DETAIL_FRAGMENT;
        }
        addRoute(demo, stop.getDay(), today, model);
        return ActivityWebController.LIST_VIEW;
    }

    /**
     * The forecast for a day of the sample trip.
     *
     * @contract
     *   - post: `weather` is null when there is no forecast to show; the fragment then
     *           says so
     *   - post: a request that is not from htmx is redirected to the day
     *   - calls: WeatherService#getWeatherForDate (the sample trip's positions are fixed,
     *            so the answers come from the cache)
     */
    @GetMapping("/weather")
    public String demoWeather(@RequestParam(required = false) String day,
                              HttpServletRequest request,
                              Model model) {
        LocalDate today = viewerTime.today(request);
        DemoDataProvider demo = demoDataProvider.on(today);
        TripResponse trip = demo.getDemoTrip();
        List<ActivityResponse> activities = demo.getAllDemoActivities();
        int shown = routeViewHelper.dayToShow(parseDay(day), trip, activities, today);
        if (!isHtmx(request)) {
            return "redirect:" + routeViewHelper.listHref(TRIP_BASE, shown);
        }
        RouteViewHelper.Spot spot = routeViewHelper.spotOf(activities, shown);
        LocalDate date = routeViewHelper.dateOf(trip, shown);
        RouteViewHelper.Weather weather = null;
        if (spot != null && date != null) {
            try {
                WeatherResponse answer = weatherService.getWeatherForDate(spot.latitude(), spot.longitude(), date);
                if (answer != null && answer.isAvailable()) {
                    weather = routeViewHelper.weather(answer.getForecast(), spot.name());
                }
            } catch (RuntimeException e) {
                log.warn("No forecast for day {} of the sample trip: {}", shown, e.getMessage());
            }
        }
        model.addAttribute("weather", weather);
        return ActivityWebController.WEATHER_FRAGMENT;
    }

    private void addRoute(DemoDataProvider demo, Integer day, LocalDate today, Model model) {
        TripResponse trip = demo.getDemoTrip();
        List<ActivityResponse> activities = demo.getAllDemoActivities();
        int shown = routeViewHelper.dayToShow(day, trip, activities, today);
        addDemoTrip(model, trip);
        model.addAttribute("route", routeViewHelper.route(trip, activities, shown, today, TRIP_BASE));
        model.addAttribute("canSort", false);
    }

    private static boolean isHtmx(HttpServletRequest request) {
        return "true".equals(request.getHeader("HX-Request"));
    }

    private static Integer parseDay(String day) {
        if (day == null || day.isBlank()) {
            return null;
        }
        try {
            return Integer.valueOf(day.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
