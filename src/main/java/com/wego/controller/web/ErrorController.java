package com.wego.controller.web;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.RequestMapping;


/**
 * The error page for anything that reaches the servlet container's error handling: an
 * address that does not exist, a status set by a filter, an exception nobody handled.
 * Exceptions thrown by web controllers are answered by WebExceptionHandler with the same
 * page.
 *
 * @contract
 *   - post: view error/error with errorPage (ErrorPage); nothing from the exception or its
 *           message is put in the model
 *   - calledBy: Spring error handling mechanism
 */
@Controller
@Slf4j
public class ErrorController implements org.springframework.boot.web.servlet.error.ErrorController {

    /**
     * @contract
     *   - post: errorPage is the page for the request's error status; 500 when there is none
     *   - post: the failed request's method, address and message are logged, not shown
     */
    @RequestMapping("/error")
    public String handleError(HttpServletRequest request, Model model) {
        Object status = request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE);
        Object exception = request.getAttribute(RequestDispatcher.ERROR_EXCEPTION);
        Object message = request.getAttribute(RequestDispatcher.ERROR_MESSAGE);
        String requestUri = (String) request.getAttribute(RequestDispatcher.ERROR_REQUEST_URI);

        int statusCode = 500;
        if (status != null) {
            try {
                statusCode = Integer.parseInt(status.toString());
            } catch (NumberFormatException e) {
                statusCode = 500;
            }
        }

        if (exception instanceof Throwable cause) {
            log.warn("Error page: status={}, method={}, uri={}, message={}",
                    statusCode, request.getMethod(), requestUri, message, cause);
        } else {
            log.warn("Error page: status={}, method={}, uri={}, message={}",
                    statusCode, request.getMethod(), requestUri, message);
        }

        model.addAttribute("errorPage", ErrorPage.of(statusCode, request.getMethod(), requestUri));
        return "error/error";
    }
}
