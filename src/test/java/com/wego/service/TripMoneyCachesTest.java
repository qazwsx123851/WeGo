package com.wego.service;

import com.wego.config.CacheNames;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.cache.CacheManager;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

@DisplayName("TripMoneyCaches")
class TripMoneyCachesTest {

    private static final List<String> NAMES = List.of(CacheNames.SETTLEMENT, CacheNames.STATISTICS_CATEGORY,
            CacheNames.STATISTICS_TREND, CacheNames.STATISTICS_MEMBERS);

    private final CacheManager cacheManager = new ConcurrentMapCacheManager(NAMES.toArray(String[]::new));
    private final TripMoneyCaches caches = new TripMoneyCaches(cacheManager);
    private final UUID tokyo = UUID.randomUUID();
    private final UUID seoul = UUID.randomUUID();

    @BeforeEach
    void somethingKeptForBothTrips() {
        NAMES.forEach(name -> {
            cacheManager.getCache(name).put(tokyo, "tokyo " + name);
            cacheManager.getCache(name).put(seoul, "seoul " + name);
        });
    }

    @AfterEach
    void endTransaction() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    private List<String> keptFor(UUID tripId) {
        return NAMES.stream().filter(name -> cacheManager.getCache(name).get(tripId) != null).toList();
    }

    @Test
    @DisplayName("the settlement and the three statistics of the trip are forgotten together; another trip keeps its own")
    void allFour() {
        caches.evict(tokyo);

        assertThat(keptFor(tokyo)).isEmpty();
        assertThat(keptFor(seoul)).containsExactlyElementsOf(NAMES);
    }

    @Test
    @DisplayName("inside a transaction they are forgotten again after the commit: an answer kept in between does not stay")
    void againAfterCommit() {
        TransactionSynchronizationManager.initSynchronization();

        caches.evict(tokyo);
        // someone else asks before the change is committed, and that answer is kept
        caches.keepSettlement(tokyo, "worked out from what was there before");
        cacheManager.getCache(CacheNames.STATISTICS_TREND).put(tokyo, "so was this");
        TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);

        assertThat(keptFor(tokyo)).isEmpty();
    }

    @Test
    @DisplayName("a settlement that is kept comes back; one that is not is null")
    void settlement() {
        caches.keepSettlement(tokyo, 42);

        assertThat(caches.settlement(tokyo, Integer.class)).isEqualTo(42);
        assertThat(caches.settlement(UUID.randomUUID(), Integer.class)).isNull();
    }

    @Test
    @DisplayName("a cache that was not made is no reason to fail")
    void missingCaches() {
        TripMoneyCaches none = new TripMoneyCaches(new ConcurrentMapCacheManager() {
            @Override
            public org.springframework.cache.Cache getCache(String name) {
                return null;
            }
        });

        assertThatCode(() -> {
            none.evict(tokyo);
            none.keepSettlement(tokyo, 1);
        }).doesNotThrowAnyException();
        assertThat(none.settlement(tokyo, Integer.class)).isNull();
    }
}
