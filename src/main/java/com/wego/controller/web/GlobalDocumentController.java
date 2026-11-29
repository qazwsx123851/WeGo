package com.wego.controller.web;

import com.wego.dto.DocumentFilter;
import com.wego.dto.response.GlobalDocumentOverviewResponse;
import com.wego.entity.User;
import com.wego.security.CurrentUser;
import com.wego.security.UserPrincipal;
import com.wego.service.DocumentViewHelper;
import com.wego.service.GlobalDocumentService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * The document page across trips (/documents): the documents of all the signed-in user's
 * trips, trip by trip, and a search by name. A document leads to its trip's document page;
 * nothing is changed here.
 *
 * @contract
 *   - Requires authentication
 *   - calledBy: the global navigation
 *   - calls: GlobalDocumentService, DocumentViewHelper
 */
@Controller
@RequestMapping("/documents")
@RequiredArgsConstructor
public class GlobalDocumentController extends BaseWebController {

    static final String VIEW = "document/global-overview";

    /** The most documents one page reads. Past this a trip only shows the link to its own page. */
    static final int LIMIT = 300;

    /** A search term longer than this is cut: a name is at most this long. */
    static final int SEARCH_MAX = 100;

    private final GlobalDocumentService globalDocumentService;
    private final DocumentViewHelper viewHelper;

    /**
     * @contract
     *   - pre: user is authenticated; otherwise redirects to /login
     *   - post: model has library (DocumentViewHelper.Library)
     *   - post: a blank search counts as none
     *   - calls: GlobalDocumentService#getOverview, #getUserTripsWithDocuments,
     *            DocumentViewHelper#library
     *
     * @param principal The signed-in user
     * @param search Part of a document's name or of its file's name; may be absent
     * @param model The view model
     * @return The page, or the redirect to the sign-in page
     */
    @GetMapping
    public String showDocumentOverview(@CurrentUser UserPrincipal principal,
                                       @RequestParam(required = false) String search,
                                       Model model) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return "redirect:/login";
        }

        String asked = search != null && !search.isBlank() ? search.strip() : null;
        if (asked != null && asked.length() > SEARCH_MAX) {
            asked = asked.substring(0, SEARCH_MAX);
        }
        GlobalDocumentOverviewResponse overview = globalDocumentService.getOverview(
                user.getId(), DocumentFilter.builder().search(asked).fileType("all").build(), PageRequest.of(0, LIMIT));

        model.addAttribute("library", viewHelper.library(
                overview.getDocuments(),
                globalDocumentService.getUserTripsWithDocuments(user.getId()),
                overview.getTotalDocuments(),
                overview.getTotalStorageBytes(),
                asked));
        return VIEW;
    }
}
