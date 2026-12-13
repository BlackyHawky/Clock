/*
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.best.deskclock.dialogfragment;

import static androidx.core.util.TypedValueCompat.dpToPx;
import static com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences;
import static com.best.deskclock.settings.PreferencesDefaultValues.DEFAULT_TIMER_TIME_BUTTON_VALUE;

import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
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
import com.best.deskclock.databinding.TimerDialogEditTimerButtonBinding;
import com.best.deskclock.uicomponents.CustomDialog;
import com.best.deskclock.utils.ThemeUtils;
import com.best.deskclock.utils.Utils;
import com.google.android.material.color.MaterialColors;

import java.util.Objects;

/**
 * DialogFragment to edit timer time buttons.
 */
public class TimerButtonDialogFragment extends DialogFragment {

    /**
     * The tag that identifies instances of {@link TimerButtonDialogFragment} in the fragment manager.
     */
    private static final String TAG = "time_button_dialog";

    private static final String ARG_EDIT_MINUTES = "arg_edit_minutes";
    private static final String ARG_EDIT_SECONDS = "arg_edit_seconds";
    private static final String ARG_TIMER_ID = "arg_timer_id";
    private static final String ARG_PREF_KEY = "arg_pref_key";
    public static final String RESULT_PREF_KEY = "result_pref_key";
    public static final String REQUEST_KEY = "time_button_request_key";
    public static final String TIME_BUTTON_VALUE = "time_button_value";
    public static final String REQUEST_ADD_TIME_DURATION = "request_add_time_duration";
    public static final String REQUEST_REMOVE_TIME_DURATION = "request_remove_time_duration";
    private static final String ARG_IS_REMOVE_TYPE = "arg_is_remove_type";

    private TimerDialogEditTimerButtonBinding mBinding;

    private String mPrefKey;

    private Button mOkButton;
    private Button mDefaultButton;
    private int mTimerId;
    private boolean mIsRemoveType;
    private final TextWatcher mTextWatcher = new TextChangeListener();
    private InputMethodManager mInput;

    /**
     * Creates a new instance of {@link TimerButtonDialogFragment} to be used in the settings screen
     * for configuring the default time added or subtracted by the timer buttons.
     *
     * @param key           The shared preference key used to persist the selected duration.
     * @param totalDuration The default duration in seconds to pre-fill the dialog with.
     *                      This value is split into minutes and seconds internally.
     */
    @NonNull
    public static TimerButtonDialogFragment newInstance(@NonNull String key, int totalDuration, boolean isRemoveType) {
        final Bundle args = new Bundle();

        int minutesButtonTime = totalDuration / 60;
        int secondsButtonTime = totalDuration % 60;

        args.putString(ARG_PREF_KEY, key);
        args.putInt(ARG_EDIT_MINUTES, minutesButtonTime);
        args.putInt(ARG_EDIT_SECONDS, secondsButtonTime);
        args.putBoolean(ARG_IS_REMOVE_TYPE, isRemoveType);

        final TimerButtonDialogFragment frag = new TimerButtonDialogFragment();
        frag.setArguments(args);
        return frag;
    }

    /**
     * Creates a new instance of {@link TimerButtonDialogFragment} to be used directly from an existing timer instance,
     * typically when modifying the button time from within the timer UI.
     *
     * @param timerId the {@link Timer} id whose current button time will be edited.
     */
    @NonNull
    public static TimerButtonDialogFragment newInstance(int timerId, int totalDuration, boolean isRemoveType) {
        final Bundle args = new Bundle();

        int minutesButtonTime = totalDuration / 60;
        int secondsButtonTime = totalDuration % 60;

        args.putInt(ARG_TIMER_ID, timerId);
        args.putInt(ARG_EDIT_MINUTES, minutesButtonTime);
        args.putInt(ARG_EDIT_SECONDS, secondsButtonTime);
        args.putBoolean(ARG_IS_REMOVE_TYPE, isRemoveType);

        final TimerButtonDialogFragment frag = new TimerButtonDialogFragment();
        frag.setArguments(args);
        return frag;
    }

    /**
     * Displays {@link TimerButtonDialogFragment}.
     */
    public static void show(@NonNull FragmentManager manager, @NonNull TimerButtonDialogFragment fragment) {
        Utils.showDialogFragment(manager, fragment, TAG);
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        // As long as this dialog exists, save its state.
        outState.putString(ARG_EDIT_MINUTES, Objects.requireNonNull(mBinding.editMinutes.getText()).toString());
        outState.putString(ARG_EDIT_SECONDS, Objects.requireNonNull(mBinding.editSeconds.getText()).toString());
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        SharedPreferences prefs = getDefaultSharedPreferences(requireContext());
        Typeface typeFace = ThemeUtils.loadFont(SettingsDAO.getGeneralFont(prefs));

        final Bundle args = getArguments() == null ? Bundle.EMPTY : getArguments();
        mTimerId = args.getInt(ARG_TIMER_ID, -1);

        mPrefKey = args.getString(ARG_PREF_KEY, null);
        mIsRemoveType = args.getBoolean(ARG_IS_REMOVE_TYPE, false);
        int editMinutes = args.getInt(ARG_EDIT_MINUTES, 0);
        int editSeconds = args.getInt(ARG_EDIT_SECONDS, 0);

        if (savedInstanceState != null) {
            editMinutes = savedInstanceState.getInt(ARG_EDIT_MINUTES, editMinutes);
            editSeconds = savedInstanceState.getInt(ARG_EDIT_SECONDS, editSeconds);
        }

        mInput = (InputMethodManager) requireContext().getSystemService(Context.INPUT_METHOD_SERVICE);

        mBinding = TimerDialogEditTimerButtonBinding.inflate(getLayoutInflater());

        mBinding.dialogInputLayoutMinutes.setTypeface(typeFace);
        mBinding.dialogInputLayoutMinutes.setHelperText(getString(R.string.timer_button_time_minutes_warning_box_text));
        TextView minutesHelper = mBinding.dialogInputLayoutMinutes.findViewById(com.google.android.material.R.id.textinput_helper_text);
        minutesHelper.setTypeface(typeFace);

        mBinding.dialogInputLayoutSeconds.setTypeface(typeFace);
        mBinding.dialogInputLayoutSeconds.setHelperText(getString(R.string.timer_button_time_seconds_warning_box_text));
        TextView secondsHelper = mBinding.dialogInputLayoutSeconds.findViewById(com.google.android.material.R.id.textinput_helper_text);
        secondsHelper.setTypeface(typeFace);

        mBinding.editMinutes.setText(String.valueOf(editMinutes));
        mBinding.editMinutes.setTypeface(typeFace);
        if (editMinutes == 60) {
            mBinding.editMinutes.setImeOptions(EditorInfo.IME_ACTION_DONE);
            mBinding.editMinutes.setOnEditorActionListener(new ImeDoneListener());
            mBinding.dialogInputLayoutSeconds.setEnabled(false);
        } else {
            mBinding.editMinutes.setImeOptions(EditorInfo.IME_ACTION_NEXT);
            mBinding.dialogInputLayoutSeconds.setEnabled(true);
        }
        mBinding.editMinutes.setInputType(InputType.TYPE_CLASS_NUMBER);
        mBinding.editMinutes.selectAll();
        mBinding.editMinutes.requestFocus();
        mBinding.editMinutes.addTextChangedListener(mTextWatcher);
        mBinding.editMinutes.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) {
                mBinding.editMinutes.selectAll();
            }
        });

        mBinding.editSeconds.setText(String.valueOf(editSeconds));
        mBinding.editSeconds.setTypeface(typeFace);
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

        mBinding.buttonTimeNote.setTypeface(typeFace, Typeface.ITALIC);

        String inputMinutesText = Objects.requireNonNull(mBinding.editMinutes.getText()).toString();
        String inputSecondsText = Objects.requireNonNull(mBinding.editSeconds.getText()).toString();

        Drawable icon = AppCompatResources.getDrawable(requireContext(), mIsRemoveType ? R.drawable.ic_less_time : R.drawable.ic_more_time);

        int titleResId;
        if (mPrefKey != null) {
            titleResId = mIsRemoveType
                ? R.string.timer_button_remove_time_box_title
                : R.string.timer_button_time_box_title;
        } else {
            titleResId = mIsRemoveType
                ? R.string.remove_time_button_title
                : R.string.add_time_button_title;
        }

        return CustomDialog.create(
            requireContext(),
            null,
            icon,
            getString(titleResId),
            null,
            mBinding.getRoot(),
            getString(android.R.string.ok),
            (d, w) -> setDurationInSeconds(),
            getString(android.R.string.cancel),
            null,
            getString(R.string.label_default),
            (d, w) -> applyDurationInSeconds(DEFAULT_TIMER_TIME_BUTTON_VALUE),
            alertDialog -> {
                mOkButton = alertDialog.getButton(AlertDialog.BUTTON_POSITIVE);
                mDefaultButton = alertDialog.getButton(AlertDialog.BUTTON_NEUTRAL);

                mOkButton.setEnabled(!isInvalidInput(inputMinutesText, inputSecondsText));
                mDefaultButton.setEnabled(isNotDefaultDuration(inputMinutesText, inputSecondsText));
            },
            CustomDialog.SoftInputMode.SHOW_KEYBOARD
        );
    }

    @Override
    public void onResume() {
        super.onResume();

        mBinding.editMinutes.requestFocus();
        mBinding.editMinutes.postDelayed(() -> {
            if (getDialog() != null) {
                Utils.showKeyboard(getDialog().getWindow(), mBinding.editMinutes);
            }
        }, Utils.UI_SETTLE_SHORT_DELAY_MS);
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

        mInput = null;

        mBinding = null;

        mOkButton = null;
        mDefaultButton = null;

        super.onDestroyView();
    }

    /**
     * Sets the duration in seconds into the timer "Add time" or "Remove time" button.
     */
    private void setDurationInSeconds() {
        String minutesText = Objects.requireNonNull(mBinding.editMinutes.getText()).toString();
        String secondsText = Objects.requireNonNull(mBinding.editSeconds.getText()).toString();

        int minutes = 0;
        int seconds = 0;

        if (!minutesText.isEmpty()) {
            minutes = Integer.parseInt(minutesText);
        }

        if (!secondsText.isEmpty()) {
            seconds = Integer.parseInt(secondsText);
        }

        int totalSeconds = minutes * 60 + seconds;

        applyDurationInSeconds(totalSeconds);
    }

    /**
     * Apply the duration in seconds.
     */
    private void applyDurationInSeconds(int totalSeconds) {
        Bundle result = new Bundle();

        result.putInt(TIME_BUTTON_VALUE, totalSeconds);

        if (mTimerId >= 0) {
            getParentFragmentManager().setFragmentResult(mIsRemoveType ? REQUEST_REMOVE_TIME_DURATION : REQUEST_ADD_TIME_DURATION, result);
        } else {
            result.putString(RESULT_PREF_KEY, requireArguments().getString(ARG_PREF_KEY));
            getParentFragmentManager().setFragmentResult(REQUEST_KEY, result);
        }
    }

    /**
     * @return {@code true} if:
     * <ul>
     *     <li>minutes are less than 0 or greater than 60</li>
     *     <li>seconds are less than 0 or greater than 59</li>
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

        mBinding.dialogInputLayoutMinutes.setBoxStrokeColor(invalidColor);
        mBinding.dialogInputLayoutMinutes.setHintTextColor(ColorStateList.valueOf(invalidColor));
        mBinding.dialogInputLayoutMinutes.setEnabled(!secondsInvalid);

        mBinding.dialogInputLayoutSeconds.setBoxStrokeColor(invalidColor);
        mBinding.dialogInputLayoutSeconds.setHintTextColor(ColorStateList.valueOf(invalidColor));
        mBinding.dialogInputLayoutSeconds.setEnabled(!minutesInvalid);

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
                titleText.setText(getString(mIsRemoveType
                    ? R.string.timer_button_remove_time_box_title
                    : R.string.timer_button_time_box_title)
                );
            } else {
                titleText.setCompoundDrawablesRelativeWithIntrinsicBounds(AppCompatResources.getDrawable(
                    requireContext(), mIsRemoveType ? R.drawable.ic_less_time : R.drawable.ic_more_time), null, null, null);
                titleText.setText(getString(mIsRemoveType ? R.string.remove_time_button_title : R.string.add_time_button_title));
            }

        }

        int validColor = MaterialColors.getColor(requireContext(), androidx.appcompat.R.attr.colorPrimary, Color.BLACK);

        mBinding.dialogInputLayoutMinutes.setBoxStrokeColor(validColor);
        mBinding.dialogInputLayoutMinutes.setHintTextColor(ColorStateList.valueOf(validColor));
        mBinding.dialogInputLayoutMinutes.setEnabled(true);

        mBinding.dialogInputLayoutSeconds.setBoxStrokeColor(validColor);
        mBinding.dialogInputLayoutSeconds.setHintTextColor(ColorStateList.valueOf(validColor));
        mBinding.dialogInputLayoutSeconds.setEnabled(true);

        if (mOkButton != null) {
            mOkButton.setEnabled(true);
        }

        if (mDefaultButton != null) {
            String minutesText = mBinding.editMinutes.getText() != null ? mBinding.editMinutes.getText().toString() : "";
            String secondsText = mBinding.editSeconds.getText() != null ? mBinding.editSeconds.getText().toString() : "";
            mDefaultButton.setEnabled(isNotDefaultDuration(minutesText, secondsText));
        }
    }

    /**
     * @return {@code true} if the duration in the timer add button is not the default value;
     * {@code false} otherwise.
     */
    private boolean isNotDefaultDuration(@NonNull String minutesText, @NonNull String secondsText) {
        int minutes = minutesText.isEmpty() ? 0 : Integer.parseInt(minutesText);
        int seconds = secondsText.isEmpty() ? 0 : Integer.parseInt(secondsText);

        int totalSeconds = minutes * 60 + seconds;

        return totalSeconds != DEFAULT_TIMER_TIME_BUTTON_VALUE;
    }

    /**
     * Alters the UI to indicate when input is valid or invalid.
     * Note: In the minutes field, if the minutes are equal to 60, the entry can be validated with
     * the enter key, otherwise the enter key will switch to the seconds field.
     */
    private class TextChangeListener implements TextWatcher {

        @Override
        public void onTextChanged(@Nullable CharSequence charSequence, int start, int before, int count) {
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
                mBinding.dialogInputLayoutSeconds.setEnabled(false);

                if (!"0".equals(secondsText)) {
                    mBinding.editSeconds.setText("0");
                }
            } else {
                mBinding.editMinutes.setImeOptions(EditorInfo.IME_ACTION_NEXT);
                mBinding.dialogInputLayoutSeconds.setEnabled(true);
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
     * Handles completing the "Add time" or "Remove time" button edit from the IME keyboard.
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
                    setDurationInSeconds();
                    dismiss();
                }
                return true;
            }

            return false;
        }
    }

}
