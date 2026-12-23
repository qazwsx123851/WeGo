package com.wego.service;

import com.wego.service.external.StorageClient;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executor;

/**
 * Removes files from storage once the records that pointed at them are gone.
 *
 * A bean of its own because the work has to leave the caller's thread and wait for the
 * caller's transaction. A method marked {@code @Async} on the calling class itself does
 * neither: the call does not pass through Spring's proxy, so it runs at once, inside the
 * transaction, and a rollback would leave records whose files are already gone.
 *
 * @contract
 *   - post: inside a transaction nothing is removed until it commits; when it rolls back,
 *           nothing is removed
 *   - post: the removal runs on the executor, not on the caller's thread
 *   - invariant: never throws: a file left behind does not fail what the person did
 */
@Slf4j
@Component
public class StorageCleanup {

    private final StorageClient storageClient;
    private final Executor executor;

    public StorageCleanup(StorageClient storageClient, @Qualifier("transportExecutor") Executor executor) {
        this.storageClient = storageClient;
        this.executor = executor;
    }

    /**
     * Removes the files of a trip after the current transaction has committed (at once
     * when there is none).
     *
     * @contract
     *   - pre: bucket != null, paths != null, tripId != null
     *   - post: every path is tried; one that fails is logged and the rest go on
     */
    public void removeAfterCommit(String bucket, List<String> paths, UUID tripId) {
        if (paths.isEmpty()) {
            return;
        }
        List<String> toRemove = List.copyOf(paths);
        Runnable removal = () -> remove(bucket, toRemove, tripId);

        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    handOver(removal, tripId);
                }
            });
        } else {
            handOver(removal, tripId);
        }
    }

    private void handOver(Runnable removal, UUID tripId) {
        try {
            executor.execute(removal);
        } catch (RuntimeException e) {
            log.warn("Storage cleanup for trip {} could not be started", tripId, e);
        }
    }

    private void remove(String bucket, List<String> paths, UUID tripId) {
        int failed = 0;
        for (String path : paths) {
            try {
                storageClient.deleteFile(bucket, path);
            } catch (RuntimeException e) {
                failed++;
                log.warn("Failed to delete storage file {} for trip {}: {}", path, tripId, e.getMessage());
            }
        }
        log.info("Storage cleanup for trip {}: {} deleted, {} failed", tripId, paths.size() - failed, failed);
    }
}
