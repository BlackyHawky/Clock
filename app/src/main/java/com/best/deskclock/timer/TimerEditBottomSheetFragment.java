// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.timer;

import static android.app.Activity.RESULT_OK;
import static android.view.View.GONE;
import static android.view.View.INVISIBLE;
import static android.view.View.VISIBLE;
import static androidx.core.util.TypedValueCompat.dpToPx;
import static com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences;
import static com.best.deskclock.settings.PreferencesDefaultValues.*;

import android.app.Dialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.util.DisplayMetrics;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.content.ContextCompat;
import androidx.core.content.IntentCompat;
import androidx.core.os.BundleCompat;
import androidx.core.view.HapticFeedbackConstantsCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.FragmentManager;

import com.best.deskclock.R;
import com.best.deskclock.data.DataModel;
import com.best.deskclock.data.SettingsDAO;
import com.best.deskclock.data.Timer;
import com.best.deskclock.data.TimerCategory;
import com.best.deskclock.databinding.TimerEditBottomSheetBinding;
import com.best.deskclock.dialogfragment.AutoSilenceDurationDialogFragment;
import com.best.deskclock.dialogfragment.CategorySelectionDialogFragment;
import com.best.deskclock.dialogfragment.LabelDialogFragment;
import com.best.deskclock.dialogfragment.TimerButtonDialogFragment;
import com.best.deskclock.dialogfragment.TimerSetNewDurationDialogFragment;
import com.best.deskclock.dialogfragment.VibrationPatternDialogFragment;
import com.best.deskclock.dialogfragment.VolumeCrescendoDurationDialogFragment;
import com.best.deskclock.events.Events;
import com.best.deskclock.ringtone.RingtonePickerActivity;
import com.best.deskclock.uicomponents.CustomTooltip;
import com.best.deskclock.uidata.UiConfig;
import com.best.deskclock.utils.CategoryUtils;
import com.best.deskclock.utils.DeviceUtils;
import com.best.deskclock.utils.RingtoneUtils;
import com.best.deskclock.utils.ThemeUtils;
import com.best.deskclock.utils.Utils;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.color.MaterialColors;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class TimerEditBottomSheetFragment extends BottomSheetDialogFragment {

    public static final String TAG = "timer_edit_bottom_sheet";
    private static final String ARG_TIMER_TAG = "arg_timer_tag";
    private static final String ARG_TIMER_ID = "arg_timer_id";
    private static final String STATE_TIMER_TIME_TEXT = "state_timer_time_text";
    private static final String STATE_TIMER_LABEL = "state_timer_label";
    private static final String STATE_ADD_TIME_BUTTON_VALUE = "state_add_time_button_value";
    private static final String STATE_REMOVE_TIME_BUTTON_VALUE = "state_remove_time_button_value";
    private static final String STATE_TIMER_RINGTONE_URI = "state_timer_ringtone_uri";
    private static final String STATE_VIBRATE = "state_vibrate";
    private static final String STATE_VIBRATION_PATTERN = "state_vibration_pattern";
    private static final String STATE_FLASH_ON = "state_flash_on";
    private static final String STATE_TURN_OFF_MEDIA = "state_turn_off_media";
    private static final String STATE_DELETE_AFTER_USE = "state_delete_after_use";
    private static final String STATE_TIMER_AUTO_SILENCE = "state_timer_auto_silence";
    private static final String STATE_VOLUME_CRESCENDO_DURATION = "state_volume_crescendo_duration";
    private static final String STATE_CATEGORY_IDS = "state_category_ids";

    private TimerEditBottomSheetBinding mBinding;

    private DataModel mDataModel;
    private SharedPreferences mPrefs;
    private boolean mHasVibrator;
    private boolean mHasBackFlash;
    private UiConfig.CardStyle mCardStyleConfig;
    private Typeface mGeneralTypeface;
    private Typeface mTimerBoldTypeface;
    private DisplayMetrics mDisplayMetrics;
    private Set<String> mTimerFeaturesToDisplay;
    private Integer mNoBackGroundColor;
    private boolean mIsVibrationEnabled;
    private boolean mIsFadeTransition;

    private int mTimerId;
    private long mTimerTimeText;
    private String mTimerLabel;
    private int mAddTimeButtonValue;
    private int mRemoveTimeButtonValue;
    private Uri mTimerRingtoneUri;
    private boolean mVibrate;
    private String mVibrationPattern;
    private boolean mFlashOn;
    private boolean mTurnOffMedia;
    private boolean mDeleteAfterUse;
    private int mTimerAutoSilence;
    private int mVolumeCrescendoDuration;
    private long[] mCategoryIds;

    private boolean mIsDeleted;

    @NonNull
    public static TimerEditBottomSheetFragment newInstance(int timerId, @Nullable String tag) {

        final Bundle args = new Bundle();

        args.putInt(ARG_TIMER_ID, timerId);
        args.putString(ARG_TIMER_TAG, tag);

        final TimerEditBottomSheetFragment fragment = new TimerEditBottomSheetFragment();
        fragment.setArguments(args);
        return fragment;
    }

    public static void show(@NonNull FragmentManager manager, @NonNull TimerEditBottomSheetFragment fragment) {
        Utils.showDialogFragment(manager, fragment, TAG);
    }

    private final ActivityResultLauncher<Intent> mRingtonePickerLauncher = registerForActivityResult(
        new ActivityResultContracts.StartActivityForResult(), result -> {
            if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                Uri uri = IntentCompat.getParcelableExtra(result.getData(), RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri.class);

                mTimerRingtoneUri = (uri != null) ? uri : RingtoneUtils.RINGTONE_SILENT;

                bindRingtone();
            }
        }
    );

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        mDataModel = DataModel.getDataModel();
        mPrefs = getDefaultSharedPreferences(requireContext());
        mHasVibrator = DeviceUtils.hasVibrator(requireContext());
        mHasBackFlash = DeviceUtils.hasBackFlash(requireContext());
        mGeneralTypeface = ThemeUtils.loadFont(SettingsDAO.getGeneralFont(mPrefs));
        mTimerBoldTypeface = ThemeUtils.boldTypeface(SettingsDAO.getTimerDurationFont(mPrefs));
        mDisplayMetrics = getResources().getDisplayMetrics();
        mTimerFeaturesToDisplay = SettingsDAO.getTimerFeaturesToDisplay(mPrefs);
        mIsVibrationEnabled = SettingsDAO.isVibrationsEnabled(mPrefs);
        mIsFadeTransition = SettingsDAO.isFadeTransitionEnabled(mPrefs);

        mCardStyleConfig = new UiConfig.CardStyle(
            SettingsDAO.isCardBackgroundDisplayed(mPrefs),
            SettingsDAO.isCardBorderDisplayed(mPrefs),
            SettingsDAO.getDarkMode(mPrefs).equals(AMOLED_DARK_MODE),
            dpToPx(4, mDisplayMetrics),
            dpToPx(18, mDisplayMetrics),
            MaterialColors.getColor(requireContext(), com.google.android.material.R.attr.colorSurface, Color.BLACK),
            MaterialColors.getColor(requireContext(), android.R.attr.colorBackground, Color.BLACK),
            Color.BLACK,
            ColorStateList.valueOf(ContextCompat.getColor(requireContext(), R.color.ripple_color_primary)),
            (int) dpToPx(2, mDisplayMetrics),
            MaterialColors.getColor(requireContext(), androidx.appcompat.R.attr.colorPrimary, Color.BLACK)
        );

        mNoBackGroundColor = MaterialColors.getColor(
            requireContext(), com.google.android.material.R.attr.colorSurfaceContainerLowest, Color.BLACK);

        setupFragmentResultListeners();
    }

    @Override
    public void onDestroyView() {
        mBinding = null;

        super.onDestroyView();
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        // As long as this dialog exists, save its state.
        if (mTimerId != -1) {
            outState.putInt(ARG_TIMER_ID, mTimerId);
            outState.putLong(STATE_TIMER_TIME_TEXT, mTimerTimeText);
            outState.putString(STATE_TIMER_LABEL, mTimerLabel);
            outState.putInt(STATE_ADD_TIME_BUTTON_VALUE, mAddTimeButtonValue);
            outState.putInt(STATE_REMOVE_TIME_BUTTON_VALUE, mRemoveTimeButtonValue);
            outState.putParcelable(STATE_TIMER_RINGTONE_URI, mTimerRingtoneUri);
            outState.putBoolean(STATE_VIBRATE, mVibrate);
            outState.putString(STATE_VIBRATION_PATTERN, mVibrationPattern);
            outState.putBoolean(STATE_FLASH_ON, mFlashOn);
            outState.putBoolean(STATE_DELETE_AFTER_USE, mDeleteAfterUse);
            outState.putBoolean(STATE_TURN_OFF_MEDIA, mTurnOffMedia);
            outState.putInt(STATE_TIMER_AUTO_SILENCE, mTimerAutoSilence);
            outState.putInt(STATE_VOLUME_CRESCENDO_DURATION, mVolumeCrescendoDuration);
            outState.putLongArray(STATE_CATEGORY_IDS, mCategoryIds);
        }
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

            // Prevent the BottomSheet from moving when the keyboard opens (for example, when editing the timer label).
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING);
        }

        final Bundle bundleToUse = (savedInstanceState != null) ? savedInstanceState : requireArguments();
        mTimerId = bundleToUse.getInt(ARG_TIMER_ID, -1);
        Timer timer = getTimer();

        if (mTimerId == -1 || timer == null) {
            dismiss();
            return super.onCreateDialog(savedInstanceState);
        }

        if (savedInstanceState != null) {
            mTimerTimeText = savedInstanceState.getLong(STATE_TIMER_TIME_TEXT);
            mTimerLabel = savedInstanceState.getString(STATE_TIMER_LABEL);
            mAddTimeButtonValue = savedInstanceState.getInt(STATE_ADD_TIME_BUTTON_VALUE);
            mRemoveTimeButtonValue = savedInstanceState.getInt(STATE_REMOVE_TIME_BUTTON_VALUE);
            mTimerRingtoneUri = BundleCompat.getParcelable(savedInstanceState, STATE_TIMER_RINGTONE_URI, Uri.class);
            mVibrate = savedInstanceState.getBoolean(STATE_VIBRATE);
            mVibrationPattern = savedInstanceState.getString(STATE_VIBRATION_PATTERN);
            mFlashOn = savedInstanceState.getBoolean(STATE_FLASH_ON);
            mTurnOffMedia = savedInstanceState.getBoolean(STATE_TURN_OFF_MEDIA);
            mDeleteAfterUse = savedInstanceState.getBoolean(STATE_DELETE_AFTER_USE);
            mTimerAutoSilence = savedInstanceState.getInt(STATE_TIMER_AUTO_SILENCE);
            mVolumeCrescendoDuration = savedInstanceState.getInt(STATE_VOLUME_CRESCENDO_DURATION);
            mCategoryIds = savedInstanceState.getLongArray(STATE_CATEGORY_IDS);
            if (mCategoryIds == null || mCategoryIds.length == 0) {
                mCategoryIds = new long[]{CategoryUtils.DEFAULT_CATEGORY_ID};
            }
        } else {
            mTimerTimeText = timer.getLength();
            mTimerLabel = timer.getLabel();
            mAddTimeButtonValue = Integer.parseInt(timer.getButtonAddTime());
            mRemoveTimeButtonValue = Integer.parseInt(timer.getButtonRemoveTime());
            mTimerRingtoneUri = timer.getRingtoneUri();
            mVibrate = timer.isVibrate();
            mVibrationPattern = timer.getVibrationPattern();
            mFlashOn = timer.isFlashOn();
            mTurnOffMedia = timer.getTurnOffMedia();
            mDeleteAfterUse = timer.getDeleteAfterUse();
            mTimerAutoSilence = timer.getAutoSilence();
            mVolumeCrescendoDuration = timer.getVolumeCrescendoDuration();
            mCategoryIds = timer.getCategoryIds();
        }

        mBinding = TimerEditBottomSheetBinding.inflate(getLayoutInflater());

        dialog.setContentView(mBinding.getRoot());

        BottomSheetBehavior<?> behavior = dialog.getBehavior();
        behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        behavior.setSkipCollapsed(true);

        ThemeUtils.applyFontToTextViews(mBinding.getRoot(), mGeneralTypeface);

        // Header
        bindTimerTimeText();

        // First group
        bindLabel();
        bindCategory();
        bindAddTimeButtonValue();
        bindRemoveTimeButtonValue();
        bindRingtone();

        // Second group
        bindVibrator();
        bindVibrationPattern();
        bindFlash();
        bindTurnOffMedia();
        bindDeleteTimerAfterUse();
        bindSecondGroupSpace();

        // Third group
        bindAutoSilenceValue();
        bindCrescendoDuration();
        bindThirdGroupSpace();

        // Bottom buttons
        bindDeleteButton();
        bindDuplicateButton();
        bindSaveButton();

        updateAllGroupBackgrounds();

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
    public void onDismiss(@NonNull DialogInterface dialog) {
        if (getActivity() != null && !getActivity().isChangingConfigurations()) {
            saveTimerSettings();
        }

        // Prevent the search bar from collapsing by ignoring the automatic menu invalidation
        // triggered when the bottom sheet is dismissed.
        Utils.ignoreNextMenuInvalidation(getActivity());

        super.onDismiss(dialog);
    }

    private void bindTimerTimeText() {
        if (getTimer() == null) {
            return;
        }

        mBinding.timerTimeText.setBackground(ThemeUtils.pillRippleDrawable(requireContext(), mDisplayMetrics, Color.TRANSPARENT));

        String formattedTime = DateUtils.formatElapsedTime(mTimerTimeText / DateUtils.SECOND_IN_MILLIS);
        mBinding.timerTimeText.setText(formattedTime);
        mBinding.timerTimeText.setTypeface(mTimerBoldTypeface);

        mBinding.timerTimeText.setOnClickListener(v -> {
            Events.sendTimerEvent(R.string.action_set_new_timer_duration, R.string.label_deskclock);

            final TimerSetNewDurationDialogFragment fragment = TimerSetNewDurationDialogFragment.newInstance(mTimerId, mTimerTimeText);
            TimerSetNewDurationDialogFragment.show(getChildFragmentManager(), fragment);
        });
    }

    private void bindLabel() {
        if (getTimer() == null) {
            return;
        }

        final boolean timerLabelIsEmpty = TextUtils.isEmpty(mTimerLabel);

        mBinding.timerLabel.setText(timerLabelIsEmpty ? getString(R.string.add_label) : mTimerLabel);

        mBinding.timerLabel.setContentDescription(timerLabelIsEmpty
            ? getString(R.string.no_label_specified)
            : getString(R.string.label_description) + " " + mTimerLabel);

        mBinding.timerLabel.setOnClickListener(v -> {
            Events.sendTimerEvent(R.string.action_set_label, R.string.label_deskclock);

            final LabelDialogFragment fragment = LabelDialogFragment.newInstance(mTimerId, mTimerLabel);
            LabelDialogFragment.show(getChildFragmentManager(), fragment);
        });
    }

    private void bindCategory() {
        if (SettingsDAO.isSingleTimerModeEnabled(mPrefs) || !SettingsDAO.areTimersSortedByCategory(mPrefs)) {
            mBinding.timerCategoryLayout.setVisibility(GONE);
            mBinding.timerCategoryLayout.setOnClickListener(null);
            return;
        }

        final List<TimerCategory> categories = mDataModel.getTimerCategories();

        if (!categories.isEmpty()) {
            updateCategoryText(categories, mCategoryIds);

            mBinding.timerCategoryLayout.setOnClickListener(v -> {
                Events.sendTimerEvent(R.string.action_set_category, R.string.label_deskclock);

                final CategorySelectionDialogFragment fragment = CategorySelectionDialogFragment.newInstance(mCategoryIds, true);
                CategorySelectionDialogFragment.show(getChildFragmentManager(), fragment);
            });

            mBinding.timerCategoryLayout.setVisibility(VISIBLE);
        } else {
            mBinding.timerCategoryLayout.setVisibility(GONE);
            mBinding.timerCategoryLayout.setOnClickListener(null);

            mCategoryIds = new long[]{CategoryUtils.DEFAULT_CATEGORY_ID};
        }
    }

    private void bindAddTimeButtonValue() {
        if (getTimer() == null) {
            return;
        }

        if (!mTimerFeaturesToDisplay.contains(VISIBLE_ADD_TIME)) {
            mBinding.addTimeButtonLayout.setVisibility(GONE);
            mBinding.addTimeButtonLayout.setOnClickListener(null);
            mBinding.addTimeButton.setOnClickListener(null);
            return;
        }

        UiConfig.ButtonTimeConfig config = UiConfig.formatButtonTime(
            requireContext(),
            Utils.getLocaleFromContext(requireContext()),
            mAddTimeButtonValue,
            false,
            0,
            0
        );

        mBinding.addTimeButton.setText(config.text());

        View.OnClickListener addTimeButtonListener = v -> {
            Events.sendTimerEvent(R.string.action_set_add_time_button_value, R.string.label_deskclock);

            final TimerButtonDialogFragment fragment = TimerButtonDialogFragment.newInstance(mTimerId, mAddTimeButtonValue, false);
            TimerButtonDialogFragment.show(getChildFragmentManager(), fragment);
        };

        mBinding.addTimeButtonLayout.setVisibility(VISIBLE);
        mBinding.addTimeButtonLayout.setOnClickListener(addTimeButtonListener);
        mBinding.addTimeButton.setOnClickListener(addTimeButtonListener);
    }

    private void bindRemoveTimeButtonValue() {
        if (getTimer() == null) {
            return;
        }

        if (!mTimerFeaturesToDisplay.contains(VISIBLE_REMOVE_TIME)) {
            mBinding.removeTimeButtonLayout.setVisibility(GONE);
            mBinding.removeTimeButtonLayout.setOnClickListener(null);
            mBinding.removeTimeButton.setOnClickListener(null);
            return;
        }

        UiConfig.ButtonTimeConfig config = UiConfig.formatButtonTime(
            requireContext(),
            Utils.getLocaleFromContext(requireContext()),
            mRemoveTimeButtonValue,
            true,
            0,
            0
        );

        mBinding.removeTimeButton.setText(config.text());

        View.OnClickListener removeTimeButtonListener = v -> {
            Events.sendTimerEvent(R.string.action_set_remove_time_button_value, R.string.label_deskclock);

            final TimerButtonDialogFragment fragment = TimerButtonDialogFragment.newInstance(mTimerId, mRemoveTimeButtonValue, true);
            TimerButtonDialogFragment.show(getChildFragmentManager(), fragment);
        };

        mBinding.removeTimeButtonLayout.setVisibility(VISIBLE);
        mBinding.removeTimeButtonLayout.setOnClickListener(removeTimeButtonListener);
        mBinding.removeTimeButton.setOnClickListener(removeTimeButtonListener);
    }

    private void bindRingtone() {
        if (getTimer() == null) {
            return;
        }

        final Uri defaultUri = mDataModel.getDefaultTimerRingtoneUri();
        final String title;

        if (defaultUri.equals(mTimerRingtoneUri)) {
            title = getString(R.string.default_timer_ringtone_title);
        } else {
            title = mDataModel.getRingtoneTitle(mTimerRingtoneUri);
        }

        mBinding.chooseRingtone.setText(title);

        final String description = getString(R.string.ringtone_description);
        mBinding.chooseRingtone.setContentDescription(description + " " + title);

        final Drawable iconRingtone;
        Uri uri = mTimerRingtoneUri;

        if (RingtoneUtils.RINGTONE_SILENT.equals(uri)) {
            iconRingtone = AppCompatResources.getDrawable(requireContext(), R.drawable.ic_ringtone_silent);
        } else if (RingtoneUtils.isRandomRingtone(uri) || RingtoneUtils.isRandomCustomRingtone(uri)) {
            iconRingtone = AppCompatResources.getDrawable(requireContext(), R.drawable.ic_random);
        } else {
            iconRingtone = AppCompatResources.getDrawable(requireContext(), R.drawable.ic_ringtone);
        }

        mBinding.chooseRingtone.setCompoundDrawablesRelativeWithIntrinsicBounds(iconRingtone, null, null, null);

        mBinding.chooseRingtone.setOnClickListener(v -> {
            Events.sendTimerEvent(R.string.action_set_ringtone, R.string.label_deskclock);
            final Intent intent = RingtonePickerActivity.createPerTimerRingtonePickerIntent(requireContext(), mTimerRingtoneUri);
            mRingtonePickerLauncher.launch(intent, ThemeUtils.getFadeActivityOptions(requireContext(), mIsFadeTransition));
        });
    }

    private void bindVibrator() {
        if (getTimer() == null) {
            return;
        }

        if (!mHasVibrator || !mTimerFeaturesToDisplay.contains(VISIBLE_TIMER_VIBRATE)) {
            mBinding.vibrateOnOff.setVisibility(GONE);
            mBinding.vibrateOnOff.setOnCheckedChangeListener(null);
            return;
        }

        mBinding.vibrateOnOff.setVisibility(VISIBLE);
        mBinding.vibrateOnOff.setOnCheckedChangeListener(null);
        mBinding.vibrateOnOff.setChecked(mVibrate);

        mBinding.vibrateOnOff.setOnCheckedChangeListener((buttonView, isChecked) -> {
            Events.sendTimerEvent(R.string.action_toggle_vibrate, R.string.label_deskclock);
            mVibrate = isChecked;
            bindVibrationPattern();
            updateSecondGroup();
            if (isChecked) {
                Utils.setVibrationTime(requireContext(), mIsVibrationEnabled, 300);
            }
        });
    }

    private void bindVibrationPattern() {
        if (getTimer() == null) {
            return;
        }

        if (!mVibrate || !mTimerFeaturesToDisplay.contains(VISIBLE_TIMER_VIBRATION_PATTERN)) {
            mBinding.vibrationPatternLayout.setVisibility(GONE);
            mBinding.vibrationPatternLayout.setOnClickListener(null);
            return;
        }

        switch (mVibrationPattern) {
            case VIBRATION_PATTERN_SOFT -> mBinding.vibrationPatternValue.setText(getString(R.string.vibration_pattern_soft));
            case VIBRATION_PATTERN_STRONG -> mBinding.vibrationPatternValue.setText(getString(R.string.vibration_pattern_strong));
            case VIBRATION_PATTERN_HEARTBEAT -> mBinding.vibrationPatternValue.setText(getString(R.string.vibration_pattern_heartbeat));
            case VIBRATION_PATTERN_ESCALATING -> mBinding.vibrationPatternValue.setText(getString(R.string.vibration_pattern_escalating));
            case VIBRATION_PATTERN_TICK_TOCK -> mBinding.vibrationPatternValue.setText(getString(R.string.vibration_pattern_tick_tock));
            default -> mBinding.vibrationPatternValue.setText(getString(R.string.label_default));
        }

        mBinding.vibrationPatternLayout.setVisibility(VISIBLE);

        View.OnClickListener openVibrationPatternFragment = v -> {
            Events.sendTimerEvent(R.string.action_set_vibration_pattern, R.string.label_deskclock);

            final VibrationPatternDialogFragment fragment = VibrationPatternDialogFragment.newInstance(mTimerId, mVibrationPattern);
            VibrationPatternDialogFragment.show(getChildFragmentManager(), fragment);
        };

        mBinding.vibrationPatternLayout.setOnClickListener(openVibrationPatternFragment);
    }

    private void bindFlash() {
        if (getTimer() == null) {
            return;
        }

        if (!mHasBackFlash || !mTimerFeaturesToDisplay.contains(VISIBLE_TIMER_FLASH)) {
            mBinding.flashOnOff.setVisibility(GONE);
            mBinding.flashOnOff.setOnCheckedChangeListener(null);
            return;
        }

        mBinding.flashOnOff.setOnCheckedChangeListener(null);
        mBinding.flashOnOff.setChecked(mFlashOn);
        mBinding.flashOnOff.setVisibility(VISIBLE);
        mBinding.flashOnOff.setOnCheckedChangeListener((buttonView, isChecked) -> {
            Utils.performHapticFeedback(buttonView, mIsVibrationEnabled, HapticFeedbackConstantsCompat.VIRTUAL_KEY);
            Events.sendTimerEvent(R.string.action_toggle_flash, R.string.label_deskclock);
            mFlashOn = isChecked;
        });
    }

    private void bindTurnOffMedia() {
        if (getTimer() == null) {
            return;
        }

        if (!mTimerFeaturesToDisplay.contains(VISIBLE_TURN_OFF_MEDIA)) {
            mBinding.turnOffMedia.setVisibility(GONE);
            mBinding.turnOffMedia.setOnCheckedChangeListener(null);
            return;
        }

        mBinding.turnOffMedia.setOnCheckedChangeListener(null);
        mBinding.turnOffMedia.setChecked(mTurnOffMedia);
        mBinding.turnOffMedia.setVisibility(VISIBLE);

        mBinding.turnOffMedia.setOnCheckedChangeListener((buttonView, isChecked) -> {
            Utils.performHapticFeedback(buttonView, mIsVibrationEnabled, HapticFeedbackConstantsCompat.VIRTUAL_KEY);
            mTurnOffMedia = isChecked;
        });
    }

    private void bindDeleteTimerAfterUse() {
        if (getTimer() == null) {
            return;
        }

        if (SettingsDAO.isSingleTimerModeEnabled(mPrefs) || !mTimerFeaturesToDisplay.contains(VISIBLE_DELETE_TIMER_AFTER_USE)) {
            mBinding.deleteTimerAfterUse.setVisibility(GONE);
            mBinding.deleteTimerAfterUse.setOnCheckedChangeListener(null);
            return;
        }

        mBinding.deleteTimerAfterUse.setOnCheckedChangeListener(null);
        mBinding.deleteTimerAfterUse.setChecked(mDeleteAfterUse);
        mBinding.deleteTimerAfterUse.setVisibility(VISIBLE);

        mBinding.deleteTimerAfterUse.setOnCheckedChangeListener((buttonView, isChecked) -> {
            Utils.performHapticFeedback(buttonView, mIsVibrationEnabled, HapticFeedbackConstantsCompat.VIRTUAL_KEY);
            mDeleteAfterUse = isChecked;
        });
    }

    private void bindSecondGroupSpace() {
        mBinding.secondGroupSpace.setVisibility(mBinding.vibrateOnOff.getVisibility() == VISIBLE
            || mBinding.vibrationPatternLayout.getVisibility() == VISIBLE
            || mBinding.flashOnOff.getVisibility() == VISIBLE
            || mBinding.turnOffMedia.getVisibility() == VISIBLE
            || mBinding.deleteTimerAfterUse.getVisibility() == VISIBLE
            ? VISIBLE : GONE
        );
    }

    private void bindAutoSilenceValue() {
        if (getTimer() == null) {
            return;
        }

        if (!mTimerFeaturesToDisplay.contains(VISIBLE_TIMER_AUTO_SILENCE)) {
            mBinding.autoSilenceDurationLayout.setVisibility(GONE);
            mBinding.autoSilenceDurationLayout.setOnClickListener(null);
            return;
        }

        mBinding.autoSilenceDurationValue.setText(Utils.formatAutoSilenceDurationText(requireContext(), mTimerAutoSilence));

        mBinding.autoSilenceDurationLayout.setVisibility(VISIBLE);
        mBinding.autoSilenceDurationLayout.setOnClickListener(v -> {
            Events.sendTimerEvent(R.string.action_set_auto_silence_duration, R.string.label_deskclock);

            final AutoSilenceDurationDialogFragment fragment = AutoSilenceDurationDialogFragment.newInstance(mTimerId, mTimerAutoSilence);
            AutoSilenceDurationDialogFragment.show(getChildFragmentManager(), fragment);
        });
    }

    private void bindCrescendoDuration() {
        if (getTimer() == null) {
            return;
        }

        if (!mTimerFeaturesToDisplay.contains(VISIBLE_TIMER_CRESCENDO_DURATION)) {
            mBinding.crescendoDurationLayout.setVisibility(GONE);
            mBinding.crescendoDurationLayout.setOnClickListener(null);
            return;
        }

        mBinding.crescendoDurationValue.setText(Utils.formatCrescendoDurationText(requireContext(), mVolumeCrescendoDuration));

        mBinding.crescendoDurationLayout.setVisibility(VISIBLE);
        mBinding.crescendoDurationLayout.setOnClickListener(v -> {
            Events.sendTimerEvent(R.string.action_set_crescendo_duration, R.string.label_deskclock);

            final VolumeCrescendoDurationDialogFragment fragment =
                VolumeCrescendoDurationDialogFragment.newInstance(mTimerId, mVolumeCrescendoDuration);

            VolumeCrescendoDurationDialogFragment.show(getChildFragmentManager(), fragment);
        });
    }

    private void bindThirdGroupSpace() {
        mBinding.thirdGroupSpace.setVisibility(mBinding.autoSilenceDurationLayout.getVisibility() == VISIBLE
            || mBinding.crescendoDurationLayout.getVisibility() == VISIBLE
            ? VISIBLE : GONE
        );
    }

    private void bindDeleteButton() {
        final Timer timer = getTimer();

        if (timer == null) {
            return;
        }

        mBinding.deleteButton.setOnClickListener(v -> {
            Utils.performHapticFeedback(v, mIsVibrationEnabled, HapticFeedbackConstantsCompat.VIRTUAL_KEY);
            mIsDeleted = true;
            Events.sendTimerEvent(R.string.action_delete, R.string.label_deskclock);
            mDataModel.removeTimer(timer, R.string.label_deskclock);
            dismiss();
        });

        mBinding.deleteButton.setOnLongClickListener(v -> {
            CustomTooltip.showAbove(v, mGeneralTypeface, mDisplayMetrics, getString(R.string.delete), false);
            return true;
        });
    }

    private void bindDuplicateButton() {
        if (getTimer() == null) {
            return;
        }

        if (SettingsDAO.isSingleTimerModeEnabled(mPrefs)) {
            mBinding.duplicateButton.setVisibility(INVISIBLE);
            return;
        }

        mBinding.duplicateButton.setVisibility(VISIBLE);

        mBinding.duplicateButton.setOnClickListener(v -> {
            Timer originalTimer = getTimer();

            if (originalTimer == null) {
                return;
            }

            Utils.performHapticFeedback(v, mIsVibrationEnabled, HapticFeedbackConstantsCompat.VIRTUAL_KEY);

            mDataModel.addTimer(
                mTimerTimeText,
                mTimerLabel,
                String.valueOf(mAddTimeButtonValue),
                String.valueOf(mRemoveTimeButtonValue),
                mTimerRingtoneUri,
                mTimerAutoSilence,
                mVolumeCrescendoDuration,
                mVibrate,
                mVibrationPattern,
                mFlashOn,
                mTurnOffMedia,
                mDeleteAfterUse,
                mCategoryIds
            );

            dismiss();
        });

        mBinding.duplicateButton.setOnLongClickListener(v -> {
            CustomTooltip.showAbove(v, mGeneralTypeface, mDisplayMetrics, getString(android.R.string.copy), false);
            return true;
        });
    }

    private void bindSaveButton() {
        mBinding.saveButton.setOnClickListener(v -> {
            Utils.performHapticFeedback(v, mIsVibrationEnabled, HapticFeedbackConstantsCompat.VIRTUAL_KEY);

            Events.sendTimerEvent(R.string.action_save, R.string.label_deskclock);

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

    /**
     * @return the timer currently being edited.
     */
    @Nullable
    private Timer getTimer() {
        if (mTimerId < 0) {
            return null;
        }

        return mDataModel.getTimer(mTimerId);
    }

    private void setupFragmentResultListeners() {
        FragmentManager childFragmentManager = getChildFragmentManager();

        childFragmentManager.setFragmentResultListener(TimerSetNewDurationDialogFragment.REQUEST_TIMER_DURATION, this,
            (requestKey, bundle) -> {
                long newDurationMillis = bundle.getLong(TimerSetNewDurationDialogFragment.RESULT_TIMER_DURATION);
                String oldDefaultLabel = Utils.buildDefaultTimerLabel(requireContext(), mTimerTimeText);

                if (mTimerLabel != null && mTimerLabel.equals(oldDefaultLabel)) {
                    mTimerLabel = Utils.buildDefaultTimerLabel(requireContext(), newDurationMillis);
                    bindLabel();
                }

                mTimerTimeText = newDurationMillis;
                bindTimerTimeText();
            });

        childFragmentManager.setFragmentResultListener(LabelDialogFragment.REQUEST_TIMER_LABEL, this,
            (requestKey, bundle) -> {
                mTimerLabel = bundle.getString(LabelDialogFragment.RESULT_TIMER_LABEL);
                bindLabel();
            });

        childFragmentManager.setFragmentResultListener(CategorySelectionDialogFragment.REQUEST_KEY, this,
            (requestKey, result) -> {
                long[] selectedIds = result.getLongArray(CategorySelectionDialogFragment.RESULT_CATEGORY_IDS);
                mCategoryIds = (selectedIds != null && selectedIds.length > 0)
                    ? selectedIds
                    : new long[]{CategoryUtils.DEFAULT_CATEGORY_ID};

                bindCategory();
            });

        childFragmentManager.setFragmentResultListener(TimerButtonDialogFragment.REQUEST_ADD_TIME_DURATION, this,
            (requestKey, bundle) -> {
                mAddTimeButtonValue = bundle.getInt(TimerButtonDialogFragment.TIME_BUTTON_VALUE);
                bindAddTimeButtonValue();
            });

        childFragmentManager.setFragmentResultListener(TimerButtonDialogFragment.REQUEST_REMOVE_TIME_DURATION, this,
            (requestKey, bundle) -> {
                mRemoveTimeButtonValue = bundle.getInt(TimerButtonDialogFragment.TIME_BUTTON_VALUE);
                bindRemoveTimeButtonValue();
            });

        childFragmentManager.setFragmentResultListener(VibrationPatternDialogFragment.REQUEST_KEY, this,
            (requestKey, bundle) -> {
                mVibrationPattern = bundle.getString(VibrationPatternDialogFragment.RESULT_PATTERN_KEY);
                bindVibrationPattern();
            });

        childFragmentManager.setFragmentResultListener(AutoSilenceDurationDialogFragment.REQUEST_KEY, this,
            (requestKey, bundle) -> {
                mTimerAutoSilence = bundle.getInt(AutoSilenceDurationDialogFragment.AUTO_SILENCE_DURATION_VALUE);
                bindAutoSilenceValue();
            });

        childFragmentManager.setFragmentResultListener(VolumeCrescendoDurationDialogFragment.REQUEST_KEY, this,
            (requestKey, bundle) -> {
                mVolumeCrescendoDuration = bundle.getInt(VolumeCrescendoDurationDialogFragment.VOLUME_CRESCENDO_DURATION_VALUE);
                bindCrescendoDuration();
            });
    }

    private void updateCategoryText(@NonNull List<TimerCategory> allCategories, @Nullable long[] categoryIds) {
        if (categoryIds == null || categoryIds.length == 0) {
            mBinding.categoryValue.setText(R.string.label_default);
            mCategoryIds = new long[]{CategoryUtils.DEFAULT_CATEGORY_ID};
            return;
        }

        Set<Long> selectedIds = new HashSet<>(categoryIds.length);
        for (long id : categoryIds) {
            selectedIds.add(id);
        }

        List<String> names = new ArrayList<>();
        if (selectedIds.contains(CategoryUtils.DEFAULT_CATEGORY_ID)) {
            names.add(getString(R.string.label_default));
        }

        for (TimerCategory category : allCategories) {
            if (selectedIds.contains(category.id())) {
                names.add(category.name());
            }
        }

        if (names.isEmpty()) {
            mBinding.categoryValue.setText(R.string.label_default);
            mCategoryIds = new long[]{CategoryUtils.DEFAULT_CATEGORY_ID};
        } else {
            mBinding.categoryValue.setText(TextUtils.join(", ", names));
        }
    }

    private void saveTimerSettings() {
        Timer timer = getTimer();

        if (mIsDeleted || timer == null) {
            return;
        }

        boolean durationChanged = timer.getLength() != mTimerTimeText;

        if (durationChanged) {
            mDataModel.setNewTimerDuration(timer, mTimerTimeText);

            timer = getTimer();
        }

        if (timer != null) {
            mDataModel.updateAllTimerSettings(
                timer,
                mTimerLabel,
                String.valueOf(mAddTimeButtonValue),
                String.valueOf(mRemoveTimeButtonValue),
                mTimerRingtoneUri,
                mTimerAutoSilence,
                mVolumeCrescendoDuration,
                mVibrate,
                mVibrationPattern,
                mFlashOn,
                mTurnOffMedia,
                mDeleteAfterUse,
                mCategoryIds
            );
        }
    }

    private void updateAllGroupBackgrounds() {
        ThemeUtils.applyExpressiveBackgroundsToGroup(
            requireContext(),
            mCardStyleConfig,
            mNoBackGroundColor,
            mBinding.timerLabel,
            mBinding.timerCategoryLayout,
            mBinding.addTimeButtonLayout,
            mBinding.removeTimeButtonLayout,
            mBinding.chooseRingtone
        );

        updateSecondGroup();

        ThemeUtils.applyExpressiveBackgroundsToGroup(
            requireContext(),
            mCardStyleConfig,
            mNoBackGroundColor,
            mBinding.autoSilenceDurationLayout,
            mBinding.crescendoDurationLayout
        );
    }

    private void updateSecondGroup() {
        ThemeUtils.applyExpressiveBackgroundsToGroup(
            requireContext(),
            mCardStyleConfig,
            mNoBackGroundColor,
            mBinding.vibrateOnOff,
            mBinding.vibrationPatternLayout,
            mBinding.flashOnOff,
            mBinding.turnOffMedia,
            mBinding.deleteTimerAfterUse
        );
    }

}
