// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.data;

import static com.best.deskclock.settings.PreferencesKeys.NEXT_TIMER_CATEGORY_ID;
import static com.best.deskclock.settings.PreferencesKeys.TIMER_CATEGORY_IDS;
import static com.best.deskclock.settings.PreferencesKeys.TIMER_CATEGORY_NAME;

import android.content.SharedPreferences;

import androidx.annotation.NonNull;

import com.best.deskclock.utils.CategoryUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Manages the persistence of {@link TimerCategory} data in {@link SharedPreferences}.
 */
final class TimerCategoryDAO {

    private TimerCategoryDAO() {
    }

    /**
     * Retrieves all saved timer categories sorted by ID.
     */
    @NonNull
    static List<TimerCategory> getTimerCategories(@NonNull SharedPreferences prefs) {
        final Set<String> categoryIds = prefs.getStringSet(TIMER_CATEGORY_IDS, Collections.emptySet());
        final List<TimerCategory> categories = new ArrayList<>(categoryIds.size());

        for (String idString : categoryIds) {
            try {
                final long id = Long.parseLong(idString);
                final String name = prefs.getString(TIMER_CATEGORY_NAME + id, "");

                categories.add(new TimerCategory(id, name));
            } catch (NumberFormatException ignored) {}
        }

        //noinspection ComparatorCombinators
        Collections.sort(categories, (c1, c2) -> Long.compare(c1.id(), c2.id()));

        return categories;
    }

    /**
     * Creates, saves, and returns a new timer category with the given name.
     */
    @NonNull
    static TimerCategory addTimerCategory(@NonNull SharedPreferences prefs, @NonNull String name) {
        final SharedPreferences.Editor editor = prefs.edit();

        final long initialId = Math.max(1L, CategoryUtils.DEFAULT_CATEGORY_ID + 1L);
        final long id = prefs.getLong(NEXT_TIMER_CATEGORY_ID, initialId);
        editor.putLong(NEXT_TIMER_CATEGORY_ID, id + 1L);

        final Set<String> categoryIds = new HashSet<>(prefs.getStringSet(TIMER_CATEGORY_IDS, Collections.emptySet()));
        categoryIds.add(String.valueOf(id));

        editor.putStringSet(TIMER_CATEGORY_IDS, categoryIds);
        editor.putString(TIMER_CATEGORY_NAME + id, name);

        editor.apply();

        return new TimerCategory(id, name);
    }

    /**
     * Updates the name of an existing timer category.
     */
    static void renameTimerCategory(@NonNull SharedPreferences prefs, long categoryId, @NonNull String newName) {
        prefs.edit()
            .putString(TIMER_CATEGORY_NAME + categoryId, newName)
            .apply();
    }

    /**
     * Removes a timer category and its associated data from preferences.
     */
    static void removeTimerCategory(@NonNull SharedPreferences prefs, long categoryId) {
        final SharedPreferences.Editor editor = prefs.edit();

        final Set<String> categoryIds = new HashSet<>(prefs.getStringSet(TIMER_CATEGORY_IDS, Collections.emptySet()));
        categoryIds.remove(String.valueOf(categoryId));

        if (categoryIds.isEmpty()) {
            editor.remove(TIMER_CATEGORY_IDS);
        } else {
            editor.putStringSet(TIMER_CATEGORY_IDS, categoryIds);
        }

        editor.remove(TIMER_CATEGORY_NAME + categoryId);

        editor.apply();
    }
}
