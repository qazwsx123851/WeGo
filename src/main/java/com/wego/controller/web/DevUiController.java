package com.wego.controller.web;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The component page: every fragment and custom element of the rebuilt UI, in every state,
 * rendered with the same templates the product uses.
 *
 * ONLY available in the "dev" and "e2e" profiles. In any other profile this controller does
 * not exist and /dev/ui answers 404.
 *
 * The page shows no user data and writes nothing, so it needs no login
 * (SecurityConfig permits /dev/**).
 *
 * @contract
 *   - pre: application runs with the "dev" or "e2e" profile
 *   - calledBy: developers, and the accessibility and component E2E specs
 */
@Controller
@Profile({"dev", "e2e"})
@Slf4j
public class DevUiController {

    static final String ICON_SPRITE = "static/images/icons.svg";

    private static final Pattern SYMBOL_ID = Pattern.compile("<symbol id=\"i-([a-z0-9-]+)\"");

    /**
     * Shows the component page.
     *
     * The page wears the real navigation bar, so the bar can be seen and tested without a
     * login: the trip bar of the demo trip by default, the global bar with ?nav=global, and
     * no bar with ?nav=none.
     *
     * @contract
     *   - pre: nav may be anything; a value other than "global" or "none" means "trip"
     *   - post: model has "icons", the name of every icon in the sprite, in file order
     *   - post: model has "devNav", one of "trip", "global", "none"
     *   - post: returns view "dev/ui"
     *   - calls: {@link #readIconNames()}
     */
    @GetMapping("/dev/ui")
    public String show(@RequestParam(name = "nav", defaultValue = "trip") String nav, Model model) {
        model.addAttribute("icons", readIconNames());
        model.addAttribute("devNav", "global".equals(nav) || "none".equals(nav) ? nav : "trip");
        return "dev/ui";
    }

    /**
     * Reads the icon names from the sprite, so the page lists every icon without a second
     * list to keep in step.
     *
     * @contract
     *   - post: never null; empty when the sprite cannot be read (the reason is logged)
     */
    List<String> readIconNames() {
        List<String> names = new ArrayList<>();
        try (InputStream in = new ClassPathResource(ICON_SPRITE).getInputStream()) {
            Matcher matcher = SYMBOL_ID.matcher(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            while (matcher.find()) {
                names.add(matcher.group(1));
            }
        } catch (IOException e) {
            log.warn("Icon sprite {} could not be read: {}", ICON_SPRITE, e.getMessage());
        }
        return names;
    }
}
