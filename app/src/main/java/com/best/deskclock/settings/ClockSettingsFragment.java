// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.settings;

import static android.app.Activity.RESULT_OK;
import static com.best.deskclock.settings.PreferencesKeys.*;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.HapticFeedbackConstantsCompat;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.LifecycleOwner;
import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.SwitchPreferenceCompat;

import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.base.BaseSettingsScreenFragment;
import com.best.deskclock.data.SettingsDAO;
import com.best.deskclock.dialogfragment.TimeZoneDialogFragment;
import com.best.deskclock.settings.custompreference.CustomSliderPreference;
import com.best.deskclock.settings.custompreference.TimeZonePreference;
import com.best.deskclock.uicomponents.toast.CustomToast;
import com.best.deskclock.utils.FileUtils;
import com.best.deskclock.utils.Utils;
import com.best.deskclock.utils.WidgetUtils;
import com.best.deskclock.widgets.DigitalAppWidgetProvider;

import java.util.TimeZone;

public class ClockSettingsFragment extends BaseSettingsScreenFragment
    implements Preference.OnPreferenceChangeListener, Preference.OnPreferenceClickListener {

    String[] mClockStyleValues;
    String mAnalogClock;
    String mMaterialAnalogClock;
    String mDigitalClock;

    ListPreference mClockStylePref;
    ListPreference mClockDialPref;
    ListPreference mClockDialMaterialPref;
    SwitchPreferenceCompat mDisplayClockSecondsPref;
    Preference mDigitalClockFontPref;
    ListPreference mClockSecondHandPref;
    SwitchPreferenceCompat mDisplayNextAlarmPref;
    SwitchPreferenceCompat mDisplayTextUppercasePref;
    CustomSliderPreference mDateAndNextAlarmSizePref;
    ListPreference mSortCitiesPref;
    SwitchPreferenceCompat mEnableCityFlagPref;
    SwitchPreferenceCompat mEnableCityNotePref;
    SwitchPreferenceCompat mAutoHomeClockPref;
    TimeZonePreference mHomeTimeZonePref;
    Preference mDateTimePref;

    private final ActivityResultLauncher<Intent> fontPickerLauncher =
        registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
            if (isAdded() && mIsSearchMode) {
                blockSearchResetForAWhile();
            }

            if (result.getResultCode() != RESULT_OK) {
                return;
            }

            Intent intent = result.getData();
            final Uri sourceUri = intent == null ? null : intent.getData();
            if (sourceUri == null) {
                return;
            }

            final Context appContext = requireContext().getApplicationContext();
            final SharedPreferences prefs = getPrefs();
            final int style = getAccentStyle();
            final Typeface font = getGeneralTypeface();
            final String languageCode = getLanguageCode();

            // Take persistent permission
            appContext.getContentResolver().takePersistableUriPermission(sourceUri, Intent.FLAG_GRANT_READ_URI_PERMISSION);

            String safeTitle = FileUtils.toSafeFileName(FILE_DIGITAL_CLOCK_FONT);
            String oldFontPath = prefs.getString(KEY_DIGITAL_CLOCK_FONT, null);

            AppExecutors.getBackgroundPool().execute(() -> {
                // Delete the old font if it exists
                FileUtils.clearFile(oldFontPath);

                // Copy the new font to the device's protected storage
                Uri copiedUri = FileUtils.copyFileToDeviceProtectedStorage(appContext, sourceUri, safeTitle);

                // Save the new path
                if (copiedUri != null) {
                    prefs.edit().putString(KEY_DIGITAL_CLOCK_FONT, copiedUri.getPath()).apply();
                }

                AppExecutors.getMainThread().post(() -> {
                    if (copiedUri != null) {
                        CustomToast.show(appContext, style, font, languageCode, R.string.custom_font_toast_message_selected);
                    } else {
                        CustomToast.show(appContext, style, font, languageCode, R.string.font_message_error);
                    }

                    if (!isAdded() || mDigitalClockFontPref == null) {
                        return;
                    }

                    if (copiedUri != null) {
                        mDigitalClockFontPref.setTitle(getString(R.string.custom_font_title_variant));
                    } else {
                        mDigitalClockFontPref.setTitle(getString(R.string.custom_font_title));
                    }
                });
            });
        });

    private int mSelectedCitiesCount;

    @Override
    protected String getFragmentTitle() {
        return getString(R.string.clock_settings);
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        addPreferencesFromResource(R.xml.settings_clock);

        mClockStylePref = findPreference(KEY_CLOCK_STYLE);
        mClockDialPref = findPreference(KEY_CLOCK_DIAL);
        mClockDialMaterialPref = findPreference(KEY_CLOCK_DIAL_MATERIAL);
        mDisplayClockSecondsPref = findPreference(KEY_DISPLAY_CLOCK_SECONDS);
        mClockSecondHandPref = findPreference(KEY_CLOCK_SECOND_HAND);
        mDisplayNextAlarmPref = findPreference(KEY_DISPLAY_NEXT_ALARM);
        mDigitalClockFontPref = findPreference(KEY_DIGITAL_CLOCK_FONT);
        mDisplayTextUppercasePref = findPreference(KEY_DISPLAY_TEXT_UPPERCASE);
        mDateAndNextAlarmSizePref = findPreference(KEY_DATE_AND_NEXT_ALARM_SIZE);
        mSortCitiesPref = findPreference(KEY_SORT_CITIES);
        mEnableCityFlagPref = findPreference(KEY_ENABLE_CITY_FLAG);
        mEnableCityNotePref = findPreference(KEY_ENABLE_CITY_NOTE);
        mAutoHomeClockPref = findPreference(KEY_AUTO_HOME_CLOCK);
        mHomeTimeZonePref = findPreference(KEY_HOME_TIME_ZONE);
        mDateTimePref = findPreference(KEY_DATE_TIME);

        mClockStyleValues = getResources().getStringArray(R.array.clock_style_values);
        mAnalogClock = mClockStyleValues[0];
        mMaterialAnalogClock = mClockStyleValues[1];
        mDigitalClock = mClockStyleValues[2];

        setupPreferences();

        onRefreshPreferencesState();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        setupFragmentResultListeners();
    }

    @Override
    public void onResume() {
        super.onResume();

        restoreCustomFileDialogIfNeeded(KEY_DIGITAL_CLOCK_FONT, mDigitalClockFontPref, fontPickerLauncher, null);
    }

    @Override
    public boolean onPreferenceChange(@NonNull Preference pref, @NonNull Object newValue) {
        switch (pref.getKey()) {
            case KEY_CLOCK_STYLE -> {
                final int clockIndex = mClockStylePref.findIndexOfValue((String) newValue);
                mClockStylePref.setSummary(mClockStylePref.getEntries()[clockIndex]);
            }

            case KEY_CLOCK_DIAL, KEY_CLOCK_DIAL_MATERIAL, KEY_CLOCK_SECOND_HAND, KEY_HOME_TIME_ZONE,
                 KEY_SORT_CITIES -> {
                final ListPreference preference = (ListPreference) pref;
                final int index = preference.findIndexOfValue((String) newValue);
                preference.setSummary(preference.getEntries()[index]);
            }

            case KEY_DISPLAY_CLOCK_SECONDS, KEY_DISPLAY_TEXT_UPPERCASE ->
                Utils.performHapticFeedback(getView(), isVibrationsEnabled(), HapticFeedbackConstantsCompat.VIRTUAL_KEY);

            case KEY_DISPLAY_NEXT_ALARM -> {
                Utils.performHapticFeedback(getView(), isVibrationsEnabled(), HapticFeedbackConstantsCompat.VIRTUAL_KEY);

                boolean isNextAlarmDisplayed = (boolean) newValue;
                mDisplayTextUppercasePref.setTitle(getString(isNextAlarmDisplayed
                    ? R.string.display_date_and_next_alarm_uppercase_title
                    : R.string.display_date_uppercase_title)
                );

                mDateAndNextAlarmSizePref.setTitle(getString(isNextAlarmDisplayed
                    ? R.string.date_and_next_alarm_size_title
                    : R.string.date_size_title)
                );
            }

            case KEY_AUTO_HOME_CLOCK -> {
                Utils.performHapticFeedback(getView(), isVibrationsEnabled(), HapticFeedbackConstantsCompat.VIRTUAL_KEY);
                mHomeTimeZonePref.setEnabled((boolean) newValue);
            }

            case KEY_ENABLE_CITY_FLAG -> {
                Utils.performHapticFeedback(getView(), isVibrationsEnabled(), HapticFeedbackConstantsCompat.VIRTUAL_KEY);

                mHomeTimeZonePref.refreshSummary();
            }

            case KEY_ENABLE_CITY_NOTE -> {
                Utils.performHapticFeedback(getView(), isVibrationsEnabled(), HapticFeedbackConstantsCompat.VIRTUAL_KEY);

                WidgetUtils.scheduleWidgetUpdate(requireContext(), DigitalAppWidgetProvider.class);
            }
        }

        blockSearchResetForAWhile();

        if (getView() != null) {
            getView().post(() -> {
                if (isAdded()) {
                    invalidatePreferencesVisibility();
                }
            });
        }

        return true;
    }

    @Override
    public boolean onPreferenceClick(@NonNull Preference pref) {
        switch (pref.getKey()) {
            case KEY_DATE_TIME -> {
                final Intent dialogIntent = new Intent(Settings.ACTION_DATE_SETTINGS);
                dialogIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(dialogIntent);
            }

            case KEY_DIGITAL_CLOCK_FONT -> selectCustomFile(
                mDigitalClockFontPref, fontPickerLauncher, SettingsDAO.getDigitalClockFont(getPrefs()), KEY_DIGITAL_CLOCK_FONT, true,
                false, null);
        }

        return true;
    }

    @Override
    public void onDisplayPreferenceDialog(@NonNull Preference pref) {
        if (pref instanceof TimeZonePreference timeZonePreference) {
            String currentValue = timeZonePreference.getTimeZone();
            TimeZoneDialogFragment dialogFragment = TimeZoneDialogFragment.newInstance(pref.getKey(), currentValue);
            TimeZoneDialogFragment.show(getParentFragmentManager(), dialogFragment);
        } else {
            super.onDisplayPreferenceDialog(pref);
        }
    }

    @Override
    protected boolean isPreferenceVisible(@NonNull Preference pref, @NonNull String key) {
        return switch (key) {
            case KEY_CLOCK_DIAL -> mClockStylePref.getValue().equals(mAnalogClock);
            case KEY_CLOCK_DIAL_MATERIAL -> mClockStylePref.getValue().equals(mMaterialAnalogClock);
            case KEY_ANALOG_CLOCK_SIZE -> !mClockStylePref.getValue().equals(mDigitalClock);
            case KEY_CLOCK_SECOND_HAND -> mClockStylePref.getValue().equals(mAnalogClock) && mDisplayClockSecondsPref.isChecked();
            case KEY_DIGITAL_CLOCK_FONT, KEY_DIGITAL_CLOCK_FONT_SIZE -> mClockStylePref.getValue().equals(mDigitalClock);
            case KEY_CITY_NAME_SIZE, KEY_CITY_TIME_DIFFERENCE_SIZE, KEY_ENABLE_CITY_NOTE -> hasDisplayedCities();
            case KEY_CITY_NOTE_SIZE -> hasDisplayedCities() && mEnableCityNotePref.isChecked();
            case KEY_CITY_DIGITAL_CLOCK_SIZE -> mClockStylePref.getValue().equals(mDigitalClock) && hasDisplayedCities();
            case KEY_CITY_ANALOG_CLOCK_SIZE -> !mClockStylePref.getValue().equals(mDigitalClock) && hasDisplayedCities();
            case KEY_SORT_CITIES -> mSelectedCitiesCount > 1;
            default -> super.isPreferenceVisible(pref, key);
        };
    }

    @Override
    protected void onRefreshPreferencesState() {
        mSelectedCitiesCount = getDataModel().getSelectedCities().size();

        invalidatePreferencesVisibility();
    }

    private void setupPreferences() {
        boolean isNextAlarmDisplayed = SettingsDAO.isNextAlarmDisplayed(getPrefs());

        mClockStylePref.setSummary(mClockStylePref.getEntry());
        mClockStylePref.setOnPreferenceChangeListener(this);

        mClockDialPref.setSummary(mClockDialPref.getEntry());
        mClockDialPref.setOnPreferenceChangeListener(this);

        mClockDialMaterialPref.setSummary(mClockDialMaterialPref.getEntry());
        mClockDialMaterialPref.setOnPreferenceChangeListener(this);

        mDisplayClockSecondsPref.setOnPreferenceChangeListener(this);

        mClockSecondHandPref.setSummary(mClockSecondHandPref.getEntry());
        mClockSecondHandPref.setOnPreferenceChangeListener(this);

        mDisplayNextAlarmPref.setOnPreferenceChangeListener(this);

        mDigitalClockFontPref.setTitle(getString(SettingsDAO.getDigitalClockFont(getPrefs()) == null
            ? R.string.custom_font_title
            : R.string.custom_font_title_variant));
        mDigitalClockFontPref.setOnPreferenceClickListener(this);

        mDisplayTextUppercasePref.setTitle(getString(isNextAlarmDisplayed
            ? R.string.display_date_and_next_alarm_uppercase_title
            : R.string.display_date_uppercase_title)
        );
        mDisplayTextUppercasePref.setOnPreferenceChangeListener(this);

        mDateAndNextAlarmSizePref.setTitle(getString(isNextAlarmDisplayed
            ? R.string.date_and_next_alarm_size_title
            : R.string.date_size_title)
        );

        mSortCitiesPref.setSummary(mSortCitiesPref.getEntry());
        mSortCitiesPref.setOnPreferenceChangeListener(this);

        mEnableCityFlagPref.setOnPreferenceChangeListener(this);

        mEnableCityNotePref.setOnPreferenceChangeListener(this);

        mAutoHomeClockPref.setOnPreferenceChangeListener(this);

        mHomeTimeZonePref.setEnabled(SettingsDAO.getAutoShowHomeClock(getPrefs()));

        mDateTimePref.setOnPreferenceClickListener(this);
    }

    private void setupFragmentResultListeners() {
        final FragmentManager parentFragmentManager = getParentFragmentManager();
        final LifecycleOwner viewLifecycleOwner = getViewLifecycleOwner();

        // Home time zone preference
        parentFragmentManager.setFragmentResultListener(TimeZoneDialogFragment.REQUEST_KEY, viewLifecycleOwner,
            (requestKey, bundle) -> {
                String key = bundle.getString(TimeZoneDialogFragment.RESULT_PREF_KEY);
                String newValue = bundle.getString(TimeZoneDialogFragment.RESULT_TIMEZONE);

                if (key != null && newValue != null) {
                    TimeZonePreference pref = findPreference(key);
                    if (pref != null) {
                        pref.setTimeZone(newValue);
                        invalidatePreferencesVisibility();
                    }
                }
            });
    }

    private boolean hasDisplayedCities() {
        if (mSelectedCitiesCount > 0) {
            return true;
        }

        if (!mAutoHomeClockPref.isChecked()) {
            return false;
        }

        final long now = Utils.currentTimeMillis();
        final TimeZone homeTZ = TimeZone.getTimeZone(mHomeTimeZonePref.getTimeZone());
        return homeTZ.getOffset(now) != TimeZone.getDefault().getOffset(now);
    }

}
