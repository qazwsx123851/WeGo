package com.wego.controller.web;

import com.wego.dto.request.CreateDocumentRequest;
import com.wego.dto.response.ActivityResponse;
import com.wego.dto.response.DocumentResponse;
import com.wego.dto.response.TripResponse;
import com.wego.entity.User;
import com.wego.exception.ValidationException;
import com.wego.security.CurrentUser;
import com.wego.security.UserPrincipal;
import com.wego.service.ActivityService;
import com.wego.service.DocumentService;
import com.wego.service.DocumentViewHelper;
import com.wego.service.external.StorageException;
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
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A trip's documents: tickets, bookings and receipts, each under the stop or the day it is
 * needed at.
 *
 * The page is document/list.html. Uploading and a document's details happen in the page's
 * sheet; each has an address that can be opened directly (…/documents/new,
 * …/documents/{id}). A change answers an htmx request with the list and the summary again
 * ({@code document/fragments :: update}). The upload form is sent by the page's script
 * (js/pages/documents.js), which shows how far the upload is; without the script it is an
 * ordinary form post. The sample trip's copy is DemoDocumentController.
 *
 * @contract
 *   - invariant: every address needs a signed-in member of the trip; uploading needs the
 *                right to edit it; deleting is for whoever uploaded the document and the
 *                trip's owner (DocumentService checks)
 *   - invariant: an htmx request gets a fragment, any other request the page or a redirect
 *   - invariant: no message of an exception is shown to the user
 *   - calls: DocumentService, ActivityService, DocumentViewHelper
 */
@Controller
@RequestMapping("/trips/{tripId}/documents")
@RequiredArgsConstructor
@Slf4j
public class DocumentWebController extends BaseWebController {

    public static final String VIEW = "document/list";
    public static final String UPDATE_FRAGMENT = "document/fragments :: update";
    public static final String FORM_FRAGMENT = "document/fragments :: upload-form";
    public static final String DETAIL_FRAGMENT = "document/fragments :: detail";

    static final String UPLOAD_TITLE = "上傳文件";

    /** The longest name a document can be given in the form. */
    static final int NAME_MAX = 100;

    static final String NO_FILE = "請選一個檔案。";
    static final String TOO_LARGE = "這個檔案超過 10 MB，請壓縮或換一個檔案。";
    static final String WRONG_FORMAT = "只能上傳 PDF、JPG、PNG、HEIC。";
    static final String WRONG_CONTENT = "檔案的內容和它的格式不符，請確認檔案沒有損壞，或換一個檔案。";
    static final String NO_SPACE = "這個行程的文件空間（100 MB）放不下這個檔案，請先刪掉用不到的文件。";
    static final String NOT_STORED = "檔案沒有傳上去，請再試一次。";
    static final String NAME_TOO_LONG = "名稱最多 " + NAME_MAX + " 個字。";
    static final String VIEW_ONLY = "你在這個行程只能檢視，不能上傳文件。";

    private final DocumentService documentService;
    private final ActivityService activityService;
    private final DocumentViewHelper documentViewHelper;
    private final ViewerTime viewerTime;

    /**
     * The page of a trip's documents.
     *
     * @contract
     *   - post: the documents under the stop or the day they are needed at; how much of
     *           the trip's space is used
     *   - calls: DocumentService#getDocumentsByTrip, ActivityService#getActivitiesByTrip
     */
    @GetMapping
    public String showDocuments(@PathVariable UUID tripId,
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
        addBoard(trip, user, null, request, model);
        // An open page asking again (X-WeGo-Refresh): the list and the summary
        return isRefresh(request) ? UPDATE_FRAGMENT : VIEW;
    }

    /**
     * The upload form, in the sheet.
     *
     * @contract
     *   - pre: the user may edit the trip; otherwise back to the page with a message
     *   - post: with activityId of one of the trip's stops, that stop is chosen
     *   - post: htmx → the fragment; otherwise the page with the sheet open
     */
    @GetMapping("/new")
    public String showDocumentUploadForm(@PathVariable UUID tripId,
                                         @RequestParam(required = false) UUID activityId,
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
        if (!canEdit(findCurrentMember(trip, user.getId()))) {
            return redirectWithError(page(tripId), VIEW_ONLY);
        }
        List<ActivityResponse> stops = activityService.getActivitiesByTrip(tripId, user.getId());
        String where = activityId != null ? "stop:" + activityId : "";
        return form(trip, user, stops, "other", null, where, request, model);
    }

    /**
     * Uploads a document.
     *
     * @contract
     *   - pre: the user may edit the trip (DocumentService checks)
     *   - post: with something wrong (no file, too large, a format that is not accepted,
     *           no space left, the storage did not take it), 200 and the form again with
     *           the message at the file; what was typed is kept, the file has to be
     *           chosen again
     *   - post: uploaded: the page's content with the new document marked (htmx) or a
     *           redirect to the page
     *   - calls: DocumentService#uploadDocument
     */
    @PostMapping
    public String upload(@PathVariable UUID tripId,
                         @RequestParam(value = "file", required = false) MultipartFile file,
                         @RequestParam(required = false) String description,
                         @RequestParam(required = false) String category,
                         @RequestParam(required = false) String where,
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
        List<ActivityResponse> stops = activityService.getActivitiesByTrip(tripId, user.getId());
        String name = description != null ? description.strip() : "";
        String kind = DocumentViewHelper.categoryOf(category);

        boolean wrong = false;
        if (file == null || file.isEmpty()) {
            model.addAttribute("fileError", NO_FILE);
            wrong = true;
        }
        if (name.length() > NAME_MAX) {
            model.addAttribute("descriptionError", NAME_TOO_LONG);
            wrong = true;
        }
        if (wrong) {
            return form(trip, user, stops, kind, name, where, request, model);
        }

        DocumentViewHelper.Where needed = documentViewHelper.where(where, trip, stops);
        DocumentResponse saved;
        try {
            saved = documentService.uploadDocument(tripId, user.getId(), file, CreateDocumentRequest.builder()
                    .category(kind)
                    .description(name.isEmpty() ? null : name)
                    .relatedDay(needed.day())
                    .relatedActivityId(needed.stopId())
                    .build());
        } catch (ValidationException e) {
            log.info("Upload to trip {} refused: {}", tripId, e.getErrorCode());
            model.addAttribute("fileError", messageFor(e.getErrorCode()));
            return form(trip, user, stops, kind, name, where, request, model);
        } catch (StorageException e) {
            log.error("Storage did not take an upload to trip {}", tripId, e);
            model.addAttribute("fileError", NOT_STORED);
            return form(trip, user, stops, kind, name, where, request, model);
        }
        log.info("Document {} uploaded to trip {} by user {}", saved.getId(), tripId, user.getId());
        return changed(trip, user, saved.getId(), "已上傳：" + DocumentViewHelper.titleOf(saved), request, response, model);
    }

    /**
     * A document's details, in the sheet.
     *
     * @contract
     *   - pre: the document is on this trip; otherwise 404
     *   - post: what it is, where it is needed, who uploaded it, and the file itself
     *           (shown in the sheet when it is an image or a PDF)
     *   - post: canDelete for whoever uploaded it and the trip's owner
     *   - post: htmx → the fragment; otherwise the page with the sheet open
     *   - calls: DocumentService#getDocument, #getDownloadUrl
     */
    @GetMapping("/{documentId}")
    public String showDocument(@PathVariable UUID tripId,
                               @PathVariable UUID documentId,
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
        DocumentResponse doc = documentService.getDocument(tripId, documentId, user.getId());
        List<ActivityResponse> stops = activityService.getActivitiesByTrip(tripId, user.getId());
        DocumentViewHelper.Detail detail = documentViewHelper.detail(trip, doc, stops,
                fileHref(tripId, documentId, user.getId()), viewerTime.today(request), viewerTime.zone(request));

        String base = "/trips/" + tripId + "/documents";
        boolean mine = doc.getUploadedBy() != null && doc.getUploadedBy().equals(user.getId());
        model.addAttribute("trip", trip);
        model.addAttribute("doc", detail);
        model.addAttribute("canDelete", mine || isOwner(findCurrentMember(trip, user.getId())));
        model.addAttribute("deleteHref", base + "/" + documentId + "/delete");
        openSheet(model, DETAIL_FRAGMENT, detail.title(), page(tripId));
        if (isHtmx(request)) {
            return DETAIL_FRAGMENT;
        }
        addBoard(trip, user, null, request, model);
        return VIEW;
    }

    /**
     * Deletes a document.
     *
     * @contract
     *   - pre: the user uploaded it or owns the trip (DocumentService checks); the
     *          document is on this trip, otherwise 404
     *   - post: the page's content without it (htmx) or a redirect to the page
     *   - calls: DocumentService#deleteDocument
     */
    @PostMapping("/{documentId}/delete")
    public String delete(@PathVariable UUID tripId,
                         @PathVariable UUID documentId,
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
        DocumentResponse doc = documentService.getDocument(tripId, documentId, user.getId());
        documentService.deleteDocument(tripId, documentId, user.getId());
        log.info("Document {} of trip {} deleted by user {}", documentId, tripId, user.getId());
        return changed(trip, user, null, "已刪除：" + DocumentViewHelper.titleOf(doc), request, response, model);
    }

    /** What to tell the user when the service refuses a file. */
    static String messageFor(String errorCode) {
        return switch (errorCode != null ? errorCode : "") {
            case "EMPTY_FILE" -> NO_FILE;
            case "FILE_TOO_LARGE" -> TOO_LARGE;
            case "UNSUPPORTED_FORMAT" -> WRONG_FORMAT;
            case "INVALID_FILE_CONTENT" -> WRONG_CONTENT;
            case "STORAGE_LIMIT_EXCEEDED" -> NO_SPACE;
            default -> NOT_STORED;
        };
    }

    /**
     * Where the file itself is: straight from the storage when it gives an address a
     * browser can open, otherwise through this server.
     */
    private String fileHref(UUID tripId, UUID documentId, UUID userId) {
        try {
            String signed = documentService.getDownloadUrl(tripId, documentId, userId);
            if (signed != null && signed.startsWith("https://")) {
                return signed;
            }
        } catch (StorageException e) {
            log.warn("No signed address for document {} of trip {}", documentId, tripId, e);
        }
        return "/api/trips/" + tripId + "/documents/" + documentId + "/preview";
    }

    private static String page(UUID tripId) {
        return "/trips/" + tripId + "/documents";
    }

    private void addBoard(TripResponse trip, User user, UUID fresh, HttpServletRequest request, Model model) {
        UUID tripId = trip.getId();
        String base = "/trips/" + tripId;
        List<DocumentResponse> documents = documentService.getDocumentsByTrip(tripId, user.getId(), false);
        List<ActivityResponse> stops = activityService.getActivitiesByTrip(tripId, user.getId());
        model.addAttribute("trip", trip);
        model.addAttribute("board", documentViewHelper.board(trip, documents, stops, base, fresh, viewerTime.today(request)));
        model.addAttribute("canEdit", canEdit(findCurrentMember(trip, user.getId())));
        model.addAttribute("tripBase", base);
    }

    private String form(TripResponse trip, User user, List<ActivityResponse> stops, String category, String name,
                        String where, HttpServletRequest request, Model model) {
        model.addAttribute("trip", trip);
        model.addAttribute("places", documentViewHelper.places(trip, stops, viewerTime.today(request)));
        model.addAttribute("docCategory", category);
        model.addAttribute("docName", name);
        model.addAttribute("docWhere", where != null ? where : "");
        // What the page's script says when it finds the problem before anything is sent
        model.addAttribute("uploadWords", Map.of("none", NO_FILE, "large", TOO_LARGE, "format", WRONG_FORMAT, "failed", NOT_STORED));
        model.addAttribute("formAction", page(trip.getId()));
        model.addAttribute("pageHref", page(trip.getId()));
        openSheet(model, FORM_FRAGMENT, UPLOAD_TITLE, page(trip.getId()));
        if (isHtmx(request)) {
            return FORM_FRAGMENT;
        }
        addBoard(trip, user, null, request, model);
        return VIEW;
    }

    private String changed(TripResponse trip, User user, UUID fresh, String message,
                           HttpServletRequest request, HttpServletResponse response, Model model) {
        if (!isHtmx(request)) {
            return redirectWithSuccess(page(trip.getId()), message);
        }
        addBoard(trip, user, fresh, request, model);
        response.setHeader("HX-Retarget", "#document-list");
        response.setHeader("HX-Reswap", "outerHTML");
        sheetDone(response, message);
        return UPDATE_FRAGMENT;
    }
}
