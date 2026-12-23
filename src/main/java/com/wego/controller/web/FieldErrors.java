package com.wego.controller.web;

import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;

import java.util.function.Function;

/**
 * Where a form's problems are put for its template: each field's problem under
 * {@code {field}Error}, in words written for the person.
 */
final class FieldErrors {

    /** Said of a value that could not be read, when the field has nothing more exact to say. */
    static final String UNREADABLE = "這一欄的內容無法辨識，請重新填。";

    private FieldErrors() {
    }

    /**
     * Puts each field's problem in the model.
     *
     * @contract
     *   - pre: words answers what to say about an error, or null to say nothing about it
     *          here (the form shows it some other way)
     *   - post: for every field with an error that words speaks of: the model has
     *           {@code {field}Error}, the words for the field's first such error
     *   - post: a {@code {field}Error} already in the model is left as it is
     */
    static void put(BindingResult binding, Model model, Function<FieldError, String> words) {
        for (FieldError error : binding.getFieldErrors()) {
            String key = error.getField() + "Error";
            if (model.containsAttribute(key)) {
                continue;
            }
            String message = words.apply(error);
            if (message != null) {
                model.addAttribute(key, message);
            }
        }
    }

    /**
     * What to say about an error: the rule's own message, written for the person; for a
     * value that could not be read at all (a date that is not a date, letters where a
     * number goes), the fixed message — never the exception's text.
     *
     * @contract
     *   - post: whenUnreadable when the value could not be bound, else the rule's message
     */
    static String say(FieldError error, String whenUnreadable) {
        return error.isBindingFailure() ? whenUnreadable : error.getDefaultMessage();
    }
}
