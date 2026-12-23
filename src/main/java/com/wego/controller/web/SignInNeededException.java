package com.wego.controller.web;

/**
 * A page was asked for by nobody: the request reached a controller without a signed-in
 * person. Spring Security normally sends such a request to the sign-in page first; this
 * is for what gets past it.
 *
 * @contract
 *   - post: WebExceptionHandler answers with a redirect to /login
 */
public class SignInNeededException extends RuntimeException {

    public SignInNeededException() {
        super("No signed-in person");
    }
}
