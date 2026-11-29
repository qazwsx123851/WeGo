package com.wego.controller.web;

import com.wego.entity.User;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import com.wego.security.CurrentUser;
import com.wego.security.UserPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * 「我的」 (/profile): who is signed in, how the product looks on this device, signing out.
 * The name is changed in the page's sheet (/profile/edit).
 *
 * @contract
 *   - Requires authentication
 *   - calledBy: the global navigation
 *   - calls: UserService
 */
@Controller
@RequestMapping("/profile")
@RequiredArgsConstructor
@Slf4j
public class ProfileController extends BaseWebController {

    static final String VIEW = "profile/index";
    static final String FORM_FRAGMENT = "profile/fragments :: editor";
    static final String SAVED_FRAGMENT = "profile/fragments :: saved";
    static final String EDIT_TITLE = "修改暱稱";
    static final String SAVED = "已更新暱稱";
    static final String NAME_NEEDED = "寫上暱稱。";
    static final String NAME_TOO_LONG = "暱稱最多 50 個字。";
    static final int NAME_MAX = 50;

    private static final String HOME = "/profile";

    /**
     * @contract
     *   - pre: user is authenticated; otherwise redirects to /login
     *   - post: model has profile (UserProfileResponse)
     *   - calls: UserService#getUserProfile
     *
     * @param principal The signed-in user
     * @param model The view model
     * @return The page, or the redirect to the sign-in page
     */
    @GetMapping
    public String showProfile(@CurrentUser UserPrincipal principal, Model model) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return "redirect:/login";
        }
        model.addAttribute("profile", userService.getUserProfile(user));
        return VIEW;
    }

    /**
     * The form that changes the name.
     *
     * @contract
     *   - pre: user is authenticated; otherwise redirects to /login
     *   - post: htmx: the form alone. Otherwise the page with the form in its open sheet
     *   - post: model has nickname, the name as it is now
     *
     * @param principal The signed-in user
     * @param request The current request
     * @param model The view model
     * @return The form, the page, or the redirect to the sign-in page
     */
    @GetMapping("/edit")
    public String showEditForm(@CurrentUser UserPrincipal principal, HttpServletRequest request, Model model) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return "redirect:/login";
        }
        model.addAttribute("nickname", user.getNickname());
        return form(user, request, model);
    }

    /**
     * Changes the name.
     *
     * @contract
     *   - pre: user is authenticated; otherwise redirects to /login
     *   - post: a name that is blank once markup is taken out, or longer than 50
     *           characters: nothing is changed; the form again (status 200) with what was
     *           typed and the reason at the field
     *   - post: saved: the user kept in the session has the new name too
     *   - post: saved, htmx: the page's content with the new name replaces #main-content,
     *           the sheet closes and 「已更新暱稱」 is shown. Otherwise redirects to /profile
     *           with the same message
     *   - calls: UserService#updateNickname
     *
     * @param nickname The new name
     * @param principal The signed-in user
     * @param request The current request
     * @param response The current response
     * @param model The view model
     * @return The form, the page's content, or a redirect
     */
    @PostMapping("/edit")
    public String updateProfile(@RequestParam(required = false) String nickname,
                                @CurrentUser UserPrincipal principal,
                                HttpServletRequest request,
                                HttpServletResponse response,
                                Model model) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return "redirect:/login";
        }

        // The service takes markup out of a name; judge what will be left of it
        String name = nickname != null ? nickname.replaceAll("<[^>]*>", "").strip() : "";
        String problem = name.isEmpty() ? NAME_NEEDED : name.length() > NAME_MAX ? NAME_TOO_LONG : null;
        if (problem != null) {
            model.addAttribute("nickname", nickname);
            model.addAttribute("nicknameError", problem);
            return form(user, request, model);
        }

        userService.updateNickname(user.getId(), name);
        // The signed-in user is kept in the session, not read again on each request: without
        // this the pages go on showing the old name until the next sign-in
        user.setNickname(name);
        log.info("User {} changed their nickname", user.getId());

        if (!isHtmx(request)) {
            return redirectWithSuccess(HOME, SAVED);
        }
        model.addAttribute("profile", userService.getUserProfile(user));
        response.setHeader("HX-Retarget", "#main-content");
        response.setHeader("HX-Reswap", "outerHTML");
        sheetDone(response, SAVED);
        return SAVED_FRAGMENT;
    }

    /** The form: alone for htmx, otherwise in the open sheet of the page. */
    private String form(User user, HttpServletRequest request, Model model) {
        openSheet(model, FORM_FRAGMENT, EDIT_TITLE, HOME);
        if (isHtmx(request)) {
            return FORM_FRAGMENT;
        }
        model.addAttribute("profile", userService.getUserProfile(user));
        return VIEW;
    }
}
