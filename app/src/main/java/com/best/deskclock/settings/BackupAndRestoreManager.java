/*
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.best.deskclock.settings;

import static android.media.AudioManager.STREAM_ALARM;
import static com.best.deskclock.data.CustomRingtoneDAO.NEXT_RINGTONE_ID;
import static com.best.deskclock.data.CustomRingtoneDAO.RINGTONE_IDS;
import static com.best.deskclock.data.CustomRingtoneDAO.RINGTONE_TITLE;
import static com.best.deskclock.data.CustomRingtoneDAO.RINGTONE_URI;
import static com.best.deskclock.data.SettingsDAO.KEY_SELECTED_ALARM_RINGTONE_URI;
import static com.best.deskclock.settings.PreferencesDefaultValues.DEFAULT_ALARM_BACKGROUND_IMAGE;
import static com.best.deskclock.settings.PreferencesDefaultValues.DEFAULT_ALARM_FEATURES_TO_DISPLAY;
import static com.best.deskclock.settings.PreferencesDefaultValues.DEFAULT_BLUR_INTENSITY;
import static com.best.deskclock.settings.PreferencesDefaultValues.DEFAULT_MATH_HARDNESS_LEVEL;
import static com.best.deskclock.settings.PreferencesDefaultValues.DEFAULT_TIMER_FEATURES_TO_DISPLAY;
import static com.best.deskclock.settings.PreferencesKeys.*;

import android.annotation.SuppressLint;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.media.AudioManager;
import android.media.RingtoneManager;
import android.net.Uri;
import android.provider.MediaStore;
import android.text.TextUtils;

import androidx.annotation.NonNull;

import com.best.deskclock.BuildConfig;
import com.best.deskclock.R;
import com.best.deskclock.alarms.AlarmStateManager;
import com.best.deskclock.data.SettingsDAO;
import com.best.deskclock.data.Timer;
import com.best.deskclock.data.Weekdays;
import com.best.deskclock.provider.Alarm;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.provider.ClockContract;
import com.best.deskclock.utils.AlarmUtils;
import com.best.deskclock.utils.CategoryUtils;
import com.best.deskclock.utils.LogUtils;
import com.best.deskclock.utils.RingtoneUtils;
import com.best.deskclock.utils.Utils;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

/**
 * This class lists all settings that can be backed up or restored.
 */
public class BackupAndRestoreManager {

    public static boolean isRestoringBackupOrIsResettingApp = false;
    public static boolean appNeedsRestart = false;

    /**
     * Read and export values in SharedPreferences to a file.
     */
    public static void settingsToJsonStream(@NonNull Context context, @NonNull SharedPreferences prefs, @NonNull Map<String, ?> settings,
                                            @NonNull OutputStream out) throws JSONException, IOException {

        Map<String, Boolean> booleans = new HashMap<>();
        Map<String, String> strings = new HashMap<>();
        Map<String, Integer> ints = new HashMap<>();
        Map<String, Long> longs = new HashMap<>();
        Set<String> visibleTabs = SettingsDAO.getVisibleTabs(prefs);
        Set<String> alarmFeatures = prefs.getStringSet(KEY_ALARM_FEATURES_TO_DISPLAY, DEFAULT_ALARM_FEATURES_TO_DISPLAY);
        Set<String> timerFeatures = prefs.getStringSet(KEY_TIMER_FEATURES_TO_DISPLAY, DEFAULT_TIMER_FEATURES_TO_DISPLAY);
        Set<String> timerIds = prefs.getStringSet(TIMER_IDS, Collections.emptySet());
        Set<String> timerCategoryIds = prefs.getStringSet(TIMER_CATEGORY_IDS, Collections.emptySet());

        for (Map.Entry<String, ?> entry : settings.entrySet()) {
            if (entry.getKey() != null) {
                String key = entry.getKey();
                // Exclude keys from custom ringtones and the selected alarm ringtone as this causes bugs when restoring.
                // Also, exclude keys related to images and fonts from the JSON backup. The physical files for these preferences are saved
                // directly within the ZIP archive.
                // Finally, exclude the essential permissions key, as it reflects the current system state and should not be saved,
                // restored, or reset like other preferences.
                if (key.equals(RINGTONE_IDS)
                    || key.equals(KEY_GENERAL_FONT)
                    || key.startsWith(RINGTONE_URI)
                    || key.equals(NEXT_RINGTONE_ID)
                    || key.startsWith(RINGTONE_TITLE)
                    || key.equals(KEY_SELECTED_ALARM_RINGTONE_URI)
                    || key.equals(KEY_ALARM_FONT)
                    || key.equals(KEY_ALARM_BACKGROUND_IMAGE)
                    || key.equals(KEY_TIMER_DURATION_FONT)
                    || key.equals(KEY_TIMER_BACKGROUND_IMAGE)
                    || key.equals(KEY_SW_FONT)
                    || key.equals(KEY_DIGITAL_CLOCK_FONT)
                    || key.equals(KEY_SCREENSAVER_DIGITAL_CLOCK_FONT)
                    || key.equals(KEY_SCREENSAVER_BACKGROUND_IMAGE)
                    || key.equals(KEY_ESSENTIAL_PERMISSIONS_GRANTED)) {
                    continue;
                }

                if (entry.getValue() instanceof Boolean) {
                    booleans.put(entry.getKey(), prefs.getBoolean(entry.getKey(), (Boolean) entry.getValue()));
                } else if (entry.getValue() instanceof String) {
                    // Exclude these keys if the URI does not match a system ringtone
                    if (isRingtoneKey(key)) {
                        String value = prefs.getString(key, (String) entry.getValue());
                        Uri uri = Uri.parse(value);
                        if (!RingtoneUtils.isSystemRingtone(uri)) {
                            continue;
                        }
                    }

                    strings.put(entry.getKey(), prefs.getString(entry.getKey(), (String) entry.getValue()));
                } else if (entry.getValue() instanceof Integer) {
                    int value = prefs.getInt(entry.getKey(), (Integer) entry.getValue());
                    // Always save the timers in the Reset state
                    if (key.startsWith(STATE)) {
                        value = Timer.State.RESET.getValue();
                    }

                    ints.put(entry.getKey(), value);
                } else if (entry.getValue() instanceof Long) {
                    longs.put(entry.getKey(), prefs.getLong(entry.getKey(), (Long) entry.getValue()));
                }
            }
        }

        JSONObject jsonObject = new JSONObject();

        // Header
        JSONObject header = new JSONObject();

        header.put("packageName", context.getPackageName());
        header.put("versionName", BuildConfig.VERSION_NAME);
        header.put("versionCode", BuildConfig.VERSION_CODE);

        SimpleDateFormat jsonDateFormat = new SimpleDateFormat("yyyy_MM_dd_HH-mm-ss", Locale.US);
        header.put("backupDate", jsonDateFormat.format(new Date()));

        jsonObject.put("Header", header);

        // Convert the Map of booleans to a JSONObject
        jsonObject.put("Boolean settings", convertMapToJsonObject(booleans));

        // Convert the Map of strings to a JSONObject
        jsonObject.put("String settings", convertMapToJsonObject(strings));

        // Convert the Map of integers to a JSONObject
        jsonObject.put("Integer settings", convertMapToJsonObject(ints));

        // Convert the Map of longs to a JSONObject
        jsonObject.put("Long settings", convertMapToJsonObject(longs));

        // Convert the Map of visible tabs to a JSONArray
        jsonObject.put("Visible tabs", new JSONArray(visibleTabs));

        // Convert the Map of alarm features to display in the editing panel to a JSONArray
        jsonObject.put("Alarm features", new JSONArray(alarmFeatures));

        // Convert the Map of timer features to display in the editing panel to a JSONArray
        jsonObject.put("Timer features", new JSONArray(timerFeatures));

        // Convert the Map of timers IDs to a JSONArray
        jsonObject.put("Timers IDs", new JSONArray(timerIds));

        // Convert the Map of timers category IDs to a JSONArray
        jsonObject.put("Timers category IDs", new JSONArray(timerCategoryIds));

        // Convert the alarms to a JSONArray
        JSONArray alarmsArray = new JSONArray();
        JSONArray alarmsWithDateArray = new JSONArray();
        JSONArray categoriesArray = new JSONArray();
        LinkedHashMap<Long, String> categories = Alarm.getCategories(context.getContentResolver());

        for (Map.Entry<Long, String> entry : categories.entrySet()) {
            JSONObject categoryObject = new JSONObject();
            categoryObject.put("id", entry.getKey());
            categoryObject.put("name", entry.getValue());
            categoriesArray.put(categoryObject);
        }

        jsonObject.put("Alarm categories", categoriesArray);

        List<Alarm> alarms = Alarm.getAlarms(context.getContentResolver(), null);
        for (Alarm alarm : alarms) {
            JSONObject alarmObject = new JSONObject();

            alarmObject.put("id", alarm.id);
            alarmObject.put("enabled", alarm.enabled);
            alarmObject.put("hour", alarm.hour);
            alarmObject.put("minutes", alarm.minutes);
            alarmObject.put("vibrate", alarm.vibrate);
            alarmObject.put("vibrationPattern", alarm.vibrationPattern);
            alarmObject.put("flash", alarm.flash);
            alarmObject.put("daysOfWeek", alarm.daysOfWeek.getBits());
            alarmObject.put("label", alarm.label);
            alarmObject.put("syncByLabel", alarm.syncByLabel);
            alarmObject.put("alert", alarm.alert);
            alarmObject.put("deleteAfterUse", alarm.deleteAfterUse);
            alarmObject.put("autoSilenceDuration", alarm.autoSilenceDuration);
            alarmObject.put("snoozeDuration", alarm.snoozeDuration);
            alarmObject.put("missedAlarmRepeatLimit", alarm.missedAlarmRepeatLimit);
            alarmObject.put("crescendoDuration", alarm.crescendoDuration);
            alarmObject.put("alarmVolume", alarm.alarmVolume);
            alarmObject.put("manualSortOrder", alarm.manualSortOrder);
            alarmObject.put("pauseStartDate", alarm.pauseStartDate);
            alarmObject.put("pauseEndDate", alarm.pauseEndDate);
            alarmObject.put("backgroundImage", alarm.backgroundImage);
            alarmObject.put("blurIntensity", alarm.blurIntensity);
            alarmObject.put("mathHardnessLevel", alarm.mathHardnessLevel);
            alarmObject.put("lock", alarm.lock);
            alarmObject.put("timeZone", alarm.timeZone);
            alarmObject.put("taskName", alarm.taskName);
            alarmObject.put("taskUrl", alarm.taskUrl);
            alarmObject.put("disableDND", alarm.disableDND);
            alarmObject.put("skipMissedAlarmNotification", alarm.skipMissedAlarmNotification);

            JSONArray categoryIdsArray = new JSONArray();
            if (alarm.categoryIds != null) {
                for (long id : alarm.categoryIds) {
                    categoryIdsArray.put(id);
                }
            } else {
                categoryIdsArray.put(CategoryUtils.DEFAULT_CATEGORY_ID);
            }
            alarmObject.put("categoryIds", categoryIdsArray);

            if (alarm.daysOfWeek.isRepeating() || !alarm.isSpecifiedDate()) {
                alarmsArray.put(alarmObject);
            } else {
                alarmObject.put("year", alarm.year);
                alarmObject.put("month", alarm.month);
                alarmObject.put("day", alarm.day);

                alarmsWithDateArray.put(alarmObject);
            }
        }

        jsonObject.put("Alarms", alarmsArray);

        jsonObject.put("Alarms with specified date", alarmsWithDateArray);

        out.write(jsonObject.toString(4).getBytes(StandardCharsets.UTF_8));

        out.flush();
    }

    /**
     * Helper method to convert a Map to JSONObject.
     */
    @NonNull
    private static JSONObject convertMapToJsonObject(@NonNull Map<String, ?> map) throws JSONException {
        JSONObject jsonObject = new JSONObject();
        for (Map.Entry<String, ?> entry : map.entrySet()) {
            Object value = entry.getValue();
            if (value instanceof Boolean) {
                jsonObject.put(entry.getKey(), value);
            } else if (value instanceof String) {
                jsonObject.put(entry.getKey(), value);
            } else if (value instanceof Integer) {
                jsonObject.put(entry.getKey(), value);
            } else if (value instanceof Long) {
                jsonObject.put(entry.getKey(), value);
            } else if (value instanceof Set<?> set) {
                if (!set.isEmpty() && set.iterator().next() instanceof String) {
                    jsonObject.put(entry.getKey(), new JSONArray(set));
                } else {
                    LogUtils.w("Expected Set<String>, but got: " + set.getClass().getName());
                }
            }
        }
        return jsonObject;
    }

    /**
     * Read and apply values to restore in SharedPreferences.
     */
    @SuppressLint("ApplySharedPref")
    public static void readJson(@NonNull Context context, @NonNull SharedPreferences prefs, @NonNull InputStream inputStream)
        throws IOException, JSONException {

        SharedPreferences.Editor editor = prefs.edit();

        // Exclude keys corresponding to custom ringtones and the selected alarm ringtone, as this causes bugs for alarms.
        // Next, exclude keys related to images and fonts because they are not stored in the JSON. They will be updated dynamically later
        // if the corresponding files are found in the ZIP archive.
        // Finally, exclude the essential permissions key, as it reflects the current system state and should not be saved, restored,
        // or reset like other preferences.
        for (Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
            String key = entry.getKey();

            if (!key.equals(KEY_GENERAL_FONT)
                && !key.startsWith(RINGTONE_URI)
                && !key.equals(RINGTONE_IDS)
                && !key.equals(NEXT_RINGTONE_ID)
                && !key.startsWith(RINGTONE_TITLE)
                && !key.equals(KEY_SELECTED_ALARM_RINGTONE_URI)
                && !key.equals(KEY_ALARM_FONT)
                && !key.equals(KEY_ALARM_BACKGROUND_IMAGE)
                && !key.equals(KEY_TIMER_DURATION_FONT)
                && !key.equals(KEY_TIMER_BACKGROUND_IMAGE)
                && !key.equals(KEY_SW_FONT)
                && !key.equals(KEY_DIGITAL_CLOCK_FONT)
                && !key.equals(KEY_SCREENSAVER_DIGITAL_CLOCK_FONT)
                && !key.equals(KEY_SCREENSAVER_BACKGROUND_IMAGE)
                && !key.equals(KEY_ESSENTIAL_PERMISSIONS_GRANTED)
            ) {
                editor.remove(key);
            }
        }

        BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, StandardCharsets.UTF_8));
        StringBuilder jsonBuilder = new StringBuilder();
        String line;

        while ((line = reader.readLine()) != null) {
            jsonBuilder.append(line);
        }

        JSONObject jsonObject = new JSONObject(jsonBuilder.toString());

        JSONObject booleans = jsonObject.getJSONObject("Boolean settings");
        for (Iterator<String> it = booleans.keys(); it.hasNext(); ) {
            String key = it.next();
            boolean value = booleans.getBoolean(key);
            editor.putBoolean(key, value);
        }

        JSONObject strings = jsonObject.getJSONObject("String settings");
        for (Iterator<String> it = strings.keys(); it.hasNext(); ) {
            String key = it.next();
            String value = strings.getString(key);

            if (isRingtoneKey(key)) {
                if (!isRingtoneAvailable(context, value)) {
                    if (KEY_TIMER_RINGTONE.equals(key) || key.startsWith(TIMER_RINGTONE)) {
                        editor.putString(key, RingtoneUtils.getResourceUri(context, R.raw.timer_expire).toString());
                    } else if (KEY_DEFAULT_ALARM_RINGTONE.equals(key)) {
                        editor.putString(key, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM).toString());
                    }
                } else {
                    editor.putString(key, value);
                }
            } else {
                editor.putString(key, value);
            }
        }

        JSONObject integers = jsonObject.getJSONObject("Integer settings");
        for (Iterator<String> it = integers.keys(); it.hasNext(); ) {
            String key = it.next();
            int value = integers.getInt(key);
            editor.putInt(key, value);
        }

        JSONObject longs = jsonObject.getJSONObject("Long settings");
        for (Iterator<String> it = longs.keys(); it.hasNext(); ) {
            String key = it.next();
            long value = longs.getLong(key);
            editor.putLong(key, value);
        }

        if (jsonObject.has("Visible tabs")) {
            JSONArray visibleTabsArray = jsonObject.getJSONArray("Visible tabs");
            Set<String> visibleTabs = new HashSet<>();
            for (int i = 0; i < visibleTabsArray.length(); i++) {
                visibleTabs.add(visibleTabsArray.getString(i));
            }
            editor.putStringSet(KEY_VISIBLE_TABS, visibleTabs);
        }

        if (jsonObject.has("Alarm features")) {
            JSONArray alarmFeaturesArray = jsonObject.getJSONArray("Alarm features");
            Set<String> alarmFeatures = new HashSet<>();
            for (int i = 0; i < alarmFeaturesArray.length(); i++) {
                alarmFeatures.add(alarmFeaturesArray.getString(i));
            }
            editor.putStringSet(KEY_ALARM_FEATURES_TO_DISPLAY, alarmFeatures);
        }

        if (jsonObject.has("Timer features")) {
            JSONArray timerFeaturesArray = jsonObject.getJSONArray("Timer features");
            Set<String> timerFeatures = new HashSet<>();
            for (int i = 0; i < timerFeaturesArray.length(); i++) {
                timerFeatures.add(timerFeaturesArray.getString(i));
            }
            editor.putStringSet(KEY_TIMER_FEATURES_TO_DISPLAY, timerFeatures);
        }

        if (jsonObject.has("Timers IDs")) {
            JSONArray timerIdsArray = jsonObject.getJSONArray("Timers IDs");
            Set<String> timerIds = new HashSet<>();
            for (int i = 0; i < timerIdsArray.length(); i++) {
                timerIds.add(timerIdsArray.getString(i));
            }
            editor.putStringSet(TIMER_IDS, timerIds);
        }

        if (jsonObject.has("Timers category IDs")) {
            JSONArray timerCategoryIdsArray = jsonObject.getJSONArray("Timers category IDs");
            Set<String> timerCategoryIds = new HashSet<>();
            long maxCategoryId = CategoryUtils.DEFAULT_CATEGORY_ID;

            for (int i = 0; i < timerCategoryIdsArray.length(); i++) {
                String idStr = timerCategoryIdsArray.getString(i);
                timerCategoryIds.add(idStr);
                try {
                    long id = Long.parseLong(idStr);
                    if (id > maxCategoryId) {
                        maxCategoryId = id;
                    }
                } catch (NumberFormatException ignored) {}
            }

            if (timerCategoryIds.isEmpty()) {
                editor.remove(TIMER_CATEGORY_IDS);
            } else {
                editor.putStringSet(TIMER_CATEGORY_IDS, timerCategoryIds);

                // Ensure the auto-increment counter never collides with an imported ID
                long currentNextId = longs.optLong(NEXT_TIMER_CATEGORY_ID, 1L);
                if (currentNextId <= maxCategoryId) {
                    editor.putLong(NEXT_TIMER_CATEGORY_ID, maxCategoryId + 1L);
                }
            }
        } else {
            editor.remove(TIMER_CATEGORY_IDS);
        }

        final ContentResolver contentResolver = context.getContentResolver();
        // Clear the alarm list before restoring to avoid adding duplicates
        final List<Alarm> alarms = Alarm.getAlarms(contentResolver, null);
        for (Alarm alarm : alarms) {
            AlarmStateManager.deleteAllInstances(context, prefs, alarm.id);
            Alarm.deleteAlarm(contentResolver, alarm.id);
        }

        // Delete all custom categories, preserving the default category.
        LinkedHashMap<Long, String> existingCategories = Alarm.getCategories(contentResolver);
        for (long categoryId : existingCategories.keySet()) {
            if (categoryId != CategoryUtils.DEFAULT_CATEGORY_ID) {
                Alarm.deleteCategory(contentResolver, categoryId);
            }
        }

        // Map original category IDs to newly created category IDs.
        // Custom category IDs may change during restoration because the database
        // automatically assigns new IDs when categories are inserted.
        Map<Long, Long> categoryIdMapping = new HashMap<>();
        categoryIdMapping.put(CategoryUtils.DEFAULT_CATEGORY_ID, CategoryUtils.DEFAULT_CATEGORY_ID);

        // Retrieve the default category ID saved in the backup.
        // It must be remapped because its original ID may change when the category is recreated in the database.
        String defaultCategoryId = strings.optString(KEY_DEFAULT_ALARM_CATEGORY, String.valueOf(CategoryUtils.DEFAULT_CATEGORY_ID));
        long previousDefaultCategoryId = Long.parseLong(defaultCategoryId);

        if (jsonObject.has("Alarm categories")) {
            JSONArray categoriesArray = jsonObject.getJSONArray("Alarm categories");

            for (int i = 0; i < categoriesArray.length(); i++) {
                JSONObject catObj = categoriesArray.getJSONObject(i);

                long oldId = catObj.optLong("id", -1);
                String name = catObj.optString("name", "");

                if (oldId == -1
                    || oldId == CategoryUtils.DEFAULT_CATEGORY_ID
                    || TextUtils.isEmpty(name)) {
                    continue;
                }

                ContentValues values = new ContentValues();
                values.put(ClockContract.CategoryColumns.NAME, name);

                Uri newUri = contentResolver.insert(ClockContract.CategoryColumns.CONTENT_URI, values);

                if (newUri != null) {
                    long newId = ContentUris.parseId(newUri);
                    categoryIdMapping.put(oldId, newId);
                }
            }
        }

        // Restore the default category selection using its new database ID.
        // Otherwise, AlarmFragment could reference a non-existent category ID,
        // resulting in no selected category tab and an empty alarm list.
        Long restoredDefaultCategoryId = categoryIdMapping.get(previousDefaultCategoryId);

        editor.putString(KEY_DEFAULT_ALARM_CATEGORY, String.valueOf(restoredDefaultCategoryId != null
            ? restoredDefaultCategoryId
            : CategoryUtils.DEFAULT_CATEGORY_ID)
        );

        editor.commit();

        if (jsonObject.has("Alarms")) {
            JSONArray alarmsArray = jsonObject.getJSONArray("Alarms");
            for (int i = 0; i < alarmsArray.length(); i++) {
                JSONObject alarmObject = alarmsArray.getJSONObject(i);
                restoreAlarm(context, prefs, contentResolver, alarmObject, false, categoryIdMapping);
            }
        }

        if (jsonObject.has("Alarms with specified date")) {
            JSONArray alarmsWithDateArray = jsonObject.getJSONArray("Alarms with specified date");
            for (int i = 0; i < alarmsWithDateArray.length(); i++) {
                JSONObject alarmObject = alarmsWithDateArray.getJSONObject(i);
                restoreAlarm(context, prefs, contentResolver, alarmObject, true, categoryIdMapping);
            }
        }

        // Migrate all system ringtones currently used by alarms to the device's protected storage
        RingtoneUtils.migrateSystemRingtonesToLocal(context);

        AlarmStateManager.updateNextAlarm(context);
    }

    /**
     * Restore alarm data.
     * If the alarm is enabled, a future instance will be scheduled.
     */
    private static void restoreAlarm(@NonNull Context context, @NonNull SharedPreferences prefs, @NonNull ContentResolver contentResolver,
                                     @NonNull JSONObject alarmObject, boolean hasSpecifiedDate,
                                     @NonNull Map<Long, Long> categoryIdMapping) throws JSONException {

        AudioManager audioManager = context.getApplicationContext().getSystemService(AudioManager.class);

        long id = alarmObject.optLong("id", Utils.currentTimeMillis());
        boolean enabled = alarmObject.optBoolean("enabled", true);
        int hour = alarmObject.optInt("hour", 8);
        int minutes = alarmObject.optInt("minutes", 30);
        boolean vibrate = alarmObject.optBoolean("vibrate", SettingsDAO.areAlarmVibrationsEnabledByDefault(prefs));
        String vibrationPattern = alarmObject.optString("vibrationPattern", SettingsDAO.getVibrationPattern(prefs));
        boolean flash = alarmObject.optBoolean("flash", SettingsDAO.shouldTurnOnBackFlashForTriggeredAlarm(prefs));
        int daysOfWeek = alarmObject.optInt("daysOfWeek", 0);
        String label = alarmObject.optString("label", "");
        boolean syncAlarmByLabel = alarmObject.optBoolean("syncByLabel", false);
        String alert = alarmObject.optString("alert", RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM).toString());
        boolean deleteAfterUse = alarmObject.optBoolean("deleteAfterUse", SettingsDAO.isOccasionalAlarmDeletedByDefault(prefs));
        int autoSilenceDuration = alarmObject.optInt("autoSilenceDuration", SettingsDAO.getAlarmTimeout(prefs));
        int snoozeDuration = alarmObject.optInt("snoozeDuration", SettingsDAO.getSnoozeLength(prefs));
        int missedAlarmRepeatLimit = alarmObject.optInt("missedAlarmRepeatLimit", SettingsDAO.getMissedAlarmRepeatLimit(prefs));
        int crescendoDuration = alarmObject.optInt("crescendoDuration", SettingsDAO.getAlarmVolumeCrescendoDuration(prefs));
        int alarmVolume = alarmObject.optInt("alarmVolume", audioManager.getStreamVolume(STREAM_ALARM));
        int manualSortOrder = alarmObject.optInt("manualSortOrder", 0);
        long pauseStartDate = alarmObject.optLong("pauseStartDate", 0);
        long pauseEndDate = alarmObject.optLong("pauseEndDate", 0);
        String oldBackgroundImage = alarmObject.optString("backgroundImage", DEFAULT_ALARM_BACKGROUND_IMAGE);
        String newBackgroundImage = DEFAULT_ALARM_BACKGROUND_IMAGE;
        int blurIntensity = alarmObject.optInt("blurIntensity", DEFAULT_BLUR_INTENSITY);
        String mathHardnessLevel = alarmObject.optString("mathHardnessLevel", DEFAULT_MATH_HARDNESS_LEVEL);
        boolean lock = alarmObject.optBoolean("lock", false);
        String timeZone = alarmObject.optString("timeZone", "");
        long[] categoryIds = new long[]{CategoryUtils.DEFAULT_CATEGORY_ID};
        JSONArray catIdsArray = alarmObject.optJSONArray("categoryIds");
        String taskName = alarmObject.optString("taskName", "");
        String taskUrl = alarmObject.optString("taskUrl", "");
        boolean disableDND = alarmObject.optBoolean("disableDND", false);
        boolean skipMissedAlarmNotification = alarmObject.optBoolean("skipMissedAlarmNotification", false);

        TimeZone tz = TextUtils.isEmpty(timeZone) ? TimeZone.getDefault() : TimeZone.getTimeZone(timeZone);

        if (catIdsArray != null && catIdsArray.length() > 0) {
            List<Long> mappedIds = new ArrayList<>();

            for (int i = 0; i < catIdsArray.length(); i++) {
                long oldId = catIdsArray.optLong(i, CategoryUtils.DEFAULT_CATEGORY_ID);

                if (categoryIdMapping.containsKey(oldId)) {
                    mappedIds.add(categoryIdMapping.get(oldId));
                } else {
                    mappedIds.add(CategoryUtils.DEFAULT_CATEGORY_ID);
                }
            }

            if (!mappedIds.isEmpty()) {
                categoryIds = new long[mappedIds.size()];
                for (int i = 0; i < mappedIds.size(); i++) {
                    categoryIds[i] = mappedIds.get(i);
                }
            }
        }

        if (!TextUtils.isEmpty(oldBackgroundImage)) {
            String fileName = new File(oldBackgroundImage).getName();
            final Context safeContext = Utils.getSafeStorageContext(context);
            newBackgroundImage = new File(safeContext.getFilesDir(), fileName).getAbsolutePath();
        }

        // If the pause is in the past during a restore, remove it.
        if (pauseEndDate > 0 && AlarmUtils.isPauseExpired(pauseEndDate, tz)) {
            pauseStartDate = 0;
            pauseEndDate = 0;
        }

        String alarmRingtone;
        if (RingtoneUtils.isRandomRingtone(Uri.parse(alert))) {
            alarmRingtone = RingtoneUtils.RANDOM_RINGTONE.toString();
        } else if (RingtoneUtils.isRandomCustomRingtone(Uri.parse(alert))) {
            alarmRingtone = RingtoneUtils.RANDOM_CUSTOM_RINGTONE.toString();
        } else if (RingtoneUtils.isSystemRingtone(Uri.parse(alert)) && isRingtoneAvailable(context, alert)) {
            alarmRingtone = alert;
        } else {
            alarmRingtone = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM).toString();
        }

        Alarm restoredAlarm;

        int year;
        int month;
        int day;

        if (hasSpecifiedDate) {
            year = alarmObject.getInt("year");
            month = alarmObject.getInt("month");
            day = alarmObject.getInt("day");
        } else {
            Calendar calendar = Calendar.getInstance(tz);
            year = calendar.get(Calendar.YEAR);
            month = calendar.get(Calendar.MONTH);
            day = calendar.get(Calendar.DAY_OF_MONTH);
        }

        restoredAlarm = new Alarm(id, enabled, year, month, day, hour, minutes, vibrate, vibrationPattern, flash,
            Weekdays.fromBits(daysOfWeek), label, syncAlarmByLabel, alarmRingtone, deleteAfterUse, autoSilenceDuration, snoozeDuration,
            missedAlarmRepeatLimit, crescendoDuration, alarmVolume, manualSortOrder, pauseStartDate, pauseEndDate, newBackgroundImage,
            blurIntensity, mathHardnessLevel, lock, timeZone, categoryIds, taskName, taskUrl, disableDND, skipMissedAlarmNotification);

        restoredAlarm.addAlarm(contentResolver);

        if (restoredAlarm.enabled) {
            AlarmInstance alarmInstance = restoredAlarm.createInstanceAfter(Calendar.getInstance(restoredAlarm.getTimeZone()));
            alarmInstance.addInstance(contentResolver);
            AlarmStateManager.registerInstance(context, prefs, alarmInstance, false);
            LogUtils.i("BackupAndRestoreManager scheduled alarm instance: %s", alarmInstance);
        }
    }

    /**
     * @return {@code true} if a key matches a ringtone key. {@code false} otherwise.
     */
    private static boolean isRingtoneKey(@NonNull String key) {
        return KEY_TIMER_RINGTONE.equals(key) || key.startsWith(TIMER_RINGTONE) || KEY_DEFAULT_ALARM_RINGTONE.equals(key);
    }

    /**
     * @return {@code true} if a ringtone is available in the device. {@code false} otherwise.
     * Useful when restoring between different devices.
     */
    private static boolean isRingtoneAvailable(@NonNull Context context, @NonNull String ringtoneUriString) {
        Uri ringtoneUri = Uri.parse(ringtoneUriString);

        // Check if the URI is of type "content" or "file"
        if ("content".equals(ringtoneUri.getScheme()) || "file".equals(ringtoneUri.getScheme())) {
            try {
                if ("content".equals(ringtoneUri.getScheme())) {
                    // For URI content:// (managed by ContentResolver)
                    try (Cursor cursor = context.getContentResolver().query(ringtoneUri, null, null, null, null)) {
                        if (cursor != null && cursor.moveToFirst()) {
                            int columnIndex = cursor.getColumnIndex(MediaStore.Audio.Media.DATA);

                            if (columnIndex != -1) {
                                String filePath = cursor.getString(columnIndex);
                                File file = new File(filePath);
                                return file.exists();
                            }
                        }
                    }
                } else if ("file".equals(ringtoneUri.getScheme())) {
                    // For URI file:// (local files on the system)
                    String path = ringtoneUri.getPath();
                    if (path != null) {
                        File file = new File(path);
                        return file.exists();
                    }
                }
            } catch (Exception e) {
                LogUtils.e("Error checking ringtone availability", e);
            }
        }

        return false;
    }

}
