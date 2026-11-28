package com.wego.controller.api;

import com.wego.dto.ApiResponse;
import com.wego.dto.request.CreateExpenseRequest;
import com.wego.dto.request.UpdateExpenseRequest;
import com.wego.dto.response.ExpenseResponse;
import com.wego.dto.response.SettlementResponse;
import com.wego.security.CurrentUser;
import com.wego.security.UserPrincipal;
import com.wego.service.ExpenseService;
import com.wego.service.SettlementService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * REST API controller for expense and settlement operations.
 *
 * @contract
 *   - All endpoints require authentication
 *   - Returns ApiResponse wrapper for all responses
 *   - Validates request bodies
 *
 * @see ExpenseService
 * @see SettlementService
 */
@Slf4j
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ExpenseApiController {

    private final ExpenseService expenseService;
    private final SettlementService settlementService;

    /**
     * Creates a new expense for a trip.
     *
     * @contract
     *   - pre: user is authenticated
     *   - pre: request is valid
     *   - post: returns 201 with created expense
     *   - calls: ExpenseService#createExpense
     *
     * POST /api/trips/{tripId}/expenses
     */
    @PostMapping("/trips/{tripId}/expenses")
    public ResponseEntity<ApiResponse<ExpenseResponse>> createExpense(
            @PathVariable UUID tripId,
            @Valid @RequestBody CreateExpenseRequest request,
            @CurrentUser UserPrincipal principal) {

        UUID userId = principal.getId();
        log.debug("POST /api/trips/{}/expenses by user {}", tripId, userId);

        ExpenseResponse response = expenseService.createExpense(tripId, request, userId);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(ApiResponse.success(response, "Expense created successfully"));
    }

    /**
     * Gets all expenses for a trip.
     *
     * @contract
     *   - pre: user is authenticated
     *   - post: returns 200 with list of expenses
     *   - calls: ExpenseService#getExpensesByTrip
     *
     * GET /api/trips/{tripId}/expenses
     */
    @GetMapping("/trips/{tripId}/expenses")
    public ResponseEntity<ApiResponse<List<ExpenseResponse>>> getExpensesByTrip(
            @PathVariable UUID tripId,
            @CurrentUser UserPrincipal principal) {

        UUID userId = principal.getId();
        log.debug("GET /api/trips/{}/expenses by user {}", tripId, userId);

        List<ExpenseResponse> expenses = expenseService.getExpensesByTrip(tripId, userId);

        return ResponseEntity.ok(ApiResponse.success(expenses));
    }

    /**
     * Updates an expense.
     *
     * @contract
     *   - pre: user is authenticated
     *   - pre: request is valid
     *   - post: returns 200 with updated expense
     *   - calls: ExpenseService#updateExpense
     *
     * PUT /api/expenses/{expenseId}
     */
    @PutMapping("/expenses/{expenseId}")
    public ResponseEntity<ApiResponse<ExpenseResponse>> updateExpense(
            @PathVariable UUID expenseId,
            @Valid @RequestBody UpdateExpenseRequest request,
            @CurrentUser UserPrincipal principal) {

        UUID userId = principal.getId();
        log.debug("PUT /api/expenses/{} by user {}", expenseId, userId);

        ExpenseResponse response = expenseService.updateExpense(expenseId, request, userId);

        return ResponseEntity.ok(ApiResponse.success(response, "Expense updated successfully"));
    }

    /**
     * Deletes an expense.
     *
     * @contract
     *   - pre: user is authenticated
     *   - post: returns 200 on success
     *   - calls: ExpenseService#deleteExpense
     *
     * DELETE /api/expenses/{expenseId}
     */
    @DeleteMapping("/expenses/{expenseId}")
    public ResponseEntity<ApiResponse<Void>> deleteExpense(
            @PathVariable UUID expenseId,
            @CurrentUser UserPrincipal principal) {

        UUID userId = principal.getId();
        log.debug("DELETE /api/expenses/{} by user {}", expenseId, userId);

        expenseService.deleteExpense(expenseId, userId);

        return ResponseEntity.ok(ApiResponse.success(null, "Expense deleted successfully"));
    }

    /**
     * Gets the settlement calculation for a trip.
     *
     * @contract
     *   - pre: user is authenticated
     *   - post: returns 200 with settlement details
     *   - calls: SettlementService#calculateSettlement
     *
     * GET /api/trips/{tripId}/settlement
     */
    @GetMapping("/trips/{tripId}/settlement")
    public ResponseEntity<ApiResponse<SettlementResponse>> getSettlement(
            @PathVariable UUID tripId,
            @CurrentUser UserPrincipal principal) {

        UUID userId = principal.getId();
        log.debug("GET /api/trips/{}/settlement by user {}", tripId, userId);

        SettlementResponse response = settlementService.calculateSettlement(tripId, userId);

        return ResponseEntity.ok(ApiResponse.success(response));
    }

}
