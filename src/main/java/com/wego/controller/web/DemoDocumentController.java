package com.wego.controller.web;

import com.wego.dto.response.DocumentResponse;
import com.wego.dto.response.TripResponse;
import com.wego.exception.ResourceNotFoundException;
import com.wego.service.DemoDataProvider;
import com.wego.service.DocumentViewHelper;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;

import java.time.LocalDate;
import java.util.UUID;

/**
 * The sample trip's documents, for visitors who are not signed in.
 *
 * The same template and view helper as {@link DocumentWebController}; only where the
 * documents come from differs: a few sample files this application serves itself. There is
 * nothing to write to: the upload form's address does not exist here, the page answers a
 * tap on it with the sign-in prompt (js/lib/demo.js), and a document cannot be deleted.
 *
 * @contract
 *   - pre: none (no sign-in)
 *   - calls: DemoDataProvider, DocumentViewHelper
 */
@Controller
@RequestMapping("/demo/trip/documents")
@RequiredArgsConstructor
public class DemoDocumentController extends DemoWebController {

    private final DemoDataProvider demoDataProvider;
    private final DocumentViewHelper documentViewHelper;
    private final ViewerTime viewerTime;

    /**
     * The sample trip's document page.
     *
     * @contract
     *   - post: the product's page, with every link inside the demo
     */
    @GetMapping
    public String showDemoDocuments(HttpServletRequest request, Model model) {
        LocalDate today = viewerTime.today(request);
        addBoard(demoDataProvider.on(today), today, model);
        return DocumentWebController.VIEW;
    }

    /**
     * One of the sample documents, in the sheet.
     *
     * @contract
     *   - pre: documentId is one of the sample documents; otherwise 404
     *   - post: htmx → the fragment; otherwise the page with the sheet open
     *   - post: canDelete is false: nothing in the demo can be deleted
     */
    @GetMapping("/{documentId}")
    public String showDemoDocument(@PathVariable UUID documentId, HttpServletRequest request, Model model) {
        LocalDate today = viewerTime.today(request);
        DemoDataProvider demo = demoDataProvider.on(today);
        TripResponse trip = demo.getDemoTrip();
        DocumentResponse doc = demo.getDemoDocument(documentId)
                .orElseThrow(() -> ResourceNotFoundException.withCode("DOCUMENT_NOT_FOUND", "檔案不存在"));
        DocumentViewHelper.Detail detail = documentViewHelper.detail(trip, doc, demo.getAllDemoActivities(),
                doc.getFileUrl(), today, viewerTime.zone(request));

        model.addAttribute("doc", detail);
        model.addAttribute("canDelete", false);
        model.addAttribute("sheetView", DocumentWebController.DETAIL_FRAGMENT);
        model.addAttribute("sheetTitle", detail.title());
        model.addAttribute("sheetCloseHref", TRIP_BASE + "/documents");
        if ("true".equals(request.getHeader("HX-Request"))) {
            model.addAttribute("trip", trip);
            return DocumentWebController.DETAIL_FRAGMENT;
        }
        addBoard(demo, today, model);
        return DocumentWebController.VIEW;
    }

    private void addBoard(DemoDataProvider demo, LocalDate today, Model model) {
        TripResponse trip = demo.getDemoTrip();
        addDemoTrip(model, trip);
        model.addAttribute("board", documentViewHelper.board(trip, demo.getDemoDocuments(), demo.getAllDemoActivities(),
                TRIP_BASE, null, today));
    }
}
