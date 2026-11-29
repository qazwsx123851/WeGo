package com.wego.entity;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for Expense entity.
 *
 * Covers test cases: E-001 to E-006
 */
@Tag("fast")
@DisplayName("Expense Entity Tests")
class ExpenseTest {

    @Nested
    @DisplayName("Expense Creation")
    class ExpenseCreation {

        @Test
        @DisplayName("Should default to TWD currency")
        void createExpense_shouldDefaultToTWD() {
            Expense expense = Expense.builder()
                    .tripId(UUID.randomUUID())
                    .description("Test")
                    .amount(new BigDecimal("100"))
                    .paidBy(UUID.randomUUID())
                    .createdBy(UUID.randomUUID())
                    .build();

            assertEquals("TWD", expense.getCurrency());
        }

        @Test
        @DisplayName("Should default to EQUAL split type")
        void createExpense_shouldDefaultToEqualSplit() {
            Expense expense = Expense.builder()
                    .tripId(UUID.randomUUID())
                    .description("Test")
                    .amount(new BigDecimal("100"))
                    .paidBy(UUID.randomUUID())
                    .createdBy(UUID.randomUUID())
                    .build();

            assertEquals(SplitType.EQUAL, expense.getSplitType());
        }
    }

    @Nested
    @DisplayName("Currency Conversion")
    class CurrencyConversion {

        @Test
        @DisplayName("Should convert to base currency with exchange rate")
        void getAmountInBaseCurrency_withExchangeRate_shouldConvert() {
            Expense expense = Expense.builder()
                    .tripId(UUID.randomUUID())
                    .description("Dinner")
                    .amount(new BigDecimal("10000"))
                    .currency("JPY")
                    .exchangeRate(new BigDecimal("0.22"))
                    .paidBy(UUID.randomUUID())
                    .createdBy(UUID.randomUUID())
                    .build();

            BigDecimal converted = expense.getAmountInBaseCurrency();

            assertEquals(new BigDecimal("2200.00"), converted);
        }

        @Test
        @DisplayName("Should return original amount when no exchange rate")
        void getAmountInBaseCurrency_withoutExchangeRate_shouldReturnOriginal() {
            Expense expense = Expense.builder()
                    .tripId(UUID.randomUUID())
                    .description("Lunch")
                    .amount(new BigDecimal("500"))
                    .currency("TWD")
                    .paidBy(UUID.randomUUID())
                    .createdBy(UUID.randomUUID())
                    .build();

            assertEquals(new BigDecimal("500"), expense.getAmountInBaseCurrency());
        }
    }

    @Nested
    @DisplayName("atFixedRate")
    class AtFixedRate {

        @Test
        @DisplayName("a part of the expense in the trip's currency, at the rate fixed on it, to two decimals")
        void fixed() {
            Expense sushi = Expense.builder().amount(new BigDecimal("9000")).currency("JPY")
                    .exchangeRate(new BigDecimal("0.215432")).build();

            assertEquals(new BigDecimal("1938.89"), sushi.atFixedRate(new BigDecimal("9000")));
            assertEquals(new BigDecimal("646.30"), sushi.atFixedRate(new BigDecimal("3000")));
        }

        @Test
        @DisplayName("no rate fixed (or one that is no rate): null, the caller converts at today's")
        void none() {
            Expense tea = Expense.builder().amount(new BigDecimal("100")).currency("TWD").build();
            Expense odd = Expense.builder().amount(new BigDecimal("100")).currency("JPY").exchangeRate(BigDecimal.ZERO).build();

            assertNull(tea.atFixedRate(new BigDecimal("100")));
            assertNull(odd.atFixedRate(new BigDecimal("100")));
            assertNull(Expense.builder().exchangeRate(BigDecimal.ONE).build().atFixedRate(null));
        }
    }
}
