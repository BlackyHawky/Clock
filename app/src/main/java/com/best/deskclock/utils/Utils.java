/*
 * Copyright (C) 2015 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.best.deskclock.utils;

import static android.app.PendingIntent.FLAG_IMMUTABLE;
import static android.app.PendingIntent.FLAG_UPDATE_CURRENT;
import static com.best.deskclock.settings.PreferencesDefaultValues.*;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.media.AudioAttributes;
import android.net.Uri;
import android.os.Looper;
import android.os.VibrationAttributes;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.text.Spanned;
import android.text.format.DateUtils;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.widget.Button;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.os.ConfigurationCompat;
import androidx.core.os.LocaleListCompat;
import androidx.core.text.HtmlCompat;
import androidx.core.util.Function;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;

import com.best.deskclock.BuildConfig;
import com.best.deskclock.DeskClock;
import com.best.deskclock.R;
import com.best.deskclock.data.DataModel;
import com.best.deskclock.uicomponents.CustomDialog;

import java.text.Normalizer;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class Utils {

    /**
     * A short delay (in milliseconds) used to let the UI settle before executing certain actions,
     * such as showing the soft keyboard or requesting focus.
     */
    public static final long UI_SETTLE_SHORT_DELAY_MS = 200;

    /**
     * A default delay (in milliseconds) used to let the UI settle before executing certain actions,
     * such as showing the soft keyboard or requesting focus.
     */
    public static final long UI_SETTLE_DEFAULT_DELAY_MS = 300;

    /**
     * A medium delay (in milliseconds) used to let the UI settle before executing certain actions,
     * such as showing the soft keyboard or requesting focus.
     */
    public static final long UI_SETTLE_MEDIUM_DELAY_MS = 400;

    /**
     * A long delay (in milliseconds) used to let the UI settle before executing certain actions,
     * such as showing the soft keyboard or requesting focus.
     */
    public static final long UI_SETTLE_LONG_DELAY_MS = 600;

    /**
     * The minimum time interval in milliseconds required between consecutive clicks.
     * Prevents unintended double actions, such as opening multiple dialogs or triggering conflicting touch events.
     */
    public static final long MIN_CLICK_INTERVAL = 500;

    /**
     * A small safety margin (in milliseconds) added to the vibration start delay in case the
     * vibration pattern begins with 0 ms, preventing unwanted vibration if the alarm stops
     * right at the delay limit.
     */
    public static final long VIBRATION_DELAY_SAFETY_MARGIN_MS = 300;

    /**
     * Ensures that the current code is running on the main (UI) thread.
     *
     * @throws IllegalAccessError if called from a background thread.
     */
    public static void enforceMainLooper() {
        if (Looper.getMainLooper() != Looper.myLooper()) {
            throw new IllegalAccessError("May only call from main thread.");
        }
    }

    /**
     * Ensures that the current code is running on a background thread.
     * This is useful to prevent blocking the UI thread during heavy operations.
     *
     * @throws IllegalAccessError if called from the main thread.
     */
    public static void enforceNotMainLooper() {
        if (Looper.getMainLooper() == Looper.myLooper()) {
            throw new IllegalAccessError("May not call from main thread.");
        }
    }

    /**
     * @return {@code true} if the app is a Debug build; {@code false} otherwise.
     */
    @SuppressWarnings("SameReturnValue")
    public static boolean isDebugBuild() {
        return BuildConfig.IS_DEBUG_BUILD;
    }

    /**
     * @return {@code true} if the app is a Nightly build; {@code false} otherwise.
     */
    @SuppressWarnings("SameReturnValue")
    public static boolean isNightlyBuild() {
        return BuildConfig.IS_NIGHTLY_BUILD;
    }

    /**
     * Update and return the PendingIntent corresponding to the given {@code intent}.
     *
     * @param context the Context in which the PendingIntent should start the activity
     * @param intent  an Intent describing the activity to be started
     * @return a PendingIntent that will start an activity
     */
    public static PendingIntent pendingActivityIntent(@NonNull Context context, @NonNull Intent intent) {
        // explicitly set the flag here, as getActivity() documentation states we must do so
        return PendingIntent.getActivity(context, 0, intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            FLAG_UPDATE_CURRENT | FLAG_IMMUTABLE);
    }

    /**
     * Convenience method to stop a service.
     *
     * @param context The context required to stop the service.
     * @param cls     The class that handles the service shutdown.
     */
    public static void stopService(@NonNull Context context, @NonNull Class<?> cls) {
        Intent serviceIntent = new Intent(context, cls);
        context.stopService(serviceIntent);
    }

    /**
     * Displays a {@link DialogFragment} only if it is not already shown.
     *
     * <p>This method checks whether a fragment with the given tag is already
     * present in the {@link FragmentManager}. If so, the call is ignored to prevent
     * opening the same dialog multiple times (e.g., due to fast repeated clicks).</p>
     *
     * @param manager  the FragmentManager used to display the dialog
     * @param fragment the DialogFragment instance to show
     * @param tag      the unique tag identifying this dialog in the FragmentManager
     */
    public static void showDialogFragment(@Nullable FragmentManager manager, @NonNull DialogFragment fragment, @NonNull String tag) {
        if (manager == null || manager.isDestroyed()) {
            return;
        }

        // Finish any outstanding fragment work.
        manager.executePendingTransactions();

        final Fragment existing = manager.findFragmentByTag(tag);
        // Prevents the same dialog from being opened twice.
        if (existing != null) {
            return;
        }

        final FragmentTransaction tx = manager.beginTransaction();

        tx.addToBackStack(null);
        fragment.show(tx, tag);
    }

    /**
     * Displays the keyboard for a specific view.
     *
     * @param window The current window (can originate from an Activity or a Dialog).
     * @param view   The view intended to receive focus and text input.
     */
    public static void showKeyboard(@Nullable Window window, @NonNull View view) {
        if (window == null) {
            return;
        }

        WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(window, view);
        controller.show(WindowInsetsCompat.Type.ime());
    }

    /**
     * Call from {@code onDismiss()} of a {@link DialogFragment} displayed over a screen that has an active search bar.
     * This prevents the loss of focus on the search bar and of the text entered into it.
     *
     * <p>Call it <b>before</b> {@code super.onDismiss(dialog)}. Each dialog needs its own call, including
     * a dialog opened from another dialog, because the request is consumed by a single menu invalidation.</p>
     *
     * <p>This does nothing if {@code activity} is {@code null} or is not a {@link DeskClock}, so it can be called safely
     * from dialogs shown by other activities, such as the settings.</p>
     *
     * @param activity the host activity of the dialog, usually {@code getActivity()}
     * @see DeskClock#setIgnoreNextMenuInvalidation(boolean)
     */
    public static void ignoreNextMenuInvalidation(@Nullable Activity activity) {
        if (activity instanceof DeskClock deskClock) {
            deskClock.setIgnoreNextMenuInvalidation(true);
        }
    }

    /**
     * @return milliseconds since boot, including time spent in sleep.
     */
    public static long elapsedRealtime() {
        return DataModel.getDataModel().elapsedRealtime();
    }

    /**
     * @return the current time in milliseconds.
     */
    public static long currentTimeMillis() {
        return DataModel.getDataModel().currentTimeMillis();
    }

    /**
     * @return The specific string resource ID corresponding to the active build type.
     */
    @StringRes
    public static int getStringResByBuildType(@StringRes int resId, @StringRes int resDebugId, @StringRes int resNightlyId) {
        if (isDebugBuild()) {
            return resDebugId;
        } else if (isNightlyBuild()) {
            return resNightlyId;
        } else {
            return resId;
        }
    }

    /**
     * Creates and returns a {@link Context} configured with the user's preferred Locale.
     *
     * <p>If the user selected the system default language, the system Locale is used.
     * Otherwise, a Locale is built from the stored custom language code.</p>
     *
     * @param context       The base context used to read resources.
     * @param languageCode  The custom language code to set the {@link Locale}.
     * @return A new Context whose configuration applies the selected Locale.
     */
    @SuppressLint("AppBundleLocaleChanges")
    public static Context getLocalizedContext(@NonNull Context context, @Nullable String languageCode) {
        Locale locale = null;

        LocaleListCompat appLocales = AppCompatDelegate.getApplicationLocales();

        if (appLocales.isEmpty()) {
            if (languageCode != null
                && !DEFAULT_SYSTEM_LANGUAGE_CODE.equals(languageCode)
                && !languageCode.isEmpty()) {
                locale = Locale.forLanguageTag(languageCode);
            }
        } else {
            locale = appLocales.get(0);
        }

        if (locale == null) {
            return context;
        }

        // Normalize legacy JVM language codes to modern ISO standards
        String langOnly = locale.getLanguage();
        String normalizedLang = switch (langOnly) {
            case "iw" -> "he";
            case "in" -> "id";
            case "ji" -> "yi";
            default -> langOnly;
        };

        // Rebuild the Locale object only if the language code was mutated by the JVM
        if (!normalizedLang.equals(langOnly)) {
            locale = new Locale.Builder()
                .setLocale(locale)
                .setLanguage(normalizedLang)
                .build();
        }

        Configuration config = new Configuration(context.getResources().getConfiguration());
        config.setLocale(locale);

        return context.createConfigurationContext(config);
    }

    /**
     * Retrieves the primary locale from the given context.
     *
     * @param context the context to retrieve the locale from.
     * @return the primary locale of the context, or the system default as a fallback.
     */
    @NonNull
    public static Locale getLocaleFromContext(@NonNull Context context) {
        final Configuration config = context.getResources().getConfiguration();
        Locale locale = ConfigurationCompat.getLocales(config).get(0);

        return locale != null ? locale : Locale.getDefault();
    }

    /**
     * Applies the application's language settings during an app reset or backup restore.
     *
     * <p>If the app is being reset, it applies the default language (or a specific language for debug/nightly builds).
     * If the app is being restored, it reads the saved language from shared preferences and applies it.</p>
     *
     * @param languageCode   The custom language code to set the {@link Locale}
     * @param isResettingApp {code true} if the app is resetting to default settings, {@code false} if restoring from a backup
     */
    public static void applyAppLanguage(@NonNull String languageCode, boolean isResettingApp) {
        if (isResettingApp) {
            if (isDebugBuild() || isNightlyBuild()) {
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(DEBUG_LANGUAGE_CODE));
            } else {
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList());
            }
        } else {

            if (DEFAULT_SYSTEM_LANGUAGE_CODE.equals(languageCode)) {
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList());
            } else {
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(languageCode));
            }
        }
    }

    /**
     * Strips out any characters considered optional for matching purposes. These include spaces,
     * dashes, periods, apostrophes and accents.
     *
     * @param token a search term
     * @return the given {@code token} without any characters considered optional when matching
     */
    @NonNull
    public static String removeSpecialCharacters(@NonNull String token) {
        String normalized = Normalizer.normalize(token, Normalizer.Form.NFD);
        String withoutAccents = normalized.replaceAll("\\p{M}+", "");

        return withoutAccents.replaceAll("[ -.']", "");
    }

    /**
     * Returns a context that points to device-protected storage on Android 7+,
     * or the regular context on older versions.
     *
     * @param context the base context
     * @return a context suitable for accessing device-protected storage
     */
    public static Context getSafeStorageContext(@NonNull Context context) {
        return SdkUtils.isAtLeastAndroid7()
            ? context.createDeviceProtectedStorageContext()
            : context;
    }

    /**
     * Set the vibration duration if the device is equipped with a vibrator and if vibration is enabled in the settings.
     *
     * @param context             to define whether the device is equipped with a vibrator.
     * @param isVibrationsEnabled {@code true} if vibrations are enabled; {@code false} otherwise.
     * @param milliseconds        Hours to display (if any)
     */
    public static void setVibrationTime(@NonNull Context context, boolean isVibrationsEnabled, long milliseconds) {
        if (!isVibrationsEnabled) {
            return;
        }

        final Vibrator vibrator = context.getApplicationContext().getSystemService(Vibrator.class);

        if (vibrator == null) {
            return;
        }

        if (SdkUtils.isAtLeastAndroid8()) {
            VibrationEffect effect = VibrationEffect.createOneShot(milliseconds, VibrationEffect.DEFAULT_AMPLITUDE);

            if (SdkUtils.isAtLeastAndroid13()) {
                VibrationAttributes attributes = new VibrationAttributes.Builder()
                    .setUsage(VibrationAttributes.USAGE_ALARM)
                    .build();
                vibrator.vibrate(effect, attributes);
            } else {
                AudioAttributes audioAttributes = new AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .build();
                //noinspection deprecation
                vibrator.vibrate(effect, audioAttributes);
            }
        } else {
            AudioAttributes audioAttributes = new AudioAttributes.Builder()
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .setUsage(AudioAttributes.USAGE_ALARM)
                .build();
            //noinspection deprecation
            vibrator.vibrate(milliseconds, audioAttributes);
        }
    }

    /**
     * Helper method to ensure vibrations bypass Do Not Disturb rules.
     * Uses USAGE_ALARM to guarantee the vibration is felt even in silent modes.
     */
    public static void executeVibrations(@Nullable Vibrator vibrator, @NonNull long[] pattern, int repeatIndex) {
        if (vibrator == null) {
            return;
        }

        if (SdkUtils.isAtLeastAndroid8()) {
            VibrationEffect effect = VibrationEffect.createWaveform(pattern, repeatIndex);

            if (SdkUtils.isAtLeastAndroid13()) {
                VibrationAttributes attributes = new VibrationAttributes.Builder()
                    .setUsage(VibrationAttributes.USAGE_ALARM)
                    .build();
                vibrator.vibrate(effect, attributes);
            } else {
                AudioAttributes audioAttributes = new AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .build();
                //noinspection deprecation
                vibrator.vibrate(effect, audioAttributes);
            }
        } else {
            AudioAttributes audioAttributes = new AudioAttributes.Builder()
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .setUsage(AudioAttributes.USAGE_ALARM)
                .build();
            //noinspection deprecation
            vibrator.vibrate(pattern, repeatIndex, audioAttributes);
        }
    }

    /**
     * Returns the vibration pattern associated with the given pattern key.
     *
     * @param patternKey the key identifying the vibration pattern
     * @return a long array representing the vibration pattern durations in milliseconds;
     * if the pattern key is unknown, returns a default vibration pattern
     */
    @NonNull
    public static long[] getVibrationPatternForKey(@NonNull String patternKey) {
        return switch (patternKey) {
            case VIBRATION_PATTERN_SOFT -> new long[]{500, 200, 500};
            case VIBRATION_PATTERN_STRONG -> new long[]{500, 1000};
            case VIBRATION_PATTERN_HEARTBEAT -> new long[]{100, 100, 300, 100, 600};
            case VIBRATION_PATTERN_ESCALATING -> new long[]{500, 200, 300, 400, 500, 600, 700, 800, 900, 1000};
            case VIBRATION_PATTERN_TICK_TOCK -> new long[]{300, 150, 300, 150};
            default -> new long[]{500, 500};
        };
    }

    /**
     * Triggers haptic feedback if system or app settings allow it.
     *
     * @param view                The view from which the action is triggered.
     * @param isVibrationsEnabled {@code true} if vibrations are enabled; {@code false} otherwise.
     * @param feedbackConstant    The constant of type {@link android.view.HapticFeedbackConstants}.
     */
    public static void performHapticFeedback(@Nullable View view, boolean isVibrationsEnabled, int feedbackConstant) {
        if (view != null && isVibrationsEnabled) {
            view.performHapticFeedback(feedbackConstant);
        }
    }

    /**
     * Retrieves the country flag emoji for a given time zone ID.
     *
     * @param timeZoneId The IANA time zone identifier (e.g., "Europe/Paris", "Etc/GMT+12").
     * @return A string containing the country flag emoji, or a globe emoji ("🌐") as a fallback
     *         if the country cannot be determined.
     */
    @NonNull
    public static String getCountryFlag(@NonNull String timeZoneId) {
        String region = null;

        if ("Etc/GMT+12".equals(timeZoneId)) {
            // For Baker & Howland Islands
            region = "UM";
        } else if (SdkUtils.isAtLeastAndroid7()) {
            // Use ICU to retrieve the country code for all other cases
            region = android.icu.util.TimeZone.getRegion(timeZoneId);
        }

        if (region != null && region.length() == 2 && !region.equals("ZZ") && region.matches("^[A-Z]{2}$")) {
            int firstLetter = Character.codePointAt(region, 0) - 'A' + 0x1F1E6;
            int secondLetter = Character.codePointAt(region, 1) - 'A' + 0x1F1E6;
            return new String(Character.toChars(firstLetter)) + new String(Character.toChars(secondLetter));
        }

        // Fallback for generic time zones (UTC, GMT) or pre-Nougat
        return "🌐";
    }

    /**
     * Initializes a cache map holding the current values of the given preferences.
     * <p>
     * This cache is used to compare old and new values during preference changes,
     * preventing unnecessary actions if the value has not actually changed.</p>
     *
     * @param keys   List of preference keys to retrieve and cache.
     * @param getter Function that returns the value for a given key.
     * @return A map of preference keys to their current values.
     */
    @NonNull
    public static Map<String, Object> initCachedValues(@NonNull List<String> keys, @NonNull Function<String, Object> getter) {
        Map<String, Object> cached = new HashMap<>();
        for (String key : keys) {
            cached.put(key, getter.apply(key));
        }
        return cached;
    }

    /**
     * @return a dialog related to Google's announcement about app development.
     *
     * <p>Note: Clicking the "OK" button will no longer display this dialog box.</p>
     */
    @NonNull
    public static AlertDialog displayKeepAndroidOpenDialog(@NonNull Context context, boolean isCancelable, @Nullable Runnable onOkClicked) {

        Spanned message = HtmlCompat.fromHtml(context.getString(R.string.keep_android_open_message_italic)
                + context.getString(R.string.keep_android_open_message), HtmlCompat.FROM_HTML_MODE_LEGACY);

        AlertDialog dialog = CustomDialog.create(
            context,
            null,
            AppCompatResources.getDrawable(context, R.drawable.ic_about_article),
            context.getString(R.string.keep_android_open_title),
            message,
            null,
            context.getString(android.R.string.ok),
            (d, w) -> {
                if (onOkClicked != null) {
                    onOkClicked.run();
                }

                d.dismiss();
            },
            context.getString(R.string.keep_android_open_more_info_button),
            null,
            context.getString(R.string.keep_android_open_solution_button),
            null,
            alertDialog -> {
                Button moreInfoButton = alertDialog.getButton(AlertDialog.BUTTON_NEGATIVE);
                if (moreInfoButton != null) {
                    moreInfoButton.setOnClickListener(v -> context.startActivity(new Intent(Intent.ACTION_VIEW,
                        Uri.parse("https://keepandroidopen.org")))
                    );
                }

                Button solutionButton = alertDialog.getButton(AlertDialog.BUTTON_NEUTRAL);
                if (solutionButton != null) {
                    solutionButton.setOnClickListener(v -> context.startActivity(new Intent(Intent.ACTION_VIEW,
                        Uri.parse("https://github.com/woheller69/FreeDroidWarn?tab=readme-ov-file#solutions")))
                    );
                }
            },
            CustomDialog.SoftInputMode.NONE);

        dialog.setCancelable(isCancelable);

        return dialog;
    }

    /**
     * Builds the default label for a timer based on its duration.
     *
     * @param context the context to access resources.
     * @param millis  the timer duration in milliseconds.
     * @return the timer's default label.
     */
    @NonNull
    @SuppressWarnings("SizeReplaceableByIsEmpty")
    public static String buildDefaultTimerLabel(@NonNull Context context, long millis) {
        long seconds = (millis / DateUtils.SECOND_IN_MILLIS) % 60;
        long minutes = (millis / DateUtils.MINUTE_IN_MILLIS) % 60;
        long hours = millis / DateUtils.HOUR_IN_MILLIS;

        StringBuilder timeBuilder = new StringBuilder();

        if (hours > 0) {
            timeBuilder.append(hours).append(context.getString(R.string.hours_label));
        }

        if (minutes > 0) {
            if (timeBuilder.length() > 0) {
                timeBuilder.append(" ");
            }

            timeBuilder.append(minutes).append(context.getString(R.string.minutes_label));
        }

        if (seconds > 0) {
            if (timeBuilder.length() > 0) {
                timeBuilder.append(" ");
            }

            timeBuilder.append(seconds).append(context.getString(R.string.seconds_label));
        }

        if (timeBuilder.length() == 0) {
            timeBuilder.append("0").append(context.getString(R.string.seconds_label));
        }

        return context.getString(R.string.timer_label_default, timeBuilder.toString());
    }

    /**
     * Formats the auto-silence duration into a human-readable string.
     * Handles special cases like "Never" or "End of ringtone", and formats the rest into minutes and/or seconds.
     *
     * @param context  The context used to retrieve string resources.
     * @param duration The auto-silence duration in seconds, or a special constant (e.g., TIMEOUT_NEVER).
     * @return A formatted string representing the auto-silence duration.
     */
    @NonNull
    public static String formatAutoSilenceDurationText(@NonNull Context context, int duration) {
        if (duration == TIMEOUT_NEVER) {
            return context.getString(R.string.label_never);
        }
        if (duration == TIMEOUT_END_OF_RINGTONE) {
            return context.getString(R.string.auto_silence_end_of_ringtone);
        }

        int m = duration / 60;
        int s = duration % 60;
        String secondsString = s + " " + context.getString(R.string.seconds_label);

        if (m > 0 && s > 0) {
            String minutesString = context.getResources().getQuantityString(R.plurals.minutes_short, m, m);
            return String.format("%s %s", minutesString, secondsString);
        } else if (m > 0) {
            return context.getResources().getQuantityString(R.plurals.minutes_short, m, m);
        } else {
            return secondsString;
        }
    }

    /**
     * Formats the crescendo duration into a human-readable string.
     * Handles the "Off" state, and formats the rest into minutes and/or seconds.
     *
     * @param context  The context used to retrieve string resources.
     * @param duration The crescendo duration in seconds, or DEFAULT_VOLUME_CRESCENDO_DURATION for "Off".
     * @return A formatted string representing the crescendo duration.
     */
    @NonNull
    public static String formatCrescendoDurationText(@NonNull Context context, int duration) {
        if (duration == DEFAULT_VOLUME_CRESCENDO_DURATION) {
            return context.getString(R.string.label_off);
        }

        int m = duration / 60;
        int s = duration % 60;
        String secondsString = s + " " + context.getString(R.string.seconds_label);

        if (m > 0 && s > 0) {
            String minutesString = context.getResources().getQuantityString(R.plurals.minutes_short, m, m);
            return String.format("%s %s", minutesString, secondsString);
        } else if (m > 0) {
            return context.getResources().getQuantityString(R.plurals.minutes_short, m, m);
        } else {
            return secondsString;
        }
    }

    /**
     * Checks if the user is pressing inside the timer circle or the stopwatch circle.
     */
    public static final class CircleTouchListener implements View.OnTouchListener {
        @SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean onTouch(@NonNull View view, @NonNull MotionEvent event) {
            final int actionMasked = event.getActionMasked();
            if (actionMasked != MotionEvent.ACTION_DOWN) {
                return false;
            }
            final float rX = view.getWidth() / 2f;
            final float rY = (view.getHeight() - view.getPaddingBottom()) / 2f;
            final float r = Math.min(rX, rY);

            final float x = event.getX() - rX;
            final float y = event.getY() - rY;

            final boolean inCircle = Math.pow(x / r, 2.0) + Math.pow(y / r, 2.0) <= 1.0;

            // Consume the event if it is outside the circle
            return !inCircle;
        }
    }

}
