package com.wego.service;

import com.wego.constant.ExpenseCategories;
import com.wego.entity.TransportMode;

import java.util.Locale;

/**
 * How a category looks on a page: its icon (a name in static/images/icons.svg), its line
 * colour (the `data-line` values of components/form.css) and, for expenses, its name.
 *
 * One place for the rebuilt pages, so a restaurant is the same orange fork on the route,
 * in the expense list and on the overview (docs/ui-design-guide.md, 「路線色」).
 *
 * @contract
 *   - calledBy: view helpers
 *
 * @param icon the icon's name
 * @param line the line colour's name
 * @param label what the category is called, or null where the page has no use for a name
 */
public record CategoryLook(String icon, String line, String label) {

    private static final CategoryLook PLACE_DEFAULT = new CategoryLook("sight", "sight", null);

    /**
     * The look of a stop, from its place's category (a Google place type).
     *
     * @contract
     *   - post: never null; a place without a category, or with one not listed here, looks
     *           like a sight
     *
     * @param category the place's category, may be null
     * @return icon and line
     */
    public static CategoryLook ofPlace(String category) {
        if (category == null) {
            return PLACE_DEFAULT;
        }
        return switch (category.toLowerCase(Locale.ROOT)) {
            case "restaurant", "cafe", "bakery", "bar", "food", "meal_takeaway" ->
                    new CategoryLook("food", "food", null);
            case "lodging", "hotel" -> new CategoryLook("bed", "stay", null);
            case "airport" -> new CategoryLook("plane", "move", null);
            case "transit_station", "train_station", "subway_station", "bus_station" ->
                    new CategoryLook("train", "move", null);
            case "shopping_mall", "store", "department_store", "supermarket", "convenience_store",
                 "clothing_store" -> new CategoryLook("bag", "shop", null);
            case "amusement_park", "night_club", "movie_theater", "casino" ->
                    new CategoryLook("ticket", "fun", null);
            case "spa", "pharmacy", "hospital" -> new CategoryLook("heart", "health", null);
            default -> PLACE_DEFAULT;
        };
    }

    /**
     * The look and name of an expense category.
     *
     * @contract
     *   - post: never null; an unknown category is 「其他」
     *
     * @param category one of {@link ExpenseCategories}, may be null
     * @return icon, line and name
     */
    public static CategoryLook ofExpense(String category) {
        if (category == null) {
            return new CategoryLook("receipt", "other", "其他");
        }
        return switch (category.toUpperCase(Locale.ROOT)) {
            case ExpenseCategories.FOOD -> new CategoryLook("food", "food", "餐飲");
            case ExpenseCategories.TRANSPORT -> new CategoryLook("train", "move", "交通");
            case ExpenseCategories.ACCOMMODATION -> new CategoryLook("bed", "stay", "住宿");
            case ExpenseCategories.SHOPPING -> new CategoryLook("bag", "shop", "購物");
            case ExpenseCategories.ENTERTAINMENT -> new CategoryLook("ticket", "fun", "娛樂");
            case ExpenseCategories.HEALTH -> new CategoryLook("heart", "health", "健康");
            default -> new CategoryLook("receipt", "other", "其他");
        };
    }

    /**
     * The look and name of a way of getting from one stop to the next.
     *
     * @contract
     *   - post: null when there is nothing to show (no mode, or the mode says the leg is
     *           not worked out)
     *
     * @param mode how the leg is travelled, may be null
     * @return icon, line and name, or null
     */
    public static CategoryLook ofTransport(TransportMode mode) {
        if (mode == null) {
            return null;
        }
        return switch (mode) {
            case WALKING -> new CategoryLook("walk", "move", "步行");
            case TRANSIT -> new CategoryLook("train", "move", "大眾運輸");
            case DRIVING -> new CategoryLook("car", "move", "開車");
            case BICYCLING -> new CategoryLook("bike", "move", "騎車");
            case FLIGHT -> new CategoryLook("plane", "move", "飛機");
            case HIGH_SPEED_RAIL -> new CategoryLook("train", "move", "高鐵");
            case NOT_CALCULATED -> null;
        };
    }
}
