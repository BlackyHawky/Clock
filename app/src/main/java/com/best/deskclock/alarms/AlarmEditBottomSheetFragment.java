// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.alarms;

import static android.app.Activity.RESULT_OK;
import static android.view.View.GONE;
import static android.view.View.VISIBLE;
import static androidx.core.util.TypedValueCompat.dpToPx;
import static com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences;
import static com.best.deskclock.settings.PreferencesDefaultValues.*;
import static com.best.deskclock.settings.PreferencesKeys.FILE_SPECIFIC_ALARM_BACKGROUND;
import static com.best.deskclock.settings.PreferencesKeys.KEY_AUTO_SILENCE_NOTE_HIDDEN;
import static com.best.deskclock.settings.PreferencesKeys.KEY_DELETE_ALARM_AFTER_USE_NOTE_HIDDEN;
import static com.best.deskclock.settings.PreferencesKeys.KEY_PAUSE_ALARM_NOTE_HIDDEN;
import static com.best.deskclock.settings.PreferencesKeys.KEY_SNOOZE_WARNING_HIDDEN;

import android.app.Dialog;
import android.content.ContentResolver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Resources;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.media.AudioManager;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.format.DateFormat;
import android.util.DisplayMetrics;
import android.view.LayoutInflater;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.DatePicker;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.NumberPicker;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.appcompat.widget.TooltipCompat;
import androidx.core.content.IntentCompat;
import androidx.core.os.BundleCompat;
import androidx.core.util.Pair;
import androidx.core.view.HapticFeedbackConstantsCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.recyclerview.widget.GridLayoutManager;

import com.best.deskclock.DeskClock;
import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.data.CombinedDays;
import com.best.deskclock.data.DataModel;
import com.best.deskclock.data.SettingsDAO;
import com.best.deskclock.data.TimeZones;
import com.best.deskclock.data.Weekdays;
import com.best.deskclock.data.WidgetDAO;
import com.best.deskclock.databinding.AlarmEditBottomSheetBinding;
import com.best.deskclock.databinding.DeskClockBinding;
import com.best.deskclock.databinding.SpinnerDatePickerBinding;
import com.best.deskclock.dialogfragment.AlarmDelayPickerDialogFragment;
import com.best.deskclock.dialogfragment.AlarmMathHardnessLevelDialogFragment;
import com.best.deskclock.dialogfragment.AlarmMissedRepeatLimitDialogFragment;
import com.best.deskclock.dialogfragment.AlarmSnoozeDurationDialogFragment;
import com.best.deskclock.dialogfragment.AlarmTaskDialogFragment;
import com.best.deskclock.dialogfragment.AlarmVolumeDialogFragment;
import com.best.deskclock.dialogfragment.AutoSilenceDurationDialogFragment;
import com.best.deskclock.dialogfragment.BlurIntensityDialogFragment;
import com.best.deskclock.dialogfragment.CategorySelectionDialogFragment;
import com.best.deskclock.dialogfragment.DatePickerDialogFragment;
import com.best.deskclock.dialogfragment.LabelDialogFragment;
import com.best.deskclock.dialogfragment.MaterialTimePickerDialogFragment;
import com.best.deskclock.dialogfragment.SpinnerDatePickerDialogFragment;
import com.best.deskclock.dialogfragment.SpinnerTimePickerDialogFragment;
import com.best.deskclock.dialogfragment.TimeZoneDialogFragment;
import com.best.deskclock.dialogfragment.VibrationPatternDialogFragment;
import com.best.deskclock.dialogfragment.VolumeCrescendoDurationDialogFragment;
import com.best.deskclock.events.Events;
import com.best.deskclock.provider.Alarm;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.provider.ClockContract;
import com.best.deskclock.ringtone.RingtonePickerActivity;
import com.best.deskclock.settings.AlarmDisplayPreviewActivity;
import com.best.deskclock.uicomponents.CustomDialog;
import com.best.deskclock.uicomponents.CustomTooltip;
import com.best.deskclock.uicomponents.toast.CustomToast;
import com.best.deskclock.uidata.UiConfig;
import com.best.deskclock.uidata.UiDataModel;
import com.best.deskclock.utils.AlarmUtils;
import com.best.deskclock.utils.CategoryUtils;
import com.best.deskclock.utils.ClockUtils;
import com.best.deskclock.utils.DeviceUtils;
import com.best.deskclock.utils.FileUtils;
import com.best.deskclock.utils.FormattedTextUtils;
import com.best.deskclock.utils.PermissionUtils;
import com.best.deskclock.utils.RingtoneUtils;
import com.best.deskclock.utils.SdkUtils;
import com.best.deskclock.utils.ThemeUtils;
import com.best.deskclock.utils.Utils;
import com.best.deskclock.utils.WidgetUtils;
import com.best.deskclock.widgets.DigitalAppWidgetProvider;
import com.best.deskclock.widgets.NextAlarmAppWidgetProvider;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.google.android.material.timepicker.MaterialTimePicker;

import java.io.File;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.TimeZone;

public class AlarmEditBottomSheetFragment extends BottomSheetDialogFragment {

    public static final String TAG = "alarm_edit_bottom_sheet";
    private static final String ARG_ALARM = "arg_alarm";
    private static final String ARG_ALARM_ID = "arg_alarm_id";
    private static final String ARG_IS_NEW_ALARM = "arg_is_new_alarm";
    public static final String SCROLL_TO_ALARM_ID = "scroll_to_alarm_id";
    public static final String REQUEST_KEY = "alarm_saved";

    private static final String KEY_SHOW_PAUSE_ALARM_NOTE_DIALOG = "show_pause_alarm_note_dialog";
    private static final String KEY_SHOW_DELETE_ALARM_AFTER_USE_NOTE_DIALOG = "show_delete_alarm_after_use_note_dialog";
    private static final String KEY_SHOW_AUTO_SILENCE_NOTE_DIALOG = "show_auto_silence_note_dialog";
    private static final String KEY_SHOW_SNOOZE_NOTE_DIALOG = "show_snooze_note_dialog";
    private static final String KEY_AUTO_SILENCE_DURATION = "auto_silence_duration";

    private AlarmEditBottomSheetBinding mBinding;
    private boolean mIsFadeTransition;
    private SharedPreferences mPrefs;
    private UiConfig.CardStyle mCardStyleConfig;
    private Locale mLocale;
    private Typeface mGeneralTypeface;
    private Typeface mAlarmFont;
    private Typeface mAlarmBoldTypeface;
    private boolean mIsVibrationEnabled;
    private int mAccentStyle;
    private DisplayMetrics mDisplayMetrics;
    private DataModel mDataModel;
    private UiDataModel mUiDataModel;
    private Alarm mAlarm;
    private Alarm mOriginalAlarm;
    private AlarmUpdateHandler mAlarmUpdateHandler;

    private Drawable mDeleteAlarmAfterUseDrawableStart;
    private Drawable mDeleteAlarmAfterUseDrawableEnd;

    private CharSequence mFormat12;
    private CharSequence mFormat24;
    private boolean mIs24HourFormat;
    private String mMaterialTimePickerStyle;
    private int mFirstDayOfWeek;
    private boolean mIsNewAlarm;
    private boolean mIsDeleted;
    private boolean mCalendarExpanded;
    private InlineCalendarAdapter mInlineCalendarAdapter;
    private com.google.android.material.button.MaterialButtonToggleGroup.OnButtonCheckedListener mDaysOfWeekListener;

    private AlertDialog mActiveDialog = null;
    private boolean mShowPauseAlarmNoteDialog = false;
    private boolean mShowDeleteAlarmAfterUseNoteDialog = false;
    private boolean mShowAutoSilenceNoteDialog = false;
    private boolean mShowSnoozeNoteDialog = false;
    private String mAutoSilenceDuration = null;

    @NonNull
    public static AlarmEditBottomSheetFragment newInstance(@NonNull Alarm alarm, long alarmId, boolean isNewAlarm) {

        final Bundle args = new Bundle();

        args.putParcelable(ARG_ALARM, alarm);
        args.putLong(ARG_ALARM_ID, alarmId);
        args.putBoolean(ARG_IS_NEW_ALARM, isNewAlarm);

        final AlarmEditBottomSheetFragment fragment = new AlarmEditBottomSheetFragment();
        fragment.setArguments(args);
        return fragment;
    }

    public static void show(@NonNull FragmentManager manager, @NonNull AlarmEditBottomSheetFragment fragment) {
        Utils.showDialogFragment(manager, fragment, TAG);
    }

    private final ActivityResultLauncher<Intent> mRingtonePickerLauncher = registerForActivityResult(
        new ActivityResultContracts.StartActivityForResult(), result -> {
            if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                Uri uri = IntentCompat.getParcelableExtra(result.getData(), RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri.class);

                mAlarm.alert = (uri != null) ? uri : RingtoneUtils.RINGTONE_SILENT;

                bindRingtone();
            }
        }
    );

    private final ActivityResultLauncher<Intent> mImagePickerLauncher =
        registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
            if (result.getResultCode() != RESULT_OK) {
                return;
            }

            Intent intent = result.getData();
            final Uri sourceUri = intent == null ? null : intent.getData();
            if (sourceUri == null) {
                return;
            }

            final Context appContext = requireContext().getApplicationContext();

            // Take persistent permission
            appContext.getContentResolver().takePersistableUriPermission(sourceUri, Intent.FLAG_GRANT_READ_URI_PERMISSION);

            String safeTitle = FileUtils.toSafeFileName(
                FILE_SPECIFIC_ALARM_BACKGROUND + "_" + mAlarm.id + "_" + Utils.currentTimeMillis()
            );
            String oldImagePath = mAlarm.backgroundImage;

            AppExecutors.getBackgroundPool().execute(() -> {
                // Delete the old image if it exists
                FileUtils.clearFile(oldImagePath);

                // Copy the new image to the device's protected storage
                Uri copiedUri = FileUtils.copyFileToDeviceProtectedStorage(appContext, sourceUri, safeTitle);

                // Save the new path
                if (copiedUri != null) {
                    mAlarm.backgroundImage = copiedUri.getPath();
                }

                AppExecutors.getMainThread().post(() -> {
                    if (copiedUri != null) {
                        CustomToast.show(appContext, mAccentStyle, mGeneralTypeface, R.string.background_image_toast_message_selected);
                    } else {
                        CustomToast.show(appContext, mAccentStyle, mGeneralTypeface, R.string.image_message_error);
                    }

                    if (!isAdded() || mBinding == null) {
                        return;
                    }

                    if (copiedUri != null) {
                        bindAlarmBackgroundImage();
                        bindBlurIntensity();
                        updateFourthGroup();
                    }
                });
            });
        });

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        mIsNewAlarm = requireArguments().getBoolean(ARG_IS_NEW_ALARM, false);

        mPrefs = getDefaultSharedPreferences(requireContext());
        mIsVibrationEnabled = SettingsDAO.isVibrationsEnabled(mPrefs);
        mIsFadeTransition = SettingsDAO.isFadeTransitionsEnabled(mPrefs);
        mGeneralTypeface = ThemeUtils.loadFont(SettingsDAO.getGeneralFont(mPrefs));
        mAlarmFont = ThemeUtils.loadFont(SettingsDAO.getAlarmFont(mPrefs));
        mAlarmBoldTypeface = ThemeUtils.boldTypeface(SettingsDAO.getAlarmFont(mPrefs));

        mAccentStyle = ThemeUtils.getAccentStyle(requireContext(),
            SettingsDAO.isAutoNightAccentColorEnabled(mPrefs),
            SettingsDAO.getAccentColor(mPrefs),
            SettingsDAO.getNightAccentColor(mPrefs));

        mCardStyleConfig = new UiConfig.CardStyle(
            SettingsDAO.isCardBackgroundDisplayed(mPrefs),
            SettingsDAO.isCardBorderDisplayed(mPrefs),
            SettingsDAO.getDarkMode(mPrefs).equals(AMOLED_DARK_MODE)
        );

        mLocale = Utils.getLocaleFromContext(requireContext());
        mDataModel = DataModel.getDataModel();
        mUiDataModel = UiDataModel.getUiDataModel();
        mDisplayMetrics = getResources().getDisplayMetrics();

        mDeleteAlarmAfterUseDrawableStart = AppCompatResources.getDrawable(requireContext(), R.drawable.ic_clear);
        mDeleteAlarmAfterUseDrawableEnd = AppCompatResources.getDrawable(requireContext(), R.drawable.ic_selector_checkbox);

        mFormat12 = ClockUtils.get12ModeFormat(false, 0.5f, mAlarmBoldTypeface, "sans-serif", Typeface.BOLD, false);
        mFormat24 = ClockUtils.get24ModeFormat(false, false);

        mMaterialTimePickerStyle = SettingsDAO.getMaterialTimePickerStyle(mPrefs);
        mFirstDayOfWeek = SettingsDAO.getFirstDayOfWeek(mPrefs);

        setupFragmentResultListeners();
    }

    @Override
    public void onStart() {
        super.onStart();

        DeskClock activity = (DeskClock) requireActivity();
        DeskClockBinding activityBinding = activity.getDeskClockBinding();

        mAlarmUpdateHandler = new AlarmUpdateHandler(
            requireContext(), mPrefs, mGeneralTypeface, null, activityBinding.contentView, mIsVibrationEnabled);
    }

    @Override
    public void onDestroyView() {
        mAlarmUpdateHandler = null;
        mInlineCalendarAdapter = null;

        mBinding = null;

        super.onDestroyView();
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        // As long as this dialog exists, save its state.
        if (mAlarm != null) {
            outState.putParcelable(ARG_ALARM, mAlarm);
        }

        outState.putBoolean(KEY_SHOW_PAUSE_ALARM_NOTE_DIALOG, mShowPauseAlarmNoteDialog);
        outState.putBoolean(KEY_SHOW_DELETE_ALARM_AFTER_USE_NOTE_DIALOG, mShowDeleteAlarmAfterUseNoteDialog);
        outState.putBoolean(KEY_SHOW_AUTO_SILENCE_NOTE_DIALOG, mShowAutoSilenceNoteDialog);
        outState.putString(KEY_AUTO_SILENCE_DURATION, mAutoSilenceDuration);
        outState.putBoolean(KEY_SHOW_SNOOZE_NOTE_DIALOG, mShowSnoozeNoteDialog);
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        BottomSheetDialog dialog = (BottomSheetDialog) super.onCreateDialog(savedInstanceState);

        Window window = dialog.getWindow();
        if (window != null) {
            // Display within the cutout area
            ThemeUtils.allowDisplayCutout(window);

            // To prevent flickering when a 'MaterialAlertDialog' opens on top of this BottomSheet, remove the background dimming
            // caused by the BottomSheet. The 'MaterialAlertDialog' will handle this dimming.
            window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);

            // Prevent the BottomSheet from moving when the keyboard opens (for example, when editing the alarm label).
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING);
        }

        final Bundle bundleToUse = (savedInstanceState != null) ? savedInstanceState : requireArguments();
        Alarm alarmFromArguments = BundleCompat.getParcelable(bundleToUse, ARG_ALARM, Alarm.class);

        if (alarmFromArguments == null) {
            dismiss();
            return dialog;
        }

        alarmFromArguments.clearPauseIfExpired();

        mOriginalAlarm = new Alarm(alarmFromArguments);
        mAlarm = new Alarm(alarmFromArguments);

        mBinding = AlarmEditBottomSheetBinding.inflate(getLayoutInflater());

        dialog.setContentView(mBinding.getRoot());

        BottomSheetBehavior<?> behavior = dialog.getBehavior();
        behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        behavior.setSkipCollapsed(true);

        bindCustomDragHandleTooltip();

        if (savedInstanceState != null) {
            mShowPauseAlarmNoteDialog = savedInstanceState.getBoolean(KEY_SHOW_PAUSE_ALARM_NOTE_DIALOG);
            mShowDeleteAlarmAfterUseNoteDialog = savedInstanceState.getBoolean(KEY_SHOW_DELETE_ALARM_AFTER_USE_NOTE_DIALOG);
            mShowAutoSilenceNoteDialog = savedInstanceState.getBoolean(KEY_SHOW_AUTO_SILENCE_NOTE_DIALOG);
            mAutoSilenceDuration = savedInstanceState.getString(KEY_AUTO_SILENCE_DURATION);
            mShowSnoozeNoteDialog = savedInstanceState.getBoolean(KEY_SHOW_SNOOZE_NOTE_DIALOG);
        }

        ThemeUtils.applyFontToTextViews(mBinding.getRoot(), mGeneralTypeface);

        if (mAlarm.lock) {
            mBinding.alarmEditContentView.setVisibility(View.GONE);
            mBinding.alarmButtonGroup.setVisibility(View.GONE);

            mBinding.alarmLockView.setVisibility(View.VISIBLE);
            mBinding.alarmLockButtonGroup.setVisibility(View.VISIBLE);

            bindUnlockAlarm();
            bindLockDuplicateButton();
            bindLockPreviewButton();
        } else {
            mBinding.alarmLockView.setVisibility(View.GONE);
            mBinding.alarmLockButtonGroup.setVisibility(View.GONE);

            mBinding.alarmEditContentView.setVisibility(View.VISIBLE);
            mBinding.alarmButtonGroup.setVisibility(View.VISIBLE);

            bindAllAlarmSettings();
        }

        dialog.setOnShowListener(dialogInterface -> {
            BottomSheetDialog d = (BottomSheetDialog) dialogInterface;
            View bottomSheetInternal = d.findViewById(com.google.android.material.R.id.design_bottom_sheet);

            if (bottomSheetInternal != null) {
                bottomSheetInternal.setElevation(dpToPx(12, mDisplayMetrics));

                View parent = (View) bottomSheetInternal.getParent();

                if (parent != null) {
                    WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(parent);
                    int topInset = insets != null
                        ? insets.getInsets(WindowInsetsCompat.Type.statusBars() | WindowInsetsCompat.Type.displayCutout()).top
                        : 0;
                    int availableHeight = parent.getHeight() - topInset;
                    BottomSheetBehavior.from(bottomSheetInternal).setMaxHeight(availableHeight);
                }
            }
        });

        return dialog;
    }

    @Override
    public void onResume() {
        super.onResume();

        boolean isSystem24Hour = mDataModel.is24HourFormat();

        if (mIs24HourFormat != isSystem24Hour) {
            mIs24HourFormat = mDataModel.is24HourFormat();
            mBinding.digitalClock.configure(mIs24HourFormat, mFormat12, mFormat24);
        }

        restoreMaterialTimePickerListener();
        restoreMaterialDatePickerListener();
        restoreMaterialDateRangePickerListener();

        if (mShowPauseAlarmNoteDialog && (mActiveDialog == null || !mActiveDialog.isShowing())) {
            showPauseAlarmNoteDialog();
        } else if (mShowDeleteAlarmAfterUseNoteDialog && (mActiveDialog == null || !mActiveDialog.isShowing())) {
            showDeleteAlarmAfterUseNoteDialog();
        } else if (mShowAutoSilenceNoteDialog && (mActiveDialog == null || !mActiveDialog.isShowing())) {
            showAutoSilenceNoteDialog(mAutoSilenceDuration);
        } else if (mShowSnoozeNoteDialog && (mActiveDialog == null || !mActiveDialog.isShowing())) {
            showSnoozeNoteDialog();
        }
    }

    @Override
    public void onDismiss(@NonNull DialogInterface dialog) {
        if (getActivity() != null && !getActivity().isChangingConfigurations()) {
            saveAlarmSettings();
        }

        // Prevent the search bar from collapsing by ignoring the automatic menu invalidation
        // triggered when the bottom sheet is dismissed.
        if (getActivity() instanceof DeskClock deskClock) {
            deskClock.setIgnoreNextMenuInvalidation(true);
        }

        if (mActiveDialog != null && mActiveDialog.isShowing()) {
            mActiveDialog.dismiss();
            mActiveDialog = null;
        }

        super.onDismiss(dialog);
    }

    private void bindUnlockAlarm() {
        mBinding.unlockAlarmOnOff.setBackground(ThemeUtils.cardBackground(requireContext(), mDisplayMetrics,
            mCardStyleConfig.isBackgroundDisplayed(), mCardStyleConfig.isBorderDisplayed(), mCardStyleConfig.isAmoledDarkMode()));

        mBinding.unlockAlarmOnOff.setChecked(mAlarm.lock);
        mBinding.unlockAlarmOnOff.setOnCheckedChangeListener(null);

        mBinding.unlockAlarmOnOff.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (!isChecked) {
                Utils.performHapticFeedback(buttonView, mIsVibrationEnabled, HapticFeedbackConstantsCompat.VIRTUAL_KEY);

                mAlarm.lock = false;

                mBinding.alarmLockView.setVisibility(View.GONE);
                mBinding.alarmLockButtonGroup.setVisibility(View.GONE);

                mBinding.alarmEditContentView.setVisibility(View.VISIBLE);
                mBinding.alarmButtonGroup.setVisibility(View.VISIBLE);

                bindAllAlarmSettings();
            }
        });
    }

    private void bindAllAlarmSettings() {
        bindClock();
        bindDaysOfWeekButtons();
        bindSelectedDate();
        bindPauseAlarm();
        bindTimeZone();
        bindFirstGroupSpace();
        bindLabel();
        bindCategory();
        bindRingtone();
        bindVibrator();
        bindVibrationPattern();
        bindFlash();
        bindDisableDND();
        bindDeleteAlarmAfterUse();
        bindAutoSilenceValue();
        bindSnoozeDurationValue();
        bindSnoozeDurationNote();
        bindMissedAlarmRepeatLimit();
        bindAlarmHardnessLevel();
        bindCrescendoDuration();
        bindAlarmVolume();
        bindAlarmTask();
        bindThirdGroupSpace();
        bindAlarmBackgroundImage();
        bindBlurIntensity();
        bindLockAlarm();
        bindDeleteButton();
        bindDuplicateButton();
        bindPreviewButton();
        bindSaveButton();

        updateAllGroupBackgrounds();
    }

    private void bindCustomDragHandleTooltip() {
        CharSequence nativeText = mBinding.dragHandle.getContentDescription();
        String tooltipText = nativeText != null ? nativeText.toString() : "";

        TooltipCompat.setTooltipText(mBinding.dragHandle, null);

        mBinding.dragHandle.setOnLongClickListener(v -> {
            if (!tooltipText.isEmpty()) {
                CustomTooltip.showBelow(v, mGeneralTypeface, mDisplayMetrics, tooltipText);
            }

            return true;
        });
    }

    private void bindClock() {
        mIs24HourFormat = mDataModel.is24HourFormat();

        mBinding.digitalClock.configure(mIs24HourFormat, mFormat12, mFormat24);
        mBinding.digitalClock.setBackground(ThemeUtils.pillRippleDrawable(requireContext(), mDisplayMetrics, Color.TRANSPARENT));
        mBinding.digitalClock.setTime(mAlarm.hour, mAlarm.minutes);
        mBinding.digitalClock.setTypeface(mAlarmBoldTypeface);

        mBinding.digitalClock.setOnClickListener(v -> {
            Events.sendAlarmEvent(R.string.action_set_time, R.string.label_deskclock);

            if (mMaterialTimePickerStyle.equals(SPINNER_TIME_PICKER_STYLE)) {
                final SpinnerTimePickerDialogFragment fragment = SpinnerTimePickerDialogFragment.newInstance(mAlarm.hour, mAlarm.minutes);
                SpinnerTimePickerDialogFragment.show(getChildFragmentManager(), fragment);
            } else {
                MaterialTimePickerDialogFragment.show(
                    requireContext(),
                    getChildFragmentManager(),
                    TAG,
                    mAlarm.hour,
                    mAlarm.minutes,
                    mMaterialTimePickerStyle,
                    mAlarmFont,
                    mGeneralTypeface
                );
            }
        });

        mBinding.digitalClock.setOnLongClickListener(v -> {
            Events.sendAlarmEvent(R.string.action_set_delay, R.string.label_deskclock);

            final AlarmDelayPickerDialogFragment fragment = AlarmDelayPickerDialogFragment.newInstance(0, 0);
            AlarmDelayPickerDialogFragment.show(getChildFragmentManager(), fragment);

            return true;
        });
    }

    private void bindDaysOfWeekButtons() {
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        List<Integer> weekdays = SettingsDAO.getWeekdayOrder(mPrefs).getCalendarDays();

        mBinding.repeatDaysGroup.removeAllViews();

        final MaterialButton[] dayButtons = new MaterialButton[7];

        for (int i = 0; i < 7; i++) {
            MaterialButton dayButton = (MaterialButton) inflater.inflate(R.layout.day_button, mBinding.repeatDaysGroup, false);
            int weekday = weekdays.get(i);
            String longWeekday = mUiDataModel.getLongWeekday(weekday);

            dayButton.setId(View.generateViewId());
            dayButton.setTypeface(mGeneralTypeface);
            dayButton.setText(mUiDataModel.getShortWeekday(weekday));
            dayButton.setContentDescription(longWeekday);
            dayButton.setOnLongClickListener(v -> {
                Utils.performHapticFeedback(v, mIsVibrationEnabled, HapticFeedbackConstantsCompat.VIRTUAL_KEY);
                CustomTooltip.showAbove(
                    v, mGeneralTypeface, mDisplayMetrics, FormattedTextUtils.capitalizeFirstLetter(longWeekday, mLocale), false);
                return true;
            });

            mBinding.repeatDaysGroup.addView(dayButton);
            dayButtons[i] = dayButton;

            boolean isChecked = mAlarm.daysOfWeek.isBitOn(weekday);

            if (isChecked) {
                mBinding.repeatDaysGroup.check(dayButton.getId());
            }

            updateDaysOfWeekButtonVisuals(dayButtons[i], isChecked);
        }

        if (mDaysOfWeekListener != null) {
            mBinding.repeatDaysGroup.removeOnButtonCheckedListener(mDaysOfWeekListener);
        }
        mDaysOfWeekListener = (group, checkedId, isChecked) -> {
            for (int i = 0; i < dayButtons.length; i++) {
                if (dayButtons[i].getId() == checkedId) {
                    Utils.performHapticFeedback(dayButtons[i], mIsVibrationEnabled, HapticFeedbackConstantsCompat.VIRTUAL_KEY);

                    int weekday = weekdays.get(i);
                    mAlarm.daysOfWeek = mAlarm.daysOfWeek.setBit(weekday, isChecked);
                    updateDaysOfWeekButtonVisuals(dayButtons[i], isChecked);

                    if (!mAlarm.daysOfWeek.isRepeating()) {
                        mAlarm.pauseStartDate = 0;
                        mAlarm.pauseEndDate = 0;
                        mAlarm.combinedDays = mAlarm.combinedDays.clearDeselected();
                    }

                    if (mAlarm.daysOfWeek.getBits() == mOriginalAlarm.daysOfWeek.getBits()) {
                        // If the user has set the days exactly as they were originally, restore the original date to undo the change
                        // when saving the alarm.
                        mAlarm.year = mOriginalAlarm.year;
                        mAlarm.month = mOriginalAlarm.month;
                        mAlarm.day = mOriginalAlarm.day;
                    } else {
                        // Otherwise, set the date to today.
                        final Calendar now = Calendar.getInstance(mAlarm.getTimeZone());
                        mAlarm.year = now.get(Calendar.YEAR);
                        mAlarm.month = now.get(Calendar.MONTH);
                        mAlarm.day = now.get(Calendar.DAY_OF_MONTH);
                    }

                    bindSelectedDate();
                    bindPauseAlarm();
                    bindDeleteAlarmAfterUse();
                    bindSnoozeDurationNote();
                    if (mInlineCalendarAdapter != null) {
                        mInlineCalendarAdapter.setData(mAlarm.daysOfWeek, mAlarm.combinedDays);
                        updateCalendarSummary();
                        updateCleanupButtonVisibility();
                        updateClearButtonVisibility();
                    }
                    break;
                }
            }
        };
        mBinding.repeatDaysGroup.addOnButtonCheckedListener(mDaysOfWeekListener);
    }

    private void bindSelectedDate() {
        if (!SettingsDAO.getAlarmFeaturesToDisplay(mPrefs).contains(VISIBLE_SCHEDULE_ALARM)) {
            mBinding.scheduleAlarmLayout.setVisibility(GONE);
            mBinding.scheduleAlarmLayout.setOnClickListener(null);
            mBinding.inlineCalendarContainer.getRoot().setVisibility(GONE);
            mBinding.clearAllOverrides.setVisibility(GONE);
            return;
        }

        CombinedDays combinedDays = mAlarm.combinedDays;
        int excluded = combinedDays.getDeselectedDateCount();
        int selected = combinedDays.getSelectedDateCount();
        if (excluded > 0 && selected > 0) {
            mBinding.scheduleAlarm.setText(getString(R.string.dates_overridden_count, excluded, selected));
        } else if (excluded > 0) {
            mBinding.scheduleAlarm.setText(getString(R.string.dates_excluded_only_count, excluded));
        } else if (selected > 0) {
            mBinding.scheduleAlarm.setText(getString(R.string.dates_added_only_count, selected));
        } else {
            mBinding.scheduleAlarm.setText(R.string.schedule_alarm_title);
        }

        mBinding.scheduleAlarmExpandIcon.setRotation(mCalendarExpanded ? 90f : 0f);
        mBinding.inlineCalendarContainer.getRoot().setVisibility(mCalendarExpanded ? VISIBLE : GONE);
        mBinding.scheduleAlarmLayout.setVisibility(VISIBLE);
        mBinding.scheduleAlarmLayout.setOnClickListener(v -> {
            mCalendarExpanded = !mCalendarExpanded;
            bindSelectedDate();
        });

        mBinding.clearAllOverrides.setVisibility(combinedDays.isEmpty() ? GONE : VISIBLE);
        mBinding.clearAllOverrides.setOnClickListener(combinedDays.isEmpty() ? null : v -> {
            mAlarm.combinedDays = mAlarm.combinedDays.clear();
            if (mInlineCalendarAdapter != null) {
                mInlineCalendarAdapter.setData(mAlarm.daysOfWeek, mAlarm.combinedDays);
            }
            bindSelectedDate();
            updateCalendarSummary();
            updateCleanupButtonVisibility();
        });

        if (mCalendarExpanded) {
            setupInlineCalendar();
        }
    }

    private void setupInlineCalendar() {
        Calendar now = Calendar.getInstance(mAlarm.getTimeZone());
        if (mInlineCalendarAdapter == null) {
            int activeColor = MaterialColors.getColor(requireContext(),
                com.google.android.material.R.attr.colorTertiary, Color.BLACK);
            int activeTextColor = MaterialColors.getColor(requireContext(),
                com.google.android.material.R.attr.colorOnTertiary, Color.WHITE);
            int inactiveTextColor = MaterialColors.getColor(requireContext(),
                com.google.android.material.R.attr.colorOnSurfaceVariant, Color.BLACK);

            mInlineCalendarAdapter = new InlineCalendarAdapter(
                now.get(Calendar.YEAR),
                now.get(Calendar.MONTH),
                mAlarm.daysOfWeek,
                mAlarm.combinedDays,
                this::onInlineCalendarDateToggled,
                mFirstDayOfWeek,
                mAlarm.hour,
                mAlarm.minutes,
                mAlarm.getTimeZone(),
                activeColor,
                activeTextColor,
                inactiveTextColor,
                mGeneralTypeface
            );
            mBinding.inlineCalendarContainer.calendarGrid.setLayoutManager(new GridLayoutManager(requireContext(), 7));
            mBinding.inlineCalendarContainer.calendarGrid.setAdapter(mInlineCalendarAdapter);

            mBinding.inlineCalendarContainer.prevMonth.setOnClickListener(v -> moveCalendarMonth(-1));
            mBinding.inlineCalendarContainer.nextMonth.setOnClickListener(v -> moveCalendarMonth(1));
            mBinding.inlineCalendarContainer.prevYear.setOnClickListener(v -> moveCalendarYear(-1));
            mBinding.inlineCalendarContainer.nextYear.setOnClickListener(v -> moveCalendarYear(1));
            mBinding.inlineCalendarContainer.monthYearButton.setOnClickListener(v -> showCalendarYearPicker());
            mBinding.inlineCalendarContainer.homeButton.setOnClickListener(v -> {
                Calendar current = Calendar.getInstance(mAlarm.getTimeZone());
                setCalendarMonth(current.get(Calendar.YEAR), current.get(Calendar.MONTH));
            });
            mBinding.inlineCalendarContainer.dateActionButton.setOnClickListener(v -> launchDateAction());
            mBinding.inlineCalendarContainer.cleanupOverrides.setOnClickListener(v -> cleanupOverrides());
            mBinding.inlineCalendarContainer.calendarSummaryRow.setOnClickListener(v -> cleanupOverrides());
        } else {
            mInlineCalendarAdapter.setData(mAlarm.daysOfWeek, mAlarm.combinedDays);
            mInlineCalendarAdapter.setSchedule(mAlarm.hour, mAlarm.minutes, mAlarm.getTimeZone());
        }

        updateMonthLabel();
        updateCalendarSummary();
        updateCleanupButtonVisibility();
        updateClearButtonVisibility();
    }

    /**
     * Opens a date-entry dialog with explicit add/remove actions and calendar navigation.
     * The text and spinner modes follow the user's existing date-picker preference.
     */
    private void launchDateAction() {
        boolean useSpinner = SettingsDAO.getMaterialDatePickerStyle(mPrefs)
            .equals(SPINNER_DATE_PICKER_STYLE);

        Calendar now = Calendar.getInstance(mAlarm.getTimeZone());
        boolean timePassed = mAlarm.isTimeBeforeOrEqual(now);
        Calendar minimum = Calendar.getInstance(mAlarm.getTimeZone());
        minimum.set(Calendar.HOUR_OF_DAY, 0);
        minimum.set(Calendar.MINUTE, 0);
        minimum.set(Calendar.SECOND, 0);
        minimum.set(Calendar.MILLISECOND, 0);
        if (timePassed) {
            minimum.add(Calendar.DAY_OF_MONTH, 1);
        }
        final int[] pickedDate = {
            minimum.get(Calendar.YEAR),
            minimum.get(Calendar.MONTH),
            minimum.get(Calendar.DAY_OF_MONTH)
        };
        final int minimumYear = pickedDate[0];
        final int minimumMonth = pickedDate[1];
        final int minimumDay = pickedDate[2];
        Calendar pickerMinimum = Calendar.getInstance();
        pickerMinimum.clear();
        pickerMinimum.set(minimumYear, minimumMonth, minimumDay);
        long minimumMillis = pickerMinimum.getTimeInMillis();
        final boolean[] textValid = {true};

        LinearLayout container = new LinearLayout(requireContext());
        container.setOrientation(LinearLayout.VERTICAL);
        int padding = (int) dpToPx(16, mDisplayMetrics);
        container.setPadding(padding, padding / 2, padding, padding / 4);

        MaterialButton add = makeDateActionButton(R.string.date_action_add);
        MaterialButton remove = makeDateActionButton(R.string.date_action_remove);
        MaterialButton goTo = makeDateActionButton(R.string.date_action_go_to);
        MaterialButton close = makeDateActionButton(R.string.dialog_close);

        LinearLayout actionsRow = new LinearLayout(requireContext());
        actionsRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout footerRow = new LinearLayout(requireContext());
        footerRow.setOrientation(LinearLayout.HORIZONTAL);
        int sideMargin = (int) dpToPx(4, mDisplayMetrics);
        int topMargin = (int) dpToPx(4, mDisplayMetrics);
        for (MaterialButton button : new MaterialButton[]{add, remove}) {
            LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            params.setMarginStart(sideMargin);
            params.setMarginEnd(sideMargin);
            button.setLayoutParams(params);
        }
        for (MaterialButton button : new MaterialButton[]{goTo, close}) {
            LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            params.setMarginStart(sideMargin);
            params.setMarginEnd(sideMargin);
            params.topMargin = topMargin;
            button.setLayoutParams(params);
        }
        LinearLayout.LayoutParams actionsParams =
            new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        actionsParams.bottomMargin = (int) dpToPx(8, mDisplayMetrics);
        actionsRow.setLayoutParams(actionsParams);
        actionsRow.addView(add);
        actionsRow.addView(remove);
        footerRow.addView(goTo);
        footerRow.addView(close);

        final AlertDialog[] dialogRef = new AlertDialog[1];

        Runnable refreshActions = () -> {
            boolean valid = useSpinner || textValid[0];
            boolean active = false;
            if (valid) {
                valid = compareDate(pickedDate[0], pickedDate[1], pickedDate[2],
                    minimumYear, minimumMonth, minimumDay) >= 0;
                active = mAlarm.combinedDays.isDateActive(
                    pickedDate[0], pickedDate[1], pickedDate[2], mAlarm.daysOfWeek);
            }
            goTo.setEnabled(valid);
            add.setEnabled(valid && !active);
            remove.setEnabled(valid && active);

            if (dialogRef[0] != null) {
                Calendar picked = Calendar.getInstance();
                picked.clear();
                picked.set(pickedDate[0], pickedDate[1], pickedDate[2]);
                String dateLabel = formatDateActionLabel(picked);
                dialogRef[0].setTitle(getString(R.string.date_action_title, dateLabel));
            }
        };

        if (useSpinner) {
            DatePicker picker = (DatePicker) SpinnerDatePickerBinding.inflate(getLayoutInflater()).getRoot();
            final DatePicker[] activePicker = {picker};
            final int[] lastMonth = {pickedDate[1]};
            final DatePicker.OnDateChangedListener[] listenerHolder = new DatePicker.OnDateChangedListener[1];
            listenerHolder[0] = (view, year, month, day) -> {
                pickedDate[0] = year;
                pickedDate[1] = month;
                pickedDate[2] = day;
                if (month != lastMonth[0]) {
                    lastMonth[0] = month;
                    container.post(() -> {
                        int index = container.indexOfChild(activePicker[0]);
                        if (index < 0) {
                            return;
                        }
                        Calendar selected = Calendar.getInstance();
                        selected.clear();
                        selected.set(year, month, day);
                        DatePicker replacement =
                            (DatePicker) SpinnerDatePickerBinding.inflate(getLayoutInflater()).getRoot();
                        replacement.setMinDate(minimumMillis);
                        replacement.init(selected.get(Calendar.YEAR), selected.get(Calendar.MONTH),
                            selected.get(Calendar.DAY_OF_MONTH), listenerHolder[0]);
                        container.removeViewAt(index);
                        container.addView(replacement, index);
                        activePicker[0] = replacement;
                        clampDatePickerWheels(replacement, minimumYear, minimumMonth, minimumDay, year, month);
                    });
                }
                refreshActions.run();
                clampDatePickerWheels(activePicker[0], minimumYear, minimumMonth, minimumDay, year, month);
            };
            picker.setMinDate(minimumMillis);
            picker.init(pickedDate[0], pickedDate[1], pickedDate[2], listenerHolder[0]);
            container.addView(picker);
            clampDatePickerWheels(picker, minimumYear, minimumMonth, minimumDay,
                pickedDate[0], pickedDate[1]);
        } else {
            String pattern = DateFormat.getBestDateTimePattern(mLocale, "yyyyMMdd");
            EditText input = new EditText(requireContext());
            input.setInputType(InputType.TYPE_CLASS_DATETIME | InputType.TYPE_DATETIME_VARIATION_DATE);
            input.setHint(pattern);
            input.setTypeface(mGeneralTypeface);

            Calendar initial = Calendar.getInstance();
            initial.clear();
            initial.set(pickedDate[0], pickedDate[1], pickedDate[2]);
            input.setText(new java.text.SimpleDateFormat(pattern, mLocale).format(initial.getTime()));
            input.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                }

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {
                }

                @Override
                public void afterTextChanged(Editable text) {
                    textValid[0] = parseDateInput(text.toString(), pattern, pickedDate);
                    refreshActions.run();
                }
            });
            container.addView(input);
        }

        container.addView(actionsRow);
        container.addView(footerRow);
        Calendar initialLabelDate = Calendar.getInstance();
        initialLabelDate.clear();
        initialLabelDate.set(pickedDate[0], pickedDate[1], pickedDate[2]);
        String initialLabel = formatDateActionLabel(initialLabelDate);
        AlertDialog dialog = new AlertDialog.Builder(requireContext())
            .setTitle(getString(R.string.date_action_title, initialLabel))
            .setView(container)
            .create();
        dialogRef[0] = dialog;
        refreshActions.run();

        goTo.setOnClickListener(v -> {
            dialog.dismiss();
            goToDate(pickedDate[0], pickedDate[1]);
        });
        add.setOnClickListener(v -> {
            applyDateAction(pickedDate[0], pickedDate[1], pickedDate[2], true);
            refreshActions.run();
        });
        remove.setOnClickListener(v -> {
            applyDateAction(pickedDate[0], pickedDate[1], pickedDate[2], false);
            refreshActions.run();
        });
        close.setOnClickListener(v -> dialog.dismiss());
        dialog.show();
    }

    private void clampDatePickerWheels(DatePicker picker, int minimumYear, int minimumMonth, int minimumDay,
                                       int pickedYear, int pickedMonth) {
        try {
            Resources systemResources = Resources.getSystem();
            NumberPicker dayPicker = picker.findViewById(systemResources.getIdentifier("day", "id", "android"));
            NumberPicker monthPicker = picker.findViewById(systemResources.getIdentifier("month", "id", "android"));
            NumberPicker yearPicker = picker.findViewById(systemResources.getIdentifier("year", "id", "android"));
            if (dayPicker == null || monthPicker == null || yearPicker == null) {
                return;
            }
            dayPicker.setWrapSelectorWheel(false);
            monthPicker.setWrapSelectorWheel(false);
            yearPicker.setMinValue(minimumYear);
            if (pickedYear != minimumYear || pickedMonth != minimumMonth) {
                return;
            }

            Calendar firstOfMonth = Calendar.getInstance();
            firstOfMonth.clear();
            firstOfMonth.set(pickedYear, pickedMonth, 1);
            dayPicker.setMinValue(minimumDay);
            dayPicker.setMaxValue(firstOfMonth.getActualMaximum(Calendar.DAY_OF_MONTH));
            if (dayPicker.getValue() < minimumDay) {
                dayPicker.setValue(minimumDay);
            }

            String[] monthNames = new java.text.DateFormatSymbols(mLocale).getShortMonths();
            monthPicker.setDisplayedValues(null);
            monthPicker.setMinValue(minimumMonth);
            monthPicker.setMaxValue(11);
            monthPicker.setDisplayedValues(
                java.util.Arrays.copyOfRange(monthNames, minimumMonth, monthPicker.getMaxValue() + 1));
            if (monthPicker.getValue() < minimumMonth) {
                monthPicker.setValue(minimumMonth);
            }
        } catch (RuntimeException ignored) {
            // The framework's spinner internals vary by Android release; the native minimum
            // date remains enforced even when its NumberPickers cannot be adjusted here.
        }
    }

    private boolean parseDateInput(String text, String pattern, int[] out) {
        java.text.SimpleDateFormat parser = new java.text.SimpleDateFormat(pattern, mLocale);
        parser.setLenient(false);
        java.text.ParsePosition position = new java.text.ParsePosition(0);
        java.util.Date parsed = parser.parse(text, position);
        if (parsed == null || position.getIndex() != text.length()) {
            return false;
        }
        Calendar date = Calendar.getInstance();
        date.setTime(parsed);
        out[0] = date.get(Calendar.YEAR);
        out[1] = date.get(Calendar.MONTH);
        out[2] = date.get(Calendar.DAY_OF_MONTH);
        return true;
    }

    private String formatDateActionLabel(Calendar date) {
        String pattern = DateFormat.getBestDateTimePattern(mLocale, "EEEyMMMd");
        return new java.text.SimpleDateFormat(pattern, mLocale).format(date.getTime());
    }

    private MaterialButton makeDateActionButton(@StringRes int textRes) {
        MaterialButton button = new MaterialButton(requireContext(), null,
            com.google.android.material.R.attr.materialButtonOutlinedStyle);
        LinearLayout.LayoutParams params =
            new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = (int) dpToPx(8, mDisplayMetrics);
        button.setLayoutParams(params);
        button.setText(textRes);
        button.setAllCaps(false);
        button.setTypeface(mGeneralTypeface);
        button.setSingleLine(true);
        return button;
    }

    private void applyDateAction(int year, int month, int day, boolean activate) {
        Calendar date = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        date.clear();
        date.set(year, month, day);
        boolean matchesWeekday = mAlarm.daysOfWeek.isBitOn(date.get(Calendar.DAY_OF_WEEK));
        if (mAlarm.daysOfWeek.isRepeating() && matchesWeekday) {
            mAlarm.combinedDays = activate
                ? mAlarm.combinedDays.removeDeselectedDate(year, month, day)
                : mAlarm.combinedDays.addDeselectedDate(year, month, day);
        } else {
            mAlarm.combinedDays = activate
                ? mAlarm.combinedDays.addSelectedDate(year, month, day)
                : mAlarm.combinedDays.removeSelectedDate(year, month, day);
        }
        mInlineCalendarAdapter.setData(mAlarm.daysOfWeek, mAlarm.combinedDays);
        bindSelectedDate();
        updateCalendarSummary();
        updateCleanupButtonVisibility();
        updateClearButtonVisibility();
    }

    private void goToDate(int year, int month) {
        setCalendarMonth(year, month);
    }

    private void onInlineCalendarDateToggled(int year, int month, int day) {
        Calendar now = Calendar.getInstance(mAlarm.getTimeZone());
        if (compareDate(year, month, day, now.get(Calendar.YEAR), now.get(Calendar.MONTH),
            now.get(Calendar.DAY_OF_MONTH)) < 0) {
            return;
        }

        Calendar date = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        date.clear();
        date.set(year, month, day);
        if (mAlarm.daysOfWeek.isBitOn(date.get(Calendar.DAY_OF_WEEK))) {
            mAlarm.combinedDays = mAlarm.combinedDays.toggleDeselectedDate(year, month, day);
        } else {
            mAlarm.combinedDays = mAlarm.combinedDays.toggleSelectedDate(year, month, day);
        }

        mInlineCalendarAdapter.setData(mAlarm.daysOfWeek, mAlarm.combinedDays);
        bindSelectedDate();
        updateCalendarSummary();
        updateCleanupButtonVisibility();
        updateClearButtonVisibility();
    }

    private void cleanupOverrides() {
        mAlarm.combinedDays = mAlarm.combinedDays.cleanup(mAlarm.daysOfWeek);
        if (mInlineCalendarAdapter != null) {
            mInlineCalendarAdapter.setData(mAlarm.daysOfWeek, mAlarm.combinedDays);
        }
        bindSelectedDate();
        updateCalendarSummary();
        updateCleanupButtonVisibility();
        updateClearButtonVisibility();
    }

    private void updateCalendarSummary() {
        CombinedDays days = mAlarm.combinedDays;
        if (days.isEmpty()) {
            mBinding.inlineCalendarContainer.calendarSummary.setText(mAlarm.daysOfWeek.isRepeating()
                ? R.string.no_dates_excluded : R.string.no_dates_selected);
        } else if (days.getSelectedDateCount() > 0 && days.getDeselectedDateCount() > 0) {
            mBinding.inlineCalendarContainer.calendarSummary.setText(getString(
                R.string.dates_summary_added_excluded, days.getSelectedDateCount(), days.getDeselectedDateCount()));
        } else if (days.getSelectedDateCount() > 0) {
            mBinding.inlineCalendarContainer.calendarSummary.setText(getString(
                R.string.dates_summary_added, days.getSelectedDateCount()));
        } else {
            mBinding.inlineCalendarContainer.calendarSummary.setText(getString(
                R.string.dates_summary_excluded, days.getDeselectedDateCount()));
        }
    }

    private void updateCleanupButtonVisibility() {
        if (mBinding != null) {
            boolean hasRedundantOverrides = mAlarm.combinedDays.hasRedundantOverrides(mAlarm.daysOfWeek);
            mBinding.inlineCalendarContainer.cleanupOverrides.setVisibility(hasRedundantOverrides ? VISIBLE : GONE);
            mBinding.inlineCalendarContainer.calendarSummaryRow.setEnabled(hasRedundantOverrides);
            mBinding.inlineCalendarContainer.calendarSummaryRow.setClickable(hasRedundantOverrides);
            mBinding.inlineCalendarContainer.calendarSummaryRow.setFocusable(hasRedundantOverrides);
        }
    }

    private void updateClearButtonVisibility() {
        if (mBinding != null) {
            mBinding.clearAllOverrides.setVisibility(mAlarm.combinedDays.isEmpty() ? GONE : VISIBLE);
        }
    }

    private void moveCalendarMonth(int delta) {
        Calendar displayed = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        displayed.clear();
        displayed.set(mInlineCalendarAdapter.getYear(), mInlineCalendarAdapter.getMonth(), 1);
        displayed.add(Calendar.MONTH, delta);
        Calendar current = Calendar.getInstance(mAlarm.getTimeZone());
        if (compareDate(displayed.get(Calendar.YEAR), displayed.get(Calendar.MONTH), 1,
            current.get(Calendar.YEAR), current.get(Calendar.MONTH), 1) < 0) {
            return;
        }
        if (displayed.get(Calendar.YEAR) > current.get(Calendar.YEAR) + 100) {
            return;
        }
        setCalendarMonth(displayed.get(Calendar.YEAR), displayed.get(Calendar.MONTH));
    }

    private void moveCalendarYear(int delta) {
        int year = mInlineCalendarAdapter.getYear() + delta;
        Calendar current = Calendar.getInstance(mAlarm.getTimeZone());
        int month = mInlineCalendarAdapter.getMonth();
        if (year > current.get(Calendar.YEAR) + 100) {
            return;
        }
        setCalendarMonth(year, month);
    }

    private void setCalendarMonth(int year, int month) {
        if (mInlineCalendarAdapter == null) {
            return;
        }
        Calendar current = Calendar.getInstance(mAlarm.getTimeZone());
        if (compareDate(year, month, 1,
            current.get(Calendar.YEAR), current.get(Calendar.MONTH), 1) < 0) {
            // A year jump or direct date entry can target an earlier month in the current year.
            // Keep the visible calendar anchored at the current month instead of exposing past dates.
            year = current.get(Calendar.YEAR);
            month = current.get(Calendar.MONTH);
        }
        mInlineCalendarAdapter.setMonth(year, month);
        updateMonthLabel();
    }

    private void updateMonthLabel() {
        int year = mInlineCalendarAdapter.getYear();
        int month = mInlineCalendarAdapter.getMonth();
        Calendar displayed = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        displayed.clear();
        displayed.set(year, month, 1);
        String pattern = DateFormat.getBestDateTimePattern(mLocale, "MMMM yyyy");
        mBinding.inlineCalendarContainer.monthYearLabel.setText(
            new java.text.SimpleDateFormat(pattern, mLocale).format(displayed.getTime()));

        Calendar current = Calendar.getInstance(mAlarm.getTimeZone());
        boolean isAfterCurrentMonth = compareDate(year, month, 1,
            current.get(Calendar.YEAR), current.get(Calendar.MONTH), 1) > 0;
        boolean isAfterHorizon = year >= current.get(Calendar.YEAR) + 100;
        mBinding.inlineCalendarContainer.prevMonth.setEnabled(isAfterCurrentMonth);
        mBinding.inlineCalendarContainer.prevYear.setEnabled(isAfterCurrentMonth);
        mBinding.inlineCalendarContainer.nextMonth.setEnabled(!isAfterHorizon);
        mBinding.inlineCalendarContainer.nextYear.setEnabled(!isAfterHorizon);
        mBinding.inlineCalendarContainer.homeButton.setEnabled(isAfterCurrentMonth);
    }

    private void showCalendarYearPicker() {
        Calendar current = Calendar.getInstance(mAlarm.getTimeZone());
        NumberPicker yearPicker = new NumberPicker(requireContext());
        yearPicker.setMinValue(current.get(Calendar.YEAR));
        yearPicker.setMaxValue(current.get(Calendar.YEAR) + 100);
        yearPicker.setValue(mInlineCalendarAdapter.getYear());
        new AlertDialog.Builder(requireContext())
            .setTitle(R.string.select_year)
            .setView(yearPicker)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok, (dialog, which) ->
                setCalendarMonth(yearPicker.getValue(), mInlineCalendarAdapter.getMonth()))
            .show();
    }

    private static int compareDate(int year, int month, int day, int otherYear, int otherMonth, int otherDay) {
        if (year != otherYear) {
            return Integer.compare(year, otherYear);
        }
        if (month != otherMonth) {
            return Integer.compare(month, otherMonth);
        }
        return Integer.compare(day, otherDay);
    }

    private void bindPauseAlarm() {
        if (!SettingsDAO.getAlarmFeaturesToDisplay(mPrefs).contains(VISIBLE_PAUSE_ALARM)) {
            mBinding.pauseAlarmLayout.setVisibility(GONE);
            mBinding.pauseAlarmLayout.setOnClickListener(null);
            mBinding.cancelPauseAlarm.setOnClickListener(null);
            mBinding.pauseAlarmNote.setOnClickListener(null);
            mBinding.pauseAlarmNote.setOnLongClickListener(null);
            return;
        }

        boolean isRepeating = mAlarm.daysOfWeek.isRepeating();

        mBinding.pauseAlarmLayout.setEnabled(isRepeating);
        mBinding.pauseAlarm.setEnabled(isRepeating);

        if (isRepeating && mAlarm.isPauseSet()) {
            String dateRangeStr = AlarmUtils.formatPauseDateRange(requireContext(), mAlarm.pauseStartDate, mAlarm.pauseEndDate);

            mBinding.pauseAlarm.setText(getString(R.string.pause_alarm_range, dateRangeStr));

            mBinding.cancelPauseAlarm.setVisibility(View.VISIBLE);
        } else {
            mBinding.pauseAlarm.setText(R.string.pause_alarm_title);

            mBinding.cancelPauseAlarm.setVisibility(View.GONE);
        }

        View.OnClickListener showMaterialDateRangePicker = v -> DatePickerDialogFragment.showMaterialDateRangePicker(
            getChildFragmentManager(),
            mAlarm,
            mFirstDayOfWeek,
            mGeneralTypeface,
            (start, end) -> {
                mAlarm.pauseStartDate = start;
                mAlarm.pauseEndDate = end;
                bindPauseAlarm();
            }
        );

        View.OnClickListener resetPauseDate = v -> {
            mAlarm.pauseStartDate = 0;
            mAlarm.pauseEndDate = 0;
            bindPauseAlarm();
        };

        mBinding.pauseAlarmLayout.setOnClickListener(isRepeating ? showMaterialDateRangePicker : null);

        mBinding.cancelPauseAlarm.setOnClickListener(isRepeating ? resetPauseDate : null);

        boolean isNoteHidden = mPrefs.getBoolean(KEY_PAUSE_ALARM_NOTE_HIDDEN, false);
        boolean showNoteIcon = !isRepeating && !isNoteHidden;

        mBinding.pauseAlarmNote.setVisibility(showNoteIcon ? VISIBLE : GONE);
        mBinding.pauseAlarmNote.setOnClickListener(showNoteIcon ? v -> showPauseAlarmNoteDialog() : null);
        mBinding.pauseAlarmNote.setOnLongClickListener(showNoteIcon ? this::showInfoTooltip : null);

        mBinding.pauseAlarmLayout.setVisibility(VISIBLE);
    }

    private void bindTimeZone() {
        if (!SettingsDAO.getAlarmFeaturesToDisplay(mPrefs).contains(VISIBLE_TIME_ZONE)) {
            mBinding.timezoneLayout.setVisibility(GONE);
            mBinding.timezoneLayout.setOnClickListener(null);
            return;
        }

        if (TextUtils.isEmpty(mAlarm.timeZone)) {
            mBinding.timezoneValue.setText(getString(R.string.label_default));
        } else {
            long currentTime = Utils.currentTimeMillis();
            boolean isFlagEnabled = SettingsDAO.isCityFlagEnabled(mPrefs);

            TimeZones timeZones = SettingsDAO.getTimeZones(requireContext(), currentTime, isFlagEnabled);
            CharSequence displayName = timeZones.getTimeZoneName(mAlarm.timeZone);

            mBinding.timezoneValue.setText(displayName != null ? displayName : mAlarm.timeZone);
        }

        mBinding.timezoneLayout.setOnClickListener(v -> {
            Events.sendAlarmEvent(R.string.action_set_timezone, R.string.label_deskclock);

            final TimeZoneDialogFragment fragment = TimeZoneDialogFragment.newInstance(mAlarm.timeZone);
            TimeZoneDialogFragment.show(getChildFragmentManager(), fragment);
        });

        mBinding.timezoneLayout.setVisibility(VISIBLE);
    }

    private void bindFirstGroupSpace() {
        if (mBinding.scheduleAlarmLayout.getVisibility() == VISIBLE
            || mBinding.pauseAlarmLayout.getVisibility() == VISIBLE
            || mBinding.timezoneLayout.getVisibility() == VISIBLE) {
            mBinding.firstGroupSpace.setVisibility(VISIBLE);
        } else {
            mBinding.firstGroupSpace.setVisibility(GONE);
        }
    }

    private void bindLabel() {
        final boolean alarmLabelIsEmpty = mAlarm.label == null || mAlarm.label.isEmpty();

        mBinding.editLabel.setText(alarmLabelIsEmpty ? getString(R.string.add_label) : mAlarm.label);

        mBinding.editLabel.setContentDescription(alarmLabelIsEmpty
            ? getString(R.string.no_label_specified)
            : getString(R.string.label_description) + " " + mAlarm.label);

        mBinding.editLabel.setOnClickListener(v -> {
            Events.sendAlarmEvent(R.string.action_set_label, R.string.label_deskclock);

            final LabelDialogFragment fragment = LabelDialogFragment.newInstance(mAlarm.label, mAlarm.syncByLabel);
            LabelDialogFragment.show(getChildFragmentManager(), fragment);
        });
    }

    private void bindCategory() {
        if (!SettingsDAO.areAlarmsSortedByCategory(mPrefs)) {
            mBinding.alarmCategoryLayout.setVisibility(GONE);
            mBinding.alarmCategoryLayout.setOnClickListener(null);
            return;
        }

        Context appContext = requireContext().getApplicationContext();
        ContentResolver cr = appContext.getContentResolver();

        AppExecutors.getDiskIO().execute(() -> {
            boolean hasCustomCategories = false;

            try (Cursor cursor = cr.query(
                ClockContract.CategoryColumns.CONTENT_URI,
                new String[]{ClockContract.CategoryColumns._ID},
                null,
                null,
                null
            )) {
                if (cursor != null && cursor.getCount() > 0) {
                    hasCustomCategories = true;
                }
            }

            final boolean isCategorySelectable = hasCustomCategories;

            AppExecutors.getMainThread().post(() -> {
                if (mBinding == null || !isAdded()) {
                    return;
                }

                if (isCategorySelectable) {
                    updateCategoryText(appContext, cr, mAlarm.categoryIds);

                    mBinding.alarmCategoryLayout.setOnClickListener(v -> {
                        Events.sendAlarmEvent(R.string.action_set_category, R.string.label_deskclock);

                        final CategorySelectionDialogFragment fragment =
                            CategorySelectionDialogFragment.newInstance(mAlarm.categoryIds, false);
                        CategorySelectionDialogFragment.show(getChildFragmentManager(), fragment);
                    });

                    mBinding.alarmCategoryLayout.setVisibility(VISIBLE);
                } else {
                    mBinding.alarmCategoryLayout.setVisibility(GONE);
                    mBinding.alarmCategoryLayout.setOnClickListener(null);

                    mAlarm.categoryIds = new long[]{CategoryUtils.DEFAULT_CATEGORY_ID};
                }
            });
        });
    }

    private void bindRingtone() {
        final String title = DataModel.getDataModel().getRingtoneTitle(mAlarm.alert);
        mBinding.chooseRingtone.setText(title);

        final String description = getString(R.string.ringtone_description);
        mBinding.chooseRingtone.setContentDescription(description + " " + title);

        final Drawable iconRingtone;
        if (RingtoneUtils.RINGTONE_SILENT.equals(mAlarm.alert)) {
            iconRingtone = AppCompatResources.getDrawable(requireContext(), R.drawable.ic_ringtone_silent);
        } else if (RingtoneUtils.isRandomRingtone(mAlarm.alert) || RingtoneUtils.isRandomCustomRingtone(mAlarm.alert)) {
            iconRingtone = AppCompatResources.getDrawable(requireContext(), R.drawable.ic_random);
        } else {
            iconRingtone = AppCompatResources.getDrawable(requireContext(), R.drawable.ic_ringtone);
        }

        mBinding.chooseRingtone.setCompoundDrawablesRelativeWithIntrinsicBounds(iconRingtone, null, null, null);

        mBinding.chooseRingtone.setOnClickListener(v -> {
            Events.sendAlarmEvent(R.string.action_set_ringtone, R.string.label_deskclock);
            final Intent intent = RingtonePickerActivity.createAlarmRingtonePickerIntent(requireContext(), mAlarm);
            mRingtonePickerLauncher.launch(intent);
        });
    }

    private void bindVibrator() {
        if (!DeviceUtils.hasVibrator(requireContext()) || !SettingsDAO.getAlarmFeaturesToDisplay(mPrefs).contains(VISIBLE_ALARM_VIBRATE)) {
            mBinding.vibrateOnOff.setVisibility(GONE);
            mBinding.vibrateOnOff.setOnCheckedChangeListener(null);
            mBinding.vibrationPatternLayout.setVisibility(GONE);
            mBinding.vibrationPatternLayout.setOnClickListener(null);
            return;
        }

        mBinding.vibrateOnOff.setOnCheckedChangeListener(null);
        mBinding.vibrateOnOff.setChecked(mAlarm.vibrate);

        mBinding.vibrateOnOff.setOnCheckedChangeListener((buttonView, isChecked) -> {
            Events.sendAlarmEvent(R.string.action_toggle_vibrate, R.string.label_deskclock);
            mAlarm.vibrate = isChecked;
            bindVibrationPattern();
            updateSecondGroup();
            if (isChecked) {
                Utils.setVibrationTime(requireContext(), mIsVibrationEnabled, 300);
            }
        });

        mBinding.vibrateOnOff.setVisibility(VISIBLE);
    }

    private void bindVibrationPattern() {
        if (!mAlarm.vibrate || !SettingsDAO.getAlarmFeaturesToDisplay(mPrefs).contains(VISIBLE_VIBRATION_PATTERN)) {
            mBinding.vibrationPatternLayout.setVisibility(GONE);
            mBinding.vibrationPatternLayout.setOnClickListener(null);
            return;
        }

        String vibrationPatternText = mAlarm.vibrationPattern;
        switch (vibrationPatternText) {
            case VIBRATION_PATTERN_SOFT -> mBinding.vibrationPatternValue.setText(getString(R.string.vibration_pattern_soft));
            case VIBRATION_PATTERN_STRONG -> mBinding.vibrationPatternValue.setText(getString(R.string.vibration_pattern_strong));
            case VIBRATION_PATTERN_HEARTBEAT -> mBinding.vibrationPatternValue.setText(getString(R.string.vibration_pattern_heartbeat));
            case VIBRATION_PATTERN_ESCALATING -> mBinding.vibrationPatternValue.setText(getString(R.string.vibration_pattern_escalating));
            case VIBRATION_PATTERN_TICK_TOCK -> mBinding.vibrationPatternValue.setText(getString(R.string.vibration_pattern_tick_tock));
            default -> mBinding.vibrationPatternValue.setText(getString(R.string.label_default));
        }

        mBinding.vibrationPatternLayout.setOnClickListener(v -> {
            Events.sendAlarmEvent(R.string.action_set_vibration_pattern, R.string.label_deskclock);

            final VibrationPatternDialogFragment fragment = VibrationPatternDialogFragment.newInstance(mAlarm.vibrationPattern);
            VibrationPatternDialogFragment.show(getChildFragmentManager(), fragment);
        });

        mBinding.vibrationPatternLayout.setVisibility(VISIBLE);
    }

    private void bindFlash() {
        if (!DeviceUtils.hasBackFlash(requireContext()) || !SettingsDAO.getAlarmFeaturesToDisplay(mPrefs).contains(VISIBLE_ALARM_FLASH)) {
            mBinding.flashOnOff.setVisibility(GONE);
            mBinding.flashOnOff.setOnCheckedChangeListener(null);
            return;
        }

        mBinding.flashOnOff.setOnCheckedChangeListener(null);
        mBinding.flashOnOff.setChecked(mAlarm.flash);
        mBinding.flashOnOff.setOnCheckedChangeListener((buttonView, isChecked) -> {
            Utils.performHapticFeedback(buttonView, mIsVibrationEnabled, HapticFeedbackConstantsCompat.VIRTUAL_KEY);
            Events.sendAlarmEvent(R.string.action_toggle_flash, R.string.label_deskclock);
            mAlarm.flash = isChecked;
        });

        mBinding.flashOnOff.setVisibility(VISIBLE);
    }

    private void bindDeleteAlarmAfterUse() {
        if (!SettingsDAO.getAlarmFeaturesToDisplay(mPrefs).contains(VISIBLE_DELETE_OCCASIONAL_ALARM)) {
            mBinding.deleteAlarmAfterUseLayout.setVisibility(GONE);
            mBinding.deleteAlarmAfterUse.setOnCheckedChangeListener(null);
            mBinding.deleteAlarmAfterUseNote.setOnClickListener(null);
            mBinding.deleteAlarmAfterUseNote.setOnLongClickListener(null);
            return;
        }

        final boolean isRepeating = mAlarm.daysOfWeek.isRepeating();
        final boolean isNoteHidden = mPrefs.getBoolean(KEY_DELETE_ALARM_AFTER_USE_NOTE_HIDDEN, false);
        final boolean showNoteIcon = isRepeating && !isNoteHidden;

        mBinding.deleteAlarmAfterUseNote.setVisibility(showNoteIcon ? VISIBLE : GONE);
        mBinding.deleteAlarmAfterUseNote.setOnClickListener(showNoteIcon ? v -> showDeleteAlarmAfterUseNoteDialog() : null);
        mBinding.deleteAlarmAfterUseNote.setOnLongClickListener(showNoteIcon ? this::showInfoTooltip : null);

        mBinding.deleteAlarmAfterUse.setCompoundDrawablesRelativeWithIntrinsicBounds(
            mDeleteAlarmAfterUseDrawableStart,
            null,
            showNoteIcon ? null : mDeleteAlarmAfterUseDrawableEnd,
            null
        );

        mBinding.deleteAlarmAfterUseLayout.setEnabled(!isRepeating);
        mBinding.deleteAlarmAfterUse.setEnabled(!isRepeating);

        mBinding.deleteAlarmAfterUseLayout.setOnClickListener(v -> mBinding.deleteAlarmAfterUse.toggle());

        mBinding.deleteAlarmAfterUse.setOnCheckedChangeListener(null);
        mBinding.deleteAlarmAfterUse.setChecked(!isRepeating && mAlarm.deleteAfterUse);

        mBinding.deleteAlarmAfterUse.setOnCheckedChangeListener((buttonView, isChecked) -> {
            Utils.performHapticFeedback(buttonView, mIsVibrationEnabled, HapticFeedbackConstantsCompat.VIRTUAL_KEY);
            mAlarm.deleteAfterUse = isChecked;
        });

        mBinding.deleteAlarmAfterUseLayout.setVisibility(VISIBLE);
    }

    private void bindDisableDND() {
        if (!PermissionUtils.isDNDPermissionEnabled(requireContext())
            || !SettingsDAO.getAlarmFeaturesToDisplay(mPrefs).contains(VISIBLE_DISABLE_DND)) {
            mBinding.dndOnOff.setVisibility(GONE);
            mBinding.dndOnOff.setOnCheckedChangeListener(null);
            return;
        }

        mBinding.dndOnOff.setOnCheckedChangeListener(null);
        mBinding.dndOnOff.setChecked(mAlarm.disableDND);
        mBinding.dndOnOff.setOnCheckedChangeListener((buttonView, isChecked) -> {
            Utils.performHapticFeedback(buttonView, mIsVibrationEnabled, HapticFeedbackConstantsCompat.VIRTUAL_KEY);
            Events.sendAlarmEvent(R.string.action_toggle_dnd, R.string.label_deskclock);
            mAlarm.disableDND = isChecked;
        });

        mBinding.dndOnOff.setVisibility(VISIBLE);
    }

    private void bindAutoSilenceValue() {
        if (!SettingsDAO.getAlarmFeaturesToDisplay(mPrefs).contains(VISIBLE_AUTO_SILENCE)) {
            mBinding.autoSilenceDurationLayout.setVisibility(GONE);
            mBinding.autoSilenceDurationLayout.setOnClickListener(null);
            mBinding.autoSilenceNote.setOnClickListener(null);
            mBinding.autoSilenceNote.setOnLongClickListener(null);
            return;
        }

        int autoSilenceDuration = mAlarm.autoSilenceDuration;
        boolean hasMathMission = !mAlarm.mathHardnessLevel.equals(DEFAULT_MATH_HARDNESS_LEVEL);

        mBinding.autoSilenceDurationLayout.setEnabled(!hasMathMission);
        mBinding.autoSilenceDurationTitle.setEnabled(!hasMathMission);
        mBinding.autoSilenceDurationValue.setEnabled(!hasMathMission);

        boolean isNoteHidden = mPrefs.getBoolean(KEY_AUTO_SILENCE_NOTE_HIDDEN, false);
        boolean showNoteIcon = hasMathMission && !isNoteHidden;

        mBinding.autoSilenceDurationValue.setVisibility(showNoteIcon ? GONE : VISIBLE);
        mBinding.autoSilenceNote.setVisibility(showNoteIcon ? VISIBLE : GONE);

        if (hasMathMission) {
            String noteText;

            if (autoSilenceDuration == TIMEOUT_NEVER) {
                noteText = getString(R.string.label_never);
            } else {
                int m = Math.max(Math.max(autoSilenceDuration, 0), DEFAULT_AUTO_SILENCE_DURATION) / 60;
                noteText = getResources().getQuantityString(R.plurals.minutes_short, m, m);
            }

            mBinding.autoSilenceNote.setOnClickListener(showNoteIcon ? v -> showAutoSilenceNoteDialog(noteText) : null);
            mBinding.autoSilenceNote.setOnLongClickListener(showNoteIcon ? this::showInfoTooltip : null);

            if (!showNoteIcon) {
                mBinding.autoSilenceDurationValue.setText(noteText);
            }

            mBinding.autoSilenceDurationLayout.setOnClickListener(null);
        } else {
            mBinding.autoSilenceDurationValue.setText(Utils.formatAutoSilenceDurationText(requireContext(), autoSilenceDuration));
            mBinding.autoSilenceNote.setOnClickListener(null);
            mBinding.autoSilenceNote.setOnLongClickListener(null);

            mBinding.autoSilenceDurationLayout.setOnClickListener(v -> {
                Events.sendAlarmEvent(R.string.action_set_auto_silence_duration, R.string.label_deskclock);

                final AutoSilenceDurationDialogFragment fragment =
                    AutoSilenceDurationDialogFragment.newInstance(mAlarm.autoSilenceDuration);

                AutoSilenceDurationDialogFragment.show(getChildFragmentManager(), fragment);
            });
        }

        mBinding.autoSilenceDurationLayout.setVisibility(VISIBLE);
    }

    private void bindSnoozeDurationValue() {
        if (!SettingsDAO.getAlarmFeaturesToDisplay(mPrefs).contains(VISIBLE_SNOOZE_DURATION)) {
            mBinding.snoozeDurationLayout.setVisibility(GONE);
            mBinding.snoozeDurationLayout.setOnClickListener(null);
            return;
        }

        int snoozeDuration = mAlarm.snoozeDuration;

        mBinding.snoozeDurationValue.setText(snoozeDuration == ALARM_SNOOZE_DURATION_DISABLED
            ? getString(R.string.snooze_duration_none)
            : AlarmUtils.getSnoozeText(requireContext(), snoozeDuration, true));

        mBinding.snoozeDurationLayout.setOnClickListener(v -> {
            Events.sendAlarmEvent(R.string.action_set_snooze_duration, R.string.label_deskclock);

            final AlarmSnoozeDurationDialogFragment fragment = AlarmSnoozeDurationDialogFragment.newInstance(mAlarm.snoozeDuration);
            AlarmSnoozeDurationDialogFragment.show(getChildFragmentManager(), fragment);
        });

        mBinding.snoozeDurationLayout.setVisibility(VISIBLE);
    }

    private void bindSnoozeDurationNote() {
        if (mPrefs.getBoolean(KEY_SNOOZE_WARNING_HIDDEN, false)) {
            mBinding.snoozeDurationNote.setVisibility(GONE);
            mBinding.snoozeDurationNote.setOnClickListener(null);
            mBinding.snoozeDurationNote.setOnLongClickListener(null);
            return;
        }

        if (!mAlarm.daysOfWeek.isRepeating() || mAlarm.snoozeDuration < 1440) {
            mBinding.snoozeDurationNote.setVisibility(GONE);
            mBinding.snoozeDurationNote.setOnClickListener(null);
            mBinding.snoozeDurationNote.setOnLongClickListener(null);
            return;
        }

        mBinding.snoozeDurationNote.setOnClickListener(v -> showSnoozeNoteDialog());
        mBinding.snoozeDurationNote.setOnLongClickListener(this::showInfoTooltip);
        mBinding.snoozeDurationNote.setVisibility(VISIBLE);
    }

    private void bindMissedAlarmRepeatLimit() {
        if (!SettingsDAO.getAlarmFeaturesToDisplay(mPrefs).contains(VISIBLE_MISSED_ALARM_REPEAT_LIMIT)
            || mAlarm.autoSilenceDuration == TIMEOUT_NEVER
            || mAlarm.snoozeDuration == ALARM_SNOOZE_DURATION_DISABLED) {
            mBinding.missedAlarmRepeatLimitLayout.setVisibility(GONE);
            mBinding.missedAlarmRepeatLimitLayout.setOnClickListener(null);
            return;
        }

        int missedAlarmRepeatLimit = mAlarm.missedAlarmRepeatLimit;

        switch (missedAlarmRepeatLimit) {
            case 0 -> mBinding.missedAlarmRepeatLimitValue.setText(getString(R.string.label_never));
            case 1 -> mBinding.missedAlarmRepeatLimitValue.setText(getString(R.string.missed_alarm_repeat_limit_1_time));
            case 3 -> mBinding.missedAlarmRepeatLimitValue.setText(getString(R.string.missed_alarm_repeat_limit_3_times));
            case 5 -> mBinding.missedAlarmRepeatLimitValue.setText(getString(R.string.missed_alarm_repeat_limit_5_times));
            case 10 -> mBinding.missedAlarmRepeatLimitValue.setText(getString(R.string.missed_alarm_repeat_limit_10_times));
            default -> mBinding.missedAlarmRepeatLimitValue.setText(getString(R.string.label_indefinitely));
        }

        mBinding.missedAlarmRepeatLimitLayout.setOnClickListener(v -> {
            Events.sendAlarmEvent(R.string.action_set_missed_alarm_repeat_limit, R.string.label_deskclock);

            final AlarmMissedRepeatLimitDialogFragment fragment =
                AlarmMissedRepeatLimitDialogFragment.newInstance(mAlarm.missedAlarmRepeatLimit);

            AlarmMissedRepeatLimitDialogFragment.show(getChildFragmentManager(), fragment);
        });

        mBinding.missedAlarmRepeatLimitLayout.setVisibility(VISIBLE);
    }

    private void bindAlarmHardnessLevel() {
        if (!SettingsDAO.getAlarmFeaturesToDisplay(mPrefs).contains(VISIBLE_MATH_HARDNESS_LEVEL)) {
            mBinding.mathHardnessLevelLayout.setVisibility(GONE);
            mBinding.mathHardnessLevelLayout.setOnClickListener(null);
            return;
        }

        String mathHardnessLevelText = mAlarm.mathHardnessLevel;
        switch (mathHardnessLevelText) {
            case MATH_HARDNESS_LEVEL_EASY -> mBinding.mathHardnessLevelValue.setText(getString(R.string.math_hardness_level_easy));
            case MATH_HARDNESS_LEVEL_NORMAL -> mBinding.mathHardnessLevelValue.setText(getString(R.string.math_hardness_level_normal));
            case MATH_HARDNESS_LEVEL_HARD -> mBinding.mathHardnessLevelValue.setText(getString(R.string.math_hardness_level_hard));
            default -> mBinding.mathHardnessLevelValue.setText(getString(R.string.label_off));
        }

        mBinding.mathHardnessLevelLayout.setOnClickListener(v -> {
            Events.sendAlarmEvent(R.string.action_set_math_hardness_level, R.string.label_deskclock);

            final AlarmMathHardnessLevelDialogFragment fragment =
                AlarmMathHardnessLevelDialogFragment.newInstance(mAlarm.mathHardnessLevel);
            AlarmMathHardnessLevelDialogFragment.show(getChildFragmentManager(), fragment);
        });

        mBinding.mathHardnessLevelLayout.setVisibility(VISIBLE);
    }

    private void bindCrescendoDuration() {
        if (!SettingsDAO.getAlarmFeaturesToDisplay(mPrefs).contains(VISIBLE_CRESCENDO_DURATION)) {
            mBinding.crescendoDurationLayout.setVisibility(GONE);
            mBinding.crescendoDurationLayout.setOnClickListener(null);
            return;
        }

        int crescendoDuration = mAlarm.crescendoDuration;

        mBinding.crescendoDurationValue.setText(Utils.formatCrescendoDurationText(requireContext(), crescendoDuration));

        mBinding.crescendoDurationLayout.setOnClickListener(v -> {
            Events.sendAlarmEvent(R.string.action_set_crescendo_duration, R.string.label_deskclock);

            final VolumeCrescendoDurationDialogFragment fragment =
                VolumeCrescendoDurationDialogFragment.newInstance(mAlarm.crescendoDuration);

            VolumeCrescendoDurationDialogFragment.show(getChildFragmentManager(), fragment);
        });

        mBinding.crescendoDurationLayout.setVisibility(VISIBLE);
    }

    private void bindAlarmVolume() {
        if (!SettingsDAO.getAlarmFeaturesToDisplay(mPrefs).contains(VISIBLE_VOLUME)) {
            mBinding.alarmVolumeLayout.setVisibility(GONE);
            mBinding.alarmVolumeLayout.setOnClickListener(null);
            return;
        }

        final AudioManager audioManager = requireContext().getApplicationContext().getSystemService(AudioManager.class);
        final int maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM);
        final int currentVolume = Math.min(mAlarm.alarmVolume, maxVolume);

        int volumePercent = (int) (((float) currentVolume / maxVolume) * 100);
        String formatted = String.format(mLocale, "%d%%", volumePercent);
        mBinding.alarmVolumeValue.setText(formatted);

        Drawable icon = AppCompatResources.getDrawable(requireContext(), volumePercent < 50
            ? R.drawable.ic_volume_down
            : R.drawable.ic_volume_up);

        if (icon != null) {
            mBinding.alarmVolumeTitle.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, null, null, null);
        }

        mBinding.alarmVolumeLayout.setOnClickListener(v -> {
            Events.sendAlarmEvent(R.string.action_set_alarm_volume, R.string.label_deskclock);

            final AlarmVolumeDialogFragment fragment = AlarmVolumeDialogFragment.newInstance(mAlarm.alarmVolume, mAlarm.alert);
            AlarmVolumeDialogFragment.show(getChildFragmentManager(), fragment);
        });

        mBinding.alarmVolumeLayout.setVisibility(VISIBLE);
    }

    private void bindAlarmTask() {
        if (!SettingsDAO.getAlarmFeaturesToDisplay(mPrefs).contains(VISIBLE_TASK)) {
            mBinding.taskLayout.setVisibility(GONE);
            mBinding.taskLayout.setOnClickListener(null);
            return;
        }

        if (!TextUtils.isEmpty(mAlarm.taskName)) {
            mBinding.taskValue.setText(mAlarm.taskName);
        } else if (!TextUtils.isEmpty(mAlarm.taskUrl)) {
            mBinding.taskValue.setText(mAlarm.taskUrl);
        } else {
            mBinding.taskValue.setText(R.string.label_off);
        }

        mBinding.taskLayout.setOnClickListener(v -> {
            Events.sendAlarmEvent(R.string.action_set_alarm_task, R.string.label_deskclock);

            final AlarmTaskDialogFragment fragment = AlarmTaskDialogFragment.newInstance(mAlarm.taskName, mAlarm.taskUrl);
            AlarmTaskDialogFragment.show(getChildFragmentManager(), fragment);
        });

        mBinding.taskLayout.setVisibility(VISIBLE);
    }

    private void bindThirdGroupSpace() {
        if (mBinding.autoSilenceDurationLayout.getVisibility() == VISIBLE
            || mBinding.snoozeDurationLayout.getVisibility() == VISIBLE
            || mBinding.missedAlarmRepeatLimitLayout.getVisibility() == VISIBLE
            || mBinding.mathHardnessLevelLayout.getVisibility() == VISIBLE
            || mBinding.crescendoDurationLayout.getVisibility() == VISIBLE
            || mBinding.alarmVolumeLayout.getVisibility() == VISIBLE
            || mBinding.taskLayout.getVisibility() == VISIBLE) {
            mBinding.thirdGroupSpace.setVisibility(VISIBLE);
        } else {
            mBinding.thirdGroupSpace.setVisibility(GONE);
        }
    }

    private void bindAlarmBackgroundImage() {
        if (!SettingsDAO.getAlarmFeaturesToDisplay(mPrefs).contains(VISIBLE_BACKGROUND_IMAGE)) {
            mBinding.alarmBackgroundImageLayout.setVisibility(GONE);
            mBinding.alarmBackgroundImageLayout.setOnClickListener(null);
            mBinding.alarmBackgroundImageButton.setOnClickListener(null);
            return;
        }

        mBinding.alarmBackgroundImageLayout.setOnClickListener(v -> {
            Events.sendAlarmEvent(R.string.action_set_background_image, R.string.label_deskclock);
            FileUtils.selectFile(mImagePickerLauncher, false);
        });

        mBinding.alarmBackgroundImageLayout.setVisibility(VISIBLE);

        if (TextUtils.isEmpty(mAlarm.backgroundImage)) {
            mBinding.alarmBackgroundImageButton.setVisibility(GONE);
            mBinding.alarmBackgroundImageButton.setOnClickListener(null);
        } else {
            mBinding.alarmBackgroundImageButton.setOnClickListener(v -> {
                Utils.performHapticFeedback(v, mIsVibrationEnabled, HapticFeedbackConstantsCompat.VIRTUAL_KEY);

                final Context appContext = requireContext().getApplicationContext();
                final int style = mAccentStyle;
                final Typeface font = mGeneralTypeface;

                FileUtils.deleteCustomFile(appContext, style, font, mAlarm.backgroundImage, false);
                mAlarm.backgroundImage = DEFAULT_ALARM_BACKGROUND_IMAGE;
                bindAlarmBackgroundImage();
                bindBlurIntensity();
                updateFourthGroup();
            });

            mBinding.alarmBackgroundImageButton.setVisibility(VISIBLE);
        }
    }

    private void bindBlurIntensity() {
        final boolean hasGlobalImage = !TextUtils.isEmpty(SettingsDAO.getAlarmBackgroundImage(mPrefs));
        final boolean hasSpecificImage = !TextUtils.isEmpty(mAlarm.backgroundImage);

        if (SdkUtils.isBeforeAndroid12()
            || !SettingsDAO.getAlarmFeaturesToDisplay(mPrefs).contains(VISIBLE_BACKGROUND_IMAGE)
            || (!hasGlobalImage && !hasSpecificImage)) {
            mBinding.alarmBlurIntensityLayout.setVisibility(GONE);
            mBinding.alarmBlurIntensityLayout.setOnClickListener(null);
            return;
        }

        int blurIntensity = mAlarm.blurIntensity;

        if (blurIntensity == DEFAULT_BLUR_INTENSITY) {
            mBinding.alarmBlurIntensityValue.setText(R.string.label_none);
        } else {
            mBinding.alarmBlurIntensityValue.setText(String.valueOf(blurIntensity));
        }

        Drawable icon = AppCompatResources.getDrawable(requireContext(), blurIntensity == DEFAULT_BLUR_INTENSITY
            ? R.drawable.ic_blur_off
            : blurIntensity < 50
              ? R.drawable.ic_blur_decrease
              : R.drawable.ic_blur_increase
        );

        if (icon != null) {
            mBinding.alarmBlurIntensityTitle.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, null, null, null);
        }

        mBinding.alarmBlurIntensityLayout.setOnClickListener(v -> {
            Events.sendAlarmEvent(R.string.action_set_blur_intensity, R.string.label_deskclock);

            final BlurIntensityDialogFragment fragment = BlurIntensityDialogFragment.newInstance(mAlarm.blurIntensity);
            BlurIntensityDialogFragment.show(getChildFragmentManager(), fragment);
        });

        mBinding.alarmBlurIntensityLayout.setVisibility(VISIBLE);
    }

    private void bindLockAlarm() {
        if (!SettingsDAO.getAlarmFeaturesToDisplay(mPrefs).contains(VISIBLE_LOCK)) {
            mBinding.lockAlarmOnOff.setVisibility(GONE);
            mBinding.lockAlarmOnOff.setOnCheckedChangeListener(null);
            return;
        }

        mBinding.lockAlarmOnOff.setChecked(mAlarm.lock);
        mBinding.lockAlarmOnOff.setOnCheckedChangeListener(null);

        mBinding.lockAlarmOnOff.setOnCheckedChangeListener((buttonView, isChecked) -> {
            Utils.performHapticFeedback(buttonView, mIsVibrationEnabled, HapticFeedbackConstantsCompat.VIRTUAL_KEY);
            mAlarm.lock = isChecked;
        });

        mBinding.lockAlarmOnOff.setVisibility(VISIBLE);
    }

    private void bindDeleteButton() {
        mBinding.deleteButton.setOnClickListener(v -> {
            Utils.performHapticFeedback(v, mIsVibrationEnabled, HapticFeedbackConstantsCompat.VIRTUAL_KEY);
            mIsDeleted = true;
            Events.sendAlarmEvent(R.string.action_delete, R.string.label_deskclock);
            mAlarmUpdateHandler.asyncDeleteAlarm(mAlarm);
            dismiss();
        });

        mBinding.deleteButton.setOnLongClickListener(v -> {
            CustomTooltip.showAbove(v, mGeneralTypeface, mDisplayMetrics, getString(R.string.delete), false);
            return true;
        });
    }

    private void bindDuplicateButton() {
        duplicateAlarm(mBinding.duplicateButton);
    }

    private void bindLockDuplicateButton() {
        duplicateAlarm(mBinding.lockDuplicateButton);
    }

    private void bindPreviewButton() {
        previewAlarm(mBinding.previewButton);
    }

    private void bindLockPreviewButton() {
        previewAlarm(mBinding.lockPreviewButton);
    }

    private void bindSaveButton() {
        mBinding.saveButton.setOnClickListener(v -> {
            Utils.performHapticFeedback(v, mIsVibrationEnabled, HapticFeedbackConstantsCompat.VIRTUAL_KEY);

            Events.sendAlarmEvent(R.string.action_save, R.string.label_deskclock);

            dismiss();
        });

        mBinding.saveButton.setOnLongClickListener(v -> {
            CustomTooltip.showAbove(v, mGeneralTypeface, mDisplayMetrics, getString(R.string.save), false);
            return true;
        });
    }

    // ********************
    // ** HELPER METHODS **
    // ********************

    private void setupFragmentResultListeners() {
        FragmentManager childFragmentManager = getChildFragmentManager();

        childFragmentManager.setFragmentResultListener(MaterialTimePickerDialogFragment.REQUEST_KEY, this,
            (requestKey, bundle) -> {
                int h = bundle.getInt(MaterialTimePickerDialogFragment.BUNDLE_KEY_HOURS);
                int m = bundle.getInt(MaterialTimePickerDialogFragment.BUNDLE_KEY_MINUTES);
                applyTime(h, m, false);
            });

        childFragmentManager.setFragmentResultListener(SpinnerTimePickerDialogFragment.REQUEST_KEY, this,
            (requestKey, bundle) -> {
                int h = bundle.getInt(SpinnerTimePickerDialogFragment.BUNDLE_KEY_HOURS);
                int m = bundle.getInt(SpinnerTimePickerDialogFragment.BUNDLE_KEY_MINUTES);
                applyTime(h, m, false);
            });

        childFragmentManager.setFragmentResultListener(AlarmDelayPickerDialogFragment.REQUEST_KEY, this,
            (requestKey, bundle) -> {
                int h = bundle.getInt(AlarmDelayPickerDialogFragment.BUNDLE_KEY_HOURS);
                int m = bundle.getInt(AlarmDelayPickerDialogFragment.BUNDLE_KEY_MINUTES);
                applyDelay(h, m);
            });

        childFragmentManager.setFragmentResultListener(SpinnerDatePickerDialogFragment.REQUEST_KEY, this,
            (requestKey, bundle) -> {
                int year = bundle.getInt(SpinnerDatePickerDialogFragment.BUNDLE_KEY_YEAR);
                int month = bundle.getInt(SpinnerDatePickerDialogFragment.BUNDLE_KEY_MONTH);
                int day = bundle.getInt(SpinnerDatePickerDialogFragment.BUNDLE_KEY_DAY);

                applyDate(year, month, day);
            });

        childFragmentManager.setFragmentResultListener(CategorySelectionDialogFragment.REQUEST_KEY, this,
            (requestKey, result) -> {
              mAlarm.categoryIds = result.getLongArray(CategorySelectionDialogFragment.RESULT_CATEGORY_IDS);

                bindCategory();
            });

        childFragmentManager.setFragmentResultListener(TimeZoneDialogFragment.REQUEST_KEY, this,
            (requestKey, bundle) -> {
                boolean wasNotSpecified = !mAlarm.isSpecifiedDate();

                mAlarm.timeZone = bundle.getString(TimeZoneDialogFragment.RESULT_TIMEZONE, "");
                if (mInlineCalendarAdapter != null) {
                    mInlineCalendarAdapter.setSchedule(mAlarm.hour, mAlarm.minutes, mAlarm.getTimeZone());
                }

                // If the alarm has no specified date or if the date is outdated,
                // its year, month, and day are updated to match "Today" in the new country.
                if (wasNotSpecified || mAlarm.isDateInThePast()) {
                    Calendar now = Calendar.getInstance(mAlarm.getTimeZone());
                    mAlarm.year = now.get(Calendar.YEAR);
                    mAlarm.month = now.get(Calendar.MONTH);
                    mAlarm.day = now.get(Calendar.DAY_OF_MONTH);

                    bindSelectedDate();
                }

                bindTimeZone();
            });

        childFragmentManager.setFragmentResultListener(LabelDialogFragment.REQUEST_KEY, this,
            (requestKey, bundle) -> {
                mAlarm.label = bundle.getString(LabelDialogFragment.RESULT_LABEL);
                mAlarm.syncByLabel = bundle.getBoolean(LabelDialogFragment.RESULT_SYNC, false);
                bindLabel();
            });

        childFragmentManager.setFragmentResultListener(VibrationPatternDialogFragment.REQUEST_KEY, this,
            (requestKey, bundle) -> {
                String selectedPattern = bundle.getString(VibrationPatternDialogFragment.RESULT_PATTERN_KEY);
                if (selectedPattern != null) {
                    mAlarm.vibrationPattern = selectedPattern;
                    bindVibrationPattern();
                }
            });

        childFragmentManager.setFragmentResultListener(AutoSilenceDurationDialogFragment.REQUEST_KEY, this,
            (requestKey, bundle) -> {
                mAlarm.autoSilenceDuration = bundle.getInt(AutoSilenceDurationDialogFragment.AUTO_SILENCE_DURATION_VALUE);
                bindAutoSilenceValue();
                bindMissedAlarmRepeatLimit();
                updateThirdGroup();
            });

        childFragmentManager.setFragmentResultListener(AlarmSnoozeDurationDialogFragment.REQUEST_KEY, this,
            (requestKey, bundle) -> {
                mAlarm.snoozeDuration = bundle.getInt(AlarmSnoozeDurationDialogFragment.ALARM_SNOOZE_DURATION_VALUE);
                bindSnoozeDurationValue();
                bindSnoozeDurationNote();
                bindMissedAlarmRepeatLimit();
                updateThirdGroup();
            });

        childFragmentManager.setFragmentResultListener(AlarmMissedRepeatLimitDialogFragment.REQUEST_KEY, this,
            (requestKey, bundle) -> {
                mAlarm.missedAlarmRepeatLimit = bundle.getInt(AlarmMissedRepeatLimitDialogFragment.RESULT_MISSED_REPEAT_LIMIT);
                bindMissedAlarmRepeatLimit();
            });

        childFragmentManager.setFragmentResultListener(AlarmMathHardnessLevelDialogFragment.REQUEST_KEY, this,
            (requestKey, bundle) -> {
                mAlarm.mathHardnessLevel = bundle.getString(AlarmMathHardnessLevelDialogFragment.RESULT_MATH_HARDNESS_LEVEL);
                bindAlarmHardnessLevel();
                bindAutoSilenceValue();
            });

        childFragmentManager.setFragmentResultListener(VolumeCrescendoDurationDialogFragment.REQUEST_KEY, this,
            (requestKey, bundle) -> {
                mAlarm.crescendoDuration = bundle.getInt(VolumeCrescendoDurationDialogFragment.VOLUME_CRESCENDO_DURATION_VALUE);
                bindCrescendoDuration();
            });

        childFragmentManager.setFragmentResultListener(AlarmVolumeDialogFragment.REQUEST_KEY, this,
            (requestKey, bundle) -> {
                mAlarm.alarmVolume = bundle.getInt(AlarmVolumeDialogFragment.RESULT_VOLUME_VALUE);
                bindAlarmVolume();
            });

        childFragmentManager.setFragmentResultListener(AlarmTaskDialogFragment.REQUEST_KEY, this,
            (requestKey, bundle) -> {
                mAlarm.taskName = bundle.getString(AlarmTaskDialogFragment.RESULT_NAME);
                mAlarm.taskUrl = bundle.getString(AlarmTaskDialogFragment.RESULT_URL);
                bindAlarmTask();
            });

        childFragmentManager.setFragmentResultListener(BlurIntensityDialogFragment.REQUEST_KEY, this,
            (requestKey, bundle) -> {
                mAlarm.blurIntensity = bundle.getInt(BlurIntensityDialogFragment.RESULT_BLUR_INTENSITY_VALUE);
                bindBlurIntensity();
            });
    }

    /**
     * Restores the positive button click listener for the Material time picker.
     *
     * <p>This ensures that the time selection callback is not lost and remains
     * functional after a configuration change, such as a screen rotation.</p>
     */
    private void restoreMaterialTimePickerListener() {
        Fragment fragment = getChildFragmentManager().findFragmentByTag(TAG);

        if (fragment instanceof MaterialTimePicker materialTimePicker) {
            materialTimePicker.clearOnPositiveButtonClickListeners();

            materialTimePicker.addOnPositiveButtonClickListener(dialog -> {
                Bundle result = new Bundle();
                result.putInt(MaterialTimePickerDialogFragment.BUNDLE_KEY_HOURS, materialTimePicker.getHour());
                result.putInt(MaterialTimePickerDialogFragment.BUNDLE_KEY_MINUTES, materialTimePicker.getMinute());

                getChildFragmentManager().setFragmentResult(MaterialTimePickerDialogFragment.REQUEST_KEY, result);
            });
        }
    }

    /**
     * Restores the positive button click listener for the single date Material picker.
     *
     * <p>This prevents the dialog's confirmation button from becoming unresponsive
     * if the device is rotated while the picker is open.</p>
     */
    private void restoreMaterialDatePickerListener() {
        Fragment fragment = getChildFragmentManager().findFragmentByTag(DatePickerDialogFragment.TAG_DATE_PICKER);

        if (fragment instanceof MaterialDatePicker) {
            @SuppressWarnings("unchecked")
            MaterialDatePicker<Long> materialDatePicker = (MaterialDatePicker<Long>) fragment;

            materialDatePicker.clearOnPositiveButtonClickListeners();

            materialDatePicker.addOnPositiveButtonClickListener(selection -> {
                Calendar calendar = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
                calendar.setTimeInMillis(selection);

                applyDate(
                    calendar.get(Calendar.YEAR),
                    calendar.get(Calendar.MONTH),
                    calendar.get(Calendar.DAY_OF_MONTH)
                );
            });
        }
    }

    /**
     * Restores the positive button click listener for the Material date range picker.
     *
     * <p>This guarantees that the selected start and end dates are properly captured
     * and processed, even if a configuration change occurs while the dialog is visible.</p>
     */
    private void restoreMaterialDateRangePickerListener() {
        Fragment fragment = getChildFragmentManager().findFragmentByTag(DatePickerDialogFragment.TAG_DATE_RANGE_PICKER);

        if (fragment instanceof MaterialDatePicker) {
            @SuppressWarnings("unchecked")
            MaterialDatePicker<Pair<Long, Long>> materialDatePicker = (MaterialDatePicker<Pair<Long, Long>>) fragment;

            materialDatePicker.clearOnPositiveButtonClickListeners();

            materialDatePicker.addOnPositiveButtonClickListener(selection -> {
                if (selection.first != null && selection.second != null) {
                    mAlarm.pauseStartDate = selection.first;
                    mAlarm.pauseEndDate = selection.second;
                    bindPauseAlarm();
                }
            });
        }
    }

    private void applyDelay(int hoursToAdd, int minutesToAdd) {
        Calendar alarmTime = Calendar.getInstance(mAlarm.getTimeZone());
        alarmTime.add(Calendar.HOUR_OF_DAY, hoursToAdd);
        alarmTime.add(Calendar.MINUTE, minutesToAdd);

        applyTime(alarmTime.get(Calendar.HOUR_OF_DAY), alarmTime.get(Calendar.MINUTE), true);
    }

    private void applyTime(int hour, int minute, boolean isFromDelay) {
        mAlarm.hour = hour;
        mAlarm.minutes = minute;
        if (mInlineCalendarAdapter != null) {
            mInlineCalendarAdapter.setSchedule(hour, minute, mAlarm.getTimeZone());
        }

        if (isFromDelay) {
            mAlarm.daysOfWeek = Weekdays.fromBits(0);
        }

        Calendar currentCalendar = Calendar.getInstance(mAlarm.getTimeZone());

        // Necessary when an existing alarm has been created in the past, and it is not enabled.
        // Even if the date is not specified, it is saved in AlarmInstance; we need to make
        // sure that the date is not in the past when changing time, in which case we reset
        // to the current date (an alarm cannot be scheduled in the past).
        // This is due to the change in the code made with commit : 6ac23cf.
        // Fix https://github.com/BlackyHawky/Clock/issues/299
        boolean mustResetDate = mAlarm.isDateInThePast() || (isFromDelay && mAlarm.isSpecifiedDate());

        if (mustResetDate) {
            mAlarm.year = currentCalendar.get(Calendar.YEAR);
            mAlarm.month = currentCalendar.get(Calendar.MONTH);
            mAlarm.day = currentCalendar.get(Calendar.DAY_OF_MONTH);

            bindSelectedDate();
        }

        if (isFromDelay) {
            bindDaysOfWeekButtons();
            bindDeleteAlarmAfterUse();
        }

        bindClock();
    }

    private void applyDate(int year, int month, int day) {
        if (mAlarm.daysOfWeek.isRepeating()) {
            mAlarm.daysOfWeek = Weekdays.NONE;
        }

        if (mAlarm.isPauseSet()) {
            mAlarm.pauseStartDate = 0;
            mAlarm.pauseEndDate = 0;
        }

        mAlarm.year = year;
        mAlarm.month = month;
        mAlarm.day = day;

        bindSelectedDate();
        bindDaysOfWeekButtons();
        bindPauseAlarm();
        bindDeleteAlarmAfterUse();
    }

    private void updateDaysOfWeekButtonVisuals(@NonNull MaterialButton dayButton, boolean isSelected) {
        final int backgroundColor = isSelected
            ? MaterialColors.getColor(requireContext(), com.google.android.material.R.attr.colorTertiary, Color.BLACK)
            : Color.TRANSPARENT;

        final ColorStateList strokeColor = ColorStateList.valueOf(MaterialColors.getColor(requireContext(), isSelected
            ? com.google.android.material.R.attr.colorTertiary
            : com.google.android.material.R.attr.colorOnSurfaceVariant, Color.BLACK)
        );

        final int textColor = MaterialColors.getColor(requireContext(), isSelected
            ? com.google.android.material.R.attr.colorSurfaceContainerLowest
            : com.google.android.material.R.attr.colorOnSurfaceVariant, Color.BLACK);

        dayButton.setBackgroundTintList(ColorStateList.valueOf(backgroundColor));
        dayButton.setStrokeColor(strokeColor);
        dayButton.setTextColor(textColor);
    }

    private void updateCategoryText(@NonNull Context appContext, @NonNull ContentResolver contentResolver, long[] categoryIds) {
        if (categoryIds == null || categoryIds.length == 0) {
            mBinding.categoryValue.setText(R.string.label_default);
            mAlarm.categoryIds = new long[]{CategoryUtils.DEFAULT_CATEGORY_ID};
            return;
        }

        AppExecutors.getDiskIO().execute(() -> {
            List<String> names = new ArrayList<>();
            List<String> queryIds = new ArrayList<>();
            boolean hasDefault = false;

            // Separate the "0" (Default) ID from the actual IDs stored in the database.
            for (long id : categoryIds) {
                if (id == CategoryUtils.DEFAULT_CATEGORY_ID) {
                    hasDefault = true;
                } else {
                    queryIds.add(String.valueOf(id));
                }
            }

            if (hasDefault) {
                names.add(appContext.getString(R.string.label_default));
            }

            // If there are custom categories, retrieve them all in a single query.
            if (!queryIds.isEmpty()) {
                StringBuilder placeholders = new StringBuilder();
                for (int i = 0; i < queryIds.size(); i++) {
                    placeholders.append("?");
                    if (i < queryIds.size() - 1) {
                        placeholders.append(",");
                    }
                }

                try (Cursor cursor = contentResolver.query(
                    ClockContract.CategoryColumns.CONTENT_URI,
                    new String[]{ClockContract.CategoryColumns.NAME},
                    ClockContract.CategoryColumns._ID + " IN (" + placeholders + ")",
                    queryIds.toArray(new String[0]),
                    ClockContract.CategoryColumns.SORT_ORDER + " ASC" // Respect the sort order
                )) {
                    if (cursor != null && cursor.moveToFirst()) {
                        int nameIndex = cursor.getColumnIndexOrThrow(ClockContract.CategoryColumns.NAME);
                        do {
                            names.add(cursor.getString(nameIndex));
                        } while (cursor.moveToNext());
                    }
                }
            }

            // Assemble the final text (e.g., "Default, Work, Sport")
            final String finalNames = TextUtils.join(", ", names);

            AppExecutors.getMainThread().post(() -> {
                if (mBinding != null && isAdded()) {
                    if (names.isEmpty()) {
                        mBinding.categoryValue.setText(R.string.label_default);
                        mAlarm.categoryIds = new long[]{CategoryUtils.DEFAULT_CATEGORY_ID};
                    } else {
                        mBinding.categoryValue.setText(finalNames);
                    }
                }
            });
        });
    }

    private void duplicateAlarm(@NonNull View view) {
        view.setOnClickListener(v -> {
            Utils.performHapticFeedback(v, mIsVibrationEnabled, HapticFeedbackConstantsCompat.VIRTUAL_KEY);

            Events.sendAlarmEvent(R.string.action_duplicate, R.string.label_deskclock);

            Alarm duplicatedAlarm = new Alarm(mAlarm);
            duplicatedAlarm.id = Alarm.INVALID_ID;
            duplicatedAlarm.instanceState = AlarmInstance.SILENT_STATE;
            duplicatedAlarm.combinedDays = duplicatedAlarm.combinedDays.cleanup(duplicatedAlarm.daysOfWeek);
            final AlarmUpdateHandler localUpdateHandler = mAlarmUpdateHandler;

            if (!TextUtils.isEmpty(duplicatedAlarm.backgroundImage) &&
                duplicatedAlarm.backgroundImage.contains(FILE_SPECIFIC_ALARM_BACKGROUND)) {

                final Context appContext = requireContext().getApplicationContext();

                AppExecutors.getBackgroundPool().execute(() -> {
                    File sourceFile = new File(duplicatedAlarm.backgroundImage);

                    if (sourceFile.exists()) {
                        String safeTitle = FileUtils.toSafeFileName(
                            FILE_SPECIFIC_ALARM_BACKGROUND + "_dup_" + Utils.currentTimeMillis()
                        );
                        Uri copiedUri = FileUtils.copyFileToDeviceProtectedStorage(appContext, Uri.fromFile(sourceFile), safeTitle);

                        if (copiedUri != null) {
                            duplicatedAlarm.backgroundImage = copiedUri.getPath();
                        } else {
                            duplicatedAlarm.backgroundImage = DEFAULT_ALARM_BACKGROUND_IMAGE;
                        }
                    } else {
                        duplicatedAlarm.backgroundImage = DEFAULT_ALARM_BACKGROUND_IMAGE;
                    }

                    if (localUpdateHandler != null) {
                        localUpdateHandler.asyncAddAlarm(duplicatedAlarm);
                    }
                });
            } else {
                if (localUpdateHandler != null) {
                    localUpdateHandler.asyncAddAlarm(duplicatedAlarm);
                }
            }

            dismiss();
        });

        view.setOnLongClickListener(v -> {
            CustomTooltip.showAbove(v, mGeneralTypeface, mDisplayMetrics, getString(android.R.string.copy), false);
            return true;
        });
    }

    private void previewAlarm(@NonNull View view) {
        view.setOnClickListener(v -> {
            Utils.performHapticFeedback(v, mIsVibrationEnabled, HapticFeedbackConstantsCompat.VIRTUAL_KEY);

            Intent previewIntent = new Intent(requireContext(), AlarmDisplayPreviewActivity.class);
            previewIntent.putExtra(AlarmUtils.EXTRA_PREVIEW_HOUR, mAlarm.hour);
            previewIntent.putExtra(AlarmUtils.EXTRA_PREVIEW_MINUTE, mAlarm.minutes);
            previewIntent.putExtra(AlarmUtils.EXTRA_PREVIEW_LABEL, mAlarm.label);
            previewIntent.putExtra(AlarmUtils.EXTRA_PREVIEW_SNOOZE_LENGTH, mAlarm.snoozeDuration);
            previewIntent.putExtra(AlarmUtils.EXTRA_PREVIEW_VIBRATE, mAlarm.vibrate);
            previewIntent.putExtra(AlarmUtils.EXTRA_PREVIEW_VIBRATION_PATTERN, mAlarm.vibrationPattern);
            previewIntent.putExtra(AlarmUtils.EXTRA_PREVIEW_FLASH, mAlarm.flash);
            previewIntent.putExtra(AlarmUtils.EXTRA_PREVIEW_DELETE_AFTER_USE, !mAlarm.daysOfWeek.isRepeating() && mAlarm.deleteAfterUse);
            previewIntent.putExtra(AlarmUtils.EXTRA_PREVIEW_BACKGROUND_IMAGE, mAlarm.backgroundImage);
            previewIntent.putExtra(AlarmUtils.EXTRA_PREVIEW_BLUR_INTENSITY, mAlarm.blurIntensity);
            previewIntent.putExtra(AlarmUtils.EXTRA_PREVIEW_MATH_HARDNESS_LEVEL, mAlarm.mathHardnessLevel);

            if (RingtoneUtils.RINGTONE_SILENT.equals(mAlarm.alert)) {
                previewIntent.putExtra(AlarmUtils.EXTRA_PREVIEW_RINGTONE, "");
            } else {
                previewIntent.putExtra(AlarmUtils.EXTRA_PREVIEW_RINGTONE, mAlarm.alert.toString());
            }

            ThemeUtils.startActivityWithTransition(requireContext(), previewIntent, mIsFadeTransition);
        });

        view.setOnLongClickListener(v -> {
            CustomTooltip.showAbove(v, mGeneralTypeface, mDisplayMetrics, getString(R.string.preview_title), false);
            return true;
        });
    }

    private void saveAlarmSettings() {
        if (mIsDeleted || mAlarm == null || mOriginalAlarm == null) {
            return;
        }

        mAlarm.combinedDays = mAlarm.combinedDays.cleanup(mAlarm.daysOfWeek);
        Alarm originalSchedule = new Alarm(mOriginalAlarm);
        originalSchedule.combinedDays = originalSchedule.combinedDays.cleanup(originalSchedule.daysOfWeek);
        boolean timeChanged = mAlarm.hasTimeChanged(originalSchedule);
        boolean minorFieldsChanged = mAlarm.hasMinorFieldsChanged(mOriginalAlarm)
            || !mAlarm.combinedDays.equals(mOriginalAlarm.combinedDays);
        boolean pauseChanged = mAlarm.pauseStartDate != mOriginalAlarm.pauseStartDate || mAlarm.pauseEndDate != mOriginalAlarm.pauseEndDate;
        boolean isNewAlarmCreated = mIsNewAlarm && mAlarm.enabled;

        if (!timeChanged && !minorFieldsChanged) {
            if (isNewAlarmCreated) {
                mAlarmUpdateHandler.asyncUpdateAlarm(mAlarm, true, false);
            }
            return;
        }

        boolean updateWidgets = !Objects.equals(mAlarm.label, mOriginalAlarm.label);
        boolean minorUpdate = !timeChanged;
        boolean popToast = timeChanged || isNewAlarmCreated;

        if (timeChanged) {
            mAlarm.enabled = true;
            mAlarm.fixDateIfPast();
            if (!mAlarm.combinedDays.isEmpty()) {
                mAlarm.combinedDays = mAlarm.combinedDays
                    .removePastDates(mAlarm.hour, mAlarm.minutes, mAlarm.getTimeZone())
                    .clearDismissed();
            }
        }

        if (pauseChanged && mAlarm.syncByLabel) {
            mAlarmUpdateHandler.asyncSyncPauseForAlarmsWithSameLabel(mAlarm);

            if (popToast && mAlarm.label != null && !mAlarm.label.trim().isEmpty()) {
                mAlarmUpdateHandler.useSyncToastForLabel(mAlarm.label);
            }
        }

        AlarmVisualCache.invalidate(mAlarm.id);

        mAlarmUpdateHandler.asyncUpdateAlarm(mAlarm, popToast, minorUpdate);

        if (isAdded()) {
            Bundle result = new Bundle();
            result.putLong(SCROLL_TO_ALARM_ID, mAlarm.id);
            getParentFragmentManager().setFragmentResult(REQUEST_KEY, result);
        }

        if (updateWidgets) {
            Context appContext = requireContext().getApplicationContext();

            if (WidgetDAO.isNextAlarmDisplayedOnDigitalWidget(mPrefs) && WidgetDAO.isNextAlarmTitleDisplayedOnDigitalWidget(mPrefs)) {
                WidgetUtils.updateWidget(appContext, DigitalAppWidgetProvider.class);
            }

            WidgetUtils.updateWidget(appContext, NextAlarmAppWidgetProvider.class);
        }
    }

    private void updateSecondGroup() {
        ThemeUtils.applyExpressiveBackgroundsToGroup(
            requireContext(),
            mDisplayMetrics,
            mCardStyleConfig.isBackgroundDisplayed(),
            mCardStyleConfig.isBorderDisplayed(),
            mCardStyleConfig.isAmoledDarkMode(),
            mBinding.vibrateOnOff,
            mBinding.vibrationPatternLayout,
            mBinding.flashOnOff,
            mBinding.deleteAlarmAfterUseLayout,
            mBinding.dndOnOff
        );
    }

    private void updateThirdGroup() {
        ThemeUtils.applyExpressiveBackgroundsToGroup(
            requireContext(),
            mDisplayMetrics,
            mCardStyleConfig.isBackgroundDisplayed(),
            mCardStyleConfig.isBorderDisplayed(),
            mCardStyleConfig.isAmoledDarkMode(),
            mBinding.autoSilenceDurationLayout,
            mBinding.snoozeDurationLayout,
            mBinding.missedAlarmRepeatLimitLayout,
            mBinding.mathHardnessLevelLayout,
            mBinding.crescendoDurationLayout,
            mBinding.alarmVolumeLayout,
            mBinding.taskLayout
        );
    }

    private void updateFourthGroup() {
        ThemeUtils.applyExpressiveBackgroundsToGroup(
            requireContext(),
            mDisplayMetrics,
            mCardStyleConfig.isBackgroundDisplayed(),
            mCardStyleConfig.isBorderDisplayed(),
            mCardStyleConfig.isAmoledDarkMode(),
            mBinding.alarmBackgroundImageLayout,
            mBinding.alarmBlurIntensityLayout
        );
    }

    private void updateFifthGroup() {
        ThemeUtils.applyExpressiveBackgroundsToGroup(
            requireContext(),
            mDisplayMetrics,
            mCardStyleConfig.isBackgroundDisplayed(),
            mCardStyleConfig.isBorderDisplayed(),
            mCardStyleConfig.isAmoledDarkMode(),
            mBinding.lockAlarmOnOff
        );
    }

    private void updateAllGroupBackgrounds() {
        ThemeUtils.applyExpressiveBackgroundsToGroup(
            requireContext(),
            mDisplayMetrics,
            mCardStyleConfig.isBackgroundDisplayed(),
            mCardStyleConfig.isBorderDisplayed(),
            mCardStyleConfig.isAmoledDarkMode(),
            mBinding.scheduleAlarmLayout,
            mBinding.pauseAlarmLayout,
            mBinding.timezoneLayout
        );

        ThemeUtils.applyExpressiveBackgroundsToGroup(
            requireContext(),
            mDisplayMetrics,
            mCardStyleConfig.isBackgroundDisplayed(),
            mCardStyleConfig.isBorderDisplayed(),
            mCardStyleConfig.isAmoledDarkMode(),
            mBinding.editLabel,
            mBinding.alarmCategoryLayout,
            mBinding.chooseRingtone
        );

        updateSecondGroup();

        updateThirdGroup();

        updateFourthGroup();

        updateFifthGroup();
    }

    private void showPauseAlarmNoteDialog() {
        mShowPauseAlarmNoteDialog = true;

        mActiveDialog = CustomDialog.create(
            requireContext(),
            null,
            AppCompatResources.getDrawable(requireContext(), R.drawable.ic_help),
            getString(R.string.info),
            getString(R.string.pause_alarm_info_message),
            null,
            getString(android.R.string.ok),
            null,
            null,
            null,
            getString(R.string.do_not_show_again),
            (d, w) -> {
                mPrefs.edit().putBoolean(KEY_PAUSE_ALARM_NOTE_HIDDEN, true).apply();
                bindPauseAlarm();
            },
            (alertDialog -> alertDialog.setOnDismissListener(d -> mShowPauseAlarmNoteDialog = false)),
            CustomDialog.SoftInputMode.NONE
        );

        mActiveDialog.show();
    }

    private void showDeleteAlarmAfterUseNoteDialog() {
        mShowDeleteAlarmAfterUseNoteDialog = true;

        mActiveDialog = CustomDialog.create(
            requireContext(),
            null,
            AppCompatResources.getDrawable(requireContext(), R.drawable.ic_help),
            getString(R.string.info),
            getString(R.string.delete_occasional_alarm_after_use_info_message),
            null,
            getString(android.R.string.ok),
            null,
            null,
            null,
            getString(R.string.do_not_show_again),
            (d, w) -> {
                mPrefs.edit().putBoolean(KEY_DELETE_ALARM_AFTER_USE_NOTE_HIDDEN, true).apply();
                bindDeleteAlarmAfterUse();
            },
            (alertDialog -> alertDialog.setOnDismissListener(d -> mShowDeleteAlarmAfterUseNoteDialog = false)),
            CustomDialog.SoftInputMode.NONE
        );

        mActiveDialog.show();
    }

    private void showAutoSilenceNoteDialog(@NonNull String silenceAfterDuration) {
        mShowAutoSilenceNoteDialog = true;
        mAutoSilenceDuration = silenceAfterDuration;

        mActiveDialog = CustomDialog.create(
            requireContext(),
            null,
            AppCompatResources.getDrawable(requireContext(), R.drawable.ic_help),
            getString(R.string.info),
            getString(R.string.auto_silence_info_message, silenceAfterDuration),
            null,
            getString(android.R.string.ok),
            null,
            null,
            null,
            getString(R.string.do_not_show_again),
            (d, w) -> {
                mPrefs.edit().putBoolean(KEY_AUTO_SILENCE_NOTE_HIDDEN, true).apply();
                bindAutoSilenceValue();
            },
            (alertDialog -> alertDialog.setOnDismissListener(d -> {
                mShowAutoSilenceNoteDialog = false;
                mAutoSilenceDuration = null;
            })),
            CustomDialog.SoftInputMode.NONE
        );

        mActiveDialog.show();
    }

    private void showSnoozeNoteDialog() {
        mShowSnoozeNoteDialog = true;

        mActiveDialog = CustomDialog.create(
            requireContext(),
            null,
            AppCompatResources.getDrawable(requireContext(), R.drawable.ic_error_outlined),
            getString(R.string.info),
            getString(R.string.snooze_warning_message),
            null,
            getString(android.R.string.ok),
            null,
            null,
            null,
            getString(R.string.do_not_show_again),
            (d, w) -> {
                mPrefs.edit().putBoolean(KEY_SNOOZE_WARNING_HIDDEN, true).apply();
                bindSnoozeDurationNote();
            },
            (alertDialog -> alertDialog.setOnDismissListener(d -> mShowSnoozeNoteDialog = false)),
            CustomDialog.SoftInputMode.NONE
        );

        mActiveDialog.show();
    }

    @SuppressWarnings("SameReturnValue")
    private boolean showInfoTooltip(@NonNull View view) {
        CustomTooltip.showAbove(view, mGeneralTypeface, mDisplayMetrics, getString(R.string.info), false);
        return true;
    }

}
