// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.utils;

import static androidx.core.util.TypedValueCompat.dpToPx;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.appcompat.widget.TooltipCompat;
import androidx.fragment.app.FragmentManager;
import androidx.recyclerview.widget.RecyclerView;

import com.best.deskclock.R;
import com.best.deskclock.dialogfragment.CategoryDialogFragment;
import com.best.deskclock.uicomponents.CustomTooltip;
import com.best.deskclock.uidata.UiConfig;
import com.google.android.material.badge.BadgeDrawable;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.tabs.TabLayout;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class CategoryUtils {

    public static final long DEFAULT_CATEGORY_ID = 0;

    /**
     * Converts a comma-separated string (e.g., ",0,5,") into an array of category IDs (e.g., [0, 5]).
     */
    @NonNull
    public static long[] parseCategoryIds(@Nullable String categoryIdsString) {
        if (TextUtils.isEmpty(categoryIdsString)) {
            return new long[]{DEFAULT_CATEGORY_ID};
        }

        final String[] parts = categoryIdsString.split(",");
        final List<Long> tempList = new ArrayList<>();

        for (String part : parts) {
            if (!part.isEmpty()) {
                try {
                    tempList.add(Long.parseLong(part));
                } catch (NumberFormatException ignored) {}
            }
        }

        if (tempList.isEmpty()) {
            return new long[]{DEFAULT_CATEGORY_ID};
        }

        final long[] result = new long[tempList.size()];
        for (int i = 0; i < tempList.size(); i++) {
            result[i] = tempList.get(i);
        }

        return result;
    }

    /**
     * Converts an array of category IDs (e.g., [0, 5]) into a comma-separated string (e.g., ",0,5,").
     */
    @NonNull
    public static String formatCategoryIds(@Nullable long[] ids) {
        if (ids == null || ids.length == 0) {
            return "," + DEFAULT_CATEGORY_ID + ",";
        }

        final StringBuilder sb = new StringBuilder(",");
        for (long id : ids) {
            sb.append(id).append(",");
        }

        return sb.toString();
    }

    /**
     * Hides the category tabs and "Add category" button, clears tab listeners, and resets the list top padding.
     */
    public static void hideCategoryTabs(@NonNull View addCategoryButton, @NonNull View tabsContainer, @NonNull TabLayout tabLayout,
                                        @NonNull RecyclerView recyclerView) {

        addCategoryButton.setVisibility(View.GONE);
        tabsContainer.setVisibility(View.GONE);
        tabLayout.clearOnTabSelectedListeners();

        recyclerView.setPadding(
            recyclerView.getPaddingLeft(),
            0,
            recyclerView.getPaddingRight(),
            recyclerView.getPaddingBottom()
        );

        recyclerView.scrollToPosition(0);
    }

    /**
     * Shows the category header, configures the "Add category" button, and applies top padding to the list.
     */
    public static void prepareCategoryTabsHeader(@NonNull Context context, @NonNull FragmentManager fragmentManager,
                                                 @NonNull View addCategoryButton, @NonNull View tabsContainer,
                                                 @NonNull RecyclerView recyclerView, @NonNull Typeface regularTypeface,
                                                 @NonNull DisplayMetrics displayMetrics, boolean isTimer) {

        tabsContainer.setVisibility(View.VISIBLE);

        addCategoryButton.setVisibility(View.VISIBLE);
        addCategoryButton.setOnClickListener(v -> showCreateCategoryDialog(fragmentManager, isTimer));
        addCategoryButton.setOnLongClickListener(v -> {
            CustomTooltip.showAbove(
                v, regularTypeface, displayMetrics, context.getString(R.string.add_category_description), false);
            return true;
        });

        recyclerView.setPadding(
            recyclerView.getPaddingLeft(),
            (int) dpToPx(10, displayMetrics),
            recyclerView.getPaddingRight(),
            recyclerView.getPaddingBottom()
        );

        recyclerView.scrollToPosition(0);
    }

    /**
     * Populates the {@link TabLayout} with the default and user-created category tabs and attaches the selection listener.
     */
    public static void populateCategoryTabs(@NonNull Context context, @NonNull TabLayout tabLayout, @Nullable Drawable defaultTabIndicator,
                                            @NonNull MaterialCardView tabsContainer, @NonNull View addCategoryButton,
                                            @NonNull Map<Long, String> categories, long selectedCategoryId,
                                            @NonNull UiConfig.CardStyle cardStyle, @NonNull Typeface boldTypeface,
                                            @NonNull Typeface regularTypeface, @NonNull DisplayMetrics displayMetrics,
                                            boolean isLandscapePhone, int fabClearancePx,
                                            @NonNull TabLayout.OnTabSelectedListener tabListener) {

        // Set margin for the "Add category" button
        int margin = (int) dpToPx(10, displayMetrics);
        int endMargin = isLandscapePhone ? fabClearancePx + margin : margin;

        ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) addCategoryButton.getLayoutParams();
        params.setMarginEnd(endMargin);
        addCategoryButton.setLayoutParams(params);

        configureTabContainer(tabLayout, defaultTabIndicator, tabsContainer,
            displayMetrics, cardStyle.isBackgroundDisplayed(), cardStyle.isBorderDisplayed());

        tabLayout.clearOnTabSelectedListeners();
        tabLayout.removeAllTabs();

        // Add "Default" tab
        addCategoryTab(tabLayout, context.getString(R.string.label_default), DEFAULT_CATEGORY_ID,
            selectedCategoryId == DEFAULT_CATEGORY_ID, cardStyle, boldTypeface, regularTypeface, displayMetrics);

        // Add tabs created by the user
        for (Map.Entry<Long, String> entry : categories.entrySet()) {
            long id = entry.getKey();
            addCategoryTab(tabLayout, entry.getValue(), id,
                selectedCategoryId == id, cardStyle, boldTypeface, regularTypeface, displayMetrics);
        }

        tabLayout.addOnTabSelectedListener(tabListener);

        tabLayout.post(() -> {
            if (!tabLayout.isAttachedToWindow()) {
                return;
            }

            int selectedPos = tabLayout.getSelectedTabPosition();
            if (selectedPos > 0) {
                tabLayout.setScrollPosition(selectedPos, 0f, true);
            }
        });
    }

    /**
     * Creates and adds a styled category tab with its typeface and custom tooltip.
     */
    private static void addCategoryTab(@NonNull TabLayout tabLayout, @NonNull String title, long categoryId, boolean isSelected,
                                       @NonNull UiConfig.CardStyle cardStyle, @NonNull Typeface boldTypeface,
                                       @NonNull Typeface regularTypeface, @NonNull DisplayMetrics displayMetrics) {

        TabLayout.Tab tab = tabLayout.newTab()
            .setText(title)
            .setTag(categoryId);

        configureTabBackground(tab, cardStyle);
        tabLayout.addTab(tab, isSelected);
        updateTabTypeface(tab, boldTypeface, regularTypeface, isSelected);
        setCustomTabTooltip(tab, regularTypeface, displayMetrics);
    }

    /**
     * Configures the border, corner radius, and selection indicator of the category tab container based on card style settings.
     */
    public static void configureTabContainer(@NonNull TabLayout tabLayout, @Nullable Drawable tabIndicator,
                                             @NonNull MaterialCardView tabContainer, @NonNull DisplayMetrics displayMetrics,
                                             boolean isBackgroundDisplayed, boolean isBorderDisplayed) {

        if (tabIndicator == null) {
            tabIndicator = tabLayout.getTabSelectedIndicator();
        }

        if (!isBackgroundDisplayed && !isBorderDisplayed) {
            tabContainer.setStrokeWidth(0);
            tabContainer.setRadius(0);
            tabLayout.setSelectedTabIndicator(tabIndicator);
        } else {
            tabContainer.setStrokeWidth((int) dpToPx(1, displayMetrics));
            tabContainer.setRadius(dpToPx(200, displayMetrics));
            tabLayout.setSelectedTabIndicator(null);
        }
    }

    /**
     * Applies the background drawable to a category tab according to the card background and border settings.
     */
    public static void configureTabBackground(@NonNull TabLayout.Tab tab, @NonNull UiConfig.CardStyle cardStyle) {
        if (cardStyle.isBackgroundDisplayed()) {
            if (cardStyle.isBorderDisplayed()) {
                tab.view.setBackgroundResource(R.drawable.bg_tab_fill_outline);
            } else {
                tab.view.setBackgroundResource(R.drawable.bg_tab_fill);
            }
        } else {
            if (cardStyle.isBorderDisplayed()) {
                tab.view.setBackgroundResource(R.drawable.bg_tab_outline);
            } else {
                tab.view.setBackgroundResource(R.drawable.bg_tab_transparent);
            }
        }
    }

    /**
     * Updates the typeface of a category tab's text depending on whether it is selected.
     */
    public static void updateTabTypeface(@Nullable TabLayout.Tab tab, @NonNull Typeface boldTypeface, @NonNull Typeface generalTypeface,
                                         boolean isSelected) {

        if (tab == null) {
            return;
        }

        Typeface typeface = isSelected ? boldTypeface : generalTypeface;

        for (int i = 0; i < tab.view.getChildCount(); i++) {
            View child = tab.view.getChildAt(i);
            if (child instanceof TextView textView) {
                textView.setTypeface(typeface);
                break;
            }
        }
    }

    /**
     * Replaces the default tab tooltip with a custom tooltip displayed on long press.
     */
    public static void setCustomTabTooltip(@Nullable TabLayout.Tab tab, @NonNull Typeface generalTypeface,
                                           @NonNull DisplayMetrics displayMetrics) {

        if (tab == null) {
            return;
        }

        CharSequence nativeText = tab.getContentDescription();
        if (TextUtils.isEmpty(nativeText)) {
            nativeText = tab.getText();
        }

        final String tooltipText = nativeText != null ? nativeText.toString() : "";

        TooltipCompat.setTooltipText(tab.view, null);

        tab.view.setOnLongClickListener(v -> {
            if (!tooltipText.isEmpty()) {
                CustomTooltip.showAbove(v, generalTypeface, displayMetrics, tooltipText, false);
            }

            return true;
        });
    }

    /**
     * Updates or removes numeric badges on category tabs to reflect active items in each category.
     */
    public static void updateCategoryBadges(@NonNull TabLayout tabLayout, @NonNull DisplayMetrics displayMetrics,
                                            @Nullable Map<Long, Integer> activeItemsCount, boolean isBadgeDisplayed) {

        final int tabPadding = (int) dpToPx(16, displayMetrics);

        if (!isBadgeDisplayed) {
            for (int i = 0; i < tabLayout.getTabCount(); i++) {
                TabLayout.Tab tab = tabLayout.getTabAt(i);
                if (tab != null) {
                    tab.removeBadge();
                    tab.view.setPaddingRelative(tabPadding, 0, tabPadding, 0);
                }
            }
            return;
        }

        if (activeItemsCount == null) {
            return;
        }

        final int paddingEnd = (int) dpToPx(30, displayMetrics);
        final int horizontalOffset = (int) dpToPx(4, displayMetrics);

        for (int i = 0; i < tabLayout.getTabCount(); i++) {
            TabLayout.Tab tab = tabLayout.getTabAt(i);

            if (tab != null && tab.getTag() instanceof Long categoryId) {
                Integer count = activeItemsCount.get(categoryId);

                if (count != null && count > 0) {
                    tab.view.setPaddingRelative(tabPadding, 0, paddingEnd, 0);

                    BadgeDrawable badge = tab.getOrCreateBadge();
                    badge.setNumber(count);
                    badge.setHorizontalOffset(-horizontalOffset);
                } else {
                    tab.removeBadge();
                    tab.view.setPaddingRelative(tabPadding, 0, tabPadding, 0);
                }
            }
        }
    }

    /**
     * Selects the tab matching the specified category ID.
     */
    public static void selectTab(@NonNull TabLayout tabLayout, long targetCategoryId) {
        selectTab(tabLayout, targetCategoryId, null, null, false);
    }

    /**
     * Selects the tab matching the specified category ID, optionally updating its typeface and scrolling it into view.
     */
    public static void selectTab(@NonNull TabLayout tabLayout, long targetCategoryId, @Nullable Typeface boldTypeface,
                                 @Nullable Typeface regularTypeface, boolean forceScroll) {

        for (int i = 0; i < tabLayout.getTabCount(); i++) {
            TabLayout.Tab tab = tabLayout.getTabAt(i);

            if (tab != null && tab.getTag() instanceof Long tag && tag == targetCategoryId) {
                if (!tab.isSelected()) {
                    tab.select();
                } else if (boldTypeface != null && regularTypeface != null) {
                    updateTabTypeface(tab, boldTypeface, regularTypeface, true);
                }

                if (forceScroll) {
                    final int selectedPos = i;
                    tabLayout.post(() -> {
                        if (tabLayout.isAttachedToWindow()) {
                            tabLayout.setScrollPosition(selectedPos, 0f, true);
                        }
                    });
                }
                break;
            }
        }
    }

    /**
     * Returns {@code true} if the specified category ID is not present in the given array.
     */
    public static boolean isCategoryMissing(long categoryId, @Nullable long[] categoryIds) {
        if (categoryIds == null) {
            return true;
        }

        for (long id : categoryIds) {
            if (id == categoryId)
                return false;
        }

        return true;
    }

    /**
     * Shows the dialog to create a new alarm or timer category.
     */
    public static void showCreateCategoryDialog(@NonNull FragmentManager parentFragmentManager, boolean isTimer) {
        CategoryDialogFragment dialog = CategoryDialogFragment.newInstance(isTimer);
        CategoryDialogFragment.show(parentFragmentManager, dialog);
    }

    /**
     * Configures the left and right navigation buttons used to cycle through category tabs.
     */
    public static void configureCategoryNavigationButtons(@NonNull Context context, @NonNull ImageView left, @NonNull ImageView right,
                                                          @NonNull TabLayout tabLayout, @NonNull Typeface typeface,
                                                          @NonNull DisplayMetrics displayMetrics) {

        configureCategoryNavigationButton(
            context, left, R.drawable.ic_arrow_left, R.string.previous_category_description,
            tabLayout, false, typeface, displayMetrics
        );

        configureCategoryNavigationButton(
            context, right, R.drawable.ic_arrow_right, R.string.next_category_description,
            tabLayout, true, typeface, displayMetrics
        );
    }

    /**
     * Sets the icon, content description, click action, and tooltip for a single category navigation button.
     */
    private static void configureCategoryNavigationButton(@NonNull Context context, @NonNull ImageView button, @DrawableRes int iconResId,
                                                          @StringRes int descriptionResId, @NonNull TabLayout tabLayout, boolean forward,
                                                          @NonNull Typeface typeface, @NonNull DisplayMetrics displayMetrics) {

        String description = context.getString(descriptionResId);
        button.setVisibility(View.VISIBLE);
        button.setClickable(true);
        button.setImageDrawable(AppCompatResources.getDrawable(context, iconResId));
        button.setContentDescription(description);
        button.setOnClickListener(v -> navigateCategory(tabLayout, forward));
        button.setOnLongClickListener(v -> {
            CustomTooltip.showAbove(v, typeface, displayMetrics, description, true);
            return true;
        });
    }

    /**
     * Selects the next or previous category tab, wrapping around at the boundaries of the tab list.
     */
    public static void navigateCategory(@NonNull TabLayout tabLayout, boolean forward) {
        int tabCount = tabLayout.getTabCount();
        if (tabCount <= 1) {
            return;
        }

        int currentPos = tabLayout.getSelectedTabPosition();
        int targetPos = forward ? (currentPos + 1) : (currentPos - 1);

        // Infinite loop
        if (targetPos >= tabCount) {
            targetPos = 0;
        } else if (targetPos < 0) {
            targetPos = tabCount - 1;
        }

        TabLayout.Tab targetTab = tabLayout.getTabAt(targetPos);
        if (targetTab != null) {
            targetTab.select();
        }
    }

}
