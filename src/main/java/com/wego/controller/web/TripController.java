package com.wego.controller.web;

import com.wego.dto.request.CreateTripRequest;
import com.wego.dto.request.UpdateTripRequest;
import com.wego.dto.response.TripResponse;
import com.wego.entity.User;
import com.wego.exception.ValidationException;
import com.wego.security.CurrentUser;
import com.wego.security.UserPrincipal;
import com.wego.service.TripListViewHelper;
import com.wego.service.TripViewHelper;
import com.wego.service.external.StorageException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;

import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.UUID;

/**
 * The trip list, a trip's overview, and the trip's own settings: its name, dates,
 * description and cover, and deleting it.
 *
 * Making a trip is a sheet over the trip list (/trips/create); a trip's settings are a
 * sheet over its overview (/trips/{id}/edit). Both addresses also work opened directly
 * and without JavaScript (docs/CONTRIB.md, 「抽屜有網址」).
 *
 * Only the trip's owner may change its settings or delete it (TripService).
 *
 * @contract
 *   - pre: user is authenticated
 *   - calls: TripService, TripListViewHelper, TripOverviewModel, ViewerTime
 *   - calledBy: Web browser requests
 */
@Controller
@RequestMapping("/trips")
@RequiredArgsConstructor
@Slf4j
public class TripController extends BaseWebController {

    static final String LIST_VIEW = "trip/list";
    static final String VIEW = "trip/view";
    static final String FORM_FRAGMENT = "trip/fragments :: settings";
    static final String SAVED_FRAGMENT = "trip/fragments :: saved";
    static final String REFRESH_FRAGMENT = "trip/fragments :: refresh";
    static final String DELETE_FRAGMENT = "trip/fragments :: delete-check";

    static final String NEW_TITLE = "新增行程";
    static final String EDIT_TITLE = "行程設定";
    static final String DELETE_TITLE = "刪除行程";

    /** Set once the reader has closed the card that explains the product. */
    static final String INTRO_COOKIE = "wego_intro";

    static final int TITLE_MAX = 100;
    static final int DESCRIPTION_MAX = 500;
    /** How many trips the list shows. */
    private static final int LIST_SIZE = 50;

    static final String TITLE_NEEDED = "寫上行程名稱。";
    static final String TITLE_TOO_LONG = "行程名稱最多 " + TITLE_MAX + " 個字。";
    static final String DESCRIPTION_TOO_LONG = "簡介最多 " + DESCRIPTION_MAX + " 個字。";
    static final String DATES_NEEDED = "選出發日和回程日。";
    static final String DATES_BACKWARDS = "回程日不能比出發日早。";
    static final String COVER_TOO_LARGE = "這張圖片超過 5 MB，換一張小一點的。";
    static final String COVER_FORMAT = "封面只能是 JPG、PNG 或 WebP。";
    static final String COVER_NOT_IMAGE = "這個檔案的內容不是圖片，換一個檔案。";
    static final String COVER_NOT_SAVED = "封面圖片沒有存好，再試一次。";

    static final String CREATED = "已建立行程";
    static final String CREATED_WITHOUT_COVER = "行程已經建立，但封面圖片沒有存好。可以到行程設定再傳一次。";
    static final String SAVED = "已儲存行程設定";
    static final String OWNER_ONLY = "只有行程的建立者可以修改行程設定。";
    static final String DELETE_OWNER_ONLY = "只有行程的建立者可以刪除行程。";

    private final TripViewHelper tripViewHelper;
    private final TripListViewHelper tripListViewHelper;
    private final TripOverviewModel tripOverviewModel;
    private final ViewerTime viewerTime;

    /**
     * What the trip form holds, as it was typed: shown again when something has to be
     * corrected.
     *
     * @param title the trip's name
     * @param description what the trip is about
     * @param startDate the first day as an ISO date, or empty
     * @param endDate the last day as an ISO date, or empty
     */
    public record TripForm(String title, String description, String startDate, String endDate) {}

    /** The form's content once it has been checked. */
    private record Checked(String title, String description, LocalDate start, LocalDate end, boolean ok) {}

    /**
     * The reader's trips, grouped by where each is in time for the reader.
     *
     * @contract
     *   - post: model has tripList, greeting, viewerName and showIntro
     *   - calls: TripService#getUserTrips, TripListViewHelper#build
     */
    @GetMapping
    public String listTrips(@CurrentUser UserPrincipal principal, HttpServletRequest request, Model model) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return "redirect:/login";
        }
        addList(user, request, model);
        return LIST_VIEW;
    }

    /**
     * Closes the card that explains the product, for good.
     *
     * @contract
     *   - post: the response sets {@link #INTRO_COOKIE} for a year
     *   - post: htmx request: an empty answer (the card is swapped away); otherwise back
     *           to the trip list
     */
    @PostMapping("/intro")
    public String closeIntro(@CurrentUser UserPrincipal principal, HttpServletRequest request,
                             HttpServletResponse response) {
        if (getCurrentUser(principal) == null) {
            return "redirect:/login";
        }
        response.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(INTRO_COOKIE, "seen")
                .path("/")
                .maxAge(Duration.ofDays(365))
                .httpOnly(true)
                .secure(request.isSecure())
                .sameSite("Lax")
                .build()
                .toString());
        return isHtmx(request) ? NOTHING : "redirect:/trips";
    }

    /**
     * The form for a new trip, in the sheet over the trip list.
     *
     * @contract
     *   - post: htmx request: the form fragment; otherwise the trip list with the sheet open
     */
    @GetMapping("/create")
    public String showCreateForm(@CurrentUser UserPrincipal principal, HttpServletRequest request, Model model) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return "redirect:/login";
        }
        model.addAttribute("tripForm", new TripForm("", "", "", ""));
        return createForm(user, request, model);
    }

    /**
     * Makes a trip.
     *
     * @contract
     *   - post: something to correct: 200 with the form, what was typed kept, the reason
     *           at the field; nothing is made
     *   - post: made: the new trip's overview with a message. A cover that could not be
     *           stored does not undo the trip; the message says so
     *   - calls: TripService#validateCoverImage, TripService#createTrip,
     *            TripService#uploadCoverImage, TripService#updateTrip
     */
    @PostMapping("/create")
    public String createTrip(@RequestParam(required = false) String title,
                             @RequestParam(required = false) String description,
                             @RequestParam(required = false) String startDate,
                             @RequestParam(required = false) String endDate,
                             @RequestParam(required = false) MultipartFile coverImage,
                             @CurrentUser UserPrincipal principal,
                             HttpServletRequest request,
                             Model model) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return "redirect:/login";
        }

        Checked form = check(title, description, startDate, endDate, coverImage, model);
        if (!form.ok()) {
            return createForm(user, request, model);
        }

        TripResponse created = tripService.createTrip(CreateTripRequest.builder()
                .title(form.title())
                .description(form.description())
                .startDate(form.start())
                .endDate(form.end())
                .baseCurrency("TWD")
                .build(), user);
        log.info("Created trip {} by user {}", created.getId(), user.getId());

        String target = "/trips/" + created.getId();
        if (hasFile(coverImage)) {
            String cover = storeCover(created.getId(), user.getId(), coverImage);
            if (cover == null) {
                return redirectWithError(target, CREATED_WITHOUT_COVER);
            }
            tripService.updateTrip(created.getId(), UpdateTripRequest.builder().coverImageUrl(cover).build(),
                    user.getId());
        }
        return redirectWithSuccess(target, CREATED);
    }

    /**
     * The trip's overview: one page whose content follows where the trip is in time for
     * the person looking at it (before it starts, while it is under way, after it is over).
     *
     * @contract
     *   - pre: id != null, the user is a member of the trip
     *   - post: model has trip, members, tripBase, canEdit, isOwner and overview
     *   - calls: TripService#getTrip, TripOverviewModel#fill
     */
    @GetMapping("/{id}")
    public String showTripDetail(@PathVariable UUID id,
                                  @CurrentUser UserPrincipal principal,
                                  HttpServletRequest request,
                                  Model model) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return "redirect:/login";
        }

        TripResponse trip = loadTrip(id, user.getId());
        if (trip == null) {
            return tripNotFound();
        }

        addOverview(trip, user, request, model);
        // An open page asking again (X-WeGo-Refresh): what the overview shows, and its title
        return isRefresh(request) ? REFRESH_FRAGMENT : VIEW;
    }

    /**
     * The trip's settings, in the sheet over its overview.
     *
     * @contract
     *   - post: not the owner: back to the overview, told why
     *   - post: htmx request: the form fragment; otherwise the overview with the sheet open
     */
    @GetMapping("/{id}/edit")
    public String showEditForm(@PathVariable UUID id,
                               @CurrentUser UserPrincipal principal,
                               HttpServletRequest request,
                               Model model) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return "redirect:/login";
        }
        TripResponse trip = loadTrip(id, user.getId());
        if (trip == null) {
            return tripNotFound();
        }
        if (!isOwner(findCurrentMember(trip, user.getId()))) {
            return redirectWithError("/trips/" + id, OWNER_ONLY);
        }

        model.addAttribute("tripForm", new TripForm(trip.getTitle(), trip.getDescription(),
                trip.getStartDate() != null ? trip.getStartDate().toString() : "",
                trip.getEndDate() != null ? trip.getEndDate().toString() : ""));
        return editForm(trip, user, request, model);
    }

    /**
     * Saves the trip's settings.
     *
     * @contract
     *   - post: not the owner: back to the overview, told why; nothing is changed
     *   - post: something to correct, or a new cover that could not be stored: 200 with
     *           the form; nothing is changed
     *   - post: saved, htmx request: the overview's content (the response retargets the
     *           swap to it and carries the page's new title) and the signal that closes
     *           the sheet; otherwise a redirect to the overview with a message
     *   - calls: TripService#validateCoverImage, TripService#uploadCoverImage,
     *            TripService#updateTrip, TripService#deleteCoverImage
     */
    @PostMapping("/{id}/edit")
    public String updateTrip(@PathVariable UUID id,
                             @RequestParam(required = false) String title,
                             @RequestParam(required = false) String description,
                             @RequestParam(required = false) String startDate,
                             @RequestParam(required = false) String endDate,
                             @RequestParam(required = false) MultipartFile coverImage,
                             @CurrentUser UserPrincipal principal,
                             HttpServletRequest request,
                             HttpServletResponse response,
                             Model model) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return "redirect:/login";
        }
        TripResponse trip = loadTrip(id, user.getId());
        if (trip == null) {
            return tripNotFound();
        }
        String overview = "/trips/" + id;
        if (!isOwner(findCurrentMember(trip, user.getId()))) {
            return redirectWithError(overview, OWNER_ONLY);
        }

        Checked form = check(title, description, startDate, endDate, coverImage, model);
        if (!form.ok()) {
            return editForm(trip, user, request, model);
        }

        String oldCover = trip.getCoverImageUrl();
        String newCover = null;
        if (hasFile(coverImage)) {
            newCover = storeCover(id, user.getId(), coverImage);
            if (newCover == null) {
                model.addAttribute("coverError", COVER_NOT_SAVED);
                return editForm(trip, user, request, model);
            }
        }

        tripService.updateTrip(id, UpdateTripRequest.builder()
                .title(form.title())
                .description(form.description())
                .startDate(form.start())
                .endDate(form.end())
                .coverImageUrl(newCover)
                .build(), user.getId());
        log.info("Updated trip {} by user {}", id, user.getId());
        if (newCover != null && oldCover != null) {
            tripService.deleteCoverImage(oldCover);
        }

        if (!isHtmx(request)) {
            return redirectWithSuccess(overview, SAVED);
        }
        TripResponse saved = loadTrip(id, user.getId());
        if (saved == null) {
            return tripNotFound();
        }
        addOverview(saved, user, request, model);
        response.setHeader("HX-Retarget", "#main-content");
        response.setHeader("HX-Reswap", "outerHTML");
        sheetDone(response, SAVED);
        return SAVED_FRAGMENT;
    }

    /**
     * Deletes a trip, once the owner has said they are sure.
     *
     * With the script the page's dialog has asked before the request is sent (hx-confirm on
     * the form). Without it nothing has asked yet, so the first request is answered with the
     * question itself, in the sheet over the overview, and nothing is deleted until the
     * answer comes back with confirmed=true.
     *
     * @contract
     *   - pre: the user is the trip's owner; anyone else is sent back to the overview with
     *          the reason, a trip that cannot be opened to the trip list
     *   - post: htmx, or confirmed=true: the trip and everything in it is deleted, and the
     *           trip list says which trip it was
     *   - post: otherwise: 200 with the overview and the question in the open sheet; nothing
     *           is deleted
     *   - calls: TripService#deleteTrip
     *
     * @param id the trip
     * @param confirmed "true" when the owner has answered the question
     * @param principal who is asking
     * @param request the request
     * @param model the model
     * @return a redirect, or the overview with the question
     */
    @PostMapping("/{id}/delete")
    public String deleteTrip(@PathVariable UUID id,
                             @RequestParam(required = false) String confirmed,
                             @CurrentUser UserPrincipal principal,
                             HttpServletRequest request,
                             Model model) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return "redirect:/login";
        }
        TripResponse trip = loadTrip(id, user.getId());
        if (trip == null) {
            return tripNotFound();
        }
        String overview = "/trips/" + id;
        if (!isOwner(findCurrentMember(trip, user.getId()))) {
            return redirectWithError(overview, DELETE_OWNER_ONLY);
        }
        if (!isHtmx(request) && !"true".equals(confirmed)) {
            model.addAttribute("deleteAction", overview + "/delete");
            model.addAttribute("editingTitle", trip.getTitle());
            model.addAttribute("settingsHref", overview + "/edit");
            openSheet(model, DELETE_FRAGMENT, DELETE_TITLE, overview);
            addOverview(trip, user, request, model);
            return VIEW;
        }

        tripService.deleteTrip(id, user.getId());
        log.info("Deleted trip {} by user {}", id, user.getId());
        return redirectWithSuccess("/trips", "已刪除行程：" + trip.getTitle());
    }

    /** Puts what the trip list shows into the model. */
    private void addList(User user, HttpServletRequest request, Model model) {
        List<TripResponse> trips = tripService.getUserTrips(user.getId(),
                PageRequest.of(0, LIST_SIZE, Sort.by(Sort.Direction.DESC, "startDate"))).getContent();
        model.addAttribute("tripList", tripListViewHelper.build(trips, viewerTime.today(request)));
        model.addAttribute("greeting", tripViewHelper.greetingAt(viewerTime.now(request).toLocalTime()));
        model.addAttribute("viewerName", user.getNickname());
        model.addAttribute("showIntro", !hasCookie(request, INTRO_COOKIE));
    }

    /** Puts the overview of a trip into the model. */
    private void addOverview(TripResponse trip, User user, HttpServletRequest request, Model model) {
        TripResponse.MemberSummary me = findCurrentMember(trip, user.getId());
        tripOverviewModel.fill(model, trip, user.getId(), canEdit(me), isOwner(me), request);
    }

    /** The form for a new trip: the fragment for htmx, otherwise the trip list with the sheet open. */
    private String createForm(User user, HttpServletRequest request, Model model) {
        model.addAttribute("formAction", "/trips/create");
        model.addAttribute("editing", false);
        model.addAttribute("formToday", viewerTime.today(request));
        openSheet(model, FORM_FRAGMENT, NEW_TITLE, "/trips");
        if (isHtmx(request)) {
            return FORM_FRAGMENT;
        }
        addList(user, request, model);
        return LIST_VIEW;
    }

    /** The settings of a trip: the fragment for htmx, otherwise its overview with the sheet open. */
    private String editForm(TripResponse trip, User user, HttpServletRequest request, Model model) {
        String overview = "/trips/" + trip.getId();
        model.addAttribute("formAction", overview + "/edit");
        model.addAttribute("deleteAction", overview + "/delete");
        model.addAttribute("editing", true);
        model.addAttribute("editingTitle", trip.getTitle());
        model.addAttribute("coverUrl", trip.getCoverImageUrl());
        model.addAttribute("formToday", viewerTime.today(request));
        openSheet(model, FORM_FRAGMENT, EDIT_TITLE, overview);
        if (isHtmx(request)) {
            return FORM_FRAGMENT;
        }
        addOverview(trip, user, request, model);
        return VIEW;
    }

    /**
     * Checks what the form sent and puts it back into the model, with the reason at each
     * field that has to be corrected.
     *
     * @contract
     *   - post: model has tripForm; titleError, descriptionError, datesError, coverError
     *           where something is wrong
     *   - post: ok only when nothing is wrong; then start and end are dates in order
     */
    private Checked check(String title, String description, String startDate, String endDate,
                          MultipartFile coverImage, Model model) {
        String name = title == null ? "" : title.trim();
        String about = description == null ? "" : description.trim();
        LocalDate start = parse(startDate);
        LocalDate end = parse(endDate);
        model.addAttribute("tripForm", new TripForm(name, about,
                start != null ? start.toString() : "", end != null ? end.toString() : ""));

        boolean ok = true;
        if (name.isEmpty()) {
            model.addAttribute("titleError", TITLE_NEEDED);
            ok = false;
        } else if (name.length() > TITLE_MAX) {
            model.addAttribute("titleError", TITLE_TOO_LONG);
            ok = false;
        }
        if (about.length() > DESCRIPTION_MAX) {
            model.addAttribute("descriptionError", DESCRIPTION_TOO_LONG);
            ok = false;
        }
        if (start == null || end == null) {
            model.addAttribute("datesError", DATES_NEEDED);
            ok = false;
        } else if (end.isBefore(start)) {
            model.addAttribute("datesError", DATES_BACKWARDS);
            ok = false;
        }
        if (hasFile(coverImage)) {
            try {
                tripService.validateCoverImage(coverImage);
            } catch (ValidationException e) {
                model.addAttribute("coverError", coverMessage(e.getErrorCode()));
                ok = false;
            }
        }
        return new Checked(name, about, start, end, ok);
    }

    /**
     * Stores a cover image for a trip.
     *
     * @return the cover's address, or null when it could not be stored (logged)
     */
    private String storeCover(UUID tripId, UUID userId, MultipartFile coverImage) {
        try {
            return tripService.uploadCoverImage(tripId, userId, coverImage);
        } catch (ValidationException | StorageException e) {
            log.warn("Cover of trip {} could not be stored", tripId, e);
            return null;
        }
    }

    private static String coverMessage(String code) {
        return switch (code == null ? "" : code) {
            case "FILE_TOO_LARGE" -> COVER_TOO_LARGE;
            case "UNSUPPORTED_FORMAT" -> COVER_FORMAT;
            case "INVALID_FILE_CONTENT" -> COVER_NOT_IMAGE;
            default -> COVER_NOT_SAVED;
        };
    }

    private static boolean hasFile(MultipartFile file) {
        return file != null && !file.isEmpty();
    }

    private static LocalDate parse(String day) {
        if (day == null || day.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(day.trim());
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static boolean hasCookie(HttpServletRequest request, String name) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return false;
        }
        for (Cookie cookie : cookies) {
            if (name.equals(cookie.getName())) {
                return true;
            }
        }
        return false;
    }
}
