// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.dialogfragment;

import static com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences;

import android.annotation.SuppressLint;
import android.app.Dialog;
import android.content.DialogInterface;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.appcompat.widget.SearchView;
import androidx.core.util.Consumer;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.FragmentManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.best.deskclock.R;
import com.best.deskclock.data.DataModel;
import com.best.deskclock.data.SettingsDAO;
import com.best.deskclock.data.TimeZones;
import com.best.deskclock.databinding.TimeZoneDialogBinding;
import com.best.deskclock.uicomponents.CustomDialog;
import com.best.deskclock.utils.SearchUtils;
import com.best.deskclock.utils.ThemeUtils;
import com.best.deskclock.utils.Utils;
import com.google.android.material.radiobutton.MaterialRadioButton;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * DialogFragment to set the alarm time zone.
 */
public class TimeZoneDialogFragment extends DialogFragment  {

    /**
     * The tag that identifies instances of {@link TimeZoneDialogFragment} in the fragment manager.
     */
    public static final String TAG = "alarm_time_zone_dialog";

    public static final String REQUEST_KEY = "request_alarm_time_zone";
    public static final String RESULT_PREF_KEY = "result_pref_key";
    private static final String ARG_PREF_KEY = "arg_pref_key";
    public static final String RESULT_TIMEZONE = "result_time_zone";
    private static final String ARG_SELECTED_TIMEZONE = "arg_selected_timezone";

    private static final String KEY_SEARCH_QUERY = "search_query";
    private static final String KEY_IS_SEARCH_FOCUSED = "is_search_focused";

    private TimeZoneDialogBinding mBinding;

    private String mPrefKey;
    private boolean mIsSearchFocused = false;

    private TimeZoneAdapter mTimeZoneAdapter;

    private String mSelectedTimeZone = "";

    /**
     * Creates a new instance of {@link TimeZoneDialogFragment} for use in the settings screen,
     * allowing the user to choose a time zone.
     *
     * @param key      The shared preference key used to identify the setting.
     * @param timeZone The currently time zone, which will be preselected in the dialog.
     * @return A configured instance of {@link TimeZoneDialogFragment}.
     */
    @NonNull
    public static TimeZoneDialogFragment newInstance(@NonNull String key, @Nullable String timeZone) {
        Bundle args = new Bundle();
        args.putString(ARG_PREF_KEY, key);
        args.putString(ARG_SELECTED_TIMEZONE, timeZone == null ? "" : timeZone);

        TimeZoneDialogFragment frag = new TimeZoneDialogFragment();
        frag.setArguments(args);
        return frag;
    }

    /**
     * Creates a new instance of {@link TimeZoneDialogFragment} for use in the alarm editing panel,
     * where the time zone is configured for a specific alarm.
     * @param timeZone The ID of the current time zone (e.g., "America/New_York"), or "" / null for local time.
     */
    @NonNull
    public static TimeZoneDialogFragment newInstance(@Nullable String timeZone) {
        final Bundle args = new Bundle();
        args.putString(ARG_SELECTED_TIMEZONE, timeZone == null ? "" : timeZone);

        final TimeZoneDialogFragment fragment = new TimeZoneDialogFragment();
        fragment.setArguments(args);
        return fragment;
    }

    /**
     * Displays {@link TimeZoneDialogFragment}.
     */
    public static void show(@NonNull FragmentManager manager, @NonNull TimeZoneDialogFragment fragment) {
        Utils.showDialogFragment(manager, fragment, TAG);
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);

        outState.putString(ARG_SELECTED_TIMEZONE, mSelectedTimeZone);

        if (mBinding != null) {
            outState.putString(KEY_SEARCH_QUERY, mBinding.searchView.getQuery().toString());
        }

        outState.putBoolean(KEY_IS_SEARCH_FOCUSED, mIsSearchFocused);
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        TimeZones timeZones = DataModel.getDataModel().getTimeZones();
        Typeface typeface = ThemeUtils.loadFont(SettingsDAO.getGeneralFont(getDefaultSharedPreferences()));

        mPrefKey = requireArguments().getString(ARG_PREF_KEY, null);

        String selectedTimeZone = requireArguments().getString(ARG_SELECTED_TIMEZONE, "");
        if (savedInstanceState != null) {
            selectedTimeZone = savedInstanceState.getString(ARG_SELECTED_TIMEZONE, selectedTimeZone);
        }

        mSelectedTimeZone = selectedTimeZone;

        mBinding = TimeZoneDialogBinding.inflate(getLayoutInflater());

        final LinearLayoutManager layoutManager = new LinearLayoutManager(requireContext());

        mBinding.dialogRecyclerView.setLayoutManager(layoutManager);

        mTimeZoneAdapter = new TimeZoneAdapter(timeZones, mSelectedTimeZone, typeface, Utils.getLocaleFromContext(requireContext()),
            timeZoneId -> {
            mSelectedTimeZone = timeZoneId;
            saveAndDismiss(timeZoneId);
        });

        mBinding.dialogRecyclerView.setAdapter(mTimeZoneAdapter);

        // Disable the glow effect when scrolling through the time zone lists
        mBinding.dialogRecyclerView.setOverScrollMode(View.OVER_SCROLL_NEVER);

        bindSearchBar(typeface, savedInstanceState);

        final int selectedPosition = mTimeZoneAdapter.getSelectedPosition();

        if (selectedPosition != RecyclerView.NO_POSITION) {
            layoutManager.scrollToPosition(Math.max(0, selectedPosition - 5));
        }

        boolean isPreference = (mPrefKey != null);

        return CustomDialog.create(
            requireContext(),
            null,
            isPreference ? null : AppCompatResources.getDrawable(requireContext(), R.drawable.ic_globe_clock),
            getString(isPreference ? R.string.home_time_zone : R.string.timezone_title),
            null,
            mBinding.getRoot(),
            null,
            null,
            getString(android.R.string.cancel),
            null,
            getString(R.string.label_default),
            (d, w) -> saveAndDismiss(""),
            null,
            CustomDialog.SoftInputMode.NONE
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
        mIsSearchFocused = false;

        if (mBinding != null) {
            mBinding.dialogRecyclerView.setAdapter(null);
        }

        mTimeZoneAdapter = null;
        mBinding = null;

        super.onDestroyView();
    }

    private void bindSearchBar(@NonNull Typeface generalTypeface, @Nullable Bundle savedInstanceState) {
        SearchUtils.styleSearchView(mBinding.searchView, generalTypeface, getResources().getDisplayMetrics());

        mBinding.searchView.setOnQueryTextListener(new SearchView.OnQueryTextListener() {
            @Override
            public boolean onQueryTextSubmit(String query) {
                mBinding.searchView.clearFocus();
                return true;
            }

            @Override
            public boolean onQueryTextChange(String newText) {
                if (mTimeZoneAdapter != null) {
                    mTimeZoneAdapter.filter(newText);
                }
                return true;
            }
        });

        mBinding.searchView.setOnQueryTextFocusChangeListener((view, hasFocus) -> {
            if (isResumed()) {
                mIsSearchFocused = hasFocus;
            }

            if (getDialog() != null) {
                Window window = getDialog().getWindow();
                if (window == null) {
                    return;
                }

                if (hasFocus) {
                    window.setSoftInputMode(CustomDialog.getShowKeyboardSoftInputMode());
                } else {
                    window.setSoftInputMode(
                        WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN | WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
                }
            }
        });

        if (savedInstanceState != null) {
            String query = savedInstanceState.getString(KEY_SEARCH_QUERY, "");
            mIsSearchFocused = savedInstanceState.getBoolean(KEY_IS_SEARCH_FOCUSED, false);

            mBinding.searchView.setQuery(query, false);

            if (mTimeZoneAdapter != null) {
                mTimeZoneAdapter.filter(query);
            }

            if (mIsSearchFocused) {
                mBinding.searchView.requestFocus();

                mBinding.searchView.postDelayed(() -> {
                    if (getDialog() != null) {
                        Utils.showKeyboard(getDialog().getWindow(), mBinding.searchView);
                    }
                }, Utils.UI_SETTLE_SHORT_DELAY_MS);
            } else {
                mBinding.searchView.clearFocus();
            }
        } else {
            mBinding.searchView.post(() -> mBinding.searchView.clearFocus());
        }
    }

    private void saveAndDismiss(@NonNull String timeZone) {
        Bundle result = new Bundle();
        result.putString(RESULT_TIMEZONE, timeZone);

        if (mPrefKey != null) {
            result.putString(RESULT_PREF_KEY, mPrefKey);
        }

        getParentFragmentManager().setFragmentResult(REQUEST_KEY, result);
        dismiss();
    }

    // *********************************************
    // ** INTERNAL CLASSES FOR THE TIME ZONE LIST **
    // *********************************************

    private record TimeZoneItem(String id, String name) {
    }

    private static final class TimeZoneAdapter extends RecyclerView.Adapter<TimeZoneAdapter.TimeZoneViewHolder> {

        private final List<TimeZoneItem> mAllItems = new ArrayList<>();
        private final List<TimeZoneItem> mFilteredItems = new ArrayList<>();

        private final String mSelectedTimeZone;
        private final Consumer<String> mOnTimeZoneSelected;

        private final Typeface mGeneralTypeface;
        private final Locale mLocale;

        TimeZoneAdapter(@NonNull TimeZones timeZones, @NonNull String selectedTimeZone, @NonNull Typeface generalTypeface,
                        @NonNull Locale locale, @NonNull Consumer<String> onTimeZoneSelected) {

            mSelectedTimeZone = selectedTimeZone;
            mGeneralTypeface = generalTypeface;
            mLocale = locale;
            mOnTimeZoneSelected = onTimeZoneSelected;

            for (int i = 0; i < timeZones.timeZoneIds().length; i++) {
                mAllItems.add(new TimeZoneItem(
                    timeZones.timeZoneIds()[i].toString(),
                    timeZones.timeZoneNames()[i].toString()));
            }

            mFilteredItems.addAll(mAllItems);
        }

        @NonNull
        @Override
        public TimeZoneViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.time_zone_item, parent, false);

            return new TimeZoneViewHolder(view, mGeneralTypeface);
        }

        @Override
        public void onBindViewHolder(@NonNull TimeZoneViewHolder holder, int position) {
            TimeZoneItem item = mFilteredItems.get(position);

            holder.radioButton.setText(item.name);
            holder.radioButton.setTag(item.id);
            holder.radioButton.setChecked(TextUtils.equals(mSelectedTimeZone, item.id));

            holder.itemView.setOnClickListener(v -> mOnTimeZoneSelected.accept(item.id));
        }

        @Override
        public int getItemCount() {
            return mFilteredItems.size();
        }

        @SuppressLint("NotifyDataSetChanged")
        void filter(@NonNull String query) {
            mFilteredItems.clear();

            final String normalizedQuery = Utils.removeSpecialCharacters(query).toLowerCase(mLocale);

            if (normalizedQuery.isEmpty()) {
                mFilteredItems.addAll(mAllItems);
            } else {
                for (TimeZoneItem item : mAllItems) {
                    final String normalizedName = Utils.removeSpecialCharacters(item.name).toLowerCase(mLocale);

                    if (normalizedName.contains(normalizedQuery)) {
                        mFilteredItems.add(item);
                    }
                }
            }

            notifyDataSetChanged();
        }

        int getSelectedPosition() {
            for (int i = 0; i < mFilteredItems.size(); i++) {
                if (TextUtils.equals(mSelectedTimeZone, mFilteredItems.get(i).id)) {
                    return i;
                }
            }

            return RecyclerView.NO_POSITION;
        }

        private static final class TimeZoneViewHolder extends RecyclerView.ViewHolder {

            final MaterialRadioButton radioButton;

            TimeZoneViewHolder(@NonNull View itemView, @NonNull Typeface typeface) {
                super(itemView);

                radioButton = itemView.findViewById(R.id.radio_button);

                radioButton.setTypeface(typeface);
            }
        }
    }

}
