package com.wego.service;

import com.wego.config.CacheNames;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;
import java.util.UUID;

/**
 * What is kept for a short while about a trip's money: its settlement and its three
 * statistics. Whatever changes who paid or who owes — an expense, a payment, a
 * placeholder merged into a member — forgets all four here, the same way.
 *
 * @contract
 *   - invariant: the four are forgotten together; forgetting only some of them shows a
 *                settlement and statistics that disagree
 */
@Component
@RequiredArgsConstructor
public class TripMoneyCaches {

    private static final List<String> ALL = List.of(
            CacheNames.SETTLEMENT,
            CacheNames.STATISTICS_CATEGORY,
            CacheNames.STATISTICS_TREND,
            CacheNames.STATISTICS_MEMBERS);

    private final CacheManager cacheManager;

    /**
     * Forgets what was kept about a trip's money.
     *
     * @contract
     *   - pre: tripId != null
     *   - post: forgotten now; inside a transaction, forgotten again when it has committed —
     *           an answer worked out by someone else in between, from what was there before
     *           the change, does not outlive it
     *   - post: other trips keep theirs
     */
    public void evict(UUID tripId) {
        evictNow(tripId);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    evictNow(tripId);
                }
            });
        }
    }

    /**
     * @return the settlement kept for the trip, or null when none is
     */
    public <T> T settlement(UUID tripId, Class<T> type) {
        Cache cache = cacheManager.getCache(CacheNames.SETTLEMENT);
        return cache != null ? cache.get(tripId, type) : null;
    }

    /**
     * Keeps a trip's settlement until it is forgotten or grows old.
     */
    public void keepSettlement(UUID tripId, Object settlement) {
        Cache cache = cacheManager.getCache(CacheNames.SETTLEMENT);
        if (cache != null) {
            cache.put(tripId, settlement);
        }
    }

    private void evictNow(UUID tripId) {
        for (String name : ALL) {
            Cache cache = cacheManager.getCache(name);
            if (cache != null) {
                cache.evict(tripId);
            }
        }
    }
}
