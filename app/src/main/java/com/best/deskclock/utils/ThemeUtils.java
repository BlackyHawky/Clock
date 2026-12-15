/*
 * Copyright (C) 2016 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.best.deskclock.utils;

import static android.content.res.Configuration.ORIENTATION_LANDSCAPE;
import static android.content.res.Configuration.ORIENTATION_PORTRAIT;
import static androidx.core.util.TypedValueCompat.dpToPx;
import static com.best.deskclock.settings.PreferencesDefaultValues.*;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.AnimatedStateListDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.DisplayMetrics;
import android.view.ActionMode;
import android.view.ContextThemeWrapper;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.GridView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;

import androidx.annotation.AttrRes;
import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.appcompat.view.menu.ActionMenuItemView;
import androidx.appcompat.widget.ActionMenuView;
import androidx.appcompat.widget.Toolbar;
import androidx.core.app.ActivityOptionsCompat;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.best.deskclock.R;
import com.best.deskclock.data.SettingsDAO;
import com.best.deskclock.uicomponents.CustomTooltip;
import com.google.android.material.color.MaterialColors;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ThemeUtils {

    private static final Map<String, Typeface> fontCache = new HashMap<>();
    private static final Map<View, List<TextView>> textViewCache = new HashMap<>();

    /**
     * Configure the activity to allow display in the cutout area (notch/front camera).
     *
     * @param window The activity window (via getWindow()).
     */
    public static void allowDisplayCutout(@NonNull Window window) {
        if (SdkUtils.isAtLeastAndroid9()) {
            WindowManager.LayoutParams layoutParams = window.getAttributes();
            layoutParams.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            window.setAttributes(layoutParams);
        }
    }

    /**
     * Hides the system navigation and status bars for an immersive experience.
     */
    public static void hideSystemBars(@NonNull Window window, @NonNull View view) {
        WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(window, view);
        controller.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        controller.hide(WindowInsetsCompat.Type.systemBars());
    }

    /**
     * @return {@code true} if the device is in dark mode. {@code false} otherwise.
     */
    public static boolean isNight(@NonNull Resources res) {
        return (res.getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    /**
     * @return {@code true} if the device is currently in portrait or reverse portrait orientation.
     * {@code false} otherwise.
     */
    public static boolean isPortrait() {
        return Resources.getSystem().getConfiguration().orientation == ORIENTATION_PORTRAIT;
    }

    /**
     * @return {@code true} if the given context's configuration is in portrait orientation.
     * {@code false} otherwise.
     */
    public static boolean isPortrait(@NonNull Context context) {
        return context.getResources().getConfiguration().orientation == ORIENTATION_PORTRAIT;
    }

    /**
     * @return {@code true} if the device is currently in landscape or reverse landscape orientation.
     * {@code false} otherwise.
     */
    public static boolean isLandscape() {
        return Resources.getSystem().getConfiguration().orientation == ORIENTATION_LANDSCAPE;
    }

    /**
     * @return {@code true} if the given context's configuration is in landscape orientation.
     * {@code false} otherwise.
     */
    public static boolean isLandscape(@NonNull Context context) {
        return context.getResources().getConfiguration().orientation == ORIENTATION_LANDSCAPE;
    }

    /**
     * @return {@code true} if the device is a tablet. {@code false} otherwise.
     */
    public static boolean isTablet() {
        return Resources.getSystem().getConfiguration().smallestScreenWidthDp >= 600;
    }

    /**
     * @return {@code true} if the current layout direction is RTL. {@code false} otherwise.
     */
    public static boolean isRTL(@NonNull Context context) {
        return context.getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
    }

    /**
     * @return {@code true} if the system animations are disabled. {@code false} otherwise.
     */
    public static boolean areSystemAnimationsDisabled(@NonNull Context context) {
        return android.provider.Settings.Global.getFloat(context.getContentResolver(),
            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f;
    }

    /**
     * Loads a {@link Typeface} from the given font file path.
     *
     * <p>This method attempts to create a typeface from the specified file path.
     * If the path is null, the file does not exist, or the font cannot be loaded, the default system font will be used.</p>
     *
     * @param fontPath the absolute path to the font file (.ttf or .otf), may be null
     * @return the loaded {@link Typeface}, or {@code null} if loading fails
     */
    public static Typeface loadFont(@Nullable String fontPath) {
        if (fontPath == null) {
            return null;
        }

        if (fontCache.containsKey(fontPath)) {
            return fontCache.get(fontPath);
        }

        File file = new File(fontPath);
        if (!file.exists() || !file.isFile()) {
            LogUtils.w("Font file not found: " + fontPath);
            return null;
        }

        try {
            Typeface typeface = Typeface.createFromFile(file);
            fontCache.put(fontPath, typeface);
            return typeface;
        } catch (Exception e) {
            LogUtils.e("Error loading font: " + fontPath, e);
            return null;
        }
    }

    /**
     * Returns a bold {@link Typeface} based on the font located at the given path.
     *
     * <p>If the font cannot be loaded or the path is null, a default bold sans-serif typeface is returned instead.</p>
     *
     * @param fontPath the file path of the custom font to load, or null
     * @return a bold Typeface, either custom or default
     */
    public static Typeface boldTypeface(@Nullable String fontPath) {
        if (fontPath == null) {
            return Typeface.create("sans-serif", Typeface.BOLD);
        }

        String boldKey = fontPath + "_BOLD";

        if (fontCache.containsKey(boldKey)) {
            return fontCache.get(boldKey);
        }

        Typeface baseTypeface = loadFont(fontPath);

        if (baseTypeface == null) {
            return Typeface.create("sans-serif", Typeface.BOLD);
        }

        Typeface boldTypeface = Typeface.create(baseTypeface, Typeface.BOLD);
        fontCache.put(boldKey, boldTypeface);

        return boldTypeface;
    }

    public static void removeFontFromCache(@Nullable String fontPath) {
        if (fontPath == null) {
            return;
        }

        fontCache.remove(fontPath);
        fontCache.remove(fontPath + "_BOLD");
    }

    /**
     * Applies the specified {@link Typeface} to the given view and all of its child views recursively.
     *
     * <p>If the view is a {@link TextView}, its typeface is updated. If the view is a {@link ViewGroup},
     * the method iterates through all children and applies the typeface to each one.</p>
     *
     * @param root the root view from which the typeface should be applied recursively
     * @param typeface the {@link Typeface} to apply
     */
    public static void applyTypeface(@NonNull View root, @Nullable Typeface typeface) {
        if (typeface == null) {
            return;
        }

        List<TextView> labels = getCachedTextViews(root);

        for (TextView tv : labels) {
            tv.setTypeface(typeface);
        }
    }

    /**
     * Recursively collects all {@link TextView} instances contained within the given view.
     *
     * @param root the root view to search
     * @return a list of all TextViews found in the view hierarchy
     */
    @NonNull
    public static List<TextView> findAllTextViews(@NonNull View root) {
        List<TextView> result = new ArrayList<>();
        if (root instanceof TextView) {
            result.add((TextView) root);
        } else if (root instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                result.addAll(findAllTextViews(group.getChildAt(i)));
            }
        }

        return result;
    }

    /**
     * Returns all {@link TextView} contained within the given view, using a cached
     * lookup when available.
     *
     * <p>If the view has not been processed before, its TextViews are discovered
     * recursively and stored for future reuse.</p>
     *
     * @param itemView the root view to inspect
     * @return a cached or newly discovered list of TextViews
     */
    @NonNull
    private static List<TextView> getCachedTextViews(@NonNull View itemView) {
        List<TextView> cached = textViewCache.get(itemView);
        if (cached != null) {
            return cached;
        }

        List<TextView> found = findAllTextViews(itemView);
        textViewCache.put(itemView, found);
        return found;
    }

    /**
     * Recursively traverses the view tree and applies the specified typeface to all {@link TextView} instances found.
     *
     * @param view     The root view to start the traversal from (e.g., a BottomSheet or Layout).
     * @param typeface The typeface to apply.
     */
    public static void applyFontToTextViews(@Nullable View view, @Nullable Typeface typeface) {
        if (view == null || typeface == null) {
            return;
        }

        if (view instanceof TextView textView) {
            textView.setTypeface(typeface);
        } else if (view instanceof RecyclerView recyclerView) {
            recyclerView.addOnChildAttachStateChangeListener(new RecyclerView.OnChildAttachStateChangeListener() {
                @Override
                public void onChildViewAttachedToWindow(@NonNull View child) {
                    applyFontToTextViews(child, typeface);
                }

                @Override
                public void onChildViewDetachedFromWindow(@NonNull View child) {}
            });

            for (int i = 0; i < recyclerView.getChildCount(); i++) {
                applyFontToTextViews(recyclerView.getChildAt(i), typeface);
            }
        } else if (view instanceof GridView gridView) {
            gridView.setOnHierarchyChangeListener(new ViewGroup.OnHierarchyChangeListener() {
                @Override
                public void onChildViewAdded(View parent, View child) {
                    applyFontToTextViews(child, typeface);
                }

                @Override
                public void onChildViewRemoved(View parent, View child) {}
            });

            for (int i = 0; i < gridView.getChildCount(); i++) {
                applyFontToTextViews(gridView.getChildAt(i), typeface);
            }
        } else if (view instanceof ViewGroup viewGroup) {
            for (int i = 0; i < viewGroup.getChildCount(); i++) {
                applyFontToTextViews(viewGroup.getChildAt(i), typeface);
            }
        }
    }

    /**
     * Disables system autofill for a given TextView and removes the corresponding option from the context menu (Copy/Paste).
     */
    public static void disableAutofill(@NonNull TextView... textViews) {
        if (SdkUtils.isAtLeastAndroid8()) {
            ActionMode.Callback filterAutofillCallback = new ActionMode.Callback() {
                @Override
                public boolean onCreateActionMode(ActionMode mode, Menu menu) {
                    return true;
                }

                @Override
                public boolean onPrepareActionMode(ActionMode mode, Menu menu) {
                    menu.removeItem(android.R.id.autofill);
                    return true;
                }

                @Override
                public boolean onActionItemClicked(ActionMode mode, MenuItem item) {
                    return false;
                }

                @Override
                public void onDestroyActionMode(ActionMode mode) {
                }
            };

            for (TextView textView : textViews) {
                textView.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
                textView.setCustomSelectionActionModeCallback(filterAutofillCallback);
                textView.setCustomInsertionActionModeCallback(filterAutofillCallback);
            }
        }
    }

    /**
     * Returns the style resource corresponding to the user's selected accent color.
     *
     * <p>If automatic night accent colors are enabled, the daytime accent is always used.
     * Otherwise, the method selects between the normal and night accent color depending
     * on whether the system is currently in night mode.</p>
     *
     * @param context                       the context used to check night mode
     * @param isAutoNightAccentColorEnabled true if automatic night accent colors are enabled
     * @param accentColor                   the accent color selected for day mode
     * @param nightAccentColor              the accent color selected for night mode
     * @return the style resource ID matching the resolved accent color
     */
    public static int getAccentStyle(@NonNull Context context, boolean isAutoNightAccentColorEnabled, @NonNull String accentColor,
                                     @NonNull String nightAccentColor) {

        String colorKey = isNight(context.getResources()) && !isAutoNightAccentColorEnabled
            ? nightAccentColor
            : accentColor;

        return switch (colorKey) {
            case BLACK_ACCENT_COLOR -> R.style.BlackAccentColor;
            case BLUE_ACCENT_COLOR -> R.style.BlueAccentColor;
            case BLUE_GRAY_ACCENT_COLOR -> R.style.BlueGrayAccentColor;
            case BROWN_ACCENT_COLOR -> R.style.BrownAccentColor;
            case GREEN_ACCENT_COLOR -> R.style.GreenAccentColor;
            case INDIGO_ACCENT_COLOR -> R.style.IndigoAccentColor;
            case ORANGE_ACCENT_COLOR -> R.style.OrangeAccentColor;
            case PINK_ACCENT_COLOR -> R.style.PinkAccentColor;
            case PURPLE_ACCENT_COLOR -> R.style.PurpleAccentColor;
            case RED_ACCENT_COLOR -> R.style.RedAccentColor;
            case YELLOW_ACCENT_COLOR -> R.style.YellowAccentColor;
            default -> R.style.Theme_DeskClock;
        };
    }

    /**
     * Retrieves the specific night mode background color associated with the given accent color.
     * If the theme is unrecognized, a default dark color is returned (adapting to Android 12+ if necessary).
     *
     * @param context     The context used to resolve the color resources.
     * @param accentColor The selected accent color identifier.
     * @return The resolved background color integer for night mode.
     */
    public static int getNightBackgroundColor(@NonNull Context context, @NonNull String accentColor) {
        return switch (accentColor) {
            case BLACK_ACCENT_COLOR -> ContextCompat.getColor(context, android.R.color.black);
            case BLUE_ACCENT_COLOR -> ContextCompat.getColor(context, R.color.nightBlueColorBackground);
            case BLUE_GRAY_ACCENT_COLOR -> ContextCompat.getColor(context, R.color.nightBlueGrayColorBackground);
            case BROWN_ACCENT_COLOR -> ContextCompat.getColor(context, R.color.nightBrownColorBackground);
            case GREEN_ACCENT_COLOR -> ContextCompat.getColor(context, R.color.nightGreenColorBackground);
            case INDIGO_ACCENT_COLOR -> ContextCompat.getColor(context, R.color.nightIndigoColorBackground);
            case ORANGE_ACCENT_COLOR -> ContextCompat.getColor(context, R.color.nightOrangeColorBackground);
            case PINK_ACCENT_COLOR -> ContextCompat.getColor(context, R.color.nightPinkColorBackground);
            case PURPLE_ACCENT_COLOR -> ContextCompat.getColor(context, R.color.nightPurpleColorBackground);
            case RED_ACCENT_COLOR -> ContextCompat.getColor(context, R.color.nightRedColorBackground);
            case YELLOW_ACCENT_COLOR -> ContextCompat.getColor(context, R.color.nightYellowColorBackground);
            default -> ContextCompat.getColor(context, SdkUtils.isAtLeastAndroid12()
                ? android.R.color.system_neutral1_900
                : R.color.nightDefaultColorBackground);
        };
    }

    /**
     * Resolves the currently active accent color based on the current theme (day/night)
     * and user preferences for automatic night accent colors.
     *
     * @param context                       The context used to determine if night mode is active.
     * @param isAutoNightAccentColorEnabled {@code true} if automatic night mode accent colors are enabled; {@code false} otherwise.
     * @param nightAccentColor              The selected night accent color identifier.
     * @param accentColor                   The selected accent color identifier.
     * @return The resolved accent color string identifier.
     */
    @NonNull
    public static String getActiveAccentColor(@NonNull Context context, boolean isAutoNightAccentColorEnabled,
                                              @NonNull String nightAccentColor, @NonNull String accentColor) {

        return isNight(context.getResources()) && !isAutoNightAccentColorEnabled
            ? nightAccentColor
            : accentColor;
    }

    /**
     * Creates a themed context applying the user's selected accent color style.
     *
     * <p>This ensures that custom toasts correctly resolve Material color attributes
     * such as {@code colorSecondary}, even when called from non-UI contexts.</p>
     *
     * @param context     the base context
     * @param accentStyle the style resource corresponding to the user's selected accent color
     * @return a ContextThemeWrapper applying the correct accent style
     */
    @NonNull
    public static Context getThemedContext(@NonNull Context context, int accentStyle) {
        Context baseContext = context;

        if (context instanceof Application) {
            baseContext = new ContextThemeWrapper(context, R.style.Theme_DeskClock);
        }

        return new ContextThemeWrapper(baseContext, accentStyle);
    }

    /**
     * Installs custom tooltips on all action menu items inside the given {@link Toolbar}.
     *
     * <p>This method disables the default system tooltips and replaces them with
     * custom tooltips displayed below each icon when long‑pressed.</p>
     *
     * @param toolbar        the Toolbar whose action items should receive custom tooltips
     * @param typeface       the {@link Typeface} applied to the text
     * @param displayMetrics the display metrics containing screen size and density
     */
    public static void applyToolbarTooltips(@NonNull Toolbar toolbar, @NonNull Typeface typeface, @NonNull DisplayMetrics displayMetrics) {

        for (int i = 0; i < toolbar.getChildCount(); i++) {
            View child = toolbar.getChildAt(i);

            if (child instanceof ActionMenuView actionMenuView) {
                for (int j = 0; j < actionMenuView.getChildCount(); j++) {
                    View itemView = actionMenuView.getChildAt(j);

                    // Disable the system tooltip
                    ViewCompat.setTooltipText(itemView, null);

                    // Install the tooltip custom
                    itemView.setOnLongClickListener(v -> {
                        @SuppressLint("RestrictedApi")
                        MenuItem item = ((ActionMenuItemView) v).getItemData();
                        CharSequence title = item.getTitle();
                        if (title != null) {
                            CustomTooltip.showBelow(v, typeface, displayMetrics, title.toString());
                        }
                        return true;
                    });
                }
            } else if (child instanceof ImageButton) {
                CharSequence contentDesc = child.getContentDescription();

                if (contentDesc != null) {
                    // Disable the system tooltip
                    ViewCompat.setTooltipText(child, null);

                    // Install the tooltip custom
                    child.setOnLongClickListener(v -> {
                        CustomTooltip.showBelow(v, typeface, displayMetrics, contentDesc.toString());
                        return true;
                    });
                }
            }
        }
    }

    /**
     * Apply a Material Expressive background to a group of views.
     */
    public static void applyExpressiveBackgroundsToGroup(@NonNull Context context, @NonNull DisplayMetrics displayMetrics,
                                                         boolean isCardBackgroundDisplayed, boolean isCardBorderDisplayed,
                                                         boolean isAmoledDarkMode, @NonNull View... views) {

        List<View> visibleViews = new ArrayList<>();
        for (View view : views) {
            if (view.getVisibility() == View.VISIBLE) {
                visibleViews.add(view);
            }
        }

        int totalCount = visibleViews.size();
        if (totalCount == 0) {
            return;
        }

        Integer backgroundColor = null;
        if (!isCardBackgroundDisplayed) {
            backgroundColor = MaterialColors.getColor(
                context, com.google.android.material.R.attr.colorSurfaceContainerLowest, Color.BLACK);
        }

        for (int i = 0; i < totalCount; i++) {
            View view = visibleViews.get(i);

            Drawable cardBackground = expressiveCardBackgroundWithColor(context, displayMetrics, isCardBackgroundDisplayed,
                isCardBorderDisplayed, isAmoledDarkMode, i, totalCount, backgroundColor);

            view.setBackground(rippleDrawable(context, cardBackground));
        }
    }

    /**
     * @return a Material card.
     */
    @NonNull
    public static Drawable cardBackground(@NonNull Context context, @NonNull DisplayMetrics displayMetrics,
                                          boolean isCardBackgroundDisplayed, boolean isCardBorderDisplayed, boolean isAmoledDarkMode) {

        final GradientDrawable gradientDrawable = new GradientDrawable();
        final float radius = dpToPx(18, displayMetrics);

        gradientDrawable.setCornerRadius(radius);

        return applyCardStyle(
            context, displayMetrics, isCardBackgroundDisplayed, isCardBorderDisplayed, isAmoledDarkMode, gradientDrawable, null);
    }

    /**
     * @return a Material Expressive card.
     */
    @NonNull
    public static Drawable expressiveCardBackground(@NonNull Context context, @NonNull DisplayMetrics displayMetrics,
                                                    boolean isCardBackgroundDisplayed, boolean isCardBorderDisplayed,
                                                    boolean isAmoledDarkMode, int position, int totalCount) {

        return buildExpressiveCard(context, displayMetrics, isCardBackgroundDisplayed, isCardBorderDisplayed, isAmoledDarkMode, position,
            totalCount, false, null);
    }

    /**
     * @return a Material Expressive card with a custom background color.
     */
    @NonNull
    public static Drawable expressiveCardBackgroundWithColor(@NonNull Context context, @NonNull DisplayMetrics displayMetrics,
                                                             boolean isCardBackgroundDisplayed, boolean isCardBorderDisplayed,
                                                             boolean isAmoledDarkMode, int position, int totalCount,
                                                             @ColorInt Integer color) {

        return buildExpressiveCard(context, displayMetrics, isCardBackgroundDisplayed, isCardBorderDisplayed, isAmoledDarkMode, position,
            totalCount, false, color);
    }

    /**
     * @return a Material Expressive card for the landscape mode.
     */
    @NonNull
    public static Drawable expressiveCardBackgroundForLandscape(@NonNull Context context, @NonNull DisplayMetrics displayMetrics,
                                                                boolean isCardBackgroundDisplayed, boolean isCardBorderDisplayed,
                                                                boolean isAmoledDarkMode, int position, int totalCount) {

        return buildExpressiveCard(context, displayMetrics, isCardBackgroundDisplayed, isCardBorderDisplayed, isAmoledDarkMode, position,
            totalCount, true, null);
    }

    /**
     * Convenience method for creating a Material Expressive card.
     */
    @NonNull
    private static Drawable buildExpressiveCard(@NonNull Context context, @NonNull DisplayMetrics displayMetrics,
                                                boolean isCardBackgroundDisplayed, boolean isCardBorderDisplayed, boolean isAmoledDarkMode,
                                                int position, int totalCount, boolean isHorizontal, @ColorInt Integer color) {

        final float largeRadius = dpToPx(18, displayMetrics);
        final float smallRadius = dpToPx(4, displayMetrics);
        final GradientDrawable gradientDrawable = new GradientDrawable();

        if (totalCount <= 1) {
            gradientDrawable.setCornerRadius(largeRadius);
        } else if (position == 0) {
            // First horizontal item
            if (isHorizontal) {
                if (isRTL(context)) {
                    // RTL : rounded on the right, square on the left
                    gradientDrawable.setCornerRadii(new float[]{
                        smallRadius, smallRadius, largeRadius, largeRadius,
                        largeRadius, largeRadius, smallRadius, smallRadius});
                } else {
                    // LTR : rounded on the left, square on the right
                    gradientDrawable.setCornerRadii(new float[]{
                        largeRadius, largeRadius, smallRadius, smallRadius,
                        smallRadius, smallRadius, largeRadius, largeRadius});
                }
            } else {
                // First vertical item: rounded at the top, square at the bottom
                gradientDrawable.setCornerRadii(new float[]{
                    largeRadius, largeRadius, largeRadius, largeRadius,
                    smallRadius, smallRadius, smallRadius, smallRadius});
            }
        } else if (position == totalCount - 1) {
            // Last horizontal item
            if (isHorizontal) {
                if (isRTL(context)) {
                    // RTL : square on the right, rounded on the left
                    gradientDrawable.setCornerRadii(new float[]{
                        largeRadius, largeRadius, smallRadius, smallRadius,
                        smallRadius, smallRadius, largeRadius, largeRadius});
                } else {
                    // LTR : square on the left, rounded on the right
                    gradientDrawable.setCornerRadii(new float[]{
                        smallRadius, smallRadius, largeRadius, largeRadius,
                        largeRadius, largeRadius, smallRadius, smallRadius});
                }
            } else {
                // Last vertical item: square at the top, rounded at the bottom
                gradientDrawable.setCornerRadii(new float[]{
                    smallRadius, smallRadius, smallRadius, smallRadius,
                    largeRadius, largeRadius, largeRadius, largeRadius});
            }
        } else {
            // Middle item: completely square
            gradientDrawable.setCornerRadius(smallRadius);
        }

        return applyCardStyle(
            context, displayMetrics, isCardBackgroundDisplayed, isCardBorderDisplayed, isAmoledDarkMode, gradientDrawable, color);
    }

    /**
     * Convenience methode for applying a background color and border to a drawable
     * according to user preferences.
     */
    @NonNull
    private static Drawable applyCardStyle(@NonNull Context context, @NonNull DisplayMetrics displayMetrics,
                                           boolean isCardBackgroundDisplayed, boolean isCardBorderDisplayed, boolean isAmoledDarkMode,
                                           @NonNull GradientDrawable drawable, @ColorInt Integer color) {

        if (color != null) {
            drawable.setColor(color);
        } else if (isCardBackgroundDisplayed) {
            drawable.setColor(MaterialColors.getColor(context, com.google.android.material.R.attr.colorSurface, Color.BLACK));
        } else {
            if (isNight(context.getResources()) && isAmoledDarkMode) {
                drawable.setColor(Color.BLACK);
            } else {
                drawable.setColor(MaterialColors.getColor(context, android.R.attr.colorBackground, Color.BLACK));
            }
        }

        if (isCardBorderDisplayed) {
            drawable.setShape(GradientDrawable.RECTANGLE);
            drawable.setStroke((int) dpToPx(2, displayMetrics), MaterialColors.getColor(
                context, androidx.appcompat.R.attr.colorPrimary, Color.BLACK)
            );
        }

        return drawable;
    }

    /**
     * Convenience method for creating circle drawable.
     */
    @NonNull
    public static Drawable circleDrawable() {
        final GradientDrawable gradientDrawable = new GradientDrawable();
        gradientDrawable.setShape(GradientDrawable.OVAL);

        return gradientDrawable;
    }

    /**
     * Convenience method for creating pill background.
     */
    @NonNull
    public static Drawable pillBackground(@NonNull DisplayMetrics displayMetrics, int color) {
        final int radius = (int) dpToPx(50, displayMetrics);
        final GradientDrawable drawable = new GradientDrawable();

        drawable.setCornerRadius(radius);
        drawable.setColor(color);

        return drawable;
    }

    /**
     * Convenience method for creating pill background.
     */
    @NonNull
    public static Drawable pillBackgroundFromAttr(@NonNull Context context, @NonNull DisplayMetrics displayMetrics,
                                                  @AttrRes int colorAttributeResId) {

        int color = MaterialColors.getColor(context, colorAttributeResId, Color.BLACK);
        return pillBackground(displayMetrics, color);
    }

    /**
     * Convenience method to create ripple drawable.
     */
    @NonNull
    public static RippleDrawable rippleDrawable(@NonNull Context context, @NonNull DisplayMetrics displayMetrics, @ColorInt int color) {
        final GradientDrawable gradientDrawable = new GradientDrawable();
        gradientDrawable.setCornerRadius((int) dpToPx(18, displayMetrics));
        gradientDrawable.setColor(color);

        return rippleDrawable(context, gradientDrawable);
    }

    /**
     * Convenience method to create ripple drawable.
     */
    @NonNull
    public static RippleDrawable rippleDrawable(@NonNull Context context, @NonNull Drawable background) {
        ColorStateList rippleColor = AppCompatResources.getColorStateList(context, R.color.ripple_color_primary);

        return new RippleDrawable(rippleColor, background, null);
    }

    /**
     * Convenience method to create a pill-shaped ripple drawable using the default system ripple color.
     * A mask is automatically applied if the background color is transparent.
     */
    @NonNull
    public static RippleDrawable pillRippleDrawable(@NonNull Context context, @NonNull DisplayMetrics displayMetrics,
                                                    @ColorInt int backgroundColor) {

        Drawable background = pillBackground(displayMetrics, backgroundColor);
        Drawable mask = (backgroundColor == Color.TRANSPARENT) ? pillBackground(displayMetrics, Color.BLACK) : null;

        int rippleColor = MaterialColors.getColor(context, androidx.appcompat.R.attr.colorControlHighlight, Color.BLACK);

        return new RippleDrawable(ColorStateList.valueOf(rippleColor), background, mask);
    }

    /**
     * Calculate the amount by which the radius of a CircleTimerView should be offset by any
     * of the extra painted objects.
     */
    public static float calculateRadiusOffset(float strokeSize, float dotStrokeSize, float markerStrokeSize) {
        return Math.max(strokeSize, Math.max(dotStrokeSize, markerStrokeSize));
    }

    /**
     * Updates the enabled state and image tint of a slider-related {@link ImageView} button
     * (e.g. minus or plus) based on a given enabled flag.
     *
     * @param button  The ImageView button to update.
     * @param enabled Whether the button should be enabled.
     */
    public static void updateSliderButtonEnabledState(@NonNull Context context, @NonNull ImageView button, boolean enabled) {
        button.setEnabled(enabled);

        if (enabled) {
            button.setImageTintList(null);
        } else {
            button.setImageTintList(ColorStateList.valueOf(ContextCompat.getColor(context, R.color.colorDisabled)));
        }
    }

    /**
     * Applies dynamic padding to a RecyclerView to prevent its content from being obscured
     * by the Floating Action Button (FAB).
     *
     * <p>The padding is applied to the bottom in portrait mode or on tablets, and to the side
     * (respecting RTL/LTR layouts) for phones in landscape mode.</p>
     *
     * @param context        The context used to determine the layout direction (RTL or LTR).
     * @param recyclerView   The target {@link RecyclerView} to apply the padding to.
     * @param totalPaddingPx The padding to apply to the {@link RecyclerView}
     */
    public static void applyFabPaddingToRecyclerView(@NonNull Context context, @NonNull RecyclerView recyclerView, int totalPaddingPx) {
        int paddingLeft = recyclerView.getPaddingLeft();
        int paddingTop = recyclerView.getPaddingTop();
        int paddingRight = recyclerView.getPaddingRight();
        int paddingBottom = recyclerView.getPaddingBottom();

        boolean isLandscapePhone = !isPortrait(context) && !isTablet();

        if (isLandscapePhone) {
            if (isRTL(context)) {
                paddingLeft = totalPaddingPx;
            } else {
                paddingRight = totalPaddingPx;
            }
        } else {
            paddingBottom = totalPaddingPx;
        }

        recyclerView.setClipToPadding(false);
        recyclerView.setPadding(paddingLeft, paddingTop, paddingRight, paddingBottom);
    }

    /**
     * Calculates the total clearance space in pixels required to safely bypass the
     * Floating Action Button (FAB) without overlap.
     *
     * <p>This calculation accounts for the largest configured FAB size, the FAB's native
     * margin from the screen edge, and a standard visual spacing gap.</p>
     *
     * @param prefs          The SharedPreferences used to retrieve the configured FAB sizes.
     * @param displayMetrics The display metrics containing screen size and density.
     * @return The total required clearance margin in pixels.
     */
    public static int getFabClearanceMarginPx(@NonNull SharedPreferences prefs, @NonNull DisplayMetrics displayMetrics) {
        int centralFabSize = SettingsDAO.getCentralFabSize(prefs);
        int sideFabSize = SettingsDAO.getSideFabSize(prefs);
        int maxFabSizeDp = Math.max(centralFabSize, sideFabSize);

        int fabSizePx = (int) dpToPx(maxFabSizeDp, displayMetrics);
        int distanceToFabPx = (int) dpToPx(10, displayMetrics);
        // Identical to the marginBottom of the FAB in the DeskClock.xml layout
        int fabScreenMarginPx = (int) dpToPx(10, displayMetrics);

        return fabSizePx + fabScreenMarginPx + distanceToFabPx;
    }

    /**
     * Cancels any ongoing animations in the button drawable of all {@link RadioButton}s
     * within the given {@link RadioGroup}.
     * <p>
     * On some devices or Android versions, transitioning from the checked to unchecked state
     * can produce visual glitches (e.g., flickering).
     * <p>
     * This method ensures that all RadioButtons immediately jump to their current drawable state
     * without any intermediate animation, preventing such artifacts.
     *
     * @param group The {@link RadioGroup} containing the {@link RadioButton}s to update.
     */
    public static void cancelRadioButtonDrawableAnimations(@NonNull RadioGroup group) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child instanceof RadioButton) {
                Drawable buttonDrawable = ((RadioButton) child).getButtonDrawable();
                if (buttonDrawable instanceof AnimatedStateListDrawable) {
                    buttonDrawable.jumpToCurrentState();
                }
            }
        }
    }

    /**
     * Applies the fade effect to both the open and the close transitions of an activity.
     *
     * <p>Does nothing if the fade transition is disabled (the default system transitions are then used),
     * or below Android 14, where {@link Activity#overrideActivityTransition} is not available. Below Android 14,
     * the fade is handled by {@link #startActivityWithFadeTransition} and {@link #finishActivityWithFadeTransition}.
     * Should be called in onCreate() before super.onCreate().</p>
     *
     * @param activity         The {@link Activity} being created
     * @param isFadeTransition {@code true} to apply the fade effect; otherwise nothing is applied
     */
    public static void setActivityFadeTransitions(@NonNull Activity activity, boolean isFadeTransition) {
        if (!isFadeTransition || !SdkUtils.isAtLeastAndroid14()) {
            return;
        }

        activity.overrideActivityTransition(Activity.OVERRIDE_TRANSITION_OPEN, R.anim.fade_in, R.anim.fade_out);

        activity.overrideActivityTransition(Activity.OVERRIDE_TRANSITION_CLOSE, R.anim.fade_in, R.anim.fade_out);
    }

    /**
     * Applies the fade effect to the open transition of an activity, for example when it is opened from the launcher.
     *
     * <p>Does nothing if the fade transition is disabled (the default system transition is then used).
     * Uses {@link Activity#overrideActivityTransition} on Android 14+ and the deprecated
     * {@code overridePendingTransition} below.</p>
     *
     * @param activity         The activity to apply the transition to
     * @param isFadeTransition {@code true} to apply the fade effect; otherwise nothing is applied
     */
    @SuppressWarnings("deprecation")
    public static void setActivityEnterTransition(@NonNull Activity activity, boolean isFadeTransition) {
        if (!isFadeTransition) {
            return;
        }

        int enterAnim = R.anim.fade_in;
        int exitAnim = R.anim.fade_out;

        if (SdkUtils.isAtLeastAndroid14()) {
            activity.overrideActivityTransition(Activity.OVERRIDE_TRANSITION_OPEN, enterAnim, exitAnim);
        } else {
            activity.overridePendingTransition(enterAnim, exitAnim);
        }
    }

    /**
     * Starts an activity with the fade transition if enabled, or with the default system transition otherwise.
     *
     * @param context          The calling {@link Activity} or fragment context
     * @param intent           The intent of the activity to start
     * @param isFadeTransition {@code true} to start the activity with the fade effect; {@code false} to use the
     *                         default system transition
     */
    public static void startActivityWithFadeTransition(@NonNull Context context, @NonNull Intent intent, boolean isFadeTransition) {
        ActivityOptionsCompat options = getFadeActivityOptions(context, isFadeTransition);

        if (options != null) {
            context.startActivity(intent, options.toBundle());
        } else {
            context.startActivity(intent);
        }
    }

    /**
     * Returns the activity options that apply the fade effect to an activity launch.
     *
     * @param context          The context used to create the activity options
     * @param isFadeTransition Whether the fade transition is enabled
     * @return The activity options with the fade effect, or {@code null} if the fade transition is disabled
     * (the default system transition is then used)
     */
    @Nullable
    public static ActivityOptionsCompat getFadeActivityOptions(@NonNull Context context, boolean isFadeTransition) {
        if (isFadeTransition) {
            return ActivityOptionsCompat.makeCustomAnimation(context, R.anim.fade_in, R.anim.fade_out);
        }

        return null;
    }

    /**
     * Finishes an activity with the fade return transition if enabled, or with the default system transition otherwise.
     *
     * @param activity         The {@link Activity} to finish
     * @param isFadeTransition {@code true} to finish the activity with the fade effect; {@code false} to use the
     *                         default system transition
     */
    @SuppressWarnings("deprecation")
    public static void finishActivityWithFadeTransition(@NonNull Activity activity, boolean isFadeTransition) {
        if (isFadeTransition) {
            activity.finish();

            activity.overridePendingTransition(R.anim.fade_in, R.anim.fade_out);
        } else {
            activity.finish();
        }
    }

}
