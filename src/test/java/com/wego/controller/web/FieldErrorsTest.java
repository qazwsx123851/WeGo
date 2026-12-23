package com.wego.controller.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ConcurrentModel;
import org.springframework.ui.Model;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;

import static org.assertj.core.api.Assertions.assertThat;

class FieldErrorsTest {

    private final BindingResult binding = new BeanPropertyBindingResult(new Object(), "form");
    private final Model model = new ConcurrentModel();

    private void rule(String field, String message) {
        binding.addError(new FieldError("form", field, null, false, null, null, message));
    }

    private void unreadable(String field) {
        binding.addError(new FieldError("form", field, "abc", true, null, null,
                "Failed to convert property value of type 'java.lang.String'"));
    }

    @Test
    @DisplayName("each field's problem goes under {field}Error; the first one said about a field stays")
    void firstPerField() {
        rule("title", "請填標題。");
        rule("title", "標題太長了。");
        rule("amount", "金額要大於 0。");

        FieldErrors.put(binding, model, error -> FieldErrors.say(error, FieldErrors.UNREADABLE));

        assertThat(model.getAttribute("titleError")).isEqualTo("請填標題。");
        assertThat(model.getAttribute("amountError")).isEqualTo("金額要大於 0。");
    }

    @Test
    @DisplayName("a value that could not be read gets the fixed words, never the exception's text")
    void unreadableValue() {
        unreadable("dueDate");
        unreadable("amount");

        FieldErrors.put(binding, model, error -> switch (error.getField()) {
            case "amount" -> FieldErrors.say(error, "金額請只填數字，例如 4500。");
            default -> FieldErrors.say(error, FieldErrors.UNREADABLE);
        });

        assertThat(model.getAttribute("dueDateError")).isEqualTo(FieldErrors.UNREADABLE);
        assertThat(model.getAttribute("amountError")).isEqualTo("金額請只填數字，例如 4500。");
    }

    @Test
    @DisplayName("what is in the model already is left alone, and a field nothing is said about gets no entry")
    void leftAlone() {
        model.addAttribute("payerIdError", "先付的人已經不在行程裡，請重新選。");
        rule("payerId", "請選一位。");
        rule("percentages[0]", "要是數字。");

        FieldErrors.put(binding, model, error -> error.getField().startsWith("percentages") ? null : error.getDefaultMessage());

        assertThat(model.getAttribute("payerIdError")).isEqualTo("先付的人已經不在行程裡，請重新選。");
        assertThat(model.containsAttribute("percentages[0]Error")).isFalse();
    }
}
