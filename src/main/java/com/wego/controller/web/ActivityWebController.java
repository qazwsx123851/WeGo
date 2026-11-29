package com.wego.controller.web;

import com.wego.dto.request.ReorderActivitiesRequest;
import com.wego.dto.request.StopForm;
import com.wego.dto.response.ActivityResponse;
import com.wego.dto.response.ExpenseResponse;
import com.wego.dto.response.PlaceResponse;
import com.wego.dto.response.RecalculationResult;
import com.wego.dto.response.RouteOptimizationResponse;
import com.wego.dto.response.TripResponse;
import com.wego.dto.response.WeatherResponse;
import com.wego.entity.User;
import com.wego.exception.ForbiddenException;
import com.wego.exception.ResourceNotFoundException;
import com.wego.security.CurrentUser;
import com.wego.security.UserPrincipal;
import com.wego.service.ActivityService;
import com.wego.service.ExpenseService;
import com.wego.service.PlaceService;
import com.wego.service.RateLimitService;
import com.wego.service.RouteViewHelper;
import com.wego.service.WeatherService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * The route of a trip: its stops, one day at a time (templates/activity/list.html).
 *
 * The page is the list of a day. A stop's details, the form that adds or edits one and the
 * preview of a shorter order open in the page's sheet, each at its own address
 * (docs/CONTRIB.md, 「抽屜有網址」): an htmx request gets the sheet's content alone, any
 * other request gets the list with the sheet open. What changes the route — adding,
 * editing, deleting, a new order, recalculated travel times — answers an htmx request with
 * the day again (activity/fragments :: day-update) and any other request with a redirect to
 * the list.
 *
 * @contract
 *   - pre: the user is signed in (others are redirected to /login)
 *   - invariant: a trip the user cannot see is answered like one that does not exist
 *   - invariant: a stop of another trip is answered like one that does not exist
 *   - invariant: every write needs the right to edit the trip (403 otherwise)
 *   - calls: ActivityService, PlaceService, ExpenseService, WeatherService, RouteViewHelper
 *   - calledBy: the browser
 */
@Controller
@RequestMapping("/trips/{tripId}")
@RequiredArgsConstructor
@Slf4j
public class ActivityWebController extends BaseWebController {

    static final String LIST_VIEW = "activity/list";
    static final String DAY_FRAGMENT = "activity/fragments :: day";
    static final String DAY_UPDATE_FRAGMENT = "activity/fragments :: day-update";
    static final String FORM_FRAGMENT = "activity/fragments :: stop-form";
    static final String DETAIL_FRAGMENT = "activity/fragments :: detail";
    static final String SHORTER_FRAGMENT = "activity/fragments :: shorter";
    static final String WEATHER_FRAGMENT = "activity/fragments :: weather";

    private static final String NEW_TITLE = "新增一站";
    private static final String EDIT_TITLE = "編輯這一站";
    private static final String SHORTER_TITLE = "最短的順序";

    /** Where places are searched for while the trip has no stop with a position: Taipei. */
    static final double DEFAULT_SEARCH_LAT = 25.0330;
    static final double DEFAULT_SEARCH_LNG = 121.5654;

    /** How many routes one recalculation may look up (the rest keep their estimate). */
    private static final int RECALCULATION_LOOKUPS = 50;

    /** How many forecasts a person may ask for in a minute. */
    private static final int WEATHER_PER_MINUTE = 30;

    private final ActivityService activityService;
    private final PlaceService placeService;
    private final ExpenseService expenseService;
    private final WeatherService weatherService;
    private final RateLimitService rateLimitService;
    private final RouteViewHelper routeViewHelper;
    private final ViewerTime viewerTime;

    /**
     * The route page, showing one day.
     *
     * @contract
     *   - post: the day asked for, brought into the trip's days; without one, today's day
     *           during the trip, else day 1. A day that is not a number counts as none.
     *   - post: an htmx request (the day tabs) gets the day alone
     *   - post: an open page asking again (X-WeGo-Refresh) gets the day and the tabs
     *   - calls: ActivityService#getActivitiesByTrip
     */
    @GetMapping("/activities")
    public String listActivities(@PathVariable UUID tripId,
                                 @RequestParam(required = false) String day,
                                 @CurrentUser UserPrincipal principal,
                                 HttpServletRequest request,
                                 Model model) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return "redirect:/login";
        }
        TripResponse trip = loadTrip(tripId, user.getId());
        if (trip == null) {
            return tripNotFound();
        }
        addRoute(trip, user, parseDay(day), request, model);
        if (isRefresh(request)) {
            return DAY_UPDATE_FRAGMENT;
        }
        return isHtmx(request) ? DAY_FRAGMENT : LIST_VIEW;
    }

    /**
     * The form that adds a stop, in the sheet.
     *
     * @contract
     *   - pre: the user may edit the trip
     *   - post: the form's day is the one in the address (the day the page was showing)
     */
    @GetMapping("/activities/new")
    public String newStop(@PathVariable UUID tripId,
                          @RequestParam(required = false) String day,
                          @CurrentUser UserPrincipal principal,
                          HttpServletRequest request,
                          Model model) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return "redirect:/login";
        }
        TripResponse trip = loadTrip(tripId, user.getId());
        if (trip == null) {
            return tripNotFound();
        }
        requireEdit(trip, user);
        List<ActivityResponse> activities = activityService.getActivitiesByTrip(tripId, user.getId());
        int shown = routeViewHelper.dayToShow(parseDay(day), trip, activities, viewerTime.today(request));
        model.addAttribute("stopForm", StopForm.forDay(routeViewHelper.dateOf(trip, shown)));
        return form(trip, user, activities, null, NEW_TITLE, shown, request, model);
    }

    /**
     * Adds a stop.
     *
     * @contract
     *   - pre: the user may edit the trip
     *   - post: with something wrong, 200 and the form again, holding what was typed
     *   - post: saved: the stop's day (htmx) or a redirect to it
     *   - calls: PlaceService#findOrCreate, ActivityService#createActivity
     */
    @PostMapping("/activities")
    public String createStop(@PathVariable UUID tripId,
                             @Valid @ModelAttribute("stopForm") StopForm stopForm,
                             BindingResult binding,
                             @CurrentUser UserPrincipal principal,
                             HttpServletRequest request,
                             HttpServletResponse response,
                             Model model) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return "redirect:/login";
        }
        TripResponse trip = loadTrip(tripId, user.getId());
        if (trip == null) {
            return tripNotFound();
        }
        requireEdit(trip, user);
        List<ActivityResponse> activities = activityService.getActivitiesByTrip(tripId, user.getId());
        Integer day = check(stopForm, binding, trip, activities, model);
        if (day == null) {
            int shown = routeViewHelper.dayToShow(dayOf(trip, stopForm.getActivityDate()), trip, activities,
                    viewerTime.today(request));
            return form(trip, user, activities, null, NEW_TITLE, shown, request, model);
        }
        UUID place = placeService.findOrCreate(stopForm.getPlaceId(), stopForm.getPlaceName().trim(),
                blankToNull(stopForm.getAddress()), stopForm.getLatitude(), stopForm.getLongitude(),
                stopForm.getType());
        ActivityResponse stop = activityService.createActivity(tripId, stopForm.toCreateRequest(place, day), user.getId());
        log.info("Stop {} added to day {} of trip {} by user {}", stop.getId(), day, tripId, user.getId());
        return saved(trip, user, day, "已加入路線", request, response, model);
    }

    /**
     * A stop's details, in the sheet.
     *
     * @contract
     *   - post: the list underneath shows the stop's day
     *   - calls: ActivityService#getActivity, ExpenseService#getExpensesByActivity
     */
    @GetMapping("/activities/{activityId}")
    public String showStop(@PathVariable UUID tripId,
                           @PathVariable UUID activityId,
                           @CurrentUser UserPrincipal principal,
                           HttpServletRequest request,
                           Model model) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return "redirect:/login";
        }
        TripResponse trip = loadTrip(tripId, user.getId());
        if (trip == null) {
            return tripNotFound();
        }
        ActivityResponse stop = stopOf(tripId, activityId, user);
        List<ActivityResponse> activities = activityService.getActivitiesByTrip(tripId, user.getId());
        List<ExpenseResponse> expenses = expenseService.getExpensesByActivity(tripId, activityId, user.getId());
        String base = tripBase(tripId);
        RouteViewHelper.StopDetail detail = routeViewHelper.detail(trip, stop, activities, expenses, base);
        model.addAttribute("stop", detail);
        model.addAttribute("tripBase", base);
        model.addAttribute("canEdit", canEdit(findCurrentMember(trip, user.getId())));
        openSheet(model, DETAIL_FRAGMENT, detail.name(), detail.listHref());
        if (isHtmx(request)) {
            return DETAIL_FRAGMENT;
        }
        addRoute(trip, user, activities, stop.getDay(), request, model);
        return LIST_VIEW;
    }

    /**
     * The form that edits a stop, in the sheet.
     *
     * @contract
     *   - pre: the user may edit the trip
     *   - calls: ActivityService#getActivity
     */
    @GetMapping("/activities/{activityId}/edit")
    public String editStop(@PathVariable UUID tripId,
                           @PathVariable UUID activityId,
                           @CurrentUser UserPrincipal principal,
                           HttpServletRequest request,
                           Model model) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return "redirect:/login";
        }
        TripResponse trip = loadTrip(tripId, user.getId());
        if (trip == null) {
            return tripNotFound();
        }
        requireEdit(trip, user);
        ActivityResponse stop = stopOf(tripId, activityId, user);
        List<ActivityResponse> activities = activityService.getActivitiesByTrip(tripId, user.getId());
        model.addAttribute("stopForm", StopForm.from(stop, routeViewHelper.dateOf(trip, stop.getDay())));
        return form(trip, user, activities, activityId, EDIT_TITLE, stop.getDay(), request, model);
    }

    /**
     * Saves a stop.
     *
     * @contract
     *   - pre: the user may edit the trip
     *   - post: with something wrong, 200 and the form again, holding what was typed
     *   - post: a place left as it was stays the same place; a changed one is found or
     *           created
     *   - post: a time or a duration left empty is cleared
     *   - calls: PlaceService#findOrCreate, ActivityService#updateActivity
     */
    @PostMapping("/activities/{activityId}")
    public String updateStop(@PathVariable UUID tripId,
                             @PathVariable UUID activityId,
                             @Valid @ModelAttribute("stopForm") StopForm stopForm,
                             BindingResult binding,
                             @CurrentUser UserPrincipal principal,
                             HttpServletRequest request,
                             HttpServletResponse response,
                             Model model) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return "redirect:/login";
        }
        TripResponse trip = loadTrip(tripId, user.getId());
        if (trip == null) {
            return tripNotFound();
        }
        requireEdit(trip, user);
        ActivityResponse stop = stopOf(tripId, activityId, user);
        List<ActivityResponse> activities = activityService.getActivitiesByTrip(tripId, user.getId());
        Integer day = check(stopForm, binding, trip, activities, model);
        if (day == null) {
            return form(trip, user, activities, activityId, EDIT_TITLE, stop.getDay(), request, model);
        }
        UUID place = samePlace(stop.getPlace(), stopForm)
                ? stop.getPlace().getId()
                : placeService.findOrCreate(stopForm.getPlaceId(), stopForm.getPlaceName().trim(),
                        blankToNull(stopForm.getAddress()), stopForm.getLatitude(), stopForm.getLongitude(),
                        stopForm.getType());
        activityService.updateActivity(activityId, stopForm.toUpdateRequest(place, day), user.getId());
        log.info("Stop {} of trip {} edited by user {}", activityId, tripId, user.getId());
        return saved(trip, user, day, "已儲存這一站", request, response, model);
    }

    /**
     * Deletes a stop.
     *
     * @contract
     *   - pre: the user may edit the trip (checked by the service)
     *   - post: the day the stop was on (htmx) or a redirect to it
     *   - calls: ActivityService#deleteActivity
     */
    @PostMapping("/activities/{activityId}/delete")
    public String deleteStop(@PathVariable UUID tripId,
                             @PathVariable UUID activityId,
                             @CurrentUser UserPrincipal principal,
                             HttpServletRequest request,
                             HttpServletResponse response,
                             Model model) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return "redirect:/login";
        }
        TripResponse trip = loadTrip(tripId, user.getId());
        if (trip == null) {
            return tripNotFound();
        }
        ActivityResponse stop = stopOf(tripId, activityId, user);
        activityService.deleteActivity(activityId, user.getId());
        log.info("Stop {} of trip {} deleted by user {}", activityId, tripId, user.getId());
        return saved(trip, user, stop.getDay(), "已刪除這一站", request, response, model);
    }

    /**
     * The form that adds a stop, filled in like an existing one.
     *
     * @contract
     *   - pre: the user may edit the trip
     *   - post: nothing is saved until the form is sent; it is sent as a new stop
     *   - calls: ActivityService#getActivity
     */
    @GetMapping("/activities/{activityId}/duplicate")
    public String duplicateStop(@PathVariable UUID tripId,
                                @PathVariable UUID activityId,
                                @CurrentUser UserPrincipal principal,
                                HttpServletRequest request,
                                Model model) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return "redirect:/login";
        }
        TripResponse trip = loadTrip(tripId, user.getId());
        if (trip == null) {
            return tripNotFound();
        }
        requireEdit(trip, user);
        ActivityResponse stop = stopOf(tripId, activityId, user);
        List<ActivityResponse> activities = activityService.getActivitiesByTrip(tripId, user.getId());
        model.addAttribute("stopForm", StopForm.from(stop, routeViewHelper.dateOf(trip, stop.getDay())));
        model.addAttribute("copiedFrom", stop.getPlace() != null ? stop.getPlace().getName() : null);
        return form(trip, user, activities, null, NEW_TITLE, stop.getDay(), request, model);
    }

    /**
     * Puts the stops of a day in a new order.
     *
     * @contract
     *   - pre: the user may edit the trip (checked by the service); ids are all the stops
     *          of the day (400 otherwise: the day changed meanwhile)
     *   - post: the day again, with the travel times of the new order (the page takes the
     *           travel times out of it and leaves the stops where the person put them)
     *   - calls: ActivityService#reorderActivities
     */
    @PostMapping("/activities/reorder")
    public String reorder(@PathVariable UUID tripId,
                          @RequestParam int day,
                          @RequestParam List<UUID> ids,
                          @CurrentUser UserPrincipal principal,
                          HttpServletRequest request,
                          Model model) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return "redirect:/login";
        }
        TripResponse trip = loadTrip(tripId, user.getId());
        if (trip == null) {
            return tripNotFound();
        }
        activityService.reorderActivities(tripId, new ReorderActivitiesRequest(day, ids), user.getId());
        log.info("Day {} of trip {} reordered by user {}", day, tripId, user.getId());
        if (!isHtmx(request)) {
            return "redirect:" + routeViewHelper.listHref(tripBase(tripId), day);
        }
        addRoute(trip, user, day, request, model);
        return DAY_FRAGMENT;
    }

    /**
     * The preview of a shorter order for a day, in the sheet. Nothing changes until it is
     * applied.
     *
     * @contract
     *   - pre: the user may edit the trip
     *   - calls: ActivityService#getOptimizedRoute
     */
    @GetMapping("/activities/optimize")
    public String previewShorter(@PathVariable UUID tripId,
                                 @RequestParam(required = false) String day,
                                 @CurrentUser UserPrincipal principal,
                                 HttpServletRequest request,
                                 Model model) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return "redirect:/login";
        }
        TripResponse trip = loadTrip(tripId, user.getId());
        if (trip == null) {
            return tripNotFound();
        }
        requireEdit(trip, user);
        List<ActivityResponse> activities = activityService.getActivitiesByTrip(tripId, user.getId());
        int shown = routeViewHelper.dayToShow(parseDay(day), trip, activities, viewerTime.today(request));
        RouteOptimizationResponse result = activityService.getOptimizedRoute(tripId, shown, user.getId());
        String base = tripBase(tripId);
        model.addAttribute("shorter", routeViewHelper.shorter(result, activities, shown));
        model.addAttribute("tripBase", base);
        openSheet(model, SHORTER_FRAGMENT, SHORTER_TITLE, routeViewHelper.listHref(base, shown));
        if (isHtmx(request)) {
            return SHORTER_FRAGMENT;
        }
        addRoute(trip, user, activities, shown, request, model);
        return LIST_VIEW;
    }

    /**
     * Applies the order the preview showed.
     *
     * @contract
     *   - pre: the user may edit the trip (checked by the service); ids are all the stops
     *          of the day (400 otherwise: the day changed since the preview)
     *   - calls: ActivityService#applyOptimizedRoute
     */
    @PostMapping("/activities/optimize")
    public String applyShorter(@PathVariable UUID tripId,
                               @RequestParam int day,
                               @RequestParam List<UUID> ids,
                               @CurrentUser UserPrincipal principal,
                               HttpServletRequest request,
                               HttpServletResponse response,
                               Model model) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return "redirect:/login";
        }
        TripResponse trip = loadTrip(tripId, user.getId());
        if (trip == null) {
            return tripNotFound();
        }
        activityService.applyOptimizedRoute(tripId, day, ids, user.getId());
        log.info("Shorter order applied to day {} of trip {} by user {}", day, tripId, user.getId());
        return saved(trip, user, day, "已換成比較短的順序", request, response, model);
    }

    /**
     * Works out the travel times of the whole trip again.
     *
     * @contract
     *   - pre: the user may edit the trip (checked by the service)
     *   - post: the day the page was showing (htmx) or a redirect to it, with a message
     *           saying how many legs are still estimates
     *   - calls: ActivityService#recalculateAllTransport
     */
    @PostMapping("/recalculate-transport")
    public String recalculateTransport(@PathVariable UUID tripId,
                                       @RequestParam(required = false) String day,
                                       @CurrentUser UserPrincipal principal,
                                       HttpServletRequest request,
                                       HttpServletResponse response,
                                       Model model) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return "redirect:/login";
        }
        TripResponse trip = loadTrip(tripId, user.getId());
        if (trip == null) {
            return tripNotFound();
        }
        RecalculationResult result = activityService.recalculateAllTransport(tripId, user.getId(), RECALCULATION_LOOKUPS);
        log.info("Travel times of trip {} recalculated by user {}: {} stops, {} looked up, {} estimated",
                tripId, user.getId(), result.getTotalActivities(), result.getApiSuccessCount(), result.getFallbackCount());
        List<ActivityResponse> activities = activityService.getActivitiesByTrip(tripId, user.getId());
        int shown = routeViewHelper.dayToShow(parseDay(day), trip, activities, viewerTime.today(request));
        return saved(trip, user, shown, recalculated(result), request, response, model);
    }

    /**
     * The forecast for a day, at its first stop with a position. The day asks for it after
     * the page has loaded, so a slow forecast does not hold the page back.
     *
     * @contract
     *   - post: `weather` is null when there is no forecast to show (no stop with a
     *           position, a date no forecast reaches, too many requests, the service did
     *           not answer); the fragment then says so
     *   - post: a request that is not from htmx is redirected to the day
     *   - calls: WeatherService#getWeatherForDate
     */
    @GetMapping("/activities/weather")
    public String weather(@PathVariable UUID tripId,
                          @RequestParam(required = false) String day,
                          @CurrentUser UserPrincipal principal,
                          HttpServletRequest request,
                          Model model) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return "redirect:/login";
        }
        TripResponse trip = loadTrip(tripId, user.getId());
        if (trip == null) {
            return tripNotFound();
        }
        List<ActivityResponse> activities = activityService.getActivitiesByTrip(tripId, user.getId());
        int shown = routeViewHelper.dayToShow(parseDay(day), trip, activities, viewerTime.today(request));
        if (!isHtmx(request)) {
            return "redirect:" + routeViewHelper.listHref(tripBase(tripId), shown);
        }
        model.addAttribute("weather", forecast(trip, activities, shown, user));
        return WEATHER_FRAGMENT;
    }

    private RouteViewHelper.Weather forecast(TripResponse trip, List<ActivityResponse> activities, int day, User user) {
        RouteViewHelper.Spot spot = routeViewHelper.spotOf(activities, day);
        LocalDate date = routeViewHelper.dateOf(trip, day);
        if (spot == null || date == null) {
            return null;
        }
        if (!rateLimitService.isAllowed("weather:user:" + user.getId(), WEATHER_PER_MINUTE)) {
            log.warn("Too many forecast requests by user {}", user.getId());
            return null;
        }
        try {
            WeatherResponse answer = weatherService.getWeatherForDate(spot.latitude(), spot.longitude(), date);
            return answer != null && answer.isAvailable()
                    ? routeViewHelper.weather(answer.getForecast(), spot.name())
                    : null;
        } catch (RuntimeException e) {
            // The forecast is an extra: without it the page says so and goes on
            log.warn("No forecast for day {} of trip {}: {}", day, trip.getId(), e.getMessage());
            return null;
        }
    }

    private static String recalculated(RecalculationResult result) {
        StringBuilder message = new StringBuilder("交通時間已重新計算。");
        if (result.getFallbackCount() > 0) {
            message.append("有 ").append(result.getFallbackCount()).append(" 段查不到路線，用直線距離估算。");
        }
        if (result.isRateLimitReached()) {
            message.append("這次能查的路線數到上限了，其餘的維持原本的時間。");
        }
        return message.toString();
    }

    private static String tripBase(UUID tripId) {
        return "/trips/" + tripId;
    }

    /** A day in the address: a whole number, or nothing. */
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

    private static Integer dayOf(TripResponse trip, LocalDate date) {
        if (date == null || trip.getStartDate() == null) {
            return null;
        }
        return (int) ChronoUnit.DAYS.between(trip.getStartDate(), date) + 1;
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.trim();
    }

    private void requireEdit(TripResponse trip, User user) {
        if (!canEdit(findCurrentMember(trip, user.getId()))) {
            throw new ForbiddenException("No permission to edit this trip");
        }
    }

    /** The stop, when it is one of this trip's. */
    private ActivityResponse stopOf(UUID tripId, UUID activityId, User user) {
        ActivityResponse stop = activityService.getActivity(activityId, user.getId());
        if (!tripId.equals(stop.getTripId())) {
            throw new ResourceNotFoundException("Activity", activityId.toString());
        }
        return stop;
    }

    /** True when the form names the place the stop already has: nothing to find or create. */
    private static boolean samePlace(PlaceResponse place, StopForm form) {
        if (place == null || place.getId() == null) {
            return false;
        }
        return Objects.equals(place.getName(), form.getPlaceName().trim())
                && Objects.equals(blankToNull(place.getAddress()), blankToNull(form.getAddress()))
                && Objects.equals(blankToNull(place.getGooglePlaceId()), blankToNull(form.getPlaceId()))
                && StopForm.typeOf(place.getCategory()).equals(StopForm.typeOf(PlaceService.mapTypeToCategory(form.getType())));
    }

    /**
     * Checks what the annotations cannot: the day is one of the trip's, and a journey with
     * no route to look up has a time. Puts each field's message in the model.
     *
     * @return the stop's day, or null when something is wrong
     */
    private Integer check(StopForm form, BindingResult binding, TripResponse trip,
                          List<ActivityResponse> activities, Model model) {
        Integer day = dayOf(trip, form.getActivityDate());
        if (!binding.hasFieldErrors("activityDate")
                && (day == null || day < 1 || day > routeViewHelper.dayCount(trip, activities))) {
            binding.rejectValue("activityDate", "outside", "請選行程期間內的一天。");
        }
        if (!binding.hasFieldErrors("transportMode") && !binding.hasFieldErrors("manualTransportMinutes")
                && form.lacksManualTime()) {
            binding.rejectValue("manualTransportMinutes", "required", "飛機和高鐵查不到路線，請填預估的交通時間（分鐘）。");
        }
        if (!binding.hasErrors()) {
            return day;
        }
        for (FieldError error : binding.getFieldErrors()) {
            String key = error.getField() + "Error";
            if (model.containsAttribute(key)) {
                continue;
            }
            String message = switch (error.getField()) {
                case "activityDate" -> error.isBindingFailure() ? "請重新選一天。" : error.getDefaultMessage();
                case "startTime" -> "時間請用 24 小時制填寫，例如 09:30。";
                case "transportMode" -> "請從清單裡重新選一種交通方式。";
                case "latitude", "longitude", "placeId" -> "這個地點的位置無法辨識，請重新搜尋或直接輸入名稱。";
                default -> error.isBindingFailure() ? "這一欄請填數字。" : error.getDefaultMessage();
            };
            model.addAttribute(key, message);
        }
        if (model.containsAttribute("latitudeError") || model.containsAttribute("longitudeError")
                || model.containsAttribute("placeIdError")) {
            model.addAttribute("placeNameError", "這個地點的位置無法辨識，請重新搜尋或直接輸入名稱。");
        }
        return null;
    }

    private void addRoute(TripResponse trip, User user, Integer day, HttpServletRequest request, Model model) {
        List<ActivityResponse> activities = activityService.getActivitiesByTrip(trip.getId(), user.getId());
        addRoute(trip, user, activities, day, request, model);
    }

    /** What the list needs, for the page and for every answer that renders the day again. */
    private void addRoute(TripResponse trip, User user, List<ActivityResponse> activities, Integer day,
                          HttpServletRequest request, Model model) {
        LocalDate today = viewerTime.today(request);
        int shown = routeViewHelper.dayToShow(day, trip, activities, today);
        String base = tripBase(trip.getId());
        boolean canEdit = canEdit(findCurrentMember(trip, user.getId()));
        model.addAttribute("trip", trip);
        model.addAttribute("route", routeViewHelper.route(trip, activities, shown, today, base));
        model.addAttribute("canEdit", canEdit);
        model.addAttribute("canSort", canEdit);
        model.addAttribute("tripBase", base);
    }

    private String form(TripResponse trip, User user, List<ActivityResponse> activities, UUID activityId,
                        String title, int day, HttpServletRequest request, Model model) {
        String base = tripBase(trip.getId());
        String list = routeViewHelper.listHref(base, day);
        RouteViewHelper.Spot near = activities.stream()
                .map(ActivityResponse::getDay).distinct().sorted()
                .map(number -> routeViewHelper.spotOf(activities, number))
                .filter(Objects::nonNull)
                .findFirst().orElse(null);
        model.addAttribute("formAction", activityId == null ? base + "/activities" : base + "/activities/" + activityId);
        model.addAttribute("editingId", activityId);
        model.addAttribute("dayOptions", routeViewHelper.dayOptions(trip, activities));
        model.addAttribute("searchLat", near != null ? near.latitude() : DEFAULT_SEARCH_LAT);
        model.addAttribute("searchLng", near != null ? near.longitude() : DEFAULT_SEARCH_LNG);
        model.addAttribute("listHref", list);
        model.addAttribute("tripBase", base);
        openSheet(model, FORM_FRAGMENT, title, list);
        if (isHtmx(request)) {
            return FORM_FRAGMENT;
        }
        addRoute(trip, user, activities, day, request, model);
        return LIST_VIEW;
    }

    private String saved(TripResponse trip, User user, int day, String message,
                         HttpServletRequest request, HttpServletResponse response, Model model) {
        if (!isHtmx(request)) {
            return redirectWithSuccess(routeViewHelper.listHref(tripBase(trip.getId()), day), message);
        }
        addRoute(trip, user, day, request, model);
        response.setHeader("HX-Retarget", "#route-day");
        response.setHeader("HX-Reswap", "outerHTML");
        sheetDone(response, message);
        return DAY_UPDATE_FRAGMENT;
    }
}
