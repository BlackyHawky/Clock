// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.settings;

import static android.app.Activity.RESULT_OK;
import static com.best.deskclock.settings.PreferencesDefaultValues.VISIBLE_ADD_TIME;
import static com.best.deskclock.settings.PreferencesDefaultValues.VISIBLE_DELETE_TIMER_AFTER_USE;
import static com.best.deskclock.settings.PreferencesDefaultValues.VISIBLE_REMOVE_TIME;
import static com.best.deskclock.settings.PreferencesDefaultValues.VISIBLE_TIMER_AUTO_SILENCE;
import static com.best.deskclock.settings.PreferencesDefaultValues.VISIBLE_TIMER_CRESCENDO_DURATION;
import static com.best.deskclock.settings.PreferencesDefaultValues.VISIBLE_TIMER_FLASH;
import static com.best.deskclock.settings.PreferencesDefaultValues.VISIBLE_TIMER_VIBRATE;
import static com.best.deskclock.settings.PreferencesDefaultValues.VISIBLE_TIMER_VIBRATION_PATTERN;
import static com.best.deskclock.settings.PreferencesDefaultValues.VISIBLE_TURN_OFF_MEDIA;
import static com.best.deskclock.settings.PreferencesKeys.*;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.hardware.Sensor;
import android.hardware.SensorManager;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.view.HapticFeedbackConstantsCompat;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.LifecycleOwner;
import androidx.preference.ListPreference;
import androidx.preference.MultiSelectListPreference;
import androidx.preference.Preference;
import androidx.preference.SwitchPreferenceCompat;

import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.base.BaseSettingsScreenFragment;
import com.best.deskclock.data.DataModel;
import com.best.deskclock.data.SettingsDAO;
import com.best.deskclock.data.Timer;
import com.best.deskclock.data.TimerCategory;
import com.best.deskclock.dialogfragment.AutoSilenceDurationDialogFragment;
import com.best.deskclock.dialogfragment.TimerButtonDialogFragment;
import com.best.deskclock.dialogfragment.VibrationPatternDialogFragment;
import com.best.deskclock.dialogfragment.VolumeCrescendoDurationDialogFragment;
import com.best.deskclock.ringtone.RingtonePickerActivity;
import com.best.deskclock.settings.custompreference.AlarmVolumePreference;
import com.best.deskclock.settings.custompreference.AutoSilenceDurationPreference;
import com.best.deskclock.settings.custompreference.CustomSliderPreference;
import com.best.deskclock.settings.custompreference.TimerButtonValuePreference;
import com.best.deskclock.settings.custompreference.VibrationPatternPreference;
import com.best.deskclock.settings.custompreference.VolumeCrescendoDurationPreference;
import com.best.deskclock.uicomponents.CustomDialog;
import com.best.deskclock.uicomponents.toast.CustomToast;
import com.best.deskclock.utils.CategoryUtils;
import com.best.deskclock.utils.DeviceUtils;
import com.best.deskclock.utils.FileUtils;
import com.best.deskclock.utils.RingtoneUtils;
import com.best.deskclock.utils.SdkUtils;
import com.best.deskclock.utils.ThemeUtils;
import com.best.deskclock.utils.Utils;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;

public class TimerSettingsFragment extends BaseSettingsScreenFragment
    implements Preference.OnPreferenceChangeListener, Preference.OnPreferenceClickListener {

    private static final String KEY_SHOW_SINGLE_TIMER_WARNING = "show_single_timer_warning";
    private static final String KEY_PENDING_SINGLE_MODE_VALUE = "pending_single_mode_value";
    private static final String KEY_PENDING_DIALOG_PREF_KEY = "pending_dialog_pref_key";

    private boolean mShowSingleTimerWarning = false;
    private boolean mPendingSingleModeValue = false;
    private String mPendingDialogPrefKey = null;

    private AudioManager mAudioManager;
    private AudioDeviceCallback mAudioDeviceCallback;

    private boolean mHasExternalAudioDeviceConnected;
    private boolean mHasVibrator;
    private boolean mHasBackFlash;
    private boolean mHasAccelerometer;
    private boolean mHasProximitySensor;
    private boolean mIsAlarmTabHidden;

    Preference mTimerDisplayCustomizationPref;
    Preference mTimerDurationFontPref;
    ListPreference mTimerCreationViewStylePref;
    Preference mTimerRingtonePref;
    AlarmVolumePreference mAlarmVolumePref;
    SwitchPreferenceCompat mAdvancedAudioPlaybackPref;
    SwitchPreferenceCompat mAutoRoutingToExternalAudioDevicePref;
    SwitchPreferenceCompat mSystemMediaVolumePref;
    CustomSliderPreference mExternalAudioDeviceVolumePref;
    SwitchPreferenceCompat mTimerVibratePref;
    SwitchPreferenceCompat mTimerVolumeButtonsActionPref;
    SwitchPreferenceCompat mTimerPowerButtonActionPref;
    SwitchPreferenceCompat mTimerHeadphonesButtonActionPref;
    SwitchPreferenceCompat mTimerFlipActionPref;
    SwitchPreferenceCompat mTimerShakeActionPref;
    MultiSelectListPreference mFeaturesToDisplayPref;
    SwitchPreferenceCompat mSingleTimerModePref;
    ListPreference mSortTimerPref;
    SwitchPreferenceCompat mEnableTimerSortingByCategoryPref;
    ListPreference mDefaultCategoryPref;
    SwitchPreferenceCompat mShouldSwitchToNewCategoryPref;
    SwitchPreferenceCompat mDisplayActiveTimerBadgePref;
    SwitchPreferenceCompat mDeleteTimersWithCategoryPref;
    SwitchPreferenceCompat mDisplayCategoryNavigationButtonsPref;
    SwitchPreferenceCompat mTurnOnBackFlashForExpiredTimerPref;
    SwitchPreferenceCompat mTimerProximitySensorPref;
    SwitchPreferenceCompat mLiveUpdateNotificationsPref;
    SwitchPreferenceCompat mMetricNotificationsPref;
    SwitchPreferenceCompat mDisplayLowAlarmVolumeWarningPref;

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

            String safeTitle = FileUtils.toSafeFileName(FILE_TIMER_FONT);
            String oldFontPath = prefs.getString(KEY_TIMER_DURATION_FONT, null);

            AppExecutors.getBackgroundPool().execute(() -> {
                // Delete the old font if it exists
                FileUtils.clearFile(oldFontPath);

                // Clear the font cache
                ThemeUtils.removeFontFromCache(oldFontPath);

                // Copy the new font to the device's protected storage
                Uri copiedUri = FileUtils.copyFileToDeviceProtectedStorage(appContext, sourceUri, safeTitle);

                // Save the new path
                if (copiedUri != null) {
                    prefs.edit().putString(KEY_TIMER_DURATION_FONT, copiedUri.getPath()).apply();
                }

                AppExecutors.getMainThread().post(() -> {
                    if (copiedUri != null) {
                        CustomToast.show(appContext, style, font, languageCode, R.string.custom_font_toast_message_selected);
                    } else {
                        CustomToast.show(appContext, style, font, languageCode, R.string.font_message_error);
                    }

                    if (!isAdded() || mTimerDurationFontPref == null) {
                        return;
                    }

                    if (copiedUri != null) {
                        mTimerDurationFontPref.setTitle(getString(R.string.custom_font_title_variant));
                    } else {
                        mTimerDurationFontPref.setTitle(getString(R.string.custom_font_title));
                    }
                });
            });
        });

    @Override
    protected String getFragmentTitle() {
        return getString(R.string.timer_settings);
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        final Context appContext = requireContext().getApplicationContext();
        SensorManager sensorManager = appContext.getSystemService(SensorManager.class);

        mHasVibrator = DeviceUtils.hasVibrator(appContext);
        mHasBackFlash = DeviceUtils.hasBackFlash(appContext);
        mHasAccelerometer = sensorManager != null && sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null;
        mHasProximitySensor = sensorManager != null && sensorManager.getDefaultSensor(Sensor.TYPE_PROXIMITY) != null;

        addPreferencesFromResource(R.xml.settings_timer);

        mTimerDisplayCustomizationPref = findPreference(KEY_TIMER_DISPLAY_CUSTOMIZATION);
        mTimerDurationFontPref = findPreference(KEY_TIMER_DURATION_FONT);
        mTimerCreationViewStylePref = findPreference(KEY_TIMER_CREATION_VIEW_STYLE);
        mTimerRingtonePref = findPreference(KEY_TIMER_RINGTONE);
        mAlarmVolumePref = findPreference(KEY_ALARM_VOLUME_SETTING);
        mAdvancedAudioPlaybackPref = findPreference(KEY_ADVANCED_AUDIO_PLAYBACK);
        mAutoRoutingToExternalAudioDevicePref = findPreference(KEY_AUTO_ROUTING_TO_EXTERNAL_AUDIO_DEVICE);
        mSystemMediaVolumePref = findPreference(KEY_SYSTEM_MEDIA_VOLUME);
        mExternalAudioDeviceVolumePref = findPreference(KEY_EXTERNAL_AUDIO_DEVICE_VOLUME);
        mTimerVibratePref = findPreference(KEY_TIMER_VIBRATE);
        mTimerVolumeButtonsActionPref = findPreference(KEY_TIMER_VOLUME_BUTTONS_ACTION);
        mTimerPowerButtonActionPref = findPreference(KEY_TIMER_POWER_BUTTON_ACTION);
        mTimerHeadphonesButtonActionPref = findPreference(KEY_TIMER_HEADPHONES_BUTTON_ACTION);
        mTimerFlipActionPref = findPreference(KEY_TIMER_FLIP_ACTION);
        mTimerShakeActionPref = findPreference(KEY_TIMER_SHAKE_ACTION);
        mFeaturesToDisplayPref = findPreference(KEY_TIMER_FEATURES_TO_DISPLAY);
        mSingleTimerModePref = findPreference(KEY_SINGLE_TIMER_MODE);
        mSortTimerPref = findPreference(KEY_SORT_TIMER);
        mEnableTimerSortingByCategoryPref = findPreference(KEY_ENABLE_TIMER_SORTING_BY_CATEGORY);
        mDefaultCategoryPref = findPreference(KEY_DEFAULT_TIMER_CATEGORY);
        mShouldSwitchToNewCategoryPref = findPreference(KEY_SWITCH_TO_NEW_TIMER_CATEGORY);
        mDisplayActiveTimerBadgePref = findPreference(KEY_DISPLAY_ACTIVE_TIMER_BADGE);
        mDeleteTimersWithCategoryPref = findPreference(KEY_DELETE_TIMERS_WITH_CATEGORY);
        mDisplayCategoryNavigationButtonsPref = findPreference(KEY_DISPLAY_TIMER_CATEGORY_NAVIGATION_BUTTONS);
        mTurnOnBackFlashForExpiredTimerPref = findPreference(KEY_TURN_ON_BACK_FLASH_FOR_EXPIRED_TIMER);
        mTimerProximitySensorPref = findPreference(KEY_ENABLE_TIMER_PROXIMITY_SENSOR);
        mLiveUpdateNotificationsPref = findPreference(KEY_TIMER_LIVE_UPDATE_NOTIFICATIONS);
        mMetricNotificationsPref = findPreference(KEY_TIMER_METRIC_NOTIFICATIONS);
        mDisplayLowAlarmVolumeWarningPref = findPreference(KEY_DISPLAY_LOW_ALARM_VOLUME_WARNING);

        mIsAlarmTabHidden = !SettingsDAO.isAlarmTabVisible(getPrefs());

        if (mIsAlarmTabHidden) {
            mAudioManager = requireContext().getApplicationContext().getSystemService(AudioManager.class);

            mAudioDeviceCallback = new AudioDeviceCallback() {
                @Override
                public void onAudioDevicesAdded(@NonNull AudioDeviceInfo[] addedDevices) {
                    super.onAudioDevicesAdded(addedDevices);
                    if (!isAdded()) {
                        return;
                    }

                    mAlarmVolumePref.stopRingtonePreview();

                    for (AudioDeviceInfo device : addedDevices) {
                        if (RingtoneUtils.isExternalAudioDevice(device)) {
                            refreshExternalAudioDeviceState();
                        }
                    }
                }

                @Override
                public void onAudioDevicesRemoved(@NonNull AudioDeviceInfo[] removedDevices) {
                    super.onAudioDevicesRemoved(removedDevices);
                    if (!isAdded()) {
                        return;
                    }

                    mExternalAudioDeviceVolumePref.stopRingtonePreviewForExternalAudioDevices();

                    for (AudioDeviceInfo device : removedDevices) {
                        if (RingtoneUtils.isExternalAudioDevice(device)) {
                            refreshExternalAudioDeviceState();
                        }
                    }
                }
            };
        }

        if (savedInstanceState != null) {
            mShowSingleTimerWarning = savedInstanceState.getBoolean(KEY_SHOW_SINGLE_TIMER_WARNING, false);
            mPendingSingleModeValue = savedInstanceState.getBoolean(KEY_PENDING_SINGLE_MODE_VALUE, false);
            mPendingDialogPrefKey = savedInstanceState.getString(KEY_PENDING_DIALOG_PREF_KEY, null);
        }

        setupPreferences();

        setupFeaturesPreference(mFeaturesToDisplayPref);

        onRefreshPreferencesState();
    }

    @Override
    public void onStart() {
        super.onStart();

        if (mIsAlarmTabHidden && mAudioManager != null && mAudioDeviceCallback != null) {
            mAudioManager.registerAudioDeviceCallback(mAudioDeviceCallback, null);
        }
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);

        outState.putBoolean(KEY_SHOW_SINGLE_TIMER_WARNING, mShowSingleTimerWarning);
        outState.putBoolean(KEY_PENDING_SINGLE_MODE_VALUE, mPendingSingleModeValue);
        outState.putString(KEY_PENDING_DIALOG_PREF_KEY, mPendingDialogPrefKey);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        setupFragmentResultListeners();
    }

    @Override
    public void onResume() {
        super.onResume();

        if (mActiveDialog == null || !mActiveDialog.isShowing()) {
            if (mShowSingleTimerWarning) {
                mActiveDialog = singleModeWarningDialog(mPendingSingleModeValue);
                mActiveDialog.show();
            } else if (mPendingDialogPrefKey != null) {
                triggerDisableSettingDialog(mPendingDialogPrefKey);
            }
        }

        restoreCustomFileDialogIfNeeded(KEY_TIMER_DURATION_FONT, mTimerDurationFontPref, fontPickerLauncher, null);
    }

    @Override
    public void onStop() {
        stopRingtonePreview();

        if (mIsAlarmTabHidden && mAudioManager != null && mAudioDeviceCallback != null) {
            mAudioManager.unregisterAudioDeviceCallback(mAudioDeviceCallback);
        }

        super.onStop();
    }

    @Override
    public boolean onPreferenceChange(@NonNull Preference pref, @NonNull Object newValue) {
        switch (pref.getKey()) {
            case KEY_TIMER_CREATION_VIEW_STYLE, KEY_TIMER_VIBRATION_PATTERN, KEY_SORT_TIMER -> {
                final ListPreference preference = (ListPreference) pref;
                final int index = preference.findIndexOfValue((String) newValue);
                preference.setSummary(preference.getEntries()[index]);
            }

            case KEY_TIMER_RINGTONE -> mTimerRingtonePref.setSummary(getDataModel().getTimerRingtoneTitle());

            case KEY_ADVANCED_AUDIO_PLAYBACK, KEY_AUTO_ROUTING_TO_EXTERNAL_AUDIO_DEVICE, KEY_SYSTEM_MEDIA_VOLUME -> {
                stopRingtonePreview();

                Utils.performHapticFeedback(getView(), isVibrationsEnabled(), HapticFeedbackConstantsCompat.VIRTUAL_KEY);

                if (getView() != null) {
                    getView().post(() -> {
                        if (isAdded()) {
                            refreshExternalAudioDeviceState();
                        }
                    });
                }
            }

            case KEY_TIMER_VIBRATE -> {
                Utils.performHapticFeedback(getView(), isVibrationsEnabled(), HapticFeedbackConstantsCompat.VIRTUAL_KEY);

                List<Timer> timerList = getDataModel().getTimers();

                if ((boolean) newValue) {
                    for (Timer timer : timerList) {
                        getDataModel().updateAllTimerSettings(
                            timer,
                            timer.getLabel(),
                            timer.getButtonAddTime(),
                            timer.getButtonRemoveTime(),
                            timer.getRingtoneUri(),
                            timer.getAutoSilence(),
                            timer.getVolumeCrescendoDuration(),
                            true,
                            timer.getVibrationPattern(),
                            timer.isFlashOn(),
                            timer.getTurnOffMedia(),
                            timer.getDeleteAfterUse(),
                            timer.getCategoryIds()
                        );
                    }
                } else {
                    triggerDisableSettingDialog(KEY_TIMER_VIBRATE);
                    return false;
                }
            }

            case KEY_SINGLE_TIMER_MODE -> {
                Utils.performHapticFeedback(getView(), isVibrationsEnabled(), HapticFeedbackConstantsCompat.VIRTUAL_KEY);

                boolean isSingleTimerMode = (boolean) newValue;

                if (!getDataModel().getTimers().isEmpty()) {
                    mShowSingleTimerWarning = true;
                    mPendingSingleModeValue = isSingleTimerMode;

                    mActiveDialog = singleModeWarningDialog(isSingleTimerMode);
                    mActiveDialog.show();

                    return false;
                }
            }

            case KEY_TURN_ON_BACK_FLASH_FOR_EXPIRED_TIMER -> {
                Utils.performHapticFeedback(getView(), isVibrationsEnabled(), HapticFeedbackConstantsCompat.VIRTUAL_KEY);

                List<Timer> timerList = getDataModel().getTimers();

                if ((boolean) newValue) {
                    for (Timer timer : timerList) {
                        getDataModel().updateAllTimerSettings(
                            timer,
                            timer.getLabel(),
                            timer.getButtonAddTime(),
                            timer.getButtonRemoveTime(),
                            timer.getRingtoneUri(),
                            timer.getAutoSilence(),
                            timer.getVolumeCrescendoDuration(),
                            timer.isVibrate(),
                            timer.getVibrationPattern(),
                            true,
                            timer.getTurnOffMedia(),
                            timer.getDeleteAfterUse(),
                            timer.getCategoryIds()
                        );
                    }
                } else {
                    triggerDisableSettingDialog(KEY_TURN_ON_BACK_FLASH_FOR_EXPIRED_TIMER);
                    return false;
                }
            }

            case KEY_TIMER_FEATURES_TO_DISPLAY -> {
                @SuppressWarnings("unchecked")
                Set<String> newSelectedSecondaryFeatures = (Set<String>) newValue;
                Set<String> oldSelectedSecondaryFeatures = SettingsDAO.getTimerFeaturesToDisplay(getPrefs());

                boolean addTimeHidden = oldSelectedSecondaryFeatures.contains(VISIBLE_ADD_TIME)
                    && !newSelectedSecondaryFeatures.contains(VISIBLE_ADD_TIME);

                boolean removeTimeHidden = oldSelectedSecondaryFeatures.contains(VISIBLE_REMOVE_TIME)
                    && !newSelectedSecondaryFeatures.contains(VISIBLE_REMOVE_TIME);

                boolean vibrateHidden = oldSelectedSecondaryFeatures.contains(VISIBLE_TIMER_VIBRATE)
                    && !newSelectedSecondaryFeatures.contains(VISIBLE_TIMER_VIBRATE);

                boolean vibrationPatternHidden = oldSelectedSecondaryFeatures.contains(VISIBLE_TIMER_VIBRATION_PATTERN)
                    && !newSelectedSecondaryFeatures.contains(VISIBLE_TIMER_VIBRATION_PATTERN);

                boolean flashHidden = oldSelectedSecondaryFeatures.contains(VISIBLE_TIMER_FLASH)
                    && !newSelectedSecondaryFeatures.contains(VISIBLE_TIMER_FLASH);

                boolean deleteOccasionalHidden = oldSelectedSecondaryFeatures.contains(VISIBLE_DELETE_TIMER_AFTER_USE)
                    && !newSelectedSecondaryFeatures.contains(VISIBLE_DELETE_TIMER_AFTER_USE);

                boolean turnOffMediaHidden = oldSelectedSecondaryFeatures.contains(VISIBLE_TURN_OFF_MEDIA)
                    && !newSelectedSecondaryFeatures.contains(VISIBLE_TURN_OFF_MEDIA);

                boolean autoSilenceHidden = oldSelectedSecondaryFeatures.contains(VISIBLE_TIMER_AUTO_SILENCE)
                    && !newSelectedSecondaryFeatures.contains(VISIBLE_TIMER_AUTO_SILENCE);

                boolean crescendoDurationHidden = oldSelectedSecondaryFeatures.contains(VISIBLE_TIMER_CRESCENDO_DURATION)
                    && !newSelectedSecondaryFeatures.contains(VISIBLE_TIMER_CRESCENDO_DURATION);

                if (addTimeHidden || removeTimeHidden || vibrateHidden || vibrationPatternHidden || flashHidden || turnOffMediaHidden
                    || deleteOccasionalHidden || autoSilenceHidden || crescendoDurationHidden) {
                    List<Timer> timerList = getDataModel().getTimers();

                    for (Timer timer : timerList) {
                        boolean timerChanged = false;

                        String newAddTime = timer.getButtonAddTime();
                        String newRemoveTime = timer.getButtonRemoveTime();
                        boolean newVibrate = timer.isVibrate();
                        String newVibrationPattern = timer.getVibrationPattern();
                        boolean newFlash = timer.isFlashOn();
                        boolean newTurnOffMedia = timer.getTurnOffMedia();
                        boolean newDeleteOccasional = timer.getDeleteAfterUse();
                        int newAutoSilence = timer.getAutoSilence();
                        int newCrescendo = timer.getVolumeCrescendoDuration();

                        if (addTimeHidden
                            && !timer.getButtonAddTime().equals(String.valueOf(SettingsDAO.getDefaultTimeToAddToTimer(getPrefs())))) {
                            newAddTime = String.valueOf(SettingsDAO.getDefaultTimeToAddToTimer(getPrefs()));
                            timerChanged = true;
                        }

                        if (removeTimeHidden
                            && !timer.getButtonRemoveTime().equals(String.valueOf(SettingsDAO.getDefaultTimeToRemoveToTimer(getPrefs())))) {
                            newRemoveTime = String.valueOf(SettingsDAO.getDefaultTimeToRemoveToTimer(getPrefs()));
                            timerChanged = true;
                        }

                        if (vibrateHidden && timer.isVibrate() != SettingsDAO.isTimerVibrate(getPrefs())) {
                            newVibrate = SettingsDAO.isTimerVibrate(getPrefs());
                            timerChanged = true;
                        }

                        if (vibrationPatternHidden
                            && !Objects.equals(timer.getVibrationPattern(), SettingsDAO.getTimerVibrationPattern(getPrefs()))) {
                            newVibrationPattern = SettingsDAO.getTimerVibrationPattern(getPrefs());
                            timerChanged = true;
                        }

                        if (flashHidden && timer.isFlashOn() != SettingsDAO.shouldTurnOnBackFlashForExpiredTimer(getPrefs())) {
                            newFlash = SettingsDAO.shouldTurnOnBackFlashForExpiredTimer(getPrefs());
                            timerChanged = true;
                        }

                        if (turnOffMediaHidden && timer.getTurnOffMedia()) {
                            newTurnOffMedia = false;
                            timerChanged = true;
                        }

                        if (deleteOccasionalHidden && timer.getDeleteAfterUse()) {
                            newDeleteOccasional = false;
                            timerChanged = true;
                        }

                        if (autoSilenceHidden && timer.getAutoSilence() != SettingsDAO.getTimerAutoSilenceDuration(getPrefs())) {
                            newAutoSilence = SettingsDAO.getTimerAutoSilenceDuration(getPrefs());
                            timerChanged = true;
                        }

                        if (crescendoDurationHidden
                            && timer.getVolumeCrescendoDuration() != SettingsDAO.getTimerVolumeCrescendoDuration(getPrefs())) {
                            newCrescendo = SettingsDAO.getTimerVolumeCrescendoDuration(getPrefs());
                            timerChanged = true;
                        }

                        if (timerChanged) {
                            getDataModel().updateAllTimerSettings(
                                timer,
                                timer.getLabel(),
                                newAddTime,
                                newRemoveTime,
                                timer.getRingtoneUri(),
                                newAutoSilence,
                                newCrescendo,
                                newVibrate,
                                newVibrationPattern,
                                newFlash,
                                newTurnOffMedia,
                                newDeleteOccasional,
                                timer.getCategoryIds()
                            );
                        }
                    }
                }

                updateFeaturesSummaries(newSelectedSecondaryFeatures);
            }

            case KEY_TIMER_LIVE_UPDATE_NOTIFICATIONS -> {
                Utils.performHapticFeedback(getView(), isVibrationsEnabled(), HapticFeedbackConstantsCompat.VIRTUAL_KEY);

                if ((boolean) newValue && mMetricNotificationsPref.isChecked()) {
                    mMetricNotificationsPref.setChecked(false);
                }
            }

            case KEY_TIMER_METRIC_NOTIFICATIONS -> {
                Utils.performHapticFeedback(getView(), isVibrationsEnabled(), HapticFeedbackConstantsCompat.VIRTUAL_KEY);

                if ((boolean) newValue && mLiveUpdateNotificationsPref.isChecked()) {
                    mLiveUpdateNotificationsPref.setChecked(false);
                }
            }

            case KEY_TIMER_SHAKE_ACTION, KEY_TIMER_VOLUME_BUTTONS_ACTION, KEY_TIMER_POWER_BUTTON_ACTION, KEY_TIMER_HEADPHONES_BUTTON_ACTION,
                 KEY_ENABLE_TIMER_SORTING_BY_CATEGORY, KEY_SWITCH_TO_NEW_TIMER_CATEGORY, KEY_DISPLAY_ACTIVE_TIMER_BADGE,
                 KEY_DELETE_TIMERS_WITH_CATEGORY, KEY_DISPLAY_TIMER_CATEGORY_NAVIGATION_BUTTONS, KEY_TIMER_FLIP_ACTION,
                 KEY_ENABLE_TIMER_PROXIMITY_SENSOR, KEY_DISPLAY_LOW_ALARM_VOLUME_WARNING ->
                Utils.performHapticFeedback(getView(), isVibrationsEnabled(), HapticFeedbackConstantsCompat.VIRTUAL_KEY);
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
        final Context context = getActivity();
        if (context == null) {
            return false;
        }

        switch (pref.getKey()) {
            case KEY_TIMER_DISPLAY_CUSTOMIZATION -> animateAndShowFragment(new TimerDisplayCustomizationFragment());

            case KEY_TIMER_DURATION_FONT -> selectCustomFile(mTimerDurationFontPref, fontPickerLauncher,
                SettingsDAO.getTimerDurationFont(getPrefs()), KEY_TIMER_DURATION_FONT, true, false, null);

            case KEY_TIMER_RINGTONE -> {
                final Intent ringtonePickerIntent = RingtonePickerActivity.createTimerRingtonePickerIntentForSettings(requireContext());
                ThemeUtils.startActivityWithFadeTransition(requireContext(), ringtonePickerIntent, isFadeTransitionEnabled());
            }
        }

        return true;
    }

    @Override
    public void onDisplayPreferenceDialog(@NonNull Preference pref) {
        if (pref instanceof AutoSilenceDurationPreference autoSilenceDurationPreference) {
            int currentValue = autoSilenceDurationPreference.getAutoSilenceDuration();
            AutoSilenceDurationDialogFragment dialogFragment = AutoSilenceDurationDialogFragment.newInstance(pref.getKey(), currentValue);
            AutoSilenceDurationDialogFragment.show(getParentFragmentManager(), dialogFragment);
        } else if (pref instanceof VolumeCrescendoDurationPreference volumeCrescendoDurationPreference) {
            int currentDelay = volumeCrescendoDurationPreference.getVolumeCrescendoDuration();
            VolumeCrescendoDurationDialogFragment dialogFragment =
                VolumeCrescendoDurationDialogFragment.newInstance(pref.getKey(), currentDelay);
            VolumeCrescendoDurationDialogFragment.show(getParentFragmentManager(), dialogFragment);
        } else if (pref instanceof VibrationPatternPreference vibrationPatternPreference) {
            String currentValue = vibrationPatternPreference.getPattern();
            VibrationPatternDialogFragment dialogFragment = VibrationPatternDialogFragment.newInstance(pref.getKey(), currentValue);
            VibrationPatternDialogFragment.show(getParentFragmentManager(), dialogFragment);
        } else if (pref instanceof TimerButtonValuePreference timerButtonValuePreference) {
            int currentValue = timerButtonValuePreference.getButtonValue();
            boolean isRemoveType = pref.getKey().equals(KEY_TIMER_REMOVE_TIME_BUTTON_VALUE);
            TimerButtonDialogFragment dialogFragment = TimerButtonDialogFragment.newInstance(pref.getKey(), currentValue, isRemoveType);
            TimerButtonDialogFragment.show(getParentFragmentManager(), dialogFragment);
        } else {
            super.onDisplayPreferenceDialog(pref);
        }
    }

    @Override
    protected boolean isPreferenceVisible(@NonNull Preference pref, @NonNull String key) {
        return switch (key) {
            case KEY_ALARM_VOLUME_SETTING, KEY_TIMER_ADVANCED_AUDIO_PLAYBACK_CATEGORY -> mIsAlarmTabHidden;

            case KEY_AUTO_ROUTING_TO_EXTERNAL_AUDIO_DEVICE -> mAdvancedAudioPlaybackPref.isChecked();

            case KEY_SYSTEM_MEDIA_VOLUME, KEY_TIMER_HEADPHONES_BUTTON_ACTION ->
                mAdvancedAudioPlaybackPref.isChecked() && mAutoRoutingToExternalAudioDevicePref.isChecked();

            case KEY_EXTERNAL_AUDIO_DEVICE_VOLUME -> mAdvancedAudioPlaybackPref.isChecked()
                && mAutoRoutingToExternalAudioDevicePref.isChecked()
                && !mSystemMediaVolumePref.isChecked();

            case KEY_TIMER_VIBRATION_CATEGORY -> mHasVibrator;

            case KEY_TIMER_FLIP_ACTION, KEY_TIMER_SHAKE_ACTION -> mHasAccelerometer;

            case KEY_TIMER_SHAKE_INTENSITY -> mHasAccelerometer && mTimerShakeActionPref.isChecked();

            case KEY_TIMER_SORTING_CATEGORY -> !mSingleTimerModePref.isChecked();

            case KEY_DEFAULT_TIMER_CATEGORY -> {
                boolean hasCustomCategories = mDefaultCategoryPref.getEntries() != null && mDefaultCategoryPref.getEntries().length > 1;
                yield mEnableTimerSortingByCategoryPref.isChecked() && hasCustomCategories;
            }

            case KEY_SWITCH_TO_NEW_TIMER_CATEGORY, KEY_DISPLAY_ACTIVE_TIMER_BADGE, KEY_DELETE_TIMERS_WITH_CATEGORY,
                 KEY_DISPLAY_TIMER_CATEGORY_NAVIGATION_BUTTONS -> mEnableTimerSortingByCategoryPref.isChecked();

            case KEY_TURN_ON_BACK_FLASH_FOR_EXPIRED_TIMER -> mHasBackFlash;

            case KEY_ENABLE_TIMER_PROXIMITY_SENSOR -> mHasProximitySensor;

            case KEY_TIMER_LIVE_UPDATE_NOTIFICATIONS -> SdkUtils.isAtLeastAndroid16();

            case KEY_TIMER_METRIC_NOTIFICATIONS -> SdkUtils.isAtLeastAndroid17();

            default -> super.isPreferenceVisible(pref, key);
        };
    }

    @Override
    protected void onRefreshPreferencesState() {
        updateRingtonePreferences();
        refreshExternalAudioDeviceState();
        invalidatePreferencesVisibility();
    }

    private void refreshExternalAudioDeviceState() {
        if (!mIsAlarmTabHidden) {
            return;
        }

        mHasExternalAudioDeviceConnected = RingtoneUtils.hasExternalAudioDeviceConnected(
            requireContext(), SettingsDAO.isAutoRoutingToExternalAudioDevice(getPrefs())
        );

        if (mHasExternalAudioDeviceConnected) {
            mAlarmVolumePref.setEnabled(false);
            mAlarmVolumePref.setTitle(R.string.disconnect_external_audio_device_title);
            mExternalAudioDeviceVolumePref.setEnabled(true);
            mExternalAudioDeviceVolumePref.setTitle(R.string.external_audio_device_volume_title);
        } else {
            mAlarmVolumePref.setEnabled(true);
            mAlarmVolumePref.setTitle(R.string.alarm_volume_title);
            mExternalAudioDeviceVolumePref.setEnabled(false);
            mExternalAudioDeviceVolumePref.setTitle(R.string.connect_external_audio_device_title);
        }
    }

    private void setupPreferences() {
        mTimerDisplayCustomizationPref.setOnPreferenceClickListener(this);

        mTimerDurationFontPref.setTitle(getString(SettingsDAO.getTimerDurationFont(getPrefs()) == null
            ? R.string.custom_font_title
            : R.string.custom_font_title_variant));
        mTimerDurationFontPref.setOnPreferenceClickListener(this);

        mTimerCreationViewStylePref.setOnPreferenceChangeListener(this);
        mTimerCreationViewStylePref.setSummary(mTimerCreationViewStylePref.getEntry());

        mTimerRingtonePref.setOnPreferenceClickListener(this);

        mAdvancedAudioPlaybackPref.setOnPreferenceChangeListener(this);

        mAutoRoutingToExternalAudioDevicePref.setOnPreferenceChangeListener(this);

        mSystemMediaVolumePref.setOnPreferenceChangeListener(this);

        mTimerVibratePref.setOnPreferenceChangeListener(this);

        mTimerVolumeButtonsActionPref.setOnPreferenceChangeListener(this);

        mTimerPowerButtonActionPref.setOnPreferenceChangeListener(this);

        mTimerHeadphonesButtonActionPref.setOnPreferenceChangeListener(this);

        if (mHasAccelerometer) {
            mTimerFlipActionPref.setOnPreferenceChangeListener(this);
            mTimerShakeActionPref.setOnPreferenceChangeListener(this);
        } else {
            mTimerFlipActionPref.setChecked(false);
            mTimerShakeActionPref.setChecked(false);
        }

        mFeaturesToDisplayPref.setOnPreferenceChangeListener(this);

        mSingleTimerModePref.setOnPreferenceChangeListener(this);

        mSortTimerPref.setOnPreferenceChangeListener(this);
        mSortTimerPref.setSummary(mSortTimerPref.getEntry());

        mEnableTimerSortingByCategoryPref.setOnPreferenceChangeListener(this);

        setupDefaultCategoryPref();

        mShouldSwitchToNewCategoryPref.setOnPreferenceChangeListener(this);

        mDisplayActiveTimerBadgePref.setOnPreferenceChangeListener(this);

        mDeleteTimersWithCategoryPref.setOnPreferenceChangeListener(this);

        mDisplayCategoryNavigationButtonsPref.setOnPreferenceChangeListener(this);

        mTurnOnBackFlashForExpiredTimerPref.setOnPreferenceChangeListener(this);

        mTimerProximitySensorPref.setOnPreferenceChangeListener(this);

        mLiveUpdateNotificationsPref.setOnPreferenceChangeListener(this);

        mMetricNotificationsPref.setOnPreferenceChangeListener(this);

        mDisplayLowAlarmVolumeWarningPref.setOnPreferenceChangeListener(this);

        updateFeaturesSummaries(SettingsDAO.getTimerFeaturesToDisplay(getPrefs()));
    }

    private void setupDefaultCategoryPref() {
        mDefaultCategoryPref.setSummaryProvider(ListPreference.SimpleSummaryProvider.getInstance());

        List<TimerCategory> categories = DataModel.getDataModel().getTimerCategories();

        List<CharSequence> entriesList = new ArrayList<>(categories.size() + 1);
        List<CharSequence> valuesList = new ArrayList<>(categories.size() + 1);

        // Add the "Default" category in the first position
        entriesList.add(getString(R.string.label_default));
        valuesList.add(String.valueOf(CategoryUtils.DEFAULT_CATEGORY_ID));

        // Add custom timer categories (already sorted by sortOrder)
        for (TimerCategory category : categories) {
            entriesList.add(category.name());
            valuesList.add(String.valueOf(category.id()));
        }

        CharSequence[] entries = entriesList.toArray(new CharSequence[0]);
        CharSequence[] entryValues = valuesList.toArray(new CharSequence[0]);

        mDefaultCategoryPref.setEntries(entries);
        mDefaultCategoryPref.setEntryValues(entryValues);

        // If the category no longer exists, revert to "Default"
        String currentValue = mDefaultCategoryPref.getValue();
        boolean valueExists = false;
        for (CharSequence value : entryValues) {
            if (value.toString().equals(currentValue)) {
                valueExists = true;
                break;
            }
        }

        if (!valueExists) {
            mDefaultCategoryPref.setValue(String.valueOf(CategoryUtils.DEFAULT_CATEGORY_ID));
        }

        if (mEnableTimerSortingByCategoryPref.isChecked()) {
            invalidatePreferencesVisibility();
        }
    }

    private void updateFeaturesSummaries(@NonNull Set<String> selectedFeatures) {
        String generalSummary = getString(R.string.timer_settings_general_summary);

        mTimerVibratePref.setSummary(
            selectedFeatures.contains(VISIBLE_TIMER_VIBRATE) ? generalSummary : null
        );

        mTurnOnBackFlashForExpiredTimerPref.setSummary(
            selectedFeatures.contains(VISIBLE_TIMER_FLASH) ? generalSummary : null
        );
    }

    private void setupFragmentResultListeners() {
        FragmentManager parentFragmentManager = getParentFragmentManager();
        LifecycleOwner viewLifecycleOwner = getViewLifecycleOwner();

        // Timer auto silence duration preference
        parentFragmentManager.setFragmentResultListener(AutoSilenceDurationDialogFragment.REQUEST_KEY, viewLifecycleOwner,
            (requestKey, bundle) -> {
                String key = bundle.getString(AutoSilenceDurationDialogFragment.RESULT_PREF_KEY);
                int newValue = bundle.getInt(AutoSilenceDurationDialogFragment.AUTO_SILENCE_DURATION_VALUE);

                if (key != null) {
                    AutoSilenceDurationPreference pref = findPreference(key);
                    if (pref != null) {
                        pref.setAutoSilenceDuration(newValue);

                        if (!SettingsDAO.getTimerFeaturesToDisplay(getPrefs()).contains(VISIBLE_TIMER_AUTO_SILENCE)) {
                            List<Timer> timerList = getDataModel().getTimers();

                            for (Timer timer : timerList) {
                                getDataModel().updateAllTimerSettings(
                                    timer,
                                    timer.getLabel(),
                                    timer.getButtonAddTime(),
                                    timer.getButtonRemoveTime(),
                                    timer.getRingtoneUri(),
                                    newValue,
                                    timer.getVolumeCrescendoDuration(),
                                    timer.isVibrate(),
                                    timer.getVibrationPattern(),
                                    timer.isFlashOn(),
                                    timer.getTurnOffMedia(),
                                    timer.getDeleteAfterUse(),
                                    timer.getCategoryIds()
                                );
                            }
                        }
                    }
                }
            });

        // Timer volume crescendo duration preference
        parentFragmentManager.setFragmentResultListener(VolumeCrescendoDurationDialogFragment.REQUEST_KEY, viewLifecycleOwner,
            (requestKey, bundle) -> {
                String key = bundle.getString(VolumeCrescendoDurationDialogFragment.RESULT_PREF_KEY);
                int newValue = bundle.getInt(VolumeCrescendoDurationDialogFragment.VOLUME_CRESCENDO_DURATION_VALUE);

                if (key != null) {
                    VolumeCrescendoDurationPreference pref = findPreference(key);
                    if (pref != null) {
                        pref.setVolumeCrescendoDuration(newValue);

                        if (!SettingsDAO.getTimerFeaturesToDisplay(getPrefs()).contains(VISIBLE_TIMER_CRESCENDO_DURATION)) {
                            List<Timer> timerList = getDataModel().getTimers();

                            for (Timer timer : timerList) {
                                getDataModel().updateAllTimerSettings(
                                    timer,
                                    timer.getLabel(),
                                    timer.getButtonAddTime(),
                                    timer.getButtonRemoveTime(),
                                    timer.getRingtoneUri(),
                                    timer.getAutoSilence(),
                                    newValue,
                                    timer.isVibrate(),
                                    timer.getVibrationPattern(),
                                    timer.isFlashOn(),
                                    timer.getTurnOffMedia(),
                                    timer.getDeleteAfterUse(),
                                    timer.getCategoryIds()
                                );
                            }
                        }
                    }
                }
            });

        // Vibration pattern preference
        parentFragmentManager.setFragmentResultListener(VibrationPatternDialogFragment.REQUEST_KEY, viewLifecycleOwner,
            (requestKey, bundle) -> {
                String key = bundle.getString(VibrationPatternDialogFragment.RESULT_PREF_KEY);
                String newValue = bundle.getString(VibrationPatternDialogFragment.RESULT_PATTERN_KEY);

                if (key != null && newValue != null) {
                    VibrationPatternPreference pref = findPreference(key);
                    if (pref != null) {
                        pref.setPattern(newValue);

                        if (!SettingsDAO.getTimerFeaturesToDisplay(getPrefs()).contains(VISIBLE_TIMER_VIBRATION_PATTERN)) {
                            List<Timer> timerList = getDataModel().getTimers();

                            for (Timer timer : timerList) {
                                getDataModel().updateAllTimerSettings(
                                    timer,
                                    timer.getLabel(),
                                    timer.getButtonAddTime(),
                                    timer.getButtonRemoveTime(),
                                    timer.getRingtoneUri(),
                                    timer.getAutoSilence(),
                                    timer.getVolumeCrescendoDuration(),
                                    timer.isVibrate(),
                                    newValue,
                                    timer.isFlashOn(),
                                    timer.getTurnOffMedia(),
                                    timer.getDeleteAfterUse(),
                                    timer.getCategoryIds()
                                );
                            }
                        }
                    }
                }
            });

        // "Add time" and "Remove time" button value preferences
        parentFragmentManager.setFragmentResultListener(TimerButtonDialogFragment.REQUEST_KEY, viewLifecycleOwner,
            (requestKey, bundle) -> {
                String key = bundle.getString(TimerButtonDialogFragment.RESULT_PREF_KEY);
                int newValue = bundle.getInt(TimerButtonDialogFragment.TIME_BUTTON_VALUE);

                if (key != null) {
                    TimerButtonValuePreference pref = findPreference(key);
                    if (pref != null) {
                        pref.setButtonValue(newValue);
                    }
                }
            });
    }

    private void triggerDisableSettingDialog(@NonNull String prefKey) {
        if (!isAdded() || isDetached()) {
            return;
        }

        List<Timer> timerList = getDataModel().getTimers();

        mPendingDialogPrefKey = prefKey;

        if (!timerList.isEmpty()) {
            switch (prefKey) {
                case KEY_TIMER_VIBRATE -> showDisablePerTimerSettingDialog(R.string.timer_vibrate_dialog_message, KEY_TIMER_VIBRATE,
                    mTimerVibratePref, timer ->
                        getDataModel().updateAllTimerSettings(
                            timer,
                            timer.getLabel(),
                            timer.getButtonAddTime(),
                            timer.getButtonRemoveTime(),
                            timer.getRingtoneUri(),
                            timer.getAutoSilence(),
                            timer.getVolumeCrescendoDuration(),
                            false,
                            timer.getVibrationPattern(),
                            timer.isFlashOn(),
                            timer.getTurnOffMedia(),
                            timer.getDeleteAfterUse(),
                            timer.getCategoryIds()
                        )
                );

                case KEY_TURN_ON_BACK_FLASH_FOR_EXPIRED_TIMER -> showDisablePerTimerSettingDialog(
                    R.string.turn_on_back_flash_for_expired_timer_dialog_message, KEY_TURN_ON_BACK_FLASH_FOR_EXPIRED_TIMER,
                    mTurnOnBackFlashForExpiredTimerPref, timer ->
                        getDataModel().updateAllTimerSettings(
                            timer,
                            timer.getLabel(),
                            timer.getButtonAddTime(),
                            timer.getButtonRemoveTime(),
                            timer.getRingtoneUri(),
                            timer.getAutoSilence(),
                            timer.getVolumeCrescendoDuration(),
                            timer.isVibrate(),
                            timer.getVibrationPattern(),
                            false,
                            timer.getTurnOffMedia(),
                            timer.getDeleteAfterUse(),
                            timer.getCategoryIds()
                        )
                );
            }
        } else {
            getPrefs().edit().putBoolean(prefKey, false).apply();

            Preference pref = findPreference(prefKey);
            if (pref instanceof SwitchPreferenceCompat switchPreferenceCompat) {
                switchPreferenceCompat.setChecked(false);
            }
        }
    }

    private void showDisablePerTimerSettingDialog(@StringRes int messageResId, @NonNull String prefKey,
                                                  @NonNull SwitchPreferenceCompat switchPref, @NonNull TimerUpdater timerUpdater) {

        String confirmAction = getString(R.string.confirm_action_prompt);

        mActiveDialog = CustomDialog.create(
            requireContext(),
            null,
            AppCompatResources.getDrawable(requireContext(), R.drawable.ic_error),
            getString(R.string.warning),
            getString(messageResId, confirmAction),
            null,
            getString(android.R.string.ok),
            (d, w) -> {
                List<Timer> timerList = getDataModel().getTimers();

                for (Timer timer : timerList) {
                    timerUpdater.update(timer);
                }

                getPrefs().edit().putBoolean(prefKey, false).apply();
                switchPref.setChecked(false);
            },
            getString(android.R.string.cancel),
            null,
            null,
            null,
            (alertDialog -> alertDialog.setOnDismissListener(d -> mPendingDialogPrefKey = null)),
            CustomDialog.SoftInputMode.NONE
        );

        mActiveDialog.show();
    }

    @NonNull
    private AlertDialog singleModeWarningDialog(boolean newValue) {
        String confirmAction = getString(R.string.confirm_action_prompt);

        return CustomDialog.create(
            requireContext(),
            null,
            AppCompatResources.getDrawable(requireContext(), R.drawable.ic_error),
            getString(R.string.warning),
            getString(R.string.single_timer_mode_warning_message, confirmAction),
            null,
            getString(android.R.string.ok),
            (d, w) -> {
                List<Timer> timersToDelete = new ArrayList<>(getDataModel().getTimers());

                for (Timer timer : timersToDelete) {
                    getDataModel().removeTimer(timer, R.string.label_deskclock);
                }

                getPrefs().edit().putBoolean(KEY_SINGLE_TIMER_MODE, newValue).apply();
                mSingleTimerModePref.setChecked(newValue);

                invalidatePreferencesVisibility();

                mShowSingleTimerWarning = false;
            },
            getString(android.R.string.cancel),
            null,
            null,
            null,
            (alertDialog -> alertDialog.setOnDismissListener(d -> mShowSingleTimerWarning = false)),
            CustomDialog.SoftInputMode.NONE
        );
    }

    private void stopRingtonePreview() {
        if (!mIsAlarmTabHidden) {
            return;
        }

        if (mHasExternalAudioDeviceConnected) {
            mExternalAudioDeviceVolumePref.stopRingtonePreviewForExternalAudioDevices();
        } else {
            mAlarmVolumePref.stopRingtonePreview();
        }
    }

    private void updateRingtonePreferences() {
        mTimerRingtonePref.setSummary(getDataModel().getTimerRingtoneTitle());
        mTimerRingtonePref.setIntent(RingtonePickerActivity.createTimerRingtonePickerIntentForSettings(requireContext()));
    }

    /**
     * Interface for updating timer properties when pressing the OK button in the dialog box
     * that appears when the "per timer" settings are disabled.
     */
    private interface TimerUpdater {
        void update(Timer timer);
    }

}
