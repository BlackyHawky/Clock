// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.uicomponents;

import static androidx.core.util.TypedValueCompat.dpToPx;
import static com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences;

import android.content.Context;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.util.DisplayMetrics;
import android.view.LayoutInflater;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StyleRes;
import androidx.appcompat.app.AlertDialog;
import androidx.core.widget.NestedScrollView;
import androidx.recyclerview.widget.RecyclerView;

import com.best.deskclock.R;
import com.best.deskclock.data.SettingsDAO;
import com.best.deskclock.databinding.DialogMessageCustomBinding;
import com.best.deskclock.databinding.DialogTitleCustomBinding;
import com.best.deskclock.utils.ThemeUtils;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

public class CustomDialog {

    @NonNull
    public static AlertDialog create(
        @NonNull Context context,
        @Nullable @StyleRes Integer styleRes,
        @Nullable Drawable icon,
        @Nullable CharSequence title,
        @Nullable CharSequence message,
        @Nullable View customView,
        @Nullable CharSequence positiveText,
        @Nullable DialogInterface.OnClickListener positiveListener,
        @Nullable CharSequence negativeText,
        @Nullable DialogInterface.OnClickListener negativeListener,
        @Nullable CharSequence neutralText,
        @Nullable DialogInterface.OnClickListener neutralListener,
        @Nullable OnDialogReady onDialogReady,
        @NonNull SoftInputMode softInputMode
    ) {

        SharedPreferences prefs = getDefaultSharedPreferences(context);
        Typeface typeface = ThemeUtils.loadFont(SettingsDAO.getGeneralFont(prefs));
        DisplayMetrics displayMetrics = context.getResources().getDisplayMetrics();

        // Builder
        MaterialAlertDialogBuilder builder = (styleRes != null)
            ? new MaterialAlertDialogBuilder(context, styleRes)
            : new MaterialAlertDialogBuilder(context);

        // Custom insets
        int verticalInset = (int) dpToPx(12, displayMetrics);
        int horizontalInset = (int) dpToPx(18, displayMetrics);

        builder.setBackgroundInsetStart(horizontalInset);
        builder.setBackgroundInsetEnd(horizontalInset);
        builder.setBackgroundInsetTop(verticalInset);
        builder.setBackgroundInsetBottom(verticalInset);

        // Title and icon
        if (title != null || icon != null) {
            DialogTitleCustomBinding titleBinding = DialogTitleCustomBinding.inflate(LayoutInflater.from(context));

            if (icon != null) {
                titleBinding.dialogTitle.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, null, null, null);
                titleBinding.dialogTitle.setCompoundDrawablePadding((int) dpToPx(18, displayMetrics));
            }

            if (title != null) {
                titleBinding.dialogTitle.setText(title);
                titleBinding.dialogTitle.setTypeface(typeface);
            }

            builder.setCustomTitle(titleBinding.getRoot());
        }

        // Dialog view
        View dialogContent = null;

        // Message
        if (message != null) {
            DialogMessageCustomBinding messageBinding = DialogMessageCustomBinding.inflate(LayoutInflater.from(context));
            messageBinding.dialogMessage.setText(message);
            messageBinding.dialogMessage.setTypeface(typeface);

            dialogContent = messageBinding.getRoot();

            builder.setView(dialogContent);
        } else if (customView != null) {
            dialogContent = customView;

            builder.setView(dialogContent);
        }

        final View finalDialogContent = dialogContent;

        if (positiveText != null) {
            builder.setPositiveButton(positiveText, positiveListener);
        }
        if (negativeText != null) {
            builder.setNegativeButton(negativeText, negativeListener);
        }
        if (neutralText != null) {
            builder.setNeutralButton(neutralText, neutralListener);
        }

        AlertDialog dialog = builder.create();

        // Configure the scroll indicators and apply the typeface to the buttons
        dialog.setOnShowListener(d -> {
            if (finalDialogContent != null) {
                View scrollableView = finalDialogContent.findViewById(R.id.scroll_view);

                if (scrollableView == null) {
                    scrollableView = finalDialogContent.findViewById(R.id.app_picker_recycler_view);
                }

                if (scrollableView != null) {
                    configureScrollIndicators(scrollableView);
                }
            }

            Button positive = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            Button negative = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
            Button neutral = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);

            if (positive != null) {
                positive.setTypeface(typeface);
            }
            if (negative != null) {
                negative.setTypeface(typeface);
            }
            if (neutral != null) {
                neutral.setTypeface(typeface);
            }

            if (onDialogReady != null) {
                onDialogReady.onReady(dialog);
            }
        });

        // Window configuration
        Window window = dialog.getWindow();

        if (window != null) {
            // Display within the cutout area
            ThemeUtils.allowDisplayCutout(window);

            // Soft input mode
            if (softInputMode == SoftInputMode.SHOW_KEYBOARD) {
                window.setSoftInputMode(getShowKeyboardSoftInputMode());
            }
        }

        return dialog;
    }

    private static void configureScrollIndicators(@NonNull View scrollableView) {
        boolean scrollable = scrollableView.canScrollVertically(1) || scrollableView.canScrollVertically(-1);

        if (scrollable) {
            scrollableView.setScrollIndicators(View.SCROLL_INDICATOR_BOTTOM);
        }

        if (scrollableView instanceof NestedScrollView scrollView) {
            scrollView.setOnScrollChangeListener((NestedScrollView.OnScrollChangeListener)
                (v, scrollX, scrollY, oldScrollX, oldScrollY) -> updateIndicators(scrollView));
        } else if (scrollableView instanceof RecyclerView recyclerView) {
            recyclerView.addOnScrollListener(new RecyclerView.OnScrollListener() {
                @Override
                public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                    updateIndicators(recyclerView);
                }
            });
        }
    }

    private static void updateIndicators(@NonNull View view) {
        view.setScrollIndicators(View.SCROLL_INDICATOR_TOP | View.SCROLL_INDICATOR_BOTTOM);

        boolean atTop = !view.canScrollVertically(-1);
        boolean atBottom = !view.canScrollVertically(1);

        if (atTop) {
            view.setScrollIndicators(View.SCROLL_INDICATOR_BOTTOM);
        }
        if (atBottom) {
            view.setScrollIndicators(View.SCROLL_INDICATOR_TOP);
        }
    }

    /**
     * Soft input mode that shows the keyboard: on phones in portrait the window is resized to keep the dialog buttons
     * visible, otherwise it is panned.
     */
    @SuppressWarnings("deprecation")
    public static int getShowKeyboardSoftInputMode() {
        return !ThemeUtils.isTablet() && ThemeUtils.isPortrait()
            ? WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE | WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
            : WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN | WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE;
    }

    public interface OnDialogReady {
        void onReady(@NonNull AlertDialog dialog);
    }

    public enum SoftInputMode {
        NONE,
        SHOW_KEYBOARD
    }

}
