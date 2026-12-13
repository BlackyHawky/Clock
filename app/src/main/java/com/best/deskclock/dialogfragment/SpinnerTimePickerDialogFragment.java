// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.dialogfragment;

import android.app.Dialog;
import android.content.DialogInterface;
import android.os.Bundle;
import android.text.InputType;
import android.text.format.DateFormat;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.NumberPicker;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.FragmentManager;

import com.best.deskclock.R;
import com.best.deskclock.data.DataModel;
import com.best.deskclock.databinding.AlarmSpinnerTimePickerBinding;
import com.best.deskclock.uicomponents.CustomDialog;
import com.best.deskclock.utils.ThemeUtils;
import com.best.deskclock.utils.Utils;

import java.text.DateFormatSymbols;
import java.util.Calendar;
import java.util.Locale;

/**
 * Custom component to display a time selection dialog using spinners.
 * This custom implementation allows the user to pick the hour and minute
 * (and AM/PM indicator for 12-hour mode) through spinners.
 * <p>
 * The main differences from the default Android TimePicker are:
 * <ul>
 *  <li>The hours do not automatically change when the minutes change from 59 to 0 or from 0 to 59,
 * allowing for more precise control over the time selection;
 *  <li>Time can be set with the enter key on the keyboard.
 * </ul>
 */
public class SpinnerTimePickerDialogFragment extends DialogFragment {

    /**
     * The tag that identifies instances of {@link SpinnerTimePickerDialogFragment} in the fragment manager.
     */
    private static final String TAG = "alarm_time_picker_dialog";
    private static final String ARG_HOURS = "arg_hours";
    private static final String ARG_MINUTES = "arg_minutes";
    private static final String ARG_AM_PM = "arg_am_pm";
    public static final String REQUEST_KEY = "spinner_time_picker_request_key";
    public static final String BUNDLE_KEY_HOURS = "spinner_time_picker_hours";
    public static final String BUNDLE_KEY_MINUTES = "spinner_time_picker_minutes";

    private AlarmSpinnerTimePickerBinding mBinding;

    private Locale mLocale;

    /**
     * Creates a new instance of {@link SpinnerTimePickerDialogFragment} for use
     * in the alarm view, where the time is configured for a specific alarm.
     *
     * @param hours   The alarm hours.
     * @param minutes The alarm minutes.
     */
    @NonNull
    public static SpinnerTimePickerDialogFragment newInstance(int hours, int minutes) {
        final Bundle args = new Bundle();
        args.putInt(ARG_HOURS, hours);
        args.putInt(ARG_MINUTES, minutes);

        final SpinnerTimePickerDialogFragment frag = new SpinnerTimePickerDialogFragment();
        frag.setArguments(args);
        return frag;
    }

    /**
     * Displays {@link SpinnerTimePickerDialogFragment}.
     */
    public static void show(@NonNull FragmentManager manager, @NonNull SpinnerTimePickerDialogFragment fragment) {
        Utils.showDialogFragment(manager, fragment, TAG);
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);

        // As long as the dialog exists, save its state.
        outState.putInt(ARG_HOURS, mBinding.hourPicker.getValue());

        outState.putInt(ARG_MINUTES, mBinding.minutePicker.getValue());

        if (!is24HourFormat()) {
            outState.putInt(ARG_AM_PM, mBinding.amPmPicker.getValue());
        }
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        final Bundle args = requireArguments();
        int hourValue = args.getInt(ARG_HOURS, 0);
        int minuteValue = args.getInt(ARG_MINUTES, 0);
        int amPmValue = hourValue >= 12 ? Calendar.PM : Calendar.AM;

        if (savedInstanceState != null) {
            hourValue = savedInstanceState.getInt(ARG_HOURS, hourValue);
            minuteValue = savedInstanceState.getInt(ARG_MINUTES, minuteValue);
            if (!is24HourFormat()) {
                amPmValue = savedInstanceState.getInt(ARG_AM_PM, amPmValue);
            }
        }

        mLocale = Utils.getLocaleFromContext(requireContext());

        mBinding = AlarmSpinnerTimePickerBinding.inflate(getLayoutInflater());

        setupNumberPickers(hourValue, minuteValue, amPmValue);

        setupEditTextInput(mBinding.hourPicker, InputType.TYPE_CLASS_NUMBER, EditorInfo.IME_ACTION_NEXT);
        int imeActionForMinute = is24HourFormat() ? EditorInfo.IME_ACTION_DONE : EditorInfo.IME_ACTION_NEXT;
        setupEditTextInput(mBinding.minutePicker, InputType.TYPE_CLASS_NUMBER, imeActionForMinute);
        setupEditTextInput(mBinding.amPmPicker, InputType.TYPE_CLASS_TEXT, EditorInfo.IME_ACTION_DONE);

        return CustomDialog.create(
            requireContext(),
            R.style.SpinnerDialogTheme,
            null,
            getString(R.string.time_picker_dialog_title),
            null,
            mBinding.getRoot(),
            getString(android.R.string.ok),
            (d, w) -> {
                mBinding.hourPicker.clearFocus();
                mBinding.minutePicker.clearFocus();
                if (!is24HourFormat()) {
                    mBinding.amPmPicker.clearFocus();
                }

                int selectedHour = mBinding.hourPicker.getValue();
                int selectedMinute = mBinding.minutePicker.getValue();
                int amPm = mBinding.amPmPicker.getValue();

                if (!is24HourFormat()) {
                    if (amPm == Calendar.PM && selectedHour < 12) {
                        selectedHour += 12;
                    }

                    if (amPm == Calendar.AM && selectedHour == 12) {
                        selectedHour = 0;
                    }
                }

                setAlarm(selectedHour, selectedMinute);
            },
            getString(android.R.string.cancel),
            null,
            null,
            null,
            null,
            CustomDialog.SoftInputMode.SHOW_KEYBOARD
        );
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
        mBinding = null;

        super.onDestroyView();
    }

    private void setAlarm(int hours, int minutes) {
        Bundle result = new Bundle();
        result.putInt(BUNDLE_KEY_HOURS, hours);
        result.putInt(BUNDLE_KEY_MINUTES, minutes);
        getParentFragmentManager().setFragmentResult(REQUEST_KEY, result);
    }

    /**
     * Configure the NumberPickers for the hour, minutes, and optionally the AM/PM format.
     * <p>
     * This method initializes the value ranges, display formats, default values, and specific behaviors
     * depending on the time format (24h or 12h).
     * <p>It also manages the layout of the AM/PM picker and the navigation behavior between fields,
     * as well as the logic to prevent the hour from changing when the minutes change from 59 to 0 or vice versa.</p>
     * <p>Finally, it sets a listener on the NumberPicker to trigger haptic feedback when the value changes.</p>
     */
    private void setupNumberPickers(int hour, int minute, int amPmValue) {
        // Hours setup
        if (is24HourFormat()) {
            mBinding.hourPicker.setMinValue(0);
            mBinding.hourPicker.setMaxValue(23);
            mBinding.hourPicker.setFormatter(value -> String.format(mLocale, "%02d", value));
            mBinding.hourPicker.setValue(hour);
        } else {
            mBinding.hourPicker.setMinValue(1);
            mBinding.hourPicker.setMaxValue(12);
            mBinding.hourPicker.setValue(hour % 12 == 0 ? 12 : hour % 12);
        }

        // Minutes setup
        mBinding.minutePicker.setMinValue(0);
        mBinding.minutePicker.setMaxValue(59);
        mBinding.minutePicker.setFormatter(value -> String.format(mLocale, "%02d", value));
        mBinding.minutePicker.setValue(minute);

        // AM/PM setup
        if (!is24HourFormat()) {
            // Dynamic positioning of AM/PM
            mBinding.timePickerLayout.removeView(mBinding.amPmPicker);
            if (isAmPmAtStart()) {
                mBinding.timePickerLayout.addView(mBinding.amPmPicker, 0);
            } else {
                mBinding.timePickerLayout.addView(mBinding.amPmPicker);
            }

            mBinding.amPmPicker.setMinValue(Calendar.AM);
            mBinding.amPmPicker.setMaxValue(Calendar.PM);
            mBinding.amPmPicker.setDisplayedValues(getAmPmStrings());
            mBinding.amPmPicker.setValue(amPmValue);
            mBinding.amPmPicker.setVisibility(View.VISIBLE);
        } else {
            mBinding.amPmPicker.setVisibility(View.GONE);
        }

        // Hours listener
        mBinding.hourPicker.setOnValueChangedListener((picker, oldVal, newVal) -> {
            picker.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            if (!is24HourFormat()) {
                // Passage 11→12 ou 12→11 → bascule AM/PM
                if ((oldVal == 11 && newVal == 12) || (oldVal == 12 && newVal == 11)) {
                    int currentAmPm = mBinding.amPmPicker.getValue();
                    mBinding.amPmPicker.setValue(currentAmPm == Calendar.AM ? Calendar.PM : Calendar.AM);
                }
            }
        });

        final int[] lastHour = {hour};

        // Minutes listener
        mBinding.minutePicker.setOnValueChangedListener((picker, oldVal, newVal) -> {
            picker.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);

            // Prevent hours from changing when the minutes change from 59 to 0 or from 0 to 59
            if ((oldVal == 59 && newVal == 0) || (oldVal == 0 && newVal == 59)) {
                mBinding.hourPicker.setValue(lastHour[0]);
            } else {
                lastHour[0] = mBinding.hourPicker.getValue();
            }
        });

        // AM/PM listener
        if (!is24HourFormat()) {
            mBinding.amPmPicker.setOnValueChangedListener((picker, oldVal, newVal) ->
                picker.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK));
        }

        // Divider setup
        mBinding.dividerText.setText(getTimeSeparator(is24HourFormat()));

        // Set up the correct focus navigation order
        mBinding.hourPicker.setNextFocusForwardId(R.id.minute_picker);
        if (!is24HourFormat()) {
            mBinding.minutePicker.setNextFocusForwardId(R.id.amPm_picker);
            mBinding.amPmPicker.setNextFocusForwardId(View.NO_ID);
        } else {
            mBinding.minutePicker.setNextFocusForwardId(View.NO_ID);
        }

        mBinding.dividerText.setNextFocusForwardId(View.NO_ID);
    }

    /**
     * This method checks the locale configuration of the device and returns an array containing the
     * AM and PM strings in the appropriate format. The method also ensures that narrow representations
     * (if available) are used when applicable. If no narrow forms are available, the standard AM/PM strings
     * are returned.
     */
    @NonNull
    private String[] getAmPmStrings() {
        DateFormatSymbols dfs = DateFormatSymbols.getInstance(mLocale);
        String[] amPm = dfs.getAmPmStrings();

        String[] result = new String[2];
        result[0] = amPm[0].length() > 4 ? amPm[0].substring(0, 1) : amPm[0];
        result[1] = amPm[1].length() > 4 ? amPm[1].substring(0, 1) : amPm[1];
        return result;
    }

    /**
     * This method checks the best date-time pattern for the current locale using the
     * "hm" skeleton (hour and minute). If the pattern starts with "a" (representing AM/PM),
     * it indicates that the AM/PM marker should be placed at the start (before the time),
     * otherwise, it will be placed after the time.
     *
     * @return {@code true} if the AM/PM indicator should appear before the time.
     * {@code false} if it should appear after.
     */
    private boolean isAmPmAtStart() {
        String pattern = DateFormat.getBestDateTimePattern(mLocale, "hm");
        return pattern.startsWith("a");
    }

    /**
     * This method checks the appropriate date-time pattern for the current locale and returns
     * the character or string used to separate the hours and minutes. It ensures that the separator
     * matches the format used in the system's locale and time format preferences (24-hour or 12-hour).
     */
    private String getTimeSeparator(boolean is24Hour) {
        String skeleton = is24Hour ? "Hm" : "hm";
        String pattern = DateFormat.getBestDateTimePattern(mLocale, skeleton);

        int hourIndex = pattern.lastIndexOf('H');
        if (hourIndex == -1) {
            hourIndex = pattern.lastIndexOf('h');
        }

        if (hourIndex == -1) {
            return ":"; // Fallback
        } else {
            int minuteIndex = pattern.indexOf('m', hourIndex + 1);
            if (minuteIndex == -1) {
                return String.valueOf(pattern.charAt(hourIndex + 1));
            } else {
                return pattern.substring(hourIndex + 1, minuteIndex);
            }
        }
    }

    /**
     * This method is used to customize the keyboard input handling in a NumberPicker of type EditText for a time picker.
     * It configures the keyboard and validation behavior when the user changes the hour, minute, or AM/PM.
     */
    private void setupEditTextInput(@NonNull NumberPicker numberPicker, int inputType, int imeOptions) {
        int count = numberPicker.getChildCount();
        for (int i = 0; i < count; i++) {
            View child = numberPicker.getChildAt(i);
            if (child instanceof EditText editText) {
                ThemeUtils.disableAutofill(editText);
                editText.setFocusable(true);
                editText.setFocusableInTouchMode(true);
                editText.setClickable(true);
                editText.setLongClickable(true);
                editText.setInputType(inputType);
                editText.setImeOptions(imeOptions);
                editText.setOnEditorActionListener((v, actionId, event) -> {
                    if (actionId == EditorInfo.IME_ACTION_DONE) {
                        numberPicker.clearFocus();

                        int selectedHour = mBinding.hourPicker.getValue();
                        int selectedMinute = mBinding.minutePicker.getValue();

                        if (!is24HourFormat() && numberPicker == mBinding.amPmPicker) {
                            int amPm = mBinding.amPmPicker.getValue();

                            if (amPm == Calendar.PM && selectedHour < 12) {
                                selectedHour += 12;
                            } else if (amPm == Calendar.AM && selectedHour == 12) {
                                selectedHour = 0;
                            }
                        }

                        setAlarm(selectedHour, selectedMinute);
                        dismiss();

                        return true;
                    }

                    return false;
                });
            }
        }
    }

    private boolean is24HourFormat() {
        return DataModel.getDataModel().is24HourFormat();
    }
}
