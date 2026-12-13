// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.dialogfragment;

import static androidx.core.util.TypedValueCompat.dpToPx;
import static com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences;
import static com.best.deskclock.settings.PreferencesDefaultValues.DEFAULT_AUTO_SILENCE_DURATION;
import static com.best.deskclock.settings.PreferencesDefaultValues.DEFAULT_TIMER_AUTO_SILENCE_DURATION;
import static com.best.deskclock.settings.PreferencesDefaultValues.TIMEOUT_END_OF_RINGTONE;
import static com.best.deskclock.settings.PreferencesDefaultValues.TIMEOUT_NEVER;
import static com.best.deskclock.settings.PreferencesKeys.KEY_TIMER_AUTO_SILENCE_DURATION;

import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.KeyEvent;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.FragmentManager;

import com.best.deskclock.R;
import com.best.deskclock.data.SettingsDAO;
import com.best.deskclock.data.Timer;
import com.best.deskclock.databinding.AlarmAutoSilenceDurationDialogBinding;
import com.best.deskclock.uicomponents.CustomDialog;
import com.best.deskclock.utils.ThemeUtils;
import com.best.deskclock.utils.Utils;
import com.google.android.material.color.MaterialColors;

import java.util.Objects;

/**
 * DialogFragment to set the auto silence duration for alarms.
 * <ul>
 *  <li>For alarms, the duration is configured in minutes.</li>
 *  <li>For timers, the duration is configured in minutes and seconds, and stored as total seconds.</li>
 * </ul>
 */
public class AutoSilenceDurationDialogFragment extends DialogFragment {

    /**
     * The tag that identifies instances of {@link AutoSilenceDurationDialogFragment} in the fragment manager.
     */
    private static final String TAG = "auto_silence_duration_dialog";

    private static final String AUTO_SILENCE_DURATION = "auto_silence_duration_";
    private static final String ARG_PREF_KEY = AUTO_SILENCE_DURATION + "arg_pref_key";
    private static final String ARG_TIMER_ID = "arg_timer_id";
    private static final String ARG_EDIT_AUTO_SILENCE_MINUTES = AUTO_SILENCE_DURATION + "arg_edit_auto_silence_minutes";
    private static final String ARG_EDIT_AUTO_SILENCE_SECONDS = AUTO_SILENCE_DURATION + "arg_edit_auto_silence_seconds";
    private static final String ARG_END_OF_RINGTONE = AUTO_SILENCE_DURATION + "arg_end_of_ringtone";
    private static final String ARG_NEVER = AUTO_SILENCE_DURATION + "arg_never";
    public static final String RESULT_PREF_KEY = AUTO_SILENCE_DURATION + "result_pref_key";
    public static final String REQUEST_KEY = AUTO_SILENCE_DURATION + "request_key";
    public static final String AUTO_SILENCE_DURATION_VALUE = AUTO_SILENCE_DURATION + "value";

    private AlarmAutoSilenceDurationDialogBinding mBinding;
    private String mPrefKey;
    private int mTimerId;
    private Button mOkButton;
    private Button mDefaultButton;
    private Typeface mTypeFace;
    private final TextWatcher mTextWatcher = new TextChangeListener();
    private InputMethodManager mInput;
    private boolean isUpdatingCheckboxes = false;

    /**
     * Creates a new instance of {@link AutoSilenceDurationDialogFragment} for use
     * in the settings screen, where the auto silence duration is configured independently
     * of a specific alarm or for timers.
     *
     * @param key                 The shared preference key used to identify the setting.
     * @param autoSilenceDuration The auto silence duration, in seconds for timers or in minutes for alarms.
     */
    @NonNull
    public static AutoSilenceDurationDialogFragment newInstance(@NonNull String key, int autoSilenceDuration) {
        Bundle args = new Bundle();

        boolean isNever = autoSilenceDuration == TIMEOUT_NEVER;
        boolean isEndOfRingtone = autoSilenceDuration == TIMEOUT_END_OF_RINGTONE;

        int minutes = 0;
        int seconds = 0;

        if (!isNever && !isEndOfRingtone) {
            minutes = autoSilenceDuration / 60;
            seconds = autoSilenceDuration % 60;
        }

        args.putString(ARG_PREF_KEY, key);
        args.putInt(ARG_EDIT_AUTO_SILENCE_MINUTES, minutes);
        args.putInt(ARG_EDIT_AUTO_SILENCE_SECONDS, seconds);
        args.putBoolean(ARG_END_OF_RINGTONE, isEndOfRingtone);
        args.putBoolean(ARG_NEVER, isNever);

        AutoSilenceDurationDialogFragment frag = new AutoSilenceDurationDialogFragment();
        frag.setArguments(args);
        return frag;
    }

    /**
     * Creates a new instance of {@link AutoSilenceDurationDialogFragment} for use
     * in the timer editing panel, where the auto silence duration is configured for a specific timer.
     *
     * @param timerId the {@link Timer} id whose auto silence will be edited.
     * @param autoSilenceDuration The silence duration in minutes.
     */
    @NonNull
    public static AutoSilenceDurationDialogFragment newInstance(int timerId, int autoSilenceDuration) {
        final Bundle args = new Bundle();

        boolean isNever = autoSilenceDuration == TIMEOUT_NEVER;
        boolean isEndOfRingtone = autoSilenceDuration == TIMEOUT_END_OF_RINGTONE;

        int minutes = 0;
        int seconds = 0;

        if (!isNever && !isEndOfRingtone) {
            minutes = autoSilenceDuration / 60;
            seconds = autoSilenceDuration % 60;
        }

        args.putInt(ARG_TIMER_ID, timerId);
        args.putInt(ARG_EDIT_AUTO_SILENCE_MINUTES, minutes);
        args.putInt(ARG_EDIT_AUTO_SILENCE_SECONDS, seconds);
        args.putBoolean(ARG_END_OF_RINGTONE, isEndOfRingtone);
        args.putBoolean(ARG_NEVER, isNever);

        final AutoSilenceDurationDialogFragment fragment = new AutoSilenceDurationDialogFragment();
        fragment.setArguments(args);
        return fragment;
    }

    /**
     * Creates a new instance of {@link AutoSilenceDurationDialogFragment} for use
     * in the alarm editing panel, where the auto silence duration is configured for a specific alarm.
     *
     * @param autoSilenceDuration The silence duration in minutes.
     */
    @NonNull
    public static AutoSilenceDurationDialogFragment newInstance(int autoSilenceDuration) {
        final Bundle args = new Bundle();

        boolean isNever = autoSilenceDuration == TIMEOUT_NEVER;
        boolean isEndOfRingtone = autoSilenceDuration == TIMEOUT_END_OF_RINGTONE;

        int minutes = 0;
        int seconds = 0;

        if (!isNever && !isEndOfRingtone) {
            minutes = autoSilenceDuration / 60;
            seconds = autoSilenceDuration % 60;
        }

        args.putInt(ARG_EDIT_AUTO_SILENCE_MINUTES, minutes);
        args.putInt(ARG_EDIT_AUTO_SILENCE_SECONDS, seconds);
        args.putBoolean(ARG_END_OF_RINGTONE, isEndOfRingtone);
        args.putBoolean(ARG_NEVER, isNever);

        final AutoSilenceDurationDialogFragment fragment = new AutoSilenceDurationDialogFragment();
        fragment.setArguments(args);
        return fragment;
    }

    /**
     * Displays {@link AutoSilenceDurationDialogFragment}.
     */
    public static void show(@NonNull FragmentManager manager, @NonNull AutoSilenceDurationDialogFragment fragment) {
        Utils.showDialogFragment(manager, fragment, TAG);
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        // As long as this dialog exists, save its state.
        String minutesStr = mBinding.editMinutes.getText() != null ? mBinding.editMinutes.getText().toString() : "";
        String secondsStr = mBinding.editSeconds.getText() != null ? mBinding.editSeconds.getText().toString() : "";

        int minutes = minutesStr.isEmpty() ? 0 : Integer.parseInt(minutesStr);
        int seconds = secondsStr.isEmpty() ? 0 : Integer.parseInt(secondsStr);

        outState.putInt(ARG_EDIT_AUTO_SILENCE_MINUTES, minutes);
        outState.putInt(ARG_EDIT_AUTO_SILENCE_SECONDS, seconds);

        outState.putBoolean(ARG_END_OF_RINGTONE, mBinding.endOfRingtoneCheckbox.isChecked());
        outState.putBoolean(ARG_NEVER, mBinding.autoSilenceNeverCheckbox.isChecked());
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        SharedPreferences prefs = getDefaultSharedPreferences(requireContext());
        mTypeFace = ThemeUtils.loadFont(SettingsDAO.getGeneralFont(prefs));

        final Bundle args = requireArguments();

        mPrefKey = args.getString(ARG_PREF_KEY, null);
        mTimerId = args.getInt(ARG_TIMER_ID, -1);
        int editMinutes = args.getInt(ARG_EDIT_AUTO_SILENCE_MINUTES, 0);
        int editSeconds = args.getInt(ARG_EDIT_AUTO_SILENCE_SECONDS, 0);
        boolean isEndOfRingtone = args.getBoolean(ARG_END_OF_RINGTONE, false);
        boolean isNever = args.getBoolean(ARG_NEVER, false);

        if (savedInstanceState != null) {
            editMinutes = savedInstanceState.getInt(ARG_EDIT_AUTO_SILENCE_MINUTES, editMinutes);
            editSeconds = savedInstanceState.getInt(ARG_EDIT_AUTO_SILENCE_SECONDS, editSeconds);
            isEndOfRingtone = savedInstanceState.getBoolean(ARG_END_OF_RINGTONE, isEndOfRingtone);
            isNever = savedInstanceState.getBoolean(ARG_NEVER, isNever);
        }

        mInput = (InputMethodManager) requireContext().getSystemService(Context.INPUT_METHOD_SERVICE);

        mBinding = AlarmAutoSilenceDurationDialogBinding.inflate(getLayoutInflater());

        mBinding.endOfRingtoneCheckbox.setTypeface(mTypeFace);
        mBinding.autoSilenceNeverCheckbox.setTypeface(mTypeFace);

        mBinding.endOfRingtoneCheckbox.setChecked(isEndOfRingtone);
        mBinding.autoSilenceNeverCheckbox.setChecked(isNever);

        mBinding.editMinutes.setText(String.valueOf(editMinutes));
        mBinding.editMinutes.setTypeface(mTypeFace);

        updateInputSate();

        mBinding.editMinutes.selectAll();
        mBinding.editMinutes.requestFocus();
        mBinding.editMinutes.setOnEditorActionListener(new ImeDoneListener());
        mBinding.editMinutes.addTextChangedListener(mTextWatcher);
        mBinding.editMinutes.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) {
                mBinding.editMinutes.selectAll();
            }
        });

        mBinding.editSeconds.setTypeface(mTypeFace);

        if (!isNever && !isEndOfRingtone) {
            mBinding.editSeconds.setText(String.valueOf(editSeconds));
        }
        mBinding.editSeconds.selectAll();
        mBinding.editSeconds.setInputType(InputType.TYPE_CLASS_NUMBER);
        mBinding.editSeconds.setOnEditorActionListener(new ImeDoneListener());
        mBinding.editSeconds.addTextChangedListener(mTextWatcher);
        mBinding.editSeconds.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) {
                mBinding.editSeconds.selectAll();
            }
        });

        ThemeUtils.disableAutofill(mBinding.editMinutes, mBinding.editSeconds);

        mBinding.endOfRingtoneCheckbox.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isUpdatingCheckboxes) {
                return;
            }

            isUpdatingCheckboxes = true;

            if (isChecked && mBinding.autoSilenceNeverCheckbox.isChecked()) {
                mBinding.autoSilenceNeverCheckbox.setChecked(false);
            }

            updateInputSate();
            maybeRequestMinutesFocus();
            isUpdatingCheckboxes = false;
        });

        mBinding.autoSilenceNeverCheckbox.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isUpdatingCheckboxes) {
                return;
            }

            isUpdatingCheckboxes = true;

            if (isChecked && mBinding.endOfRingtoneCheckbox.isChecked()) {
                mBinding.endOfRingtoneCheckbox.setChecked(false);
            }

            updateInputSate();
            maybeRequestMinutesFocus();
            isUpdatingCheckboxes = false;
        });

        return CustomDialog.create(
            requireContext(),
            null,
            mPrefKey != null ? null : AppCompatResources.getDrawable(requireContext(), R.drawable.ic_ringtone_off),
            getString(R.string.auto_silence_title),
            null,
            mBinding.getRoot(),
            getString(android.R.string.ok),
            (d, w) -> setAutoSilenceDurationInSeconds(),
            getString(android.R.string.cancel),
            null,
            getString(R.string.label_default),
            (d, w) -> applyAutoSilenceDurationInSeconds(isForTimer()
                ? DEFAULT_TIMER_AUTO_SILENCE_DURATION
                : DEFAULT_AUTO_SILENCE_DURATION),
            alertDialog -> {
                mOkButton = alertDialog.getButton(AlertDialog.BUTTON_POSITIVE);
                mDefaultButton = alertDialog.getButton(AlertDialog.BUTTON_NEUTRAL);

                String inputMinutesText = mBinding.editMinutes.getText() != null ? mBinding.editMinutes.getText().toString() : "";
                String inputSecondsText = mBinding.editSeconds.getText() != null ? mBinding.editSeconds.getText().toString() : "";

                mOkButton.setEnabled(!isInvalidInput(inputMinutesText, inputSecondsText));
                mDefaultButton.setEnabled(isNotDefaultAutoSilenceDuration(inputMinutesText, inputSecondsText));
            },
            isNever || isEndOfRingtone ? CustomDialog.SoftInputMode.NONE : CustomDialog.SoftInputMode.SHOW_KEYBOARD
        );
    }

    @Override
    public void onResume() {
        super.onResume();

        if (!mBinding.endOfRingtoneCheckbox.isChecked() && !mBinding.autoSilenceNeverCheckbox.isChecked()) {
            mBinding.editMinutes.requestFocus();
            mBinding.editMinutes.postDelayed(() -> {
                if (getDialog() != null) {
                    Utils.showKeyboard(getDialog().getWindow(), mBinding.editMinutes);
                }
            }, Utils.UI_SETTLE_SHORT_DELAY_MS);
        }
    }

    @Override
    public void onDismiss(@NonNull DialogInterface dialog) {
        // Prevent the search bar from collapsing by ignoring the automatic menu invalidation
        // triggered when the Dialog is dismissed.
        Utils.ignoreNextMenuInvalidation(getActivity());

        super.onDismiss(dialog);
    }

    @Override
    public void onDestroyView() {
        // Stop callbacks from the IME since there is no view to process them.
        mBinding.editMinutes.setOnEditorActionListener(null);
        mBinding.editMinutes.removeTextChangedListener(mTextWatcher);
        mBinding.editMinutes.setOnFocusChangeListener(null);

        mBinding.editSeconds.setOnEditorActionListener(null);
        mBinding.editSeconds.removeTextChangedListener(mTextWatcher);
        mBinding.editSeconds.setOnFocusChangeListener(null);

        mBinding.endOfRingtoneCheckbox.setOnCheckedChangeListener(null);
        mBinding.autoSilenceNeverCheckbox.setOnCheckedChangeListener(null);

        mInput = null;

        mBinding = null;

        mOkButton = null;
        mDefaultButton = null;

        mTypeFace = null;

        super.onDestroyView();
    }

    /**
     * Updates the enabled state, visibility, and helper text of the input fields
     * based on the state of the "End of Ringtone" and "Never" checkboxes.
     *
     * <p>If either checkbox is checked, the inputs are disabled and their helper texts are cleared.
     * Otherwise, the inputs are enabled and appropriate helper texts are shown.
     * Additionally, seconds input visibility is toggled depending on whether this dialog is for a timer.</p>
     */
    private void updateInputSate() {
        boolean disable = mBinding.endOfRingtoneCheckbox.isChecked() || mBinding.autoSilenceNeverCheckbox.isChecked();

        mBinding.textInputLayoutMinutes.setTypeface(mTypeFace);
        mBinding.textInputLayoutSeconds.setTypeface(mTypeFace);

        mBinding.textInputLayoutMinutes.setEnabled(!disable);
        mBinding.textInputLayoutSeconds.setEnabled(!disable);

        if (disable) {
            mBinding.textInputLayoutMinutes.setHelperText(null);
            mBinding.textInputLayoutSeconds.setHelperText(null);
            mBinding.editMinutes.setText("");
            mBinding.editSeconds.setText("");
        } else {
            mBinding.textInputLayoutMinutes.setHelperText(getString(R.string.timer_button_time_minutes_warning_box_text));
            mBinding.textInputLayoutSeconds.setHelperText(getString(R.string.timer_button_time_seconds_warning_box_text));

            TextView minutesHelper = mBinding.textInputLayoutMinutes.findViewById(com.google.android.material.R.id.textinput_helper_text);
            minutesHelper.setTypeface(mTypeFace);

            TextView secondsHelper = mBinding.textInputLayoutSeconds.findViewById(com.google.android.material.R.id.textinput_helper_text);
            secondsHelper.setTypeface(mTypeFace);

            String minutesText = mBinding.editMinutes.getText() != null ? mBinding.editMinutes.getText().toString() : "";

            if ("60".equals(minutesText)) {
                mBinding.editMinutes.setImeOptions(EditorInfo.IME_ACTION_DONE);
                mBinding.editMinutes.setOnEditorActionListener(new ImeDoneListener());
                mBinding.textInputLayoutSeconds.setEnabled(false);
            } else {
                mBinding.editMinutes.setImeOptions(EditorInfo.IME_ACTION_NEXT);
                mBinding.textInputLayoutSeconds.setEnabled(true);
            }

            mBinding.editMinutes.setInputType(InputType.TYPE_CLASS_NUMBER);
        }
    }

    /**
     * Requests focus for the minutes input field and shows the keyboard
     * if neither the "End of Ringtone" nor the "Never" checkboxes are selected.
     *
     * <p>This method ensures that the user can immediately start typing a duration
     * when the dialog is in manual entry mode.</p>
     */
    private void maybeRequestMinutesFocus() {
        if (!mBinding.endOfRingtoneCheckbox.isChecked() && !mBinding.autoSilenceNeverCheckbox.isChecked()) {
            mBinding.editMinutes.requestFocus();

            if (getDialog() != null) {
                Utils.showKeyboard(getDialog().getWindow(), mBinding.editMinutes);
            }
        }
    }

    /**
     * Set the auto silence duration in seconds for alarms or timers.
     */
    private void setAutoSilenceDurationInSeconds() {
        int minutes = 0;
        int seconds = 0;
        int autoSilenceDurationInSeconds;

        if (mBinding.endOfRingtoneCheckbox.isChecked()) {
            autoSilenceDurationInSeconds = TIMEOUT_END_OF_RINGTONE;
        } else if (mBinding.autoSilenceNeverCheckbox.isChecked()) {
            autoSilenceDurationInSeconds = TIMEOUT_NEVER;
        } else {
            String minutesText = mBinding.editMinutes.getText() != null ? mBinding.editMinutes.getText().toString() : "";
            String secondsText = mBinding.editSeconds.getText() != null ? mBinding.editSeconds.getText().toString() : "";

            if (!minutesText.isEmpty()) {
                minutes = Integer.parseInt(minutesText);
            }

            if (!secondsText.isEmpty()) {
                seconds = Integer.parseInt(secondsText);
            }

            if (minutes == 0 && seconds == 0) {
                mBinding.autoSilenceNeverCheckbox.setChecked(true);
                autoSilenceDurationInSeconds = TIMEOUT_NEVER;
            } else {
                autoSilenceDurationInSeconds = minutes * 60 + seconds;
            }
        }

        applyAutoSilenceDurationInSeconds(autoSilenceDurationInSeconds);
    }

    /**
     * Apply the auto silence duration in seconds for alarms or timers.
     */
    private void applyAutoSilenceDurationInSeconds(int autoSilenceDurationInSeconds) {
        Bundle result = new Bundle();
        result.putInt(AUTO_SILENCE_DURATION_VALUE, autoSilenceDurationInSeconds);

        if (mPrefKey != null) {
            result.putString(RESULT_PREF_KEY, requireArguments().getString(ARG_PREF_KEY));
        }

        getParentFragmentManager().setFragmentResult(REQUEST_KEY, result);
    }

    /**
     * @return {@code true} if:
     * <ul>
     *     <li>minutes are less than 0 or greater than 60</li>
     *     <li>seconds are less than 0 or greater than 59 for timers</li>
     * </ul>
     * {@code false} otherwise.
     */
    private boolean isInvalidInput(@NonNull String minutesText, @NonNull String secondsText) {
        int minutes = 0;
        int seconds = 0;

        if (!minutesText.isEmpty()) {
            minutes = Integer.parseInt(minutesText);
        }

        if (!secondsText.isEmpty()) {
            seconds = Integer.parseInt(secondsText);
        }

        return minutes < 0 || minutes > 60 || seconds < 0 || seconds > 59;
    }

    /**
     * Update the dialog icon, title, and OK button for invalid entries.
     * The outline color of the edit box and the hint color are also changed.
     */
    private void updateDialogForInvalidInput() {
        AlertDialog alertDialog = (AlertDialog) requireDialog();

        TextView titleText = alertDialog.findViewById(R.id.dialog_title);
        if (titleText != null) {
            titleText.setCompoundDrawablesRelativeWithIntrinsicBounds(AppCompatResources.getDrawable(
                requireContext(), R.drawable.ic_error), null, null, null);
            if (mPrefKey != null) {
                titleText.setCompoundDrawablePadding((int) dpToPx(18, getResources().getDisplayMetrics()));
            }
            titleText.setText(getString(R.string.timer_time_warning_box_title));
        }

        String minutesText = Objects.requireNonNull(mBinding.editMinutes.getText()).toString();
        String secondsText = Objects.requireNonNull(mBinding.editSeconds.getText()).toString();
        boolean minutesInvalid = (!minutesText.isEmpty() && Integer.parseInt(minutesText) < 0)
            || (!minutesText.isEmpty() && Integer.parseInt(minutesText) > 60);
        boolean secondsInvalid = (!secondsText.isEmpty() && Integer.parseInt(secondsText) < 0)
            || (!secondsText.isEmpty() && Integer.parseInt(secondsText) > 59);
        int invalidColor = ContextCompat.getColor(requireContext(), R.color.md_theme_error);

        mBinding.textInputLayoutMinutes.setBoxStrokeColor(invalidColor);
        mBinding.textInputLayoutMinutes.setHintTextColor(ColorStateList.valueOf(invalidColor));
        mBinding.textInputLayoutMinutes.setEnabled(!secondsInvalid);

        mBinding.textInputLayoutSeconds.setBoxStrokeColor(invalidColor);
        mBinding.textInputLayoutSeconds.setHintTextColor(ColorStateList.valueOf(invalidColor));
        mBinding.textInputLayoutSeconds.setEnabled(!minutesInvalid);

        if (mOkButton != null) {
            mOkButton.setEnabled(false);
        }
    }

    /**
     * Update the dialog icon, title, and OK button for valid entries.
     * The dialog default button is enabled if the typed value is not the default value.
     * The outline color of the edit box and the hint color are also changed.
     */
    private void updateDialogForValidInput() {
        AlertDialog alertDialog = (AlertDialog) requireDialog();

        TextView titleText = alertDialog.findViewById(R.id.dialog_title);
        if (titleText != null) {
            if (mPrefKey != null) {
                titleText.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, null, null);
            } else {
                titleText.setCompoundDrawablesRelativeWithIntrinsicBounds(AppCompatResources.getDrawable(
                    requireContext(), R.drawable.ic_ringtone_off), null, null, null);
            }

            titleText.setText(getString(R.string.auto_silence_title));
        }

        int validColor = MaterialColors.getColor(requireContext(), androidx.appcompat.R.attr.colorPrimary, Color.BLACK);

        mBinding.textInputLayoutMinutes.setBoxStrokeColor(validColor);
        mBinding.textInputLayoutMinutes.setHintTextColor(ColorStateList.valueOf(validColor));
        mBinding.textInputLayoutMinutes.setEnabled(!mBinding.endOfRingtoneCheckbox.isChecked()
            && !mBinding.autoSilenceNeverCheckbox.isChecked());

        mBinding.textInputLayoutSeconds.setBoxStrokeColor(validColor);
        mBinding.textInputLayoutSeconds.setHintTextColor(ColorStateList.valueOf(validColor));
        mBinding.textInputLayoutSeconds.setEnabled(!mBinding.endOfRingtoneCheckbox.isChecked()
            && !mBinding.autoSilenceNeverCheckbox.isChecked());

        if (mOkButton != null) {
            mOkButton.setEnabled(true);
        }

        if (mDefaultButton != null) {
            String minutesText = mBinding.editMinutes.getText() != null ? mBinding.editMinutes.getText().toString() : "";
            String secondsText = mBinding.editSeconds.getText() != null ? mBinding.editSeconds.getText().toString() : "";
            mDefaultButton.setEnabled(isNotDefaultAutoSilenceDuration(minutesText, secondsText));
        }
    }

    /**
     * @return {@code true} if the alarm snooze duration or the timer snooze duration is not the default value;
     * {@code false} otherwise.
     */
    private boolean isNotDefaultAutoSilenceDuration(@NonNull String minutesText, @NonNull String secondsText) {
        int minutes = minutesText.isEmpty() ? 0 : Integer.parseInt(minutesText);
        int seconds = secondsText.isEmpty() ? 0 : Integer.parseInt(secondsText);

        int snoozeDuration = minutes * 60 + seconds;

        return isForTimer()
            ? snoozeDuration != DEFAULT_TIMER_AUTO_SILENCE_DURATION
            : snoozeDuration != DEFAULT_AUTO_SILENCE_DURATION;
    }

    /**
     * @return {@code true} if the dialog is for timers; {@code false} if it is for alarms.
     */
    private boolean isForTimer() {
        String prefKey = requireArguments().getString(ARG_PREF_KEY);
        return KEY_TIMER_AUTO_SILENCE_DURATION.equals(prefKey) || mTimerId >= 0;
    }

    /**
     * Alters the UI to indicate when input is valid or invalid.
     */
    private class TextChangeListener implements TextWatcher {

        @Override
        public void onTextChanged(@Nullable CharSequence charSequence, int start, int before, int count) {
            if (mBinding.endOfRingtoneCheckbox.isChecked() || mBinding.autoSilenceNeverCheckbox.isChecked()) {
                updateDialogForValidInput();
                return;
            }

            String minutesText = mBinding.editMinutes.getText() != null ? mBinding.editMinutes.getText().toString() : "";
            String secondsText = mBinding.editSeconds.getText() != null ? mBinding.editSeconds.getText().toString() : "";

            if (isInvalidInput(minutesText, secondsText)) {
                updateDialogForInvalidInput();
                return;
            }

            updateDialogForValidInput();

            int minutes = 0;

            if (!minutesText.isEmpty()) {
                minutes = Integer.parseInt(minutesText);
            }

            if (minutes == 60) {
                mBinding.editMinutes.setImeOptions(EditorInfo.IME_ACTION_DONE);
                mBinding.editMinutes.setOnEditorActionListener(new ImeDoneListener());

                mBinding.textInputLayoutSeconds.setEnabled(false);

                if (!"0".equals(secondsText)) {
                    mBinding.editSeconds.setText("0");
                }
            } else {
                mBinding.editMinutes.setImeOptions(EditorInfo.IME_ACTION_NEXT);
                mBinding.textInputLayoutSeconds.setEnabled(true);
            }

            mBinding.editMinutes.setInputType(InputType.TYPE_CLASS_NUMBER);
            mInput.restartInput(mBinding.editMinutes);
        }

        @Override
        public void beforeTextChanged(@Nullable CharSequence charSequence, int start, int count, int after) {
        }

        @Override
        public void afterTextChanged(@Nullable Editable editable) {
        }
    }

    /**
     * Handles completing the new auto silence duration from the IME keyboard.
     */
    private class ImeDoneListener implements TextView.OnEditorActionListener {

        @Override
        public boolean onEditorAction(@NonNull TextView v, int actionId, @Nullable KeyEvent event) {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                String inputMinutesText = Objects.requireNonNull(mBinding.editMinutes.getText()).toString();
                String inputSecondsText = Objects.requireNonNull(mBinding.editSeconds.getText()).toString();
                if (isInvalidInput(inputMinutesText, inputSecondsText)) {
                    updateDialogForInvalidInput();
                } else {
                    setAutoSilenceDurationInSeconds();
                    dismiss();
                }
                return true;
            }

            return false;
        }
    }

}
