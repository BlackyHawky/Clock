// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.dialogfragment;

import static com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences;
import static com.best.deskclock.settings.PreferencesDefaultValues.DEFAULT_VIBRATION_PATTERN;

import android.app.Dialog;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Vibrator;
import android.widget.Button;
import android.widget.RadioButton;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.FragmentManager;

import com.best.deskclock.R;
import com.best.deskclock.data.SettingsDAO;
import com.best.deskclock.data.Timer;
import com.best.deskclock.databinding.VibrationPatternDialogBinding;
import com.best.deskclock.uicomponents.CustomDialog;
import com.best.deskclock.utils.ThemeUtils;
import com.best.deskclock.utils.Utils;

/**
 * DialogFragment to set a new vibration pattern for alarms.
 */
public class VibrationPatternDialogFragment extends DialogFragment {

    /**
     * The tag that identifies instances of {@link VibrationPatternDialogFragment} in the fragment manager.
     */
    private static final String TAG = "vibration_pattern_dialog";

    private static final String ARG_PREF_KEY = "arg_pref_key";
    public static final String REQUEST_KEY = "vibration_request_key";
    private static final String ARG_TIMER_ID = "arg_timer_id";
    public static final String RESULT_PATTERN_KEY = "result_pattern_key";
    public static final String RESULT_PREF_KEY = "result_pref_key";
    private static final String VIBRATION_PATTERN = "vibration_pattern";

    private String mPrefKey;
    private String mSelectedPatternKey;
    private Vibrator mVibrator;

    /**
     * Creates a new instance of {@link VibrationPatternDialogFragment} for use
     * in the settings screen, allowing the user to choose a vibration pattern.
     *
     * @param key              The shared preference key used to identify the setting.
     * @param vibrationPattern The currently selected vibration pattern key,
     *                         which will be preselected in the dialog.
     * @return A configured instance of {@link VibrationPatternDialogFragment}.
     */
    @NonNull
    public static VibrationPatternDialogFragment newInstance(@NonNull String key, @NonNull String vibrationPattern) {
        Bundle args = new Bundle();
        args.putString(ARG_PREF_KEY, key);
        args.putString(VIBRATION_PATTERN, vibrationPattern);

        VibrationPatternDialogFragment frag = new VibrationPatternDialogFragment();
        frag.setArguments(args);
        return frag;
    }

    /**
     * Creates a new instance of {@link VibrationPatternDialogFragment} for use
     * in the alarm editing panel, where the vibration pattern is configured for a specific alarm.
     *
     * @param vibrationPattern The vibration pattern.
     */
    @NonNull
    public static VibrationPatternDialogFragment newInstance(@NonNull String vibrationPattern) {
        final Bundle args = new Bundle();

        args.putString(VIBRATION_PATTERN, vibrationPattern);

        final VibrationPatternDialogFragment fragment = new VibrationPatternDialogFragment();
        fragment.setArguments(args);
        return fragment;
    }

    /**
     * Creates a new instance of {@link VibrationPatternDialogFragment} for use
     * in the timer editing panel, where the vibration pattern is configured for a specific timer.
     *
     * @param timerId          The {@link Timer} id whose vibration pattern will be edited.
     * @param vibrationPattern The vibration pattern.
     */
    @NonNull
    public static VibrationPatternDialogFragment newInstance(int timerId, @NonNull String vibrationPattern) {
        final Bundle args = new Bundle();

        args.putInt(ARG_TIMER_ID, timerId);
        args.putString(VIBRATION_PATTERN, vibrationPattern);

        final VibrationPatternDialogFragment fragment = new VibrationPatternDialogFragment();
        fragment.setArguments(args);
        return fragment;
    }

    /**
     * Displays {@link VibrationPatternDialogFragment}.
     */
    public static void show(@NonNull FragmentManager manager, @NonNull VibrationPatternDialogFragment fragment) {
        Utils.showDialogFragment(manager, fragment, TAG);
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(VIBRATION_PATTERN, mSelectedPatternKey);
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        SharedPreferences prefs = getDefaultSharedPreferences(requireContext());
        Typeface typeface = ThemeUtils.loadFont(SettingsDAO.getGeneralFont(prefs));

        final Bundle args = requireArguments();

        mPrefKey = args.getString(ARG_PREF_KEY, null);

        mVibrator = requireContext().getApplicationContext().getSystemService(Vibrator.class);

        mSelectedPatternKey = args.getString(VIBRATION_PATTERN, DEFAULT_VIBRATION_PATTERN);
        if (savedInstanceState != null) {
            mSelectedPatternKey = savedInstanceState.getString(VIBRATION_PATTERN, mSelectedPatternKey);
        }

        VibrationPatternDialogBinding binding = VibrationPatternDialogBinding.inflate(getLayoutInflater());

        RadioButton[] buttons = {
            binding.vibrationPatternDefaultButton, binding.vibrationPatternSoftButton, binding.vibrationPatternStrongButton,
            binding.vibrationPatternHeartbeatButton, binding.vibrationPatternEscalatingButton, binding.vibrationPatternTickTockButton
        };

        String[] values = getResources().getStringArray(R.array.vibration_pattern_values);

        for (int i = 0; i < buttons.length; i++) {
            buttons[i].setTag(values[i]);
            buttons[i].setTypeface(typeface);

            if (values[i].equals(mSelectedPatternKey)) {
                buttons[i].setChecked(true);
            }
        }

        binding.vibrationRadioGroup.setOnCheckedChangeListener((group, checkedId) -> {
            RadioButton rb = group.findViewById(checkedId);
            if (rb != null) {
                mSelectedPatternKey = (String) rb.getTag();
                mVibrator.cancel();
                ThemeUtils.cancelRadioButtonDrawableAnimations(group);
            }
        });

        return CustomDialog.create(
            requireContext(),
            null,
            mPrefKey != null ? null : AppCompatResources.getDrawable(requireContext(), R.drawable.ic_earthquake),
            getString(R.string.vibration_pattern_title),
            null,
            binding.getRoot(),
            getString(android.R.string.ok),
            (d, w) -> {
                mVibrator.cancel();
                savePattern(mSelectedPatternKey);
            },
            getString(android.R.string.cancel),
            (d, w) -> mVibrator.cancel(),
            getString(R.string.preview_title),
            null,
            alertDialog -> {
                Button neutralButton = alertDialog.getButton(AlertDialog.BUTTON_NEUTRAL);
                neutralButton.setOnClickListener(v -> {
                    if (mSelectedPatternKey != null) {
                        mVibrator.cancel();

                        long[] pattern = Utils.getVibrationPatternForKey(mSelectedPatternKey);

                        Utils.executeVibrations(mVibrator, pattern, 0);
                    }
                });
            },
            CustomDialog.SoftInputMode.NONE
        );
    }

    @Override
    public void onStop() {
        mVibrator.cancel();

        super.onStop();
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
        mVibrator = null;

        super.onDestroyView();
    }

    /**
     * Saves the selected vibration pattern by posting a fragment result.
     *
     * @param patternKey The key representing the selected vibration pattern.
     */
    private void savePattern(@NonNull String patternKey) {
        Bundle result = new Bundle();
        result.putString(RESULT_PATTERN_KEY, patternKey);

        if (mPrefKey != null) {
            result.putString(RESULT_PREF_KEY, mPrefKey);
        }

        getParentFragmentManager().setFragmentResult(REQUEST_KEY, result);
    }

}

