package com.wego.service;

import com.wego.constant.ExpenseCategories;
import com.wego.entity.TransportMode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("CategoryLook")
class CategoryLookTest {

    @Test
    @DisplayName("a place looks like its category; without one, or with an unknown one, like a sight")
    void ofPlace() {
        assertThat(CategoryLook.ofPlace("restaurant")).isEqualTo(new CategoryLook("food", "food", "餐飲"));
        assertThat(CategoryLook.ofPlace(null).label()).isEqualTo("景點");
        assertThat(CategoryLook.ofPlace("airport").label()).isEqualTo("機場");
        assertThat(CategoryLook.ofPlace("LODGING").line()).isEqualTo("stay");
        assertThat(CategoryLook.ofPlace("transit_station").icon()).isEqualTo("train");
        assertThat(CategoryLook.ofPlace(null)).isEqualTo(CategoryLook.ofPlace("something_new"));
        assertThat(CategoryLook.ofPlace(null).icon()).isEqualTo("sight");
    }

    @Test
    @DisplayName("every expense category has a name, an icon and a line colour; an unknown one is 其他")
    void ofExpense() {
        for (String category : ExpenseCategories.ALL) {
            CategoryLook look = CategoryLook.ofExpense(category);
            assertThat(look.label()).as(category).isNotBlank();
            assertThat(look.icon()).as(category).isNotBlank();
            assertThat(look.line()).as(category).isNotBlank();
        }
        assertThat(ExpenseCategories.ALL.stream().map(c -> CategoryLook.ofExpense(c).label()).distinct())
                .hasSize(ExpenseCategories.ALL.size());
        assertThat(CategoryLook.ofExpense("food").label()).isEqualTo("餐飲");
        assertThat(CategoryLook.ofExpense(null).label()).isEqualTo("其他");
        assertThat(CategoryLook.ofExpense("GIFTS").label()).isEqualTo("其他");
    }

    @Test
    @DisplayName("every way of travelling has a name and an icon, except the one that says the leg is not worked out")
    void ofTransport() {
        for (TransportMode mode : TransportMode.values()) {
            CategoryLook look = CategoryLook.ofTransport(mode);
            if (mode == TransportMode.NOT_CALCULATED) {
                assertThat(look).isNull();
            } else {
                assertThat(look.label()).as(mode.name()).isNotBlank();
                assertThat(look.icon()).as(mode.name()).isNotBlank();
            }
        }
        assertThat(CategoryLook.ofTransport(null)).isNull();
        assertThat(CategoryLook.ofTransport(TransportMode.WALKING).label()).isEqualTo("步行");
    }
}
