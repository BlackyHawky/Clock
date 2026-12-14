// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.utils;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.InputType;
import android.util.DisplayMetrics;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.appcompat.widget.SearchView;
import androidx.appcompat.widget.Toolbar;
import androidx.core.graphics.drawable.DrawableCompat;

import com.best.deskclock.R;
import com.google.android.material.color.MaterialColors;

public class SearchUtils {

    /**
     * Creates a SearchView with the look shared by all the search bars of the app: rounded background, custom font,
     * rounded icon, no bottom bar and no autofill menu.
     */
    @NonNull
    public static SearchView createSearchView(@NonNull Context context, @StringRes int hintRes, @Nullable Typeface typeface,
                                              @NonNull DisplayMetrics displayMetrics) {

        final SearchView searchView = new SearchView(context);
        searchView.setLayoutParams(new Toolbar.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        searchView.setQueryHint(context.getString(hintRes));
        searchView.setIconifiedByDefault(false);

        styleSearchView(searchView, typeface, displayMetrics);

        return searchView;
    }

    /**
     * Applies the look shared by all the search bars of the app to an existing SearchView, for example one inflated from
     * a layout: rounded background, custom font, rounded icon, no bottom bar and no autofill menu.
     */
    public static void styleSearchView(@NonNull SearchView searchView, @Nullable Typeface typeface,
                                       @NonNull DisplayMetrics displayMetrics) {

        final Context context = searchView.getContext();

        searchView.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        searchView.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        searchView.setBackground(ThemeUtils.pillBackgroundFromAttr(
            context, displayMetrics, com.google.android.material.R.attr.colorSecondaryContainer)
        );

        // Apply custom font to the search text and remove the "Autofill" menu
        final TextView searchText = searchView.findViewById(androidx.appcompat.R.id.search_src_text);
        if (searchText != null) {
            searchText.setTypeface(typeface);

            ThemeUtils.disableAutofill(searchText);
        }

        // Use a rounded icon for the search icon
        final ImageView searchIcon = searchView.findViewById(androidx.appcompat.R.id.search_mag_icon);
        if (searchIcon != null) {
            searchIcon.setImageResource(R.drawable.ic_search);
        }

        // Hide the bottom bar of the search field
        final View searchPlate = searchView.findViewById(androidx.appcompat.R.id.search_plate);
        if (searchPlate != null) {
            searchPlate.setBackground(null);
        }
    }

    /**
     * Creates the icon of the search action, tinted for the toolbar.
     */
    @Nullable
    public static Drawable createToolbarSearchIcon(@NonNull Context context) {
        final Drawable icon = AppCompatResources.getDrawable(context, R.drawable.ic_search);

        if (icon != null) {
            DrawableCompat.setTint(
                icon, MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurface, Color.BLACK));
        }

        return icon;
    }

    /**
     * Installs the SearchView as the action view of the menu item, always visible and collapsible.
     */
    @SuppressLint("AlwaysShowAction")
    public static void setupSearchMenuItem(@NonNull MenuItem searchItem, @Nullable Drawable icon, @NonNull SearchView searchView) {
        searchItem.setIcon(icon);
        searchItem.setShowAsAction(MenuItem.SHOW_AS_ACTION_COLLAPSE_ACTION_VIEW | MenuItem.SHOW_AS_ACTION_ALWAYS);
        searchItem.setActionView(searchView);
    }

}
