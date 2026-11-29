package com.wego.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.ControllerAdvice;

import java.util.ArrayList;
import java.util.List;

/**
 * The three features that can be turned off without a deployment (application.yml,
 * {@code wego.features.*}; docs/RUNBOOK.md): live updates, offline reading, the
 * assistant's streamed answers. All are on unless a setting says otherwise.
 *
 * The layout lists the ones that are on for the script (fragments/head.html reads this
 * bean by name, so pages without a controller method — the login page, error pages — have
 * the list too). A controller that needs a flag takes this class in its constructor.
 *
 * Declared as a controller advice, although it advises nothing, for one reason: a
 * {@code @WebMvcTest} loads controller advices and not plain components, and every page
 * rendered in such a test needs this bean.
 *
 * @contract
 *   - invariant: immutable after construction; a missing setting counts as on
 */
@ControllerAdvice
public class FeatureFlags {

    static final String LIVE_UPDATES = "live-updates";
    static final String OFFLINE = "offline";
    static final String ASSISTANT_STREAMING = "assistant-streaming";

    private final boolean liveUpdates;
    private final boolean offline;
    private final boolean assistantStreaming;

    public FeatureFlags(
            @Value("${wego.features.live-updates:true}") boolean liveUpdates,
            @Value("${wego.features.offline:true}") boolean offline,
            @Value("${wego.features.assistant-streaming:true}") boolean assistantStreaming) {
        this.liveUpdates = liveUpdates;
        this.offline = offline;
        this.assistantStreaming = assistantStreaming;
    }

    /** Other people's changes appear on an open page. */
    public boolean isLiveUpdates() {
        return liveUpdates;
    }

    /** Trip pages that were opened before can be read without a connection. */
    public boolean isOffline() {
        return offline;
    }

    /** The assistant's answer is shown while it is written. */
    public boolean isAssistantStreaming() {
        return assistantStreaming;
    }

    /**
     * @contract
     *   - post: the names of the features that are on, in alphabetical order, separated by
     *           one space; empty when none is
     *   - calledBy: fragments/head.html (read by js/lib/features.js)
     */
    public String getEnabledNames() {
        List<String> names = new ArrayList<>();
        if (assistantStreaming) {
            names.add(ASSISTANT_STREAMING);
        }
        if (liveUpdates) {
            names.add(LIVE_UPDATES);
        }
        if (offline) {
            names.add(OFFLINE);
        }
        return String.join(" ", names);
    }
}
