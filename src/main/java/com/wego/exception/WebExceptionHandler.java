package com.wego.exception;

import com.wego.controller.web.BaseWebController;
import com.wego.controller.web.ErrorPage;
import com.wego.controller.web.Redirects;
import com.wego.controller.web.SentBackException;
import com.wego.controller.web.SignInNeededException;
import com.wego.controller.web.TripUnavailableException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.ModelAndView;


/**
 * Exception handler for Web controllers (non-API).
 *
 * Answers with the error page instead of JSON. What the page says depends on the status
 * only: an exception's message is logged, never shown.
 * Only applies to controllers in the web package.
 *
 * @contract
 *   - post: every exception is answered with the error page (error/error, ErrorPage) and its status,
 *           except the two that mean "go elsewhere": nobody signed in, a trip that cannot be opened, something the person may not do here
 */
@Slf4j
@Order(1)
@ControllerAdvice(basePackages = "com.wego.controller.web")
public class WebExceptionHandler {


    /**
     * Nobody is signed in.
     *
     * @contract
     *   - post: redirect to the sign-in page
     */
    @ExceptionHandler(SignInNeededException.class)
    public String handleSignInNeeded(SignInNeededException ex) {
        return "redirect:/login";
    }

    /**
     * The trip of the request cannot be opened by the person asking.
     *
     * @contract
     *   - post: to the trip list, with the message that says so; an htmx request is told
     *           to go there (HX-Redirect) instead of being redirected inside itself
     */
    @ExceptionHandler(TripUnavailableException.class)
    public String handleTripUnavailable(TripUnavailableException ex, HttpServletRequest request,
                                        HttpServletResponse response) {
        log.warn("{} ({} {})", ex.getMessage(), request.getMethod(), request.getRequestURI());
        return Redirects.withFlash(request, response, "/trips", "error", BaseWebController.TRIP_NOT_FOUND);
    }

    /**
     * The person may not do here what they asked for.
     *
     * @contract
     *   - post: back to the page the controller named, with its reason as the message
     */
    @ExceptionHandler(SentBackException.class)
    public String handleSentBack(SentBackException ex, HttpServletRequest request, HttpServletResponse response) {
        log.info("Sent back to {} from {} {}", ex.page(), request.getMethod(), request.getRequestURI());
        return Redirects.withFlash(request, response, ex.page(), "error", ex.getMessage());
    }

    /**
     * Handles ResourceNotFoundException for web controllers.
     */
    @ExceptionHandler(ResourceNotFoundException.class)
    public ModelAndView handleResourceNotFound(ResourceNotFoundException ex, HttpServletRequest request) {
        log.warn("Web resource not found: {}", ex.getMessage());
        return createErrorView(HttpStatus.NOT_FOUND, request);
    }

    /**
     * Handles UnauthorizedException for web controllers.
     */
    @ExceptionHandler(UnauthorizedException.class)
    public ModelAndView handleUnauthorized(UnauthorizedException ex, HttpServletRequest request) {
        log.warn("Web unauthorized access: {}", ex.getMessage());
        return createErrorView(HttpStatus.UNAUTHORIZED, request);
    }

    /**
     * Handles ForbiddenException for web controllers.
     */
    @ExceptionHandler(ForbiddenException.class)
    public ModelAndView handleForbidden(ForbiddenException ex, HttpServletRequest request) {
        log.warn("Web access denied: {}", ex.getMessage());
        return createErrorView(HttpStatus.FORBIDDEN, request);
    }

    /**
     * Handles BusinessException for web controllers.
     */
    @ExceptionHandler(BusinessException.class)
    public ModelAndView handleBusinessException(BusinessException ex, HttpServletRequest request) {
        log.warn("Web business error: {} - {}", ex.getErrorCode(), ex.getMessage());
        return refusedView(request);
    }

    /**
     * Handles ValidationException for web controllers.
     */
    @ExceptionHandler(ValidationException.class)
    public ModelAndView handleValidationException(ValidationException ex, HttpServletRequest request) {
        log.warn("Web validation error: {}", ex.getMessage());
        return refusedView(request);
    }

    /**
     * Handles a request whose path or parameter has the wrong format or is missing,
     * for example a path id that is not a UUID or an unknown status value.
     *
     * @contract
     *   - post: 400 with the error page; without this handler these fell through to the
     *           generic handler and were reported as a server error (500)
     */
    @ExceptionHandler({MethodArgumentTypeMismatchException.class, MissingServletRequestParameterException.class})
    public ModelAndView handleMalformedRequest(Exception ex, HttpServletRequest request) {
        log.warn("Web malformed request: {} {}", request.getRequestURI(), ex.getMessage());
        return createErrorView(HttpStatus.BAD_REQUEST, request);
    }

    /**
     * Handles all other unexpected exceptions for web controllers.
     *
     * @contract
     *   - post: the error page with status 500
     *   - post: when the response has already started (a stream whose browser went away),
     *           nothing is written: an error page cannot be added to a response that is
     *           half sent
     */
    @ExceptionHandler(Exception.class)
    public ModelAndView handleGenericException(Exception ex, HttpServletRequest request, HttpServletResponse response) {
        if (response.isCommitted()) {
            log.debug("A response that had started ended early: {}", ex.toString());
            return null;
        }
        log.error("Web unexpected error occurred", ex);
        return createErrorView(HttpStatus.INTERNAL_SERVER_ERROR, request);
    }

    /**
     * The error page for a status.
     *
     * @contract
     *   - pre: status != null
     *   - post: view error/error with errorPage; the response has the status
     *   - post: the exception's message is not in the model (it is logged by the caller)
     */
    private ModelAndView createErrorView(HttpStatus status, HttpServletRequest request) {
        ModelAndView mav = new ModelAndView("error/error");
        mav.addObject("errorPage", ErrorPage.of(status.value(), request.getMethod(), request.getRequestURI()));
        mav.setStatus(status);
        return mav;
    }

    /**
     * The error page for a rule of the app that said no (a controller normally catches
     * these and shows the reason next to what was tried; this is what is left).
     *
     * @contract
     *   - post: 400 with the error page saying the action was not done
     */
    private ModelAndView refusedView(HttpServletRequest request) {
        ModelAndView mav = new ModelAndView("error/error");
        mav.addObject("errorPage", ErrorPage.refused());
        mav.setStatus(HttpStatus.BAD_REQUEST);
        return mav;
    }
}
