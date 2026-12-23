package com.wego.service;

import com.wego.service.external.StorageClient;
import com.wego.service.external.StorageException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@DisplayName("StorageCleanup")
class StorageCleanupTest {

    private final StorageClient storageClient = mock(StorageClient.class);
    /** Keeps what it is handed, so a test decides when "another thread" runs. */
    private final List<Runnable> handed = new ArrayList<>();
    private final Executor executor = handed::add;
    private final StorageCleanup cleanup = new StorageCleanup(storageClient, executor);
    private final UUID tripId = UUID.randomUUID();

    @AfterEach
    void endTransaction() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    @DisplayName("the files are removed by the executor, not by the caller")
    void leavesTheCallersThread() {
        cleanup.removeAfterCommit("documents", List.of("a.pdf", "b.pdf"), tripId);

        verifyNoInteractions(storageClient);
        assertThat(handed).hasSize(1);

        handed.get(0).run();
        verify(storageClient).deleteFile("documents", "a.pdf");
        verify(storageClient).deleteFile("documents", "b.pdf");
    }

    @Test
    @DisplayName("inside a transaction nothing is handed over until it commits")
    void waitsForTheCommit() {
        TransactionSynchronizationManager.initSynchronization();

        cleanup.removeAfterCommit("documents", List.of("a.pdf"), tripId);
        assertThat(handed).isEmpty();

        TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
        assertThat(handed).hasSize(1);
    }

    @Test
    @DisplayName("a transaction that rolls back removes nothing")
    void rolledBack() {
        TransactionSynchronizationManager.initSynchronization();
        cleanup.removeAfterCommit("documents", List.of("a.pdf"), tripId);

        TransactionSynchronizationManager.getSynchronizations()
                .forEach(s -> s.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));

        assertThat(handed).isEmpty();
        verifyNoInteractions(storageClient);
    }

    @Test
    @DisplayName("a file that cannot be removed does not stop the others, and nothing is thrown")
    void oneFailure() {
        doThrow(new StorageException("DELETE_FAILED", "gone")).when(storageClient).deleteFile("documents", "a.pdf");

        cleanup.removeAfterCommit("documents", List.of("a.pdf", "b.pdf"), tripId);

        assertThatCode(() -> handed.get(0).run()).doesNotThrowAnyException();
        verify(storageClient).deleteFile("documents", "b.pdf");
    }

    @Test
    @DisplayName("no paths - nothing is handed over")
    void nothingToRemove() {
        cleanup.removeAfterCommit("documents", List.of(), tripId);

        assertThat(handed).isEmpty();
    }
}
