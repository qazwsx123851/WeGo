package com.wego.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;

/**
 * Async processing configuration.
 *
 * Provides a dedicated thread pool for long-running transport calculations
 * (Google Maps API calls with rate limiting).
 *
 * @contract
 *   - post: "transportExecutor" bean available for @Async methods
 *   - post: CallerRunsPolicy ensures tasks execute even when pool is full
 *   - post: "chatStreamExecutor" bean for the assistant's streamed answers; it refuses a
 *           task when all its threads are busy
 *   - post: "tripEventExecutor" bean for telling open pages about changes; it refuses a
 *           task when its queue is full
 */
@Slf4j
@Configuration
@EnableAsync
public class AsyncConfig {

    /**
     * Thread pool for transport recalculation tasks.
     *
     * Small pool (2-4 threads) since these are I/O-bound API calls with rate limiting.
     * CallerRunsPolicy degrades to synchronous execution when pool is saturated,
     * ensuring no tasks are dropped.
     */
    @Bean(name = "transportExecutor")
    public Executor transportExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(10);
        executor.setThreadNamePrefix("transport-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.initialize();
        log.info("Transport thread pool initialized: core=2, max=4, queue=10");
        return executor;
    }

    /** How many answers of the assistant can be streamed at the same time. */
    public static final int CHAT_STREAMS = 8;

    /**
     * Threads for the assistant's streamed answers (ChatStreamService).
     *
     * Each stream holds a thread and a connection to the model for as long as the answer
     * takes. Eight, because the HTTP connection pool allows ten per destination and the
     * answers in one piece need some too. No queue: a question that cannot start now is
     * refused at once (the page says the assistant is busy), not left waiting behind a
     * stream that may take a minute.
     *
     * @contract
     *   - post: at most CHAT_STREAMS tasks run at a time
     *   - post: a task submitted while all threads are busy is rejected
     *           (TaskRejectedException), never run on the caller's thread
     */
    @Bean(name = "chatStreamExecutor")
    public Executor chatStreamExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(CHAT_STREAMS);
        executor.setMaxPoolSize(CHAT_STREAMS);
        executor.setQueueCapacity(0);
        executor.setAllowCoreThreadTimeOut(true);
        executor.setKeepAliveSeconds(60);
        executor.setThreadNamePrefix("chat-stream-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        executor.initialize();
        return executor;
    }

    /**
     * Threads that tell open pages a trip was changed, and send them the beat that keeps
     * their connections open (TripEventHub).
     *
     * Two threads: what they do is write a line to each connection, and one slow
     * connection should not hold up all the others. A queue, because changes come in
     * bursts (dragging stops into a new order). When the queue is full the task is
     * refused, never run by the caller: the caller is the request that made the change,
     * and it must not wait for other people's connections. A page that was not told finds
     * out when it next connects (its position is behind).
     *
     * @contract
     *   - post: at most 2 tasks run at a time, up to 200 wait
     *   - post: a task submitted while the queue is full is rejected
     *           (TaskRejectedException), never run on the caller's thread
     */
    @Bean(name = "tripEventExecutor")
    public Executor tripEventExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(2);
        executor.setQueueCapacity(200);
        executor.setAllowCoreThreadTimeOut(true);
        executor.setKeepAliveSeconds(60);
        executor.setThreadNamePrefix("trip-events-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        executor.initialize();
        return executor;
    }
}
