package com.wego.controller.web;

import com.wego.dto.request.CreateInviteLinkRequest;
import com.wego.dto.response.InviteLinkResponse;
import com.wego.dto.response.TripResponse;
import com.wego.entity.Role;
import com.wego.entity.User;
import com.wego.exception.BusinessException;
import com.wego.exception.ForbiddenException;
import com.wego.exception.ResourceNotFoundException;
import com.wego.exception.ValidationException;
import com.wego.security.CurrentUser;
import com.wego.security.UserPrincipal;
import com.wego.service.GhostMemberService;
import com.wego.service.InviteLinkService;
import com.wego.service.MemberViewHelper;
import com.wego.service.ShareLinkService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;
import java.util.UUID;

/**
 * The members of a trip: a sheet over the trip's overview.
 *
 * Everyone is also where the trip is shared from: the invite link (join as an editor) and
 * the share link (read without signing in).
 *
 * The sheet has two contents, each with an address: everyone (…/members) and one person
 * (…/members/{memberId}, for the trip's owner). An htmx request is answered with the
 * sheet's content; anything else with the overview and the sheet open over it. A change is
 * answered with everyone again and, when the overview shows what changed, the overview's
 * parts (templates/member/fragments.html).
 *
 * Who may do what is decided by the services; the page only leaves out what would be
 * refused.
 *
 * @contract
 *   - pre: the user is signed in and a member of the trip
 *   - calledBy: Web browser requests
 *   - calls: TripService, GhostMemberService, InviteLinkService, ShareLinkService,
 *            MemberViewHelper, TripOverviewModel
 */
@Controller
@RequestMapping("/trips/{tripId}/members")
@RequiredArgsConstructor
@Slf4j
public class MemberWebController extends BaseWebController {

    static final String VIEW = "trip/view";
    static final String LIST_FRAGMENT = "member/fragments :: list";
    static final String PERSON_FRAGMENT = "member/fragments :: person";
    /** Everyone, and the overview's parts that show the members. */
    static final String CHANGED_FRAGMENT = "member/fragments :: changed";

    static final String LIST_TITLE = "成員";

    static final String NAME_NEEDED = "寫上名字。";
    static final String NAME_TAKEN = "已經有人叫這個名字了，換一個寫法。";
    static final String TRIP_FULL = "這個行程的人數已經到上限，沒辦法再加人。";
    static final String NOT_ADDED = "沒有加進去，請再試一次。";
    static final String HAS_RECORDS = "有花費記在這個人身上，不能直接移除。先把紀錄併給已經加入的成員，或刪掉那些花費。";
    static final String NOT_MERGED = "沒有合併，請再試一次。";
    static final String TARGET_NEEDED = "選一位要接手紀錄的成員。";
    static final String SHARED = "分享連結好了，複製後傳給要看的人。";
    static final String SHARING_STOPPED = "已停止分享，原本的連結不能用了。";

    private final GhostMemberService ghostMemberService;
    private final InviteLinkService inviteLinkService;
    private final ShareLinkService shareLinkService;
    private final MemberViewHelper memberViewHelper;
    private final TripOverviewModel tripOverviewModel;
    private final ViewerTime viewerTime;

    /**
     * Everyone in the trip, and the invite link.
     *
     * @contract
     *   - pre: the user is a member of the trip
     *   - post: htmx request: the sheet's content; otherwise the overview with the sheet open
     *   - calls: TripService#getTrip, InviteLinkService#getActiveInviteLinks
     *   - calledBy: GET /trips/{tripId}/members
     */
    @GetMapping
    public String list(@PathVariable UUID tripId,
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
        return everyone(trip, user, request, model);
    }

    /**
     * One person, with what the trip's owner may do about them.
     *
     * @contract
     *   - pre: the user is a member of the trip
     *   - post: the owner gets the person; anyone else, or an id with nothing to manage (the
     *           owner themselves, someone no longer in the trip), is sent to everyone
     *   - calledBy: GET /trips/{tripId}/members/{memberId}
     */
    @GetMapping("/{memberId}")
    public String person(@PathVariable UUID tripId,
                         @PathVariable UUID memberId,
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
        if (!isOwner(findCurrentMember(trip, user.getId()))) {
            return "redirect:" + page(tripId);
        }
        return onePerson(trip, user, memberId, null, request, model);
    }

    /**
     * Makes an invite link.
     *
     * @contract
     *   - pre: the user owns the trip or may edit it, otherwise 403
     *   - post: a link that lets someone join as an editor for
     *           {@link MemberViewHelper#INVITE_DAYS} days
     *   - post: everyone again, with the link (htmx) or a redirect to it
     *   - calls: InviteLinkService#createInviteLink
     *   - calledBy: POST /trips/{tripId}/members/invite
     */
    @PostMapping("/invite")
    public String invite(@PathVariable UUID tripId,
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
        inviteLinkService.createInviteLink(tripId, CreateInviteLinkRequest.builder()
                .role(Role.EDITOR)
                .expiryDays(MemberViewHelper.INVITE_DAYS)
                .build(), user.getId());
        return done(tripId, user, false, "邀請連結好了，複製後傳給朋友。", request, response, model);
    }

    /**
     * Shares the trip: makes the link that lets whoever holds it read the trip without
     * signing in (ADR-011).
     *
     * @contract
     *   - pre: the user owns the trip or may edit it, otherwise 403
     *   - post: the trip has a share link (the one it had is kept); everyone again with the
     *           link, and the overview's parts, which say that the trip is shared (htmx),
     *           or a redirect
     *   - calls: ShareLinkService#start
     *   - calledBy: POST /trips/{tripId}/members/share
     */
    @PostMapping("/share")
    public String share(@PathVariable UUID tripId,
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
        shareLinkService.start(tripId, user.getId());
        return done(tripId, user, true, SHARED, request, response, model);
    }

    /**
     * Stops sharing the trip: the link stops working, for good.
     *
     * @contract
     *   - pre: the user owns the trip or may edit it, otherwise 403
     *   - post: the trip has no share link; everyone again and the overview's parts (htmx),
     *           or a redirect
     *   - calls: ShareLinkService#stop
     *   - calledBy: POST /trips/{tripId}/members/share/stop
     */
    @PostMapping("/share/stop")
    public String stopSharing(@PathVariable UUID tripId,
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
        shareLinkService.stop(tripId, user.getId());
        return done(tripId, user, true, SHARING_STOPPED, request, response, model);
    }

    /**
     * Gives someone without an account a place in the trip.
     *
     * @contract
     *   - pre: the user owns the trip, otherwise 403
     *   - post: with a usable name: the person is in the trip; everyone again and the
     *           overview's parts (htmx), or a redirect
     *   - post: otherwise: everyone again with the form open, what was typed and what is
     *           wrong at the field, status 200
     *   - calls: GhostMemberService#createGhostMember
     *   - calledBy: POST /trips/{tripId}/members/waiting
     */
    @PostMapping("/waiting")
    public String addWaiting(@PathVariable UUID tripId,
                             @RequestParam(required = false) String name,
                             @RequestParam(required = false) String note,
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
        String typed = name != null ? name.trim() : "";
        String wrong = typed.isEmpty() ? NAME_NEEDED : null;
        String added = typed;
        if (wrong == null) {
            try {
                added = ghostMemberService.createGhostMember(tripId, typed, blankToNull(note), user.getId()).getDisplayName();
            } catch (ValidationException e) {
                log.warn("No placeholder member in trip {}: {}", tripId, e.getMessage());
                wrong = messageForName(e.getErrorCode());
            }
        }
        if (wrong != null) {
            model.addAttribute("waitingName", typed);
            model.addAttribute("waitingNote", note);
            model.addAttribute("waitingError", wrong);
            return everyone(trip, user, request, model);
        }
        return done(tripId, user, true, "已加入：" + added, request, response, model);
    }

    /**
     * Changes what a member may do.
     *
     * @contract
     *   - pre: the user owns the trip, otherwise 403; memberId is a member with an account
     *          who is not the owner, otherwise 404 or 400
     *   - pre: role is EDITOR or VIEWER, otherwise 400
     *   - post: the member has the role; everyone again (htmx) or a redirect
     *   - calls: TripService#changeMemberRole
     *   - calledBy: POST /trips/{tripId}/members/{memberId}/role
     */
    @PostMapping("/{memberId}/role")
    public String changeRole(@PathVariable UUID tripId,
                             @PathVariable UUID memberId,
                             @RequestParam Role role,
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
        TripResponse.MemberSummary member = memberOf(trip, memberId);
        tripService.changeMemberRole(tripId, memberId, role, user.getId());
        log.info("Member {} of trip {} is now {} (by {})", memberId, tripId, role, user.getId());
        return done(tripId, user, false,
                "已把" + MemberViewHelper.nameOf(member) + "改成" + MemberViewHelper.roleLabel(role),
                request, response, model);
    }

    /**
     * Takes someone out of the trip.
     *
     * @contract
     *   - pre: the user owns the trip, otherwise 403; memberId is in the trip, otherwise 404
     *   - post: the person is no longer in the trip; everyone again and the overview's
     *           parts (htmx), or a redirect
     *   - post: someone without an account who has expenses stays: the person again with
     *           why, status 200
     *   - calls: TripService#removeMember, GhostMemberService#removeGhostMember
     *   - calledBy: POST /trips/{tripId}/members/{memberId}/remove
     */
    @PostMapping("/{memberId}/remove")
    public String remove(@PathVariable UUID tripId,
                         @PathVariable UUID memberId,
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
        TripResponse.MemberSummary member = memberOf(trip, memberId);
        if (member.isGhost()) {
            try {
                ghostMemberService.removeGhostMember(tripId, memberId, user.getId());
            } catch (BusinessException e) {
                if (!"GHOST_HAS_EXPENSES".equals(e.getErrorCode())) {
                    throw e;
                }
                log.warn("Placeholder member {} of trip {} stays: {}", memberId, tripId, e.getMessage());
                if (!isHtmx(request)) {
                    return redirectWithError(page(tripId) + "/" + memberId, HAS_RECORDS);
                }
                return onePerson(trip, user, memberId, HAS_RECORDS, request, model);
            }
        } else {
            if (memberId.equals(user.getId())) {
                // Leaving has its own address and its own answer
                throw new ValidationException("INVALID_MEMBER", "Use …/members/leave to leave a trip");
            }
            tripService.removeMember(tripId, memberId, user.getId());
        }
        log.info("Member {} removed from trip {} by {}", memberId, tripId, user.getId());
        return done(tripId, user, true, "已移出行程：" + MemberViewHelper.nameOf(member), request, response, model);
    }

    /**
     * Gives the records of someone without an account to a member who has joined.
     *
     * @contract
     *   - pre: the user owns the trip, otherwise 403; memberId is someone without an
     *          account in the trip, otherwise 404
     *   - post: with a member chosen who can take them: what the person paid and owes is
     *           the member's, the person is gone; everyone again and the overview's parts
     *           (htmx), or a redirect
     *   - post: otherwise: the person again with what is wrong, status 200
     *   - calls: GhostMemberService#mergeGhostToUser
     *   - calledBy: POST /trips/{tripId}/members/{memberId}/merge
     */
    @PostMapping("/{memberId}/merge")
    public String merge(@PathVariable UUID tripId,
                        @PathVariable UUID memberId,
                        @RequestParam(required = false) UUID target,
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
        TripResponse.MemberSummary member = memberOf(trip, memberId);
        if (!member.isGhost()) {
            throw new ResourceNotFoundException("GhostMember", memberId.toString());
        }
        String wrong = target == null ? TARGET_NEEDED : null;
        String targetName = "";
        if (wrong == null) {
            try {
                ghostMemberService.mergeGhostToUser(tripId, memberId, target, user.getId());
                targetName = MemberViewHelper.nameOf(memberOf(trip, target));
            } catch (BusinessException e) {
                if (e instanceof ForbiddenException || e instanceof ResourceNotFoundException) {
                    // Who may do this and whether the person exists are not for the sheet to say
                    throw e;
                }
                log.warn("Placeholder member {} of trip {} not merged: {}", memberId, tripId, e.getMessage());
                wrong = NOT_MERGED;
            }
        }
        if (wrong != null) {
            if (!isHtmx(request)) {
                return redirectWithError(page(tripId) + "/" + memberId, wrong);
            }
            return onePerson(trip, user, memberId, wrong, request, model);
        }
        log.info("Placeholder member {} of trip {} merged into {} by {}", memberId, tripId, target, user.getId());
        return done(tripId, user, true,
                "已把" + MemberViewHelper.nameOf(member) + "的紀錄併給" + targetName, request, response, model);
    }

    /**
     * Leaves the trip.
     *
     * @contract
     *   - pre: the user is a member who does not own the trip, otherwise 403
     *   - post: the user is no longer a member; the trip list says so
     *   - calls: TripService#removeMember
     *   - calledBy: POST /trips/{tripId}/members/leave
     */
    @PostMapping("/leave")
    public String leave(@PathVariable UUID tripId, @CurrentUser UserPrincipal principal) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return "redirect:/login";
        }
        TripResponse trip = loadTrip(tripId, user.getId());
        if (trip == null) {
            return tripNotFound();
        }
        tripService.removeMember(tripId, user.getId(), user.getId());
        log.info("User {} left trip {}", user.getId(), tripId);
        return redirectWithSuccess("/trips", "已離開：" + trip.getTitle());
    }

    /** What to tell the owner when a name cannot be used. */
    static String messageForName(String errorCode) {
        return switch (errorCode != null ? errorCode : "") {
            case "INVALID_NAME" -> NAME_NEEDED;
            case "DUPLICATE_GHOST_NAME" -> NAME_TAKEN;
            case "MEMBER_LIMIT_EXCEEDED" -> TRIP_FULL;
            default -> NOT_ADDED;
        };
    }

    private static String page(UUID tripId) {
        return "/trips/" + tripId + "/members";
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.trim();
    }

    /** The member of the trip with this id; 404 when there is none. */
    private static TripResponse.MemberSummary memberOf(TripResponse trip, UUID memberId) {
        List<TripResponse.MemberSummary> members = trip.getMembers() != null ? trip.getMembers() : List.of();
        return members.stream()
                .filter(member -> memberId.equals(member.getUserId()))
                .findFirst()
                .orElseThrow(() -> ResourceNotFoundException.withCode("MEMBER_NOT_FOUND", "找不到此成員"));
    }

    /** Puts what the sheet with everyone shows into the model. */
    private void addEveryone(TripResponse trip, User user, HttpServletRequest request, Model model) {
        UUID tripId = trip.getId();
        TripResponse.MemberSummary me = findCurrentMember(trip, user.getId());
        boolean canInvite = canEdit(me);
        InviteLinkResponse link = null;
        String shareUrl = null;
        if (canInvite) {
            try {
                List<InviteLinkResponse> links = inviteLinkService.getActiveInviteLinks(tripId, user.getId());
                link = linkToShow(links);
            } catch (RuntimeException e) {
                // The people are still worth showing; making a link again will say what is wrong
                log.warn("Invite links of trip {} could not be read", tripId, e);
            }
            try {
                shareUrl = shareLinkService.addressOf(tripId, user.getId()).orElse(null);
            } catch (RuntimeException e) {
                log.warn("The share link of trip {} could not be read", tripId, e);
            }
        }
        String base = "/trips/" + tripId;
        model.addAttribute("memberSheet", memberViewHelper.sheet(trip.getMembers(), user.getId(), isOwner(me),
                canInvite, link, shareUrl, base, viewerTime.zone(request)));
        model.addAttribute("trip", trip);
        model.addAttribute("tripBase", base);
        model.addAttribute("sheetAddress", page(tripId));
    }

    /**
     * The link the sheet shows: one that makes editors (the kind the sheet makes) before any
     * other still in use.
     */
    private static InviteLinkResponse linkToShow(List<InviteLinkResponse> links) {
        if (links == null || links.isEmpty()) {
            return null;
        }
        return links.stream()
                .filter(link -> link.getRole() == Role.EDITOR)
                .findFirst()
                .orElse(links.get(0));
    }

    /** Puts the overview under the sheet into the model. */
    private void addOverview(TripResponse trip, User user, HttpServletRequest request, Model model) {
        TripResponse.MemberSummary me = findCurrentMember(trip, user.getId());
        tripOverviewModel.fill(model, trip, user.getId(), canEdit(me), isOwner(me), request);
    }

    private String everyone(TripResponse trip, User user, HttpServletRequest request, Model model) {
        addEveryone(trip, user, request, model);
        openSheet(model, LIST_FRAGMENT, LIST_TITLE, "/trips/" + trip.getId());
        if (isHtmx(request)) {
            return LIST_FRAGMENT;
        }
        addOverview(trip, user, request, model);
        return VIEW;
    }

    private String onePerson(TripResponse trip, User user, UUID memberId, String wrong,
                             HttpServletRequest request, Model model) {
        String base = "/trips/" + trip.getId();
        MemberViewHelper.Detail detail = memberViewHelper.detail(trip.getMembers(), memberId, user.getId(), base);
        if (detail == null) {
            return "redirect:" + page(trip.getId());
        }
        model.addAttribute("memberDetail", detail);
        model.addAttribute("memberError", wrong);
        model.addAttribute("tripBase", base);
        model.addAttribute("sheetAddress", detail.person().href());
        openSheet(model, PERSON_FRAGMENT, detail.person().name(), "/trips/" + trip.getId());
        if (isHtmx(request)) {
            return PERSON_FRAGMENT;
        }
        addOverview(trip, user, request, model);
        return VIEW;
    }

    /**
     * The answer to a change that was made: everyone as they are now. The trip is read
     * again, because its members are what changed.
     *
     * @param overview whether the overview shows what changed (who is in the trip)
     */
    private String done(UUID tripId, User user, boolean overview, String message,
                        HttpServletRequest request, HttpServletResponse response, Model model) {
        if (!isHtmx(request)) {
            return redirectWithSuccess(page(tripId), message);
        }
        TripResponse trip = loadTrip(tripId, user.getId());
        if (trip == null) {
            return tripNotFound();
        }
        addEveryone(trip, user, request, model);
        notice(response, message);
        if (!overview) {
            return LIST_FRAGMENT;
        }
        addOverview(trip, user, request, model);
        return CHANGED_FRAGMENT;
    }
}
