/*
 * Copyright (C) 2012 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.best.deskclock.dialogfragment;

import static android.view.View.VISIBLE;
import static com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences;

import android.app.Dialog;
import android.content.DialogInterface;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.FragmentManager;

import com.best.deskclock.R;
import com.best.deskclock.data.City;
import com.best.deskclock.data.DataModel;
import com.best.deskclock.data.SettingsDAO;
import com.best.deskclock.data.Timer;
import com.best.deskclock.databinding.DialogEditTextBinding;
import com.best.deskclock.provider.Alarm;
import com.best.deskclock.uicomponents.CustomDialog;
import com.best.deskclock.utils.FormattedTextUtils;
import com.best.deskclock.utils.ThemeUtils;
import com.best.deskclock.utils.Utils;

import java.util.Objects;

/**
 * DialogFragment to edit either the alarm label, timer label, or city note.
 */
public class LabelDialogFragment extends DialogFragment {

    /**
     * The tag that identifies instances of {@link LabelDialogFragment} in the fragment manager.
     */
    private static final String TAG = "label_dialog";

    public static final String REQUEST_KEY = "label_request_key";
    public static final String RESULT_LABEL = "result_label";
    public static final String RESULT_SYNC = "result_sync";

    public static final String REQUEST_CITY_NOTE = "label_request_city_note";
    public static final String RESULT_CITY_ID = "result_city_id";
    public static final String RESULT_CITY_NOTE = "result_city_note";
    private static final String ARG_CITY_ID = "city_id";
    private static final String ARG_CITY_NAME = "city_name";

    public static final String REQUEST_TIMER_LABEL = "request_timer_label";
    public static final String RESULT_TIMER_LABEL = "result_timer_label";
    private static final String ARG_TIMER_ID = "arg_timer_id";

    private static final String ARG_LABEL = "arg_label";
    private static final String ARG_IS_ALARM = "arg_is_alarm";
    private static final String ARG_SYNC_ALARM_BY_LABEL = "arg_sync_alarm_by_label";

    private DialogEditTextBinding mBinding;

    private Button mDefaultButton;
    private boolean mIsAlarm;
    private int mTimerId;
    private String mDefaultTimerLabel = null;
    private String mCityId;

    private final TextWatcher mTextWatcher = new TextChangeListener();

    /**
     * Creates a new instance of {@link LabelDialogFragment} to edit the label of the given alarm.
     *
     * @param alarmLabel the current label of the alarm, or an empty string if none
     */
    @NonNull
    public static LabelDialogFragment newInstance(@NonNull String alarmLabel, boolean syncAlarmByLabel) {

        final Bundle args = new Bundle();
        args.putBoolean(ARG_IS_ALARM, true);
        args.putString(ARG_LABEL, alarmLabel);
        args.putBoolean(ARG_SYNC_ALARM_BY_LABEL, syncAlarmByLabel);

        final LabelDialogFragment frag = new LabelDialogFragment();
        frag.setArguments(args);
        return frag;
    }

    /**
     * Creates a new instance of {@link LabelDialogFragment} to edit the label of the given timer.
     *
     * @param timerId the {@link Timer} id whose label will be edited.
     */
    @NonNull
    public static LabelDialogFragment newInstance(int timerId, @NonNull String label) {
        final Bundle args = new Bundle();
        args.putInt(ARG_TIMER_ID, timerId);
        args.putString(ARG_LABEL, label);

        final LabelDialogFragment frag = new LabelDialogFragment();
        frag.setArguments(args);
        return frag;
    }

    /**
     * Creates a new instance of {@link LabelDialogFragment} to edit or add a note for the specified city.
     *
     * @param cityId      the unique identifier of the city
     * @param cityName    the name of the {@link City} to display in the dialog title
     * @param currentNote the existing note for the city, or an empty string if none
     */
    @NonNull
    public static LabelDialogFragment newInstance(@NonNull String cityId, @NonNull String cityName, @Nullable String currentNote) {

        LabelDialogFragment fragment = new LabelDialogFragment();
        Bundle args = new Bundle();
        args.putString(ARG_CITY_ID, cityId);
        args.putString(ARG_CITY_NAME, cityName);
        args.putString(ARG_LABEL, currentNote);

        fragment.setArguments(args);
        return fragment;
    }

    /**
     * Displays {@link LabelDialogFragment} with the given {@code fragment}.
     */
    public static void show(@NonNull FragmentManager manager, @NonNull LabelDialogFragment fragment) {
        Utils.showDialogFragment(manager, fragment, TAG);
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        // As long as the label box exists, save its state.
        outState.putString(ARG_LABEL, Objects.requireNonNull(mBinding.edit.getText()).toString());

        if (mIsAlarm) {
            outState.putBoolean(ARG_SYNC_ALARM_BY_LABEL, mBinding.syncAlarmByLabelCheckbox.isChecked());
        }
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        final Typeface generalTypeface = ThemeUtils.loadFont(SettingsDAO.getGeneralFont(getDefaultSharedPreferences()));
        final Bundle args = requireArguments();
        mIsAlarm = args.getBoolean(ARG_IS_ALARM, false);
        String label = args.getString(ARG_LABEL);
        boolean syncAlarmByLabel = mIsAlarm && args.getBoolean(ARG_SYNC_ALARM_BY_LABEL, false);

        mTimerId = args.getInt(ARG_TIMER_ID, -1);
        if (isTimer()) {
            Timer timer = getTimer();
            if (timer != null) {
                mDefaultTimerLabel = FormattedTextUtils.buildDefaultTimerLabel(timer.getLength());
            }
        }

        mCityId = requireArguments().getString(ARG_CITY_ID);
        String cityName = requireArguments().getString(ARG_CITY_NAME);

        if (savedInstanceState != null) {
            label = savedInstanceState.getString(ARG_LABEL, label);
            syncAlarmByLabel = savedInstanceState.getBoolean(ARG_SYNC_ALARM_BY_LABEL, syncAlarmByLabel);
        }

        final Drawable drawable;
        int iconResId;
        final CharSequence title;
        final CharSequence hint;

        if (mIsAlarm) {
            iconResId = R.drawable.ic_label;
            title = getString(R.string.alarm_label_box_title);
            hint = getString(R.string.label_description);
        } else if (isTimer()) {
            iconResId = R.drawable.ic_label;
            title = getString(R.string.timer_label_box_title);
            hint = getString(R.string.label_description);
        } else if (isCity()) {
            iconResId = R.drawable.ic_note;
            title = getString(R.string.city_note_dialog_title, cityName);
            hint = getString(R.string.city_note_hint);
        } else {
            iconResId = 0;
            title = null;
            hint = null;
        }

        // Load the icon if applicable
        if (iconResId != 0) {
            drawable = AppCompatResources.getDrawable(requireContext(), iconResId);
        } else {
            drawable = null;
        }

        mBinding = DialogEditTextBinding.inflate(getLayoutInflater());

        mBinding.textInputLayout.setTypeface(generalTypeface);
        mBinding.edit.setTypeface(generalTypeface);

        mBinding.textInputLayout.setHint(hint);

        mBinding.edit.setText(label);
        mBinding.edit.addTextChangedListener(mTextWatcher);
        mBinding.edit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        mBinding.edit.selectAll();
        mBinding.edit.requestFocus();
        mBinding.edit.setMaxLines(5);
        mBinding.edit.setHorizontallyScrolling(false);
        mBinding.edit.setImeOptions(EditorInfo.IME_ACTION_DONE);
        mBinding.edit.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                setLabel();
                dismiss();
                return true;
            }
            return false;
        });

        ThemeUtils.disableAutofill(mBinding.edit);

        if (mIsAlarm) {
            mBinding.divider.setVisibility(VISIBLE);

            mBinding.syncAlarmByLabelCheckbox.setTypeface(generalTypeface);
            mBinding.syncAlarmByLabelCheckbox.setVisibility(VISIBLE);
            mBinding.syncAlarmByLabelCheckbox.setEnabled(isLabelNotEmpty());
            mBinding.syncAlarmByLabelCheckbox.setChecked(syncAlarmByLabel);
        }

        return CustomDialog.create(
            requireContext(),
            null,
            drawable,
            title,
            null,
            mBinding.getRoot(),
            getString(android.R.string.ok),
            (d, w) -> setLabel(),
            getString(android.R.string.cancel),
            null,
            getString(isTimer() ? R.string.reset : R.string.delete),
            (d, w) -> {
                if (isTimer()) {
                    applyLabel(mDefaultTimerLabel);
                } else {
                    mBinding.syncAlarmByLabelCheckbox.setChecked(false);

                    applyLabel("");
                }
            },
            alertDialog -> {
                mDefaultButton = alertDialog.getButton(AlertDialog.BUTTON_NEUTRAL);

                mDefaultButton.setEnabled(isDefaultButtonEnabled());
            },
            CustomDialog.SoftInputMode.SHOW_KEYBOARD
        );
    }

    @Override
    public void onResume() {
        super.onResume();

        mBinding.edit.requestFocus();
        mBinding.edit.postDelayed(() -> {
            if (getDialog() != null) {
                Utils.showKeyboard(getDialog().getWindow(), mBinding.edit);
            }
        }, Utils.UI_SETTLE_SHORT_DELAY_MS);
    }

    @Override
    public void onDismiss(@NonNull DialogInterface dialog) {
        // Prevent the search bar from collapsing by ignoring the automatic menu invalidation
        // triggered when the Dialog is dismissed.
        if (!isCity()) {
            Utils.ignoreNextMenuInvalidation(getActivity());
        }

        super.onDismiss(dialog);
    }

    @Override
    public void onDestroyView() {
        // Stop callbacks from the IME since there is no view to process them.
        mBinding.edit.setOnEditorActionListener(null);
        mBinding.edit.removeTextChangedListener(mTextWatcher);

        mBinding = null;

        mDefaultButton = null;

        super.onDestroyView();
    }

    /**
     * Set the label or note entered by the user to the appropriate target:
     * an {@link Alarm}, a {@link Timer}, or a {@link City}.
     * <p>
     * If the input is only whitespace, it will be treated as an empty label.
     */
    private void setLabel() {
        String label = Objects.requireNonNull(mBinding.edit.getText()).toString();
        if (label.trim().isEmpty()) {
            // Don't allow user to input label with only whitespace.
            label = "";
        }

        applyLabel(label);
    }

    /**
     * Apply the label.
     */
    private void applyLabel(@NonNull String label) {
        String trimmedLabel = label.trim();

        if (isTimer()) {
            Bundle result = new Bundle();
            result.putString(RESULT_TIMER_LABEL, trimmedLabel);
            getParentFragmentManager().setFragmentResult(REQUEST_TIMER_LABEL, result);
        } else if (isCity()) {
            Bundle result = new Bundle();
            result.putString(RESULT_CITY_ID, mCityId);
            result.putString(RESULT_CITY_NOTE, trimmedLabel);
            getParentFragmentManager().setFragmentResult(REQUEST_CITY_NOTE, result);
        } else {
            Bundle result = new Bundle();
            result.putString(RESULT_LABEL, trimmedLabel);
            result.putBoolean(RESULT_SYNC, mBinding.syncAlarmByLabelCheckbox.isChecked());
            getParentFragmentManager().setFragmentResult(REQUEST_KEY, result);
        }
    }

    /**
     * @return {@code true} if the dialog is editing a timer label.
     */
    private boolean isTimer() {
        return mTimerId >= 0;
    }

    /**
     * @return {@code true} if the dialog is editing a city note.
     */
    private boolean isCity() {
        return mCityId != null;
    }

    /**
     * @return {@code true} if the label text field is not empty; {@code false} otherwise.
     */
    private boolean isLabelNotEmpty() {
        return !TextUtils.isEmpty(Objects.requireNonNull(mBinding.edit.getText()).toString());
    }

    /**
     * @return {@code true} if this is not the timer's default label. {@code false} otherwise.
     */
    private boolean isNotDefaultTimerLabel() {
        if (mDefaultTimerLabel == null) {
            // Fallback
            return true;
        }

        String currentInput = Objects.requireNonNull(mBinding.edit.getText()).toString();
        return !currentInput.equals(mDefaultTimerLabel);
    }

    /**
     * @return {@code true} if the "Default" button is enabled. {@code false} otherwise.
     */
    private boolean isDefaultButtonEnabled() {
        if (isTimer()) {
            return isNotDefaultTimerLabel();
        } else {
            return isLabelNotEmpty();
        }
    }

    /**
     * @return the timer for which the label is being edited.
     */
    @Nullable
    private Timer getTimer() {
        if (mTimerId < 0) {
            return null;
        }

        return DataModel.getDataModel().getTimer(mTimerId);
    }

    /**
     * A listener that reacts to text changes in the label field.
     * <p>Enables or disables the default button depending on whether the label text is empty.</p>
     */
    private class TextChangeListener implements TextWatcher {

        @Override
        public void onTextChanged(@Nullable CharSequence charSequence, int start, int before, int count) {
            mBinding.syncAlarmByLabelCheckbox.setEnabled(isLabelNotEmpty());

            if (!isLabelNotEmpty()) {
                mBinding.syncAlarmByLabelCheckbox.setChecked(false);
            }

            if (mDefaultButton != null) {
                mDefaultButton.setEnabled(isDefaultButtonEnabled());
            }
        }

        @Override
        public void beforeTextChanged(@Nullable CharSequence charSequence, int start, int count, int after) {
        }

        @Override
        public void afterTextChanged(@Nullable Editable editable) {
        }
    }

}
