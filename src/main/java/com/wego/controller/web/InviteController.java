package com.wego.controller.web;

import com.wego.dto.response.InvitePageData;
import com.wego.entity.User;
import com.wego.exception.ValidationException;
import com.wego.service.InviteLinkService;
import com.wego.service.MemberViewHelper;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import com.wego.security.CurrentUser;
import com.wego.security.UserPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Where an invite link leads: the page that says which trip one is invited to, and joining.
 *
 * What is wrong with the link itself is the page's content (inviteProblem); what happened
 * when joining was tried is a message for the next page (flash, shown by the layout).
 *
 * @contract
 *   - pre: All endpoints require authentication (Spring Security handles redirect)
 *   - post: User is added to trip or told why not
 *   - calls: InviteLinkService, ViewerTime
 */
@Controller
@RequestMapping("/invite")
@RequiredArgsConstructor
@Slf4j
public class InviteController extends BaseWebController {

    private static final Pattern TOKEN_PATTERN = Pattern.compile("[A-Za-z0-9_-]+");
    private static final int MAX_TOKEN_LENGTH = 64;

    static final String VIEW = "trip/invite";

    static final String BAD_LINK = "這個邀請連結不能用";
    static final String NO_ACCOUNT = "帳號還沒有建立好，請重新登入";
    static final String JOINED = "已加入行程";

    private final InviteLinkService inviteLinkService;
    private final ViewerTime viewerTime;

    /**
     * The page an invite link leads to: which trip, what one may do in it, and the button
     * that joins.
     *
     * @contract
     *   - pre: user is authenticated (enforced by Spring Security)
     *   - post: an invite that can be used: model has token, tripTitle, tripStartDate,
     *           tripEndDate, memberCount, inviteRoleText, inviteUntil, expiresWithin24h
     *   - post: an invite that cannot: model has inviteProblem, and nothing about a trip
     *   - post: someone already in the trip is sent to it
     *   - calls: InviteLinkService#getInvitePageData
     */
    @GetMapping("/{token}")
    public String showInvitePage(@PathVariable String token,
                                  @CurrentUser UserPrincipal principal,
                                  HttpServletRequest request,
                                  Model model) {
        if (!isValidTokenFormat(token)) {
            model.addAttribute("inviteProblem", BAD_LINK);
            return VIEW;
        }

        User user = getCurrentUser(principal);
        if (user == null) {
            model.addAttribute("inviteProblem", NO_ACCOUNT);
            return VIEW;
        }

        InvitePageData pageData = inviteLinkService.getInvitePageData(token, user.getId());

        if (pageData.getError() != null) {
            model.addAttribute("inviteProblem", pageData.getError());
            return VIEW;
        }

        if (pageData.isAlreadyMember()) {
            return "redirect:/trips/" + pageData.getTripId();
        }

        model.addAttribute("token", pageData.getToken());
        model.addAttribute("tripTitle", pageData.getTripTitle());
        model.addAttribute("tripStartDate", pageData.getTripStartDate());
        model.addAttribute("tripEndDate", pageData.getTripEndDate());
        model.addAttribute("memberCount", pageData.getMemberCount());
        model.addAttribute("inviteRoleText", "VIEWER".equals(pageData.getInviteRole())
                ? "加入後你是檢視者：看得到全部內容，不能改。"
                : "加入後你是編輯者：可以排路線、記花費、上傳文件。");
        model.addAttribute("inviteUntil", pageData.getExpiresAt() != null
                ? MemberViewHelper.untilText(pageData.getExpiresAt().toInstant(), viewerTime.zone(request))
                : null);
        model.addAttribute("expiresWithin24h", pageData.isExpiresWithin24h());

        return VIEW;
    }

    /**
     * Accepts the invite and adds the user to the trip.
     *
     * @contract
     *   - pre: user is authenticated
     *   - post: with an invite that can be used: the user is in the trip and is sent to it,
     *           which says so
     *   - post: otherwise: back to the invite's page (or the trip list, for a token that is
     *           not one) with why, written for the reader
     *   - calls: InviteLinkService#acceptInvite
     */
    @PostMapping("/{token}/accept")
    public String acceptInvite(@PathVariable String token, @CurrentUser UserPrincipal principal) {
        if (!isValidTokenFormat(token)) {
            return redirectWithError("/trips", "邀請連結無效，請邀你的人再給你一個新的連結。");
        }

        User user = getCurrentUser(principal);
        if (user == null) {
            return "redirect:/login";
        }

        try {
            UUID tripId = inviteLinkService.acceptInvite(token, user.getId());
            String tokenPreview = token.substring(0, Math.min(8, token.length())) + "...";
            log.info("User {} accepted invite {}  and joined trip {}", user.getId(), tokenPreview, tripId);
            return redirectWithSuccess("/trips/" + tripId, JOINED);
        } catch (ValidationException e) {
            String errorCode = e.getErrorCode();
            String message = switch (errorCode != null ? errorCode : "") {
                case "INVALID_INVITE_LINK" -> "邀請連結無效或已過期，請邀你的人再給你一個新的連結。";
                case "DUPLICATE_MEMBER" -> "你已經在這個行程裡了。";
                case "MEMBER_LIMIT_EXCEEDED" -> "這個行程的人數已經到上限，請邀你的人先空出位置。";
                // An error code this page does not know: the exception text is for the log,
                // not for the reader
                default -> "沒有加入行程，請邀你的人再給你一個新的連結。";
            };
            log.warn("Accept invite failed: {} {}", errorCode, e.getMessage());

            if ("DUPLICATE_MEMBER".equals(errorCode)) {
                Optional<UUID> tripId = inviteLinkService.findTripIdByToken(token);
                if (tripId.isPresent()) {
                    return "redirect:/trips/" + tripId.get();
                }
            }

            return redirectWithError("/invite/" + token, message);
        }
    }

    private boolean isValidTokenFormat(String token) {
        return token != null
                && token.length() <= MAX_TOKEN_LENGTH
                && TOKEN_PATTERN.matcher(token).matches();
    }

}
