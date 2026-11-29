package com.wego.service;

import com.wego.dto.response.ChatResponse;
import com.wego.exception.AssistantUnavailableException;
import com.wego.exception.ListenerGoneException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.Semaphore;

/**
 * Answers a prepared question while the answer is written, on a thread of its own pool.
 *
 * The pool is small on purpose (AsyncConfig#chatStreamExecutor): every stream holds a
 * connection to the model for as long as the answer takes, and the connection pool has ten
 * per destination. When the pool is full the question is refused at once, with the same
 * answer as when the model is down. The sample trip gets a part of the pool only, so
 * visitors cannot keep members from their assistant.
 *
 * @contract
 *   - calls: ChatService#answer, ChatService#abandon
 *   - calledBy: ChatStreamApiController
 */
@Slf4j
@Service
public class ChatStreamService {

    /** How many answers for the sample trip may be streamed at the same time. */
    static final int DEMO_STREAMS = 3;

    private final ChatService chatService;
    private final Executor executor;
    private final Semaphore demoSlots = new Semaphore(DEMO_STREAMS);

    public ChatStreamService(ChatService chatService, @Qualifier("chatStreamExecutor") Executor executor) {
        this.chatService = chatService;
        this.executor = executor;
    }

    /**
     * Starts answering. Returns at once; the answer goes to the sink from another thread.
     *
     * @contract
     *   - pre: chat came from ChatService#prepare or #prepareDemo; demo says which
     *   - post: the sink gets text, then done or failed — unless its listener goes away
     *   - throws: AssistantUnavailableException when too many answers are being streamed;
     *             the sink is then never used and a reserved demo question is given back
     */
    public void start(PreparedChat chat, boolean demo, ChatStreamSink sink) {
        if (demo && !demoSlots.tryAcquire()) {
            throw busy(chat, null);
        }
        try {
            executor.execute(() -> {
                try {
                    run(chat, sink);
                } finally {
                    if (demo) {
                        demoSlots.release();
                    }
                }
            });
        } catch (RejectedExecutionException e) {
            // Spring's TaskRejectedException is one of these
            if (demo) {
                demoSlots.release();
            }
            throw busy(chat, e);
        }
    }

    private AssistantUnavailableException busy(PreparedChat chat, Exception cause) {
        log.warn("Too many answers are being streamed; refused one for {}", chat.label());
        chatService.abandon(chat);
        return new AssistantUnavailableException(false, cause);
    }

    private void run(PreparedChat chat, ChatStreamSink sink) {
        try {
            ChatResponse answer = chatService.answer(chat, sink::text);
            sink.done(answer);
        } catch (ListenerGoneException e) {
            // Nobody to tell. ChatService decided whether the question counts.
            log.debug("The listener of the answer for {} went away", chat.label());
        } catch (AssistantUnavailableException e) {
            tellFailed(sink, e.isTimedOut());
        } catch (RuntimeException e) {
            log.error("Unexpected error while streaming an answer for {}", chat.label(), e);
            tellFailed(sink, false);
        }
    }

    private void tellFailed(ChatStreamSink sink, boolean timedOut) {
        try {
            sink.failed(timedOut);
        } catch (ListenerGoneException e) {
            // Gone in the meantime: nothing left to do
        }
    }
}
