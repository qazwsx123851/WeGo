package com.wego.service;

import com.wego.config.CacheNames;
import com.wego.domain.permission.PermissionChecker;
import com.wego.dto.response.CategoryBreakdownResponse;
import com.wego.dto.response.MemberStatisticsResponse;
import com.wego.dto.response.TrendResponse;
import com.wego.exception.ForbiddenException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * Service for expense statistics and analytics.
 * Delegates cached computations to StatisticsCalculator
 * to avoid Spring AOP proxy bypass on self-invocation.
 *
 * @contract
 *   - pre: User must have view permission on trip
 *   - post: Returns aggregated statistics
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StatisticsService {

    private final PermissionChecker permissionChecker;
    private final StatisticsCalculator calculator;
    private final TripMoneyCaches caches;

    @Transactional(readOnly = true)
    public CategoryBreakdownResponse getCategoryBreakdown(UUID tripId, UUID userId) {
        validateViewPermission(tripId, userId);
        return keptOrWorked(CacheNames.STATISTICS_CATEGORY, tripId, CategoryBreakdownResponse.class,
                () -> calculator.getCategoryBreakdown(tripId));
    }

    @Transactional(readOnly = true)
    public TrendResponse getTrend(UUID tripId, UUID userId) {
        validateViewPermission(tripId, userId);
        return keptOrWorked(CacheNames.STATISTICS_TREND, tripId, TrendResponse.class,
                () -> calculator.getTrend(tripId));
    }

    @Transactional(readOnly = true)
    public MemberStatisticsResponse getMemberStatistics(UUID tripId, UUID userId) {
        validateViewPermission(tripId, userId);
        return keptOrWorked(CacheNames.STATISTICS_MEMBERS, tripId, MemberStatisticsResponse.class,
                () -> calculator.getMemberStatistics(tripId));
    }

    /**
     * @contract
     *   - post: the figures kept for the trip when there are some; otherwise worked out now
     *   - post: figures worked out now are kept only when complete (every amount truly in
     *           the trip's currency): a wrong figure is not shown again once the rate is back
     */
    private <T> T keptOrWorked(String cacheName, UUID tripId, Class<T> type,
                               Supplier<StatisticsCalculator.Figures<T>> work) {
        T kept = caches.kept(cacheName, tripId, type);
        if (kept != null) {
            return kept;
        }
        StatisticsCalculator.Figures<T> figures = work.get();
        if (figures.complete()) {
            caches.keep(cacheName, tripId, figures.answer());
        }
        return figures.answer();
    }

    private void validateViewPermission(UUID tripId, UUID userId) {
        if (!permissionChecker.canView(tripId, userId)) {
            throw new ForbiddenException("No permission to view this trip");
        }
    }
}
