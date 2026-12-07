/*
 * Copyright (C) 2015 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.best.deskclock.alarms;

import static android.media.AudioManager.STREAM_ALARM;
import static android.view.View.GONE;
import static android.view.View.INVISIBLE;
import static android.view.View.VISIBLE;
import static androidx.core.util.TypedValueCompat.dpToPx;
import static com.best.deskclock.settings.PreferencesDefaultValues.AMOLED_DARK_MODE;
import static com.best.deskclock.settings.PreferencesDefaultValues.DEFAULT_ALARM_BACKGROUND_IMAGE;
import static com.best.deskclock.settings.PreferencesDefaultValues.SORT_ALARM_BY_NAME;
import static com.best.deskclock.settings.PreferencesDefaultValues.SORT_ALARM_BY_NEXT_ALARM_TIME;
import static com.best.deskclock.settings.PreferencesDefaultValues.SORT_ALARM_MANUALLY;
import static com.best.deskclock.settings.PreferencesDefaultValues.SPINNER_TIME_PICKER_STYLE;
import static com.best.deskclock.settings.PreferencesDefaultValues.VISIBLE_VOLUME;
import static com.best.deskclock.settings.PreferencesKeys.*;
import static com.best.deskclock.uidata.UiDataModel.Tab.ALARMS;

import android.annotation.SuppressLint;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toolbar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.appcompat.widget.SearchView;
import androidx.appcompat.widget.TooltipCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.graphics.drawable.DrawableCompat;
import androidx.core.os.BundleCompat;
import androidx.core.view.HapticFeedbackConstantsCompat;
import androidx.core.view.MenuProvider;
import androidx.core.widget.TextViewCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleOwner;
import androidx.loader.app.LoaderManager;
import androidx.loader.content.Loader;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.SimpleItemAnimator;
import androidx.transition.ChangeBounds;
import androidx.transition.Fade;
import androidx.transition.Transition;
import androidx.transition.TransitionManager;
import androidx.transition.TransitionSet;

import com.best.deskclock.DeskClock;
import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.base.DeskClockFragment;
import com.best.deskclock.data.SettingsDAO;
import com.best.deskclock.data.Weekdays;
import com.best.deskclock.databinding.AlarmFragmentBinding;
import com.best.deskclock.dialogfragment.AlarmDelayPickerDialogFragment;
import com.best.deskclock.dialogfragment.AlarmVolumeDialogFragment;
import com.best.deskclock.dialogfragment.CategoryDialogFragment;
import com.best.deskclock.dialogfragment.MaterialTimePickerDialogFragment;
import com.best.deskclock.dialogfragment.SpinnerTimePickerDialogFragment;
import com.best.deskclock.events.Events;
import com.best.deskclock.provider.Alarm;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.provider.ClockContract;
import com.best.deskclock.uicomponents.CustomTooltip;
import com.best.deskclock.uicomponents.EmptyViewController;
import com.best.deskclock.uicomponents.toast.SnackbarManager;
import com.best.deskclock.uicomponents.toast.ToastManager;
import com.best.deskclock.uidata.UiConfig;
import com.best.deskclock.utils.AlarmUtils;
import com.best.deskclock.utils.AnimatorUtils;
import com.best.deskclock.utils.LogUtils;
import com.best.deskclock.utils.RingtoneUtils;
import com.best.deskclock.utils.SdkUtils;
import com.best.deskclock.utils.ThemeUtils;
import com.best.deskclock.utils.Utils;
import com.google.android.material.badge.BadgeDrawable;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.tabs.TabLayout;
import com.google.android.material.timepicker.MaterialTimePicker;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * A fragment that displays a list of alarm time and allows interaction with them.
 */
public final class AlarmFragment extends DeskClockFragment
    implements LoaderManager.LoaderCallbacks<Cursor>, ScrollHandler, AlarmTouchContract {

    // This extra is used when receiving an intent to create an alarm, but no alarm details
    // have been passed in, so the alarm page should start the process of creating a new alarm.
    public static final String ALARM_CREATE_NEW_INTENT_EXTRA = "deskclock.create.new";

    // This extra is used when receiving an intent to scroll to specific alarm. If alarm
    // can not be found, and toast message will pop up that the alarm has be deleted.
    public static final String SCROLL_TO_ALARM_INTENT_EXTRA = "deskclock.scroll.to.alarm";

    private static final String KEY_SELECTED_ALARM = "key_selected_alarm";
    private static final String KEY_SIDE_BUTTONS_VISIBLE = "side_buttons_visible";
    private static final String SAVE_STATE_CATEGORY_ID = "save_state_category_id";
    private static final String KEY_IS_SEARCH_MODE = "is_search_mode";
    private static final String KEY_IS_SEARCH_FOCUSED = "is_search_focused";
    private static final String KEY_SEARCH_QUERY = "search_query";

    private AlarmFragmentBinding mBinding;

    private UiConfig.CardStyle mCardStyle;
    private String mAlarmFontPath;
    private Typeface mAlarmTypeface;
    private Drawable mToolbarSearchIcon;

    // Updates "Today/Tomorrow" in the UI when midnight passes.
    private final Runnable mMidnightUpdater = new MidnightRunnable();

    private Weekdays.Order mWeekdayOrder;
    private String mSortingPref;
    private Set<String> mStatusIconsToDisplay;
    private boolean mAreEnabledAlarmsFirst;
    private boolean mAreLockedAlarmsFirst;
    private boolean mAreSortedByCategory;
    private boolean mShouldAnimateCategoryChange;
    private boolean mShouldSwitchToNewCategory;
    private Drawable mDefaultTabIndicator;
    private boolean mIsEnabledAlarmBadgeDisplayed;
    private boolean mDeleteAlarmsWithCategory;
    private boolean mAreCategoryNavigationButtonsDisplayed;
    private boolean mIs24HourFormat;
    private boolean mIsFabLongPressEnabled;
    private boolean mIsLowAlarmVolumeWarningEnabled;
    private boolean mIsSearchMode = false;
    private boolean mIsSearchFocused = false;
    private String mCurrentSearchQuery = "";
    private boolean mSideButtonsVisible = false;
    private boolean mIsUiTransitioning = false;
    private boolean mGlobalHasActiveAlarms = false;
    private boolean mIsReordering = false;
    private boolean mAreSettingsChanged = false;
    private final SharedPreferences.OnSharedPreferenceChangeListener mPrefListener = (prefs, key) -> {
        if (key != null) {
            switch (key) {
                case KEY_ALARM_FONT, KEY_SORT_ALARM, KEY_DISPLAY_ENABLED_ALARMS_FIRST, KEY_DISPLAY_LOCKED_ALARMS_FIRST,
                     KEY_ENABLE_ALARM_SORTING_BY_CATEGORY, KEY_DISPLAY_ENABLED_ALARM_BADGE, KEY_DELETE_ALARMS_WITH_CATEGORY,
                     KEY_SWITCH_TO_NEW_CATEGORY, KEY_DISPLAY_CATEGORY_NAVIGATION_BUTTONS, KEY_STATUS_ICONS_TO_DISPLAY,
                     KEY_ENABLE_ALARM_FAB_LONG_PRESS, KEY_DISPLAY_TIME_REMAINING_UNTIL_NEXT_ALARM, KEY_DISPLAY_LOW_ALARM_VOLUME_WARNING -> {

                    mAreSettingsChanged = true;

                    if (isResumed()) {
                        applySettingsChanges();
                    }
                }
            }
        }
    };

    private boolean mIsTimeRemainingUntilNextAlarmDisplayed;
    private long mNextAlarmTimeInMillis = -1;
    private final Runnable mNextAlarmUpdater = new Runnable() {
        @Override
        public void run() {
            if (mBinding == null || !isAdded()) {
                return;
            }

            if (mNextAlarmTimeInMillis > 0) {
                long currentTime = Utils.currentTimeMillis();
                long delta = mNextAlarmTimeInMillis - currentTime;

                if (delta > 0) {
                    String remainingTime = AlarmUtils.formatTimeRemainingUntilNextAlarm(requireContext(), delta);

                    mBinding.timeRemainingUntilNextAlarmText.setText(remainingTime);

                    long delay = 60000 - (currentTime % 60000);
                    mBinding.timeRemainingUntilNextAlarmText.postDelayed(this, delay);
                } else {
                    mBinding.timeRemainingUntilNextAlarmText.removeCallbacks(this);
                }
            }
        }
    };

    // Data
    private Loader<?> mCursorLoader;
    private Alarm mPendingAlarmToEdit = null;
    private long mScrollToAlarmId = Alarm.INVALID_ID;
    private long mCurrentUpdateToken;
    private String mLastSortOrder;
    private long mCurrentCategoryId;

    // Controllers
    private AlarmAdapter mItemAdapter;
    private AlarmUpdateHandler mAlarmUpdateHandler;
    private EmptyViewController mEmptyViewController;
    private AlarmTimeClickHandler mAlarmTimeClickHandler;

    private final Handler mVolumeHandler = new Handler(Looper.getMainLooper());
    private final Runnable mVolumeRunnable = this::refreshUIState;
    private final BroadcastReceiver mVolumeReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(@NonNull Context context, @NonNull Intent intent) {
            if (RingtoneUtils.VOLUME_CHANGED_ACTION.equals(intent.getAction())) {
                mVolumeHandler.removeCallbacks(mVolumeRunnable);
                mVolumeHandler.postDelayed(mVolumeRunnable, RingtoneUtils.VOLUME_UPDATE_DELAY_MS);
            }
        }
    };

    private final TabLayout.OnTabSelectedListener mAlarmTabListener = new TabLayout.OnTabSelectedListener() {
        @Override
        public void onTabSelected(TabLayout.Tab tab) {
            updateTabTypeface(tab, true);

            Object tag = tab.getTag();
            if (tag instanceof Long) {
                long newCategoryId = (Long) tag;

                if (mCurrentCategoryId != newCategoryId) {
                    mCurrentCategoryId = newCategoryId;
                    mShouldAnimateCategoryChange = true;

                    if (!ThemeUtils.areSystemAnimationsDisabled(requireContext()) && !mEmptyViewController.isEmpty()) {
                        mBinding.alarmRecyclerView.animate().cancel();
                        mBinding.alarmRecyclerView.animate()
                            .alpha(0f)
                            .setDuration(AnimatorUtils.DEFAULT_ANIMATION_DURATION)
                            .withEndAction(() -> {
                                if (isAdded()) {
                                    mCursorLoader = LoaderManager.getInstance(AlarmFragment.this).restartLoader(0, null, AlarmFragment.this);
                                }
                            })
                            .start();
                    } else {
                        mCursorLoader = LoaderManager.getInstance(AlarmFragment.this).restartLoader(0, null, AlarmFragment.this);
                    }
                }
            }
        }

        @Override public void onTabUnselected(TabLayout.Tab tab) {
            updateTabTypeface(tab, false);
        }

        @Override public void onTabReselected(TabLayout.Tab tab) {
            Object tag = tab.getTag();
            if (tag instanceof Long) {
                long categoryId = (Long) tag;

                if (categoryId != Alarm.DEFAULT_CATEGORY_ID) {
                    String categoryName = tab.getText() != null ? tab.getText().toString() : "";
                    CategoryDialogFragment dialog = CategoryDialogFragment.newInstance(categoryId, categoryName);
                    CategoryDialogFragment.show(getParentFragmentManager(), dialog);
                }
            }
        }
    };

    /**
     * The public no-arg constructor required by all fragments.
     */
    public AlarmFragment() {
        super(ALARMS);
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        mToolbarSearchIcon = AppCompatResources.getDrawable(requireContext(), R.drawable.ic_search);
        if (mToolbarSearchIcon != null) {
            DrawableCompat.setTint(
                mToolbarSearchIcon,
                MaterialColors.getColor(requireContext(), com.google.android.material.R.attr.colorOnSurface, Color.BLACK)
            );
        }

        if (savedInstanceState != null) {
            mSideButtonsVisible = savedInstanceState.getBoolean(KEY_SIDE_BUTTONS_VISIBLE, false);
            mCurrentCategoryId = savedInstanceState.getLong(SAVE_STATE_CATEGORY_ID, Alarm.DEFAULT_CATEGORY_ID);
        } else {
            mCurrentCategoryId = SettingsDAO.getDefaultAlarmCategory(getPrefs());
        }

        refreshSettings();
    }

    @NonNull
    @SuppressLint("ClickableViewAccessibility")
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        super.onCreateView(inflater, container, savedInstanceState);

        mBinding = AlarmFragmentBinding.inflate(inflater, container, false);

        mBinding.alarmVolumeWarningBanner.volumeWarningButton.setOnClickListener(v -> {
                Utils.performHapticFeedback(v, isVibrationsEnabled(), HapticFeedbackConstantsCompat.VIRTUAL_KEY);
                RingtoneUtils.fixAlarmStreamLow(requireContext());
            }
        );

        mEmptyViewController = new EmptyViewController(mBinding.alarmRecyclerView, mBinding.alarmEmptyView);

        mAlarmUpdateHandler = new AlarmUpdateHandler(
            requireContext(), getPrefs(), getGeneralTypeface(), this, mBinding.alarmRootView, isVibrationsEnabled());

        AlarmTimeClickHandler.Config uiConfig = new AlarmTimeClickHandler.Config(
            SettingsDAO.getMaterialTimePickerStyle(getPrefs()),
            getFontsConfig(),
            SettingsDAO.getGlobalIntentId(getPrefs())
        );

        mAlarmTimeClickHandler = new AlarmTimeClickHandler(this, mAlarmUpdateHandler, uiConfig, this::buildNewAlarm);

        final GestureDetector gestureDetector = new GestureDetector(requireContext(), new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onSingleTapUp(@NonNull MotionEvent e) {
                hideSideButtonsWithFabAnimation();
                return true;
            }
        });

        mBinding.alarmRootView.setOnClickListener(v -> hideSideButtonsWithFabAnimation());

        mBinding.alarmRecyclerView.setOnTouchListener((v, event) -> {
            gestureDetector.onTouchEvent(event);
            return false;
        });

        mBinding.alarmRecyclerView.setLayoutManager(getLayoutManager());

        mBinding.alarmRecyclerView.addItemDecoration(new GridSpacingItemDecoration(getDisplayMetrics(), isRtl()));

        ThemeUtils.applyFabPaddingToRecyclerView(requireContext(), mBinding.alarmRecyclerView, getFabClearancePx());

        RecyclerView.ItemAnimator animator = mBinding.alarmRecyclerView.getItemAnimator();
        if (animator instanceof SimpleItemAnimator) {
            // Disable flash/blinking during updates (notifyItemChanged)
            ((SimpleItemAnimator) animator).setSupportsChangeAnimations(false);
        }

        // Schedule a runnable to update the "Today/Tomorrow" values displayed for non-repeating
        // alarms when midnight passes.
        getUiDataModel().addMidnightCallback(mMidnightUpdater, 100);

        return mBinding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        if (savedInstanceState != null) {
            mIsSearchMode = savedInstanceState.getBoolean(KEY_IS_SEARCH_MODE, false);
            mIsSearchFocused = savedInstanceState.getBoolean(KEY_IS_SEARCH_FOCUSED, false);
            mCurrentSearchQuery = savedInstanceState.getString(KEY_SEARCH_QUERY, "");
            Alarm restoredAlarm = BundleCompat.getParcelable(savedInstanceState, KEY_SELECTED_ALARM, Alarm.class);

            if (restoredAlarm != null && mAlarmTimeClickHandler != null) {
                mAlarmTimeClickHandler.setSelectedAlarm(restoredAlarm);
            }
        }

        String datePattern = DateFormat.getBestDateTimePattern(getLocale(), getString(R.string.abbrev_wday_month_day_no_year));
        String datePatternWithYear = DateFormat.getBestDateTimePattern(getLocale(), getString(R.string.abbrev_wday_month_day_with_year));

        UiConfig.DateFormat dateConfig = new UiConfig.DateFormat(getLocale(), datePattern, datePatternWithYear);

        mBinding.alarmVolumeWarningBanner.volumeWarningText.setTypeface(getGeneralBoldTypeface());
        mBinding.alarmVolumeWarningBanner.volumeWarningButton.setTypeface(getGeneralBoldTypeface());

        mBinding.nextAlarmTimeText.setTypeface(getGeneralBoldTypeface());
        mBinding.timeRemainingUntilNextAlarmText.setTypeface(getGeneralBoldTypeface());

        TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
            mBinding.nextAlarmTimeText,
            12,
            20,
            1,
            TypedValue.COMPLEX_UNIT_SP
        );

        TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
            mBinding.timeRemainingUntilNextAlarmText,
            12,
            16,
            1,
            TypedValue.COMPLEX_UNIT_SP
        );

        mItemAdapter = new AlarmAdapter(requireContext(), getFontsConfig(), dateConfig, getScreenConfig(), getCardStyleConfig(),
            getHapticsConfig(), mWeekdayOrder, mStatusIconsToDisplay, mIs24HourFormat, new AlarmAdapter.AlarmStateProvider() {
                @Override
                public boolean isRepeatDayStyleEnabled(long alarmId) {
                    return SettingsDAO.isRepeatDayStyleEnabled(getPrefs(), alarmId);
                }

                @Override
                public boolean canPreemptivelyDismiss(@NonNull Alarm alarm) {
                    return alarm.canPreemptivelyDismiss(SettingsDAO.isDismissButtonDisplayedWhenAlarmEnabled(getPrefs()));
                }

                @Override
                public boolean isDismissButtonDisplayed() {
                    return SettingsDAO.isDismissButtonDisplayedWhenAlarmEnabled(getPrefs());
                }
            }
        );

        mBinding.alarmRecyclerView.setAdapter(mItemAdapter);

        mItemAdapter.registerAdapterDataObserver(new RecyclerView.AdapterDataObserver() {
            @Override
            public void onChanged() {
                super.onChanged();

                refreshUIState();
            }
        });

        requireActivity().addMenuProvider(new MenuProvider() {
            @Override
            public void onCreateMenu(@NonNull Menu menu, @NonNull MenuInflater menuInflater) {
                // Do not populate the menu while scrolling between tabs.
                // This ensures the search icon disappears instantly instead of lingering during the swipe.
                if (getActivity() instanceof DeskClock deskClock && deskClock.isScrollingTabs()) {
                    return;
                }

                MenuItem searchItem = menu.add(0, R.id.menu_alarm_search, 0, R.string.search_alarm_title);

                configureSearchBar(searchItem);
            }

            @Override
            public boolean onMenuItemSelected(@NonNull MenuItem menuItem) {
                return false;
            }
        }, getViewLifecycleOwner(), Lifecycle.State.RESUMED);

        AlarmItemTouchHelper callback = new AlarmItemTouchHelper(
            requireContext(), this, mBinding.alarmRecyclerView, getFontsConfig(), getScreenConfig(), getHapticsConfig());

        ItemTouchHelper itemTouchHelper = new ItemTouchHelper(callback);

        if (ThemeUtils.areSystemAnimationsDisabled(requireContext())) {
            itemTouchHelper.attachToRecyclerView(null);
        } else {
            itemTouchHelper.attachToRecyclerView(mBinding.alarmRecyclerView);
        }

        mLastSortOrder = mSortingPref + "_enabledFirst=" + mAreEnabledAlarmsFirst + "_lockedFirst=" + mAreLockedAlarmsFirst;

        mCursorLoader = LoaderManager.getInstance(this).initLoader(0, null, this);

        setupAlarmCategoryTabs();

        setupFragmentResultListeners();

        getPrefs().registerOnSharedPreferenceChangeListener(mPrefListener);
    }

    @Override
    public void onStart() {
        super.onStart();

        IntentFilter filter = new IntentFilter(RingtoneUtils.VOLUME_CHANGED_ACTION);
        if (SdkUtils.isAtLeastAndroid13()) {
            requireContext().registerReceiver(mVolumeReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            requireContext().registerReceiver(mVolumeReceiver, filter);
        }
    }

    @Override
    public void onResume() {
        super.onResume();

        boolean isSystem24Hour = getDataModel().is24HourFormat();

        if (mAreSettingsChanged || mIs24HourFormat != isSystem24Hour) {
            applySettingsChanges();
        }

        // Check if another app asked us to create a blank new alarm.
        final Intent intent = requireActivity().getIntent();

        if (intent != null) {
            if (intent.hasExtra(ALARM_CREATE_NEW_INTENT_EXTRA)) {
                getUiDataModel().setSelectedTab(ALARMS);
                if (intent.getBooleanExtra(ALARM_CREATE_NEW_INTENT_EXTRA, false)) {
                    // An external app asked us to create a blank alarm.
                    startCreatingAlarm();
                }

                // Remove the CREATE_NEW extra now that we've processed it.
                intent.removeExtra(ALARM_CREATE_NEW_INTENT_EXTRA);
            } else if (intent.hasExtra(SCROLL_TO_ALARM_INTENT_EXTRA)) {
                getUiDataModel().setSelectedTab(ALARMS);

                long alarmId = intent.getLongExtra(SCROLL_TO_ALARM_INTENT_EXTRA, Alarm.INVALID_ID);
                if (alarmId != Alarm.INVALID_ID) {
                    Context appContext = requireContext().getApplicationContext();
                    ContentResolver cr = appContext.getContentResolver();

                    AppExecutors.getDiskIO().execute(() -> {
                        Alarm targetAlarm = Alarm.getAlarm(cr, alarmId);

                        AppExecutors.getMainThread().post(() -> {
                            if (mBinding != null && targetAlarm != null && isAdded()) {

                                setSmoothScrollStableId(alarmId);

                                if (mAreSortedByCategory && isCategoryMissing(mCurrentCategoryId, targetAlarm.categoryIds)) {
                                    selectAlarmTab(targetAlarm.categoryIds[0], false);
                                } else if (mCursorLoader != null && mCursorLoader.isStarted()) {
                                    // We need to force a reload here to make sure we have the latest view
                                    // of the data to scroll to.
                                    mCursorLoader.forceLoad();
                                }
                            }
                        });
                    });
                }

                if (intent.hasExtra(AlarmNotifications.EXTRA_MISSED_ALARM_NOTIFICATION)) {
                    if (intent.getBooleanExtra(AlarmNotifications.EXTRA_MISSED_ALARM_NOTIFICATION, false)) {
                        int notificationId = intent.getIntExtra(AlarmNotifications.EXTRA_NOTIFICATION_ID, -1);
                        long instanceId = intent.getLongExtra(AlarmNotifications.EXTRA_MISSED_ALARM_INSTANCE_ID, -1);

                        // Cancel the missed alarm notification
                        if (notificationId != -1) {
                            NotificationManagerCompat.from(requireContext()).cancel(notificationId);
                        }

                        // Update the missed alarm notifications group
                        AlarmNotifications.updateMissedAlarmGroupNotification(requireContext(), notificationId, null);

                        // Clean instance
                        if (instanceId != -1) {
                            Context appContext = requireContext().getApplicationContext();
                            ContentResolver cr = appContext.getContentResolver();

                            AppExecutors.getDiskIO().execute(() -> {
                                AlarmInstance instance = AlarmInstance.getInstance(cr, instanceId);
                                if (instance != null) {
                                    AlarmStateManager.deleteInstanceAndUpdateParent(appContext, getPrefs(), instance, false);
                                }
                            });
                        }

                        // Remove Extras related to missed alarms
                        intent.removeExtra(AlarmNotifications.EXTRA_MISSED_ALARM_NOTIFICATION);
                        intent.removeExtra(AlarmNotifications.EXTRA_NOTIFICATION_ID);
                        intent.removeExtra(AlarmNotifications.EXTRA_MISSED_ALARM_INSTANCE_ID);
                    }
                }

                // Remove the SCROLL_TO_ALARM extra now that we've processed it.
                intent.removeExtra(SCROLL_TO_ALARM_INTENT_EXTRA);
            }
        }

        if (getView() != null) {
            getView().post(() -> {
                if (!isAdded()) {
                    return;
                }

                // If the sort order has changed since last time, reload the alarms
                String currentSortOrder = mSortingPref + "_enabledFirst=" + mAreEnabledAlarmsFirst+ "_lockedFirst=" + mAreLockedAlarmsFirst;

                if (!currentSortOrder.equals(mLastSortOrder)) {
                    mLastSortOrder = currentSortOrder;
                    mCursorLoader = LoaderManager.getInstance(this).restartLoader(0, null, this);
                }
            });
        }

        restoreMaterialTimePickerListener();
    }

    @Override
    public void onPause() {
        super.onPause();

        // When the user places the app in the background by pressing "home", dismiss the toast bar.
        // However, since there is no way to determine if home was pressed, just dismiss any existing toast bar
        // when restarting the app.
        mAlarmUpdateHandler.hideUndoBar();

        // Hide side buttons and reset the search bar only if we're leaving the activity (not rotating the screen)
        if (!requireActivity().isChangingConfigurations()) {
            resetFabAndButtonsState();

            if (mIsSearchMode) {
                mIsSearchMode = false;
                mIsSearchFocused = false;
                mCurrentSearchQuery = "";

                if (mAreSortedByCategory) {
                    mBinding.alarmCategoryTabsContainer.setVisibility(VISIBLE);
                }

                if (mItemAdapter != null) {
                    mItemAdapter.filter("");
                }

                requireActivity().invalidateOptionsMenu();
            }
        }
    }

    @Override
    public void onStop() {
        super.onStop();

        requireContext().unregisterReceiver(mVolumeReceiver);
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);

        outState.putBoolean(KEY_IS_SEARCH_MODE, mIsSearchMode);
        outState.putBoolean(KEY_IS_SEARCH_FOCUSED, mIsSearchFocused);
        outState.putString(KEY_SEARCH_QUERY, mCurrentSearchQuery);

        if (mAlarmTimeClickHandler != null && mAlarmTimeClickHandler.getSelectedAlarm() != null) {
            outState.putParcelable(KEY_SELECTED_ALARM, mAlarmTimeClickHandler.getSelectedAlarm());
        }

        outState.putBoolean(KEY_SIDE_BUTTONS_VISIBLE, mSideButtonsVisible);
        outState.putLong(SAVE_STATE_CATEGORY_ID, mCurrentCategoryId);
    }

    @Override
    public void onDestroyView() {
        getUiDataModel().removePeriodicCallback(mMidnightUpdater);

        getPrefs().unregisterOnSharedPreferenceChangeListener(mPrefListener);

        mAreSettingsChanged = false;
        mIsSearchMode = false;
        mIsSearchFocused = false;

        mVolumeHandler.removeCallbacks(mVolumeRunnable);

        mBinding.timeRemainingUntilNextAlarmText.removeCallbacks(mNextAlarmUpdater);

        mBinding.alarmRecyclerView.setAdapter(null);
        mBinding.alarmCategoryTabs.clearOnTabSelectedListeners();

        mBinding = null;
        mEmptyViewController = null;
        mAlarmUpdateHandler = null;
        mAlarmTimeClickHandler = null;

        super.onDestroyView();
    }

    @Override
    public void onDestroy() {
        ToastManager.cancelToast();

        super.onDestroy();
    }

    @NonNull
    @Override
    public Loader<Cursor> onCreateLoader(int id, @Nullable Bundle args) {
        boolean sortByCategory = !mIsSearchMode && mAreSortedByCategory;

        return Alarm.getAlarmsCursorLoader(
            requireContext(), mSortingPref, mAreEnabledAlarmsFirst, mAreLockedAlarmsFirst, sortByCategory, mCurrentCategoryId);
    }

    @Override
    public void onLoadFinished(@NonNull Loader<Cursor> cursorLoader, @NonNull Cursor data) {
        final List<AlarmItemHolder> itemHolders = new ArrayList<>(data.getCount());

        // Convert each row in the cursor into an AlarmItemHolder.
        // Note: If the user selected Manual Sort or Creation Date, the cursor is ALREADY correctly sorted by the SQL query
        // in getAlarmsCursorLoader().
        for (data.moveToFirst(); !data.isAfterLast(); data.moveToNext()) {
            final Alarm alarm = new Alarm(data);
            final AlarmInstance alarmInstance = new AlarmInstance(data, true);
            final AlarmItemHolder itemHolder = new AlarmItemHolder(alarm, alarmInstance, getLocale(), mAlarmTimeClickHandler);

            itemHolders.add(itemHolder);
        }

        final boolean wantsSortByNextAlarmTime = mSortingPref.equals(SORT_ALARM_BY_NEXT_ALARM_TIME);
        final boolean wantsSortByName = mSortingPref.equals(SORT_ALARM_BY_NAME);

        // We only need to manually sort in memory for complex calculations that SQL cannot handle natively
        // (like Collator accents or Calendar next alarm times).

        // Sort by name if requested
        if (wantsSortByName) {
            final Collator collator = Collator.getInstance();
            // Ignore case and respect accents
            collator.setStrength(Collator.SECONDARY);

            Collections.sort(itemHolders, (h1, h2) -> {
                if (mAreLockedAlarmsFirst && h1.item.lock != h2.item.lock) {
                    return h1.item.lock ? -1 : 1;
                }

                if (mAreEnabledAlarmsFirst && h1.item.enabled != h2.item.enabled) {
                    return h1.item.enabled ? -1 : 1;
                }

                String l1 = h1.item.label != null ? h1.item.label : "";
                String l2 = h2.item.label != null ? h2.item.label : "";
                return collator.compare(l1, l2);
            });
        } else if (wantsSortByNextAlarmTime) {
            // Sort by next alarm time if requested
            Calendar now = Calendar.getInstance();
            Collections.sort(itemHolders, (h1, h2) -> {
                if (mAreLockedAlarmsFirst && h1.item.lock != h2.item.lock) {
                    return h1.item.lock ? -1 : 1;
                }

                if (mAreEnabledAlarmsFirst && h1.item.enabled != h2.item.enabled) {
                    // Sort enabled alarms before disabled ones: true comes before false
                    return h1.item.enabled ? -1 : 1;
                }

                // Get the next scheduled alarm time for each item
                Calendar t1 = h1.item.getSortableNextAlarmTime(requireContext(), h1.getAlarmInstance(), now);
                Calendar t2 = h2.item.getSortableNextAlarmTime(requireContext(), h2.getAlarmInstance(), now);

                // Both alarms have valid upcoming times: compare them chronologically
                return Long.compare(t1.getTimeInMillis(), t2.getTimeInMillis());
            });
        }

        // Apply the final list to the adapter
        setAdapterItems(itemHolders, Utils.elapsedRealtime());
    }

    @Override
    public void onLoaderReset(@NonNull Loader<Cursor> cursorLoader) {
    }

    @Override
    public void setSmoothScrollStableId(long stableId) {
        mScrollToAlarmId = stableId;
    }

    @Override
    public void onFabClick() {
        mAlarmUpdateHandler.hideUndoBar();

        if (mIsFabLongPressEnabled) {
            startCreatingAlarm();
        } else {
            mSideButtonsVisible = true;
            updateFab(FAB_AND_BUTTONS_SHRINK_AND_EXPAND);
        }
    }

    @Override
    public void onUpdateFab(@NonNull ImageView fab) {
        if (mIsSearchMode) {
            fab.setVisibility(INVISIBLE);
            return;
        }

        fab.setImageResource(R.drawable.ic_add);
        fab.setContentDescription(getString(R.string.button_alarms));

        if (mIsFabLongPressEnabled) {
            fab.setVisibility(VISIBLE);

            fab.setOnLongClickListener(v -> {
                mAlarmUpdateHandler.hideUndoBar();
                startCreatingAlarmWithDelay();
                return true;
            });
        } else {
            if (mSideButtonsVisible) {
                fab.setVisibility(INVISIBLE);
            } else {
                fab.setVisibility(VISIBLE);
                fab.setOnLongClickListener(v -> {
                    CustomTooltip.showAbove(v, getGeneralTypeface(), getDisplayMetrics(), fab.getContentDescription().toString(), true);
                    return true;
                });
            }
        }
    }

    @Override
    public void onUpdateFabButtons(@NonNull ImageView left, @NonNull ImageView right) {
        if (mIsSearchMode) {
            left.setVisibility(INVISIBLE);
            right.setVisibility(INVISIBLE);
            return;
        }

        if (!mIsFabLongPressEnabled && mSideButtonsVisible) {
            left.setVisibility(VISIBLE);
            right.setVisibility(VISIBLE);

            left.setClickable(true);
            left.setImageDrawable(AppCompatResources.getDrawable(requireContext(), R.drawable.ic_av_timer));
            left.setContentDescription(getString(R.string.button_alarms_with_delay));
            left.setOnClickListener(v -> {
                startCreatingAlarmWithDelay();
                hideSideButtonsWithFabAnimation();
            });
            left.setOnLongClickListener(v -> {
                CustomTooltip.showAbove(v, getGeneralTypeface(), getDisplayMetrics(), left.getContentDescription().toString(), true);
                return true;
            });

            right.setClickable(true);
            right.setImageDrawable(AppCompatResources.getDrawable(requireContext(), R.drawable.ic_alarm_add));
            right.setContentDescription(getString(R.string.button_alarms));
            right.setOnClickListener(v -> {
                startCreatingAlarm();
                hideSideButtonsWithFabAnimation();
            });
            right.setOnLongClickListener(v -> {
                CustomTooltip.showAbove(v, getGeneralTypeface(), getDisplayMetrics(), right.getContentDescription().toString(), true);
                return true;
            });

            return;
        }

        if (mAreSortedByCategory && mAreCategoryNavigationButtonsDisplayed) {
            left.setVisibility(VISIBLE);
            right.setVisibility(VISIBLE);

            left.setClickable(true);
            left.setImageDrawable(AppCompatResources.getDrawable(requireContext(), R.drawable.ic_arrow_left));
            left.setContentDescription(getString(R.string.previous_category_description));
            left.setOnClickListener(v -> navigateCategory(false));
            left.setOnLongClickListener(v -> {
                CustomTooltip.showAbove(v, getGeneralTypeface(), getDisplayMetrics(), left.getContentDescription().toString(), true);
                return true;
            });

            right.setClickable(true);
            right.setImageDrawable(AppCompatResources.getDrawable(requireContext(), R.drawable.ic_arrow_right));
            right.setContentDescription(getString(R.string.next_category_description));
            right.setOnClickListener(v -> navigateCategory(true));
            right.setOnLongClickListener(v -> {
                CustomTooltip.showAbove(v, getGeneralTypeface(), getDisplayMetrics(), right.getContentDescription().toString(), true);
                return true;
            });

            return;
        }

        left.setVisibility(INVISIBLE);
        right.setVisibility(INVISIBLE);
    }

    @Override
    public boolean canDrag() {
        if (mIsSearchMode) {
            return false;
        }

        return SORT_ALARM_MANUALLY.equals(mSortingPref);
    }

    @Override
    public boolean canSwipe(@NonNull RecyclerView.ViewHolder viewHolder) {
        if (!(viewHolder instanceof AlarmItemViewHolder alarmItemViewHolder)) {
            return false;
        }

        AlarmItemHolder itemHolder = alarmItemViewHolder.getItemHolder();

        Fragment bottomSheet = getParentFragmentManager().findFragmentByTag(AlarmEditBottomSheetFragment.TAG);
        Fragment delayDialog = getParentFragmentManager().findFragmentByTag(AlarmDelayPickerDialogFragment.TAG);

        return !(bottomSheet != null && bottomSheet.isAdded())
            && !(delayDialog != null && delayDialog.isAdded())
            && !itemHolder.item.lock;
    }

    @Override
    public void onRowMoved(int fromPosition, int toPosition) {
        mItemAdapter.swapItems(fromPosition, toPosition);
    }

    @Override
    public void onRowSelected(@NonNull RecyclerView.ViewHolder viewHolder) {
        // Draw a shadow under the alarm card when it's dragging
        viewHolder.itemView.setTranslationZ(dpToPx(6, getDisplayMetrics()));
    }

    @Override
    public void onRowClear(@NonNull RecyclerView.ViewHolder viewHolder) {
        // Remove the shadow under the alarm card when the drag is complete.
        viewHolder.itemView.setTranslationZ(0f);
    }

    @Override
    public void onRowSaved() {
        mIsReordering = true;
        saveManualSortOrder();
    }

    @Override
    public void onRowSwiped(@NonNull RecyclerView.ViewHolder viewHolder) {
        AlarmItemViewHolder alarmHolder = (AlarmItemViewHolder) viewHolder;
        AlarmItemHolder itemHolder = alarmHolder.getItemHolder();

        mItemAdapter.removeItem(itemHolder);
        final Alarm alarm = itemHolder.item;
        Events.sendAlarmEvent(R.string.action_delete, R.string.label_deskclock);
        mAlarmUpdateHandler.asyncDeleteAlarm(alarm);
    }

    @Override
    public void onSwipeStarted() {
        hideSideButtonsWithFabAnimation();
    }

    @NonNull
    @Override
    protected UiConfig.Fonts getFontsConfig() {
        return new UiConfig.Fonts(getGeneralTypeface(), getGeneralBoldTypeface(), getAlarmBoldTypeface(), null, null, null);
    }

    @NonNull
    private LinearLayoutManager getLayoutManager() {
        if (isTablet() && isLandscape()) {
            return new GridLayoutManager(requireContext(), 3);
        }

        // Small landscape windows (like the cover screen of a flip phone) are too narrow for two columns
        boolean isWideEnoughForTwoColumns = getResources().getConfiguration().screenWidthDp >= 560;

        if (isTablet() || (isLandscape() && isWideEnoughForTwoColumns)) {
            return new GridLayoutManager(requireContext(), 2);
        }

        return new LinearLayoutManager(requireContext());
    }

    /**
     * Checks if the alarm list is empty and triggers the UI update using the globally cached state.
     */
    private void refreshUIState() {
        if (mBinding == null || mItemAdapter == null || !isAdded()) {
            return;
        }

        boolean noAlarms = mItemAdapter.getItemCount() == 0;

        updateUIStatesAndAnimate(noAlarms, mGlobalHasActiveAlarms);
    }

    /**
     * Orchestrates the visibility and smooth transition animations (Fade and ChangeBounds) for the
     * volume warning banner, the next alarm time text, the category tabs, and the empty view.
     * Ensures all state changes are animated cleanly without visual conflicts.
     *
     * @param noAlarms        True if the current category (or search result) has no alarms to display.
     * @param hasActiveAlarms True if there is at least one globally active alarm across all categories.
     */
    private void updateUIStatesAndAnimate(boolean noAlarms, boolean hasActiveAlarms) {
        // Determine the target visibility for the volume banner
        boolean isStreamLow = mIsLowAlarmVolumeWarningEnabled && RingtoneUtils.isAlarmStreamLow(requireContext());
        boolean shouldShowBanner = hasActiveAlarms && isStreamLow && !mIsSearchMode;
        int targetBannerVisibility = shouldShowBanner ? VISIBLE : GONE;
        boolean bannerWillChange = !isCustomAlarmVolumePlaying()
            && mBinding.alarmVolumeWarningBanner.volumeWarningBanner.getVisibility() != targetBannerVisibility;

        // Determine the target visibility for the next alarm time text
        boolean shouldShowNextAlarm = mIsTimeRemainingUntilNextAlarmDisplayed && hasActiveAlarms && !mIsSearchMode;
        int targetNextAlarmVisibility = shouldShowNextAlarm ? VISIBLE : GONE;
        boolean nextAlarmWillChange = mBinding.nextAlarmTimeLayout.getVisibility() != targetNextAlarmVisibility;

        // Determine the target visibility for the tabs
        boolean shouldShowTabs = !mIsSearchMode && mAreSortedByCategory;
        int targetTabsVisibility = shouldShowTabs ? VISIBLE : GONE;
        boolean tabsWillChange = mBinding.alarmCategoryTabsContainer.getVisibility() != targetTabsVisibility
            || mBinding.addCategoryButton.getVisibility() != targetTabsVisibility;

        // Determine if the empty view needs to be toggled
        boolean emptyStateWillChange = mEmptyViewController.isEmpty() != noAlarms;

        // Only animate if the view has finished drawing (isLaidOut) and the window is stable (hasWindowFocus).
        // This bypasses the TransitionManager during device rotations and prevents the empty state image
        // from getting stuck in an invisible state.
        boolean canAnimate = mBinding.alarmRootView.isLaidOut() && mBinding.alarmRootView.hasWindowFocus();

        Transition transitionToTrack = null;

        if (bannerWillChange || nextAlarmWillChange || tabsWillChange || emptyStateWillChange) {
            if (canAnimate) {
                // Exclude children to prevent TransitionManager from interfering with
                // internal updates like RecyclerView item resizing (Switch toggles)
                // or TabLayout badge updates. It treats them as solid blocks instead.
                TransitionSet combinedTransition = (TransitionSet) new TransitionSet()
                    .setOrdering(TransitionSet.ORDERING_TOGETHER)
                    .excludeChildren(mBinding.alarmCategoryTabsContainer, true)
                    .excludeChildren(mBinding.alarmRecyclerView, true);

                if (emptyStateWillChange) {
                    if (noAlarms && mBinding.alarmRecyclerView.getAlpha() == 0f) {
                        Fade emptyFadeIn = new Fade(Fade.IN);
                        emptyFadeIn.addTarget(mBinding.alarmEmptyView);
                        emptyFadeIn.setDuration(AnimatorUtils.SHORT_ANIMATION_DURATION);
                        combinedTransition.addTransition(emptyFadeIn);
                    } else {
                        combinedTransition.addTransition(mEmptyViewController.getTransition());
                    }
                }

                Fade fade = new Fade();
                if (bannerWillChange) {
                    fade.addTarget(mBinding.alarmVolumeWarningBanner.volumeWarningBanner);
                }
                if (nextAlarmWillChange) {
                    fade.addTarget(mBinding.nextAlarmTimeLayout);
                }
                if (tabsWillChange) {
                    fade.addTarget(mBinding.alarmCategoryTabsContainer);
                    fade.addTarget(mBinding.addCategoryButton);
                }

                if (bannerWillChange || nextAlarmWillChange || tabsWillChange) {
                    combinedTransition.addTransition(fade);
                    combinedTransition.addTransition(new ChangeBounds());
                }

                TransitionManager.beginDelayedTransition(mBinding.alarmRootView, combinedTransition);
                transitionToTrack = combinedTransition;
            }

            // Apply visibility changes immediately (TransitionManager will animate them)
            if (bannerWillChange) {
                mBinding.alarmVolumeWarningBanner.volumeWarningBanner.setVisibility(targetBannerVisibility);
            }
            if (nextAlarmWillChange) {
                mBinding.nextAlarmTimeLayout.setVisibility(targetNextAlarmVisibility);
            }
            if (tabsWillChange) {
                mBinding.alarmCategoryTabsContainer.setVisibility(targetTabsVisibility);
                mBinding.addCategoryButton.setVisibility(targetTabsVisibility);
            }

            // Apply the empty state visibility. The combined transition triggered above will automatically
            // intercept and animate these changes.
            mEmptyViewController.setEmpty(noAlarms);
        } else {
            // No animation needed, just apply the state directly.
            mEmptyViewController.setEmpty(noAlarms);
        }

        // If a transition was triggered, attach a listener to block the BottomSheet until it finishes.
        if (transitionToTrack != null) {
            mIsUiTransitioning = true;
            transitionToTrack.addListener(new Transition.TransitionListener() {
                @Override public void onTransitionStart(@NonNull Transition transition) {}
                @Override public void onTransitionCancel(@NonNull Transition transition) {}
                @Override public void onTransitionPause(@NonNull Transition transition) {}
                @Override public void onTransitionResume(@NonNull Transition transition) {}

                @Override
                public void onTransitionEnd(@NonNull Transition transition) {
                    transition.removeListener(this);
                    mIsUiTransitioning = false;
                }
            });
        }
    }

    /**
     * Checks if the custom alarm volume dialog is currently open inside the bottom sheet.
     *
     * @return True if the volume dialog is visible, false otherwise.
     */
    private boolean isCustomAlarmVolumePlaying() {
        Fragment bottomSheet = getParentFragmentManager().findFragmentByTag(AlarmEditBottomSheetFragment.TAG);
        if (SettingsDAO.getAlarmFeaturesToDisplay(getPrefs()).contains(VISIBLE_VOLUME) && bottomSheet != null && bottomSheet.isAdded()) {
            Fragment volumeDialog = bottomSheet.getChildFragmentManager().findFragmentByTag(AlarmVolumeDialogFragment.TAG);
            return volumeDialog != null && volumeDialog.isAdded();
        }

        return false;
    }

    @SuppressLint("AlwaysShowAction")
    private void configureSearchBar(@NonNull MenuItem searchItem) {
        searchItem.setIcon(mToolbarSearchIcon);
        searchItem.setShowAsAction(MenuItem.SHOW_AS_ACTION_COLLAPSE_ACTION_VIEW | MenuItem.SHOW_AS_ACTION_ALWAYS);

        final SearchView searchView = new SearchView(requireContext());
        searchView.setLayoutParams(new Toolbar.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        searchView.setQueryHint(getString(R.string.search_alarm_title));
        searchView.setIconifiedByDefault(false);
        searchView.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        searchView.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        searchView.setBackground(ThemeUtils.pillBackgroundFromAttr(
            requireContext(), getResources().getDisplayMetrics(), com.google.android.material.R.attr.colorSecondaryContainer)
        );

        // Apply custom font to the search text and remove the "Autofill" menu
        TextView searchText = searchView.findViewById(androidx.appcompat.R.id.search_src_text);
        if (searchText != null) {
            searchText.setTypeface(getGeneralTypeface());

            ThemeUtils.disableAutofill(searchText);
        }

        // Use a rounded icon for the search icon
        ImageView searchIcon = searchView.findViewById(androidx.appcompat.R.id.search_mag_icon);
        if (searchIcon != null) {
            searchIcon.setImageResource(R.drawable.ic_search);
        }

        // Hide the bottom bar of the search field
        View searchPlate = searchView.findViewById(androidx.appcompat.R.id.search_plate);
        if (searchPlate != null) {
            searchPlate.setBackground(null);
        }

        searchItem.setActionView(searchView);

        MenuItem.OnActionExpandListener expandListener = new MenuItem.OnActionExpandListener() {
            @Override
            public boolean onMenuItemActionExpand(@NonNull MenuItem item) {
                mIsSearchMode = true;

                updateFab(FAB_AND_BUTTONS_SHRINK_AND_EXPAND);

                LoaderManager.getInstance(AlarmFragment.this).restartLoader(0, null, AlarmFragment.this);

                if (getActivity() instanceof DeskClock deskClock) {
                    deskClock.getToolBar().post(() ->
                        ThemeUtils.applyToolbarTooltips(deskClock.getToolBar(), getGeneralTypeface(), getDisplayMetrics()));
                }

                return true;
            }

            @Override
            public boolean onMenuItemActionCollapse(@NonNull MenuItem item) {
                mIsSearchMode = false;
                mCurrentSearchQuery = "";

                updateFab(FAB_AND_BUTTONS_SHRINK_AND_EXPAND);

                if (mItemAdapter != null) {
                    mItemAdapter.filter("");
                }

                LoaderManager.getInstance(AlarmFragment.this).restartLoader(0, null, AlarmFragment.this);

                return true;
            }
        };

        SearchView.OnQueryTextListener textListener = new SearchView.OnQueryTextListener() {
            @Override
            public boolean onQueryTextSubmit(@NonNull String query) {
                searchView.clearFocus();
                return true;
            }

            @Override
            public boolean onQueryTextChange(@NonNull String newText) {
                mCurrentSearchQuery = newText;
                if (mItemAdapter != null) {
                    mItemAdapter.filter(newText);
                }

                return true;
            }
        };

        View.OnFocusChangeListener focusListener = (view, hasFocus) -> mIsSearchFocused = hasFocus;

        // Restoring state after a device rotation
        if (mIsSearchMode) {
            if (mBinding != null) {
                mBinding.getRoot().post(() -> {
                    if (!isAdded()) {
                        return;
                    }

                    searchItem.expandActionView();
                    searchView.setQuery(mCurrentSearchQuery, false);

                    if (mIsSearchFocused) {
                        searchView.requestFocus();
                        searchView.postDelayed(() -> {
                            if (isAdded() && getActivity() != null) {
                                Utils.showKeyboard(getActivity().getWindow(), searchView);
                            }
                        }, Utils.UI_SETTLE_SHORT_DELAY_MS);
                    } else {
                        searchView.clearFocus();
                    }

                    searchItem.setOnActionExpandListener(expandListener);
                    searchView.setOnQueryTextListener(textListener);
                    searchView.setOnQueryTextFocusChangeListener(focusListener);
                });
            }
        } else {
            searchItem.setOnActionExpandListener(expandListener);
            searchView.setOnQueryTextListener(textListener);
            searchView.setOnQueryTextFocusChangeListener(focusListener);
        }
    }

    private void setupFragmentResultListeners() {
        // We use Fragment Result API instead of a direct listener to safely pass data back from
        // DialogFragment. This approach allows the result to survive configuration changes and
        // fragment recreation.
        // Direct interface callbacks would be lost after a configuration change because
        // the original Fragment instance (and its listener) would be destroyed.

        FragmentManager parentFragmentManager = getParentFragmentManager();
        LifecycleOwner viewLifecycleOwner = getViewLifecycleOwner();

        parentFragmentManager.setFragmentResultListener(AlarmEditBottomSheetFragment.REQUEST_KEY, viewLifecycleOwner,
            (requestKey, bundle) -> {
                long alarmId = bundle.getLong(AlarmEditBottomSheetFragment.SCROLL_TO_ALARM_ID, Alarm.INVALID_ID);
                if (alarmId != Alarm.INVALID_ID) {
                    setSmoothScrollStableId(alarmId);
                }
            }
        );

        parentFragmentManager.setFragmentResultListener(MaterialTimePickerDialogFragment.REQUEST_KEY, viewLifecycleOwner,
            (requestKey, result) -> {
                int hours = result.getInt(MaterialTimePickerDialogFragment.BUNDLE_KEY_HOURS);
                int minutes = result.getInt(MaterialTimePickerDialogFragment.BUNDLE_KEY_MINUTES);

                Alarm selected = mAlarmTimeClickHandler.getSelectedAlarm();
                if (selected != null) {
                    setSmoothScrollStableId(selected.id);
                }

                mAlarmTimeClickHandler.setAlarm(hours, minutes);
            });

        parentFragmentManager.setFragmentResultListener(SpinnerTimePickerDialogFragment.REQUEST_KEY, viewLifecycleOwner,
            (requestKey, result) -> {
                int hours = result.getInt(SpinnerTimePickerDialogFragment.BUNDLE_KEY_HOURS);
                int minutes = result.getInt(SpinnerTimePickerDialogFragment.BUNDLE_KEY_MINUTES);

                Alarm selectedAlarm = mAlarmTimeClickHandler.getSelectedAlarm();
                if (selectedAlarm != null) {
                    setSmoothScrollStableId(selectedAlarm.id);
                }

                mAlarmTimeClickHandler.setAlarm(hours, minutes);
            });

        parentFragmentManager.setFragmentResultListener(AlarmDelayPickerDialogFragment.REQUEST_KEY, viewLifecycleOwner,
            (requestKey, result) -> {
                int hours = result.getInt(AlarmDelayPickerDialogFragment.BUNDLE_KEY_HOURS);
                int minutes = result.getInt(AlarmDelayPickerDialogFragment.BUNDLE_KEY_MINUTES);

                Alarm selectedAlarm = mAlarmTimeClickHandler.getSelectedAlarm();
                if (selectedAlarm != null) {
                    setSmoothScrollStableId(selectedAlarm.id);
                }

                mAlarmTimeClickHandler.setAlarmWithDelay(hours, minutes);
            });

        parentFragmentManager.setFragmentResultListener(CategoryDialogFragment.REQUEST_KEY, viewLifecycleOwner,
            (requestKey, result) -> {
                long categoryId = result.getLong(CategoryDialogFragment.RESULT_CATEGORY_ID);
                int action = result.getInt(CategoryDialogFragment.RESULT_ACTION);
                String categoryName = result.getString(CategoryDialogFragment.RESULT_CATEGORY_NAME);

                Context appContext = requireContext().getApplicationContext();

                AppExecutors.getDiskIO().execute(() -> {
                    if (action == CategoryDialogFragment.ACTION_SAVE) {
                        ContentValues values = new ContentValues();
                        values.put(ClockContract.CategoryColumns.NAME, categoryName);

                        if (categoryId == -1) {
                            // New category
                            Uri newUri = appContext.getContentResolver().insert(ClockContract.CategoryColumns.CONTENT_URI, values);

                            if (newUri != null && mShouldSwitchToNewCategory) {
                                mCurrentCategoryId = ContentUris.parseId(newUri);
                            }
                        } else {
                            // Renaming
                            Uri updateUri = ContentUris.withAppendedId(ClockContract.CategoryColumns.CONTENT_URI, categoryId);
                            appContext.getContentResolver().update(updateUri, values, null, null);
                        }

                    } else if (action == CategoryDialogFragment.ACTION_DELETE) {
                        // Delete the category from the database
                        Alarm.deleteCategory(appContext.getContentResolver(), categoryId);

                        // If the deleted category was the default one, reset to "Default".
                        long defaultStartupCategoryId = SettingsDAO.getDefaultAlarmCategory(getPrefs());
                        if (defaultStartupCategoryId == categoryId) {
                            getPrefs().edit().putString(KEY_DEFAULT_ALARM_CATEGORY, String.valueOf(Alarm.DEFAULT_CATEGORY_ID)).apply();
                        }

                        List<Alarm> alarmsToUpdate = Alarm.getAlarmsByCategory(appContext.getContentResolver(), categoryId);

                        for (Alarm alarm : alarmsToUpdate) {
                            if (mDeleteAlarmsWithCategory) {
                                // Delete alarms with the category
                                AlarmStateManager.deleteAllInstances(appContext, getPrefs(), alarm.id);
                                Alarm.deleteAlarm(appContext.getContentResolver(), alarm.id);
                            } else {
                                // Filter to remove the deleted ID
                                List<Long> newIdsList = new ArrayList<>();
                                for (long id : alarm.categoryIds) {
                                    if (id != categoryId) {
                                        newIdsList.add(id);
                                    }
                                }

                                long[] newIds = new long[newIdsList.size()];
                                for (int i = 0; i < newIdsList.size(); i++) newIds[i] = newIdsList.get(i);

                                // Move all alarms from this category to the "Default" category
                                Alarm.updateCategoryIds(appContext.getContentResolver(), alarm.id, newIds);
                            }
                        }

                        // Return to the "Default" category
                        mCurrentCategoryId = Alarm.DEFAULT_CATEGORY_ID;
                    }

                    // Refresh the interface
                    AppExecutors.getMainThread().post(() -> {
                        if (isAdded()) {
                            reloadAlarmCategoryTabs();

                            LoaderManager.getInstance(this).restartLoader(0, null, this);
                        }
                    });
                });
            });
    }

    private void setupAlarmCategoryTabs() {
        reloadAlarmCategoryTabs();
    }

    private void reloadAlarmCategoryTabs() {
        if (!mAreSortedByCategory) {
            mBinding.addCategoryButton.setVisibility(GONE);
            mBinding.alarmCategoryTabsContainer.setVisibility(GONE);
            mBinding.alarmCategoryTabs.clearOnTabSelectedListeners();

            mBinding.alarmRecyclerView.setPadding(
                mBinding.alarmRecyclerView.getPaddingLeft(),
                0,
                mBinding.alarmRecyclerView.getPaddingRight(),
                mBinding.alarmRecyclerView.getPaddingBottom()
            );

            mBinding.alarmRecyclerView.scrollToPosition(0);

            return;
        }

        mBinding.alarmCategoryTabsContainer.setVisibility(VISIBLE);

        mBinding.addCategoryButton.setVisibility(VISIBLE);
        mBinding.addCategoryButton.setOnClickListener(v -> showCreateAlarmCategoryDialog());
        mBinding.addCategoryButton.setOnLongClickListener(v -> {
            CustomTooltip.showAbove(
                v, getGeneralTypeface(), getDisplayMetrics(), getString(R.string.add_category_description), false);
            return true;
        });

        mBinding.alarmRecyclerView.setPadding(
            mBinding.alarmRecyclerView.getPaddingLeft(),
            (int) dpToPx(10, getDisplayMetrics()),
            mBinding.alarmRecyclerView.getPaddingRight(),
            mBinding.alarmRecyclerView.getPaddingBottom()
        );

        mBinding.alarmRecyclerView.scrollToPosition(0);

        Context appContext = requireContext().getApplicationContext();
        ContentResolver cr = appContext.getContentResolver();

        AppExecutors.getDiskIO().execute(() -> {
            LinkedHashMap<Long, String> categories = Alarm.getCategories(cr);

            AppExecutors.getMainThread().post(() -> {
                if (mBinding == null || !isAdded()) {
                    return;
                }

                // Set margin for the "Add category" button
                boolean isLandscapePhone = isLandscape() && !isTablet();
                int margin = (int) dpToPx(10, getDisplayMetrics());
                int endMargin = isLandscapePhone ? getFabClearancePx() + margin : margin;

                ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) mBinding.addCategoryButton.getLayoutParams();
                params.setMarginEnd(endMargin);
                mBinding.addCategoryButton.setLayoutParams(params);

                configureTabContainer();

                mBinding.alarmCategoryTabs.clearOnTabSelectedListeners();
                mBinding.alarmCategoryTabs.removeAllTabs();

                // Add "Default" tab
                TabLayout.Tab defaultTab = mBinding.alarmCategoryTabs.newTab()
                    .setText(getString(R.string.label_default))
                    .setTag(Alarm.DEFAULT_CATEGORY_ID);

                configureTabBackground(defaultTab);

                boolean isDefaultSelected = (mCurrentCategoryId == Alarm.DEFAULT_CATEGORY_ID);

                mBinding.alarmCategoryTabs.addTab(defaultTab, isDefaultSelected);

                updateTabTypeface(defaultTab, isDefaultSelected);

                setCustomTabTooltip(defaultTab);

                // Add tabs created by the user
                for (Map.Entry<Long, String> entry : categories.entrySet()) {
                    long id = entry.getKey();
                    String name = entry.getValue();

                    TabLayout.Tab tab = mBinding.alarmCategoryTabs.newTab().setText(name).setTag(id);
                    boolean isSelected = (mCurrentCategoryId == id);

                    configureTabBackground(tab);
                    mBinding.alarmCategoryTabs.addTab(tab, isSelected);
                    updateTabTypeface(tab, isSelected);
                    setCustomTabTooltip(tab);
                }

                mBinding.alarmCategoryTabs.addOnTabSelectedListener(mAlarmTabListener);

                mBinding.alarmCategoryTabs.post(() -> {
                    int selectedPos = mBinding.alarmCategoryTabs.getSelectedTabPosition();

                    if (selectedPos > 0) {
                        mBinding.alarmCategoryTabs.setScrollPosition(selectedPos, 0f, true);
                    }
                });
            });
        });
    }

    private void configureTabContainer() {
        if (mDefaultTabIndicator == null) {
            mDefaultTabIndicator = mBinding.alarmCategoryTabs.getTabSelectedIndicator();
        }

        if (!mCardStyle.isBackgroundDisplayed() && !mCardStyle.isBorderDisplayed()) {
            mBinding.alarmCategoryTabsContainer.setStrokeWidth(0);
            mBinding.alarmCategoryTabsContainer.setRadius(0);
            mBinding.alarmCategoryTabs.setSelectedTabIndicator(mDefaultTabIndicator);
        } else {
            mBinding.alarmCategoryTabsContainer.setStrokeWidth((int) dpToPx(1, getDisplayMetrics()));
            mBinding.alarmCategoryTabsContainer.setRadius(dpToPx(200, getDisplayMetrics()));
            mBinding.alarmCategoryTabs.setSelectedTabIndicator(null);
        }
    }

    private void configureTabBackground(TabLayout.Tab tab) {
        if (mCardStyle.isBackgroundDisplayed()) {
            if (mCardStyle.isBorderDisplayed()) {
                tab.view.setBackgroundResource(R.drawable.bg_tab_fill_outline);
            } else {
                tab.view.setBackgroundResource(R.drawable.bg_tab_fill);
            }
        } else {
            if (mCardStyle.isBorderDisplayed()) {
                tab.view.setBackgroundResource(R.drawable.bg_tab_outline);
            } else {
                tab.view.setBackgroundResource(R.drawable.bg_tab_transparent);
            }
        }
    }

    private void updateTabTypeface(TabLayout.Tab tab, boolean isSelected) {
        if (tab == null) {
            return;
        }

        Typeface typeface = isSelected ? getGeneralBoldTypeface() : getGeneralTypeface();

        for (int i = 0; i < tab.view.getChildCount(); i++) {
            View child = tab.view.getChildAt(i);
            if (child instanceof TextView textView) {
                textView.setTypeface(typeface);
                break;
            }
        }
    }

    private void setCustomTabTooltip(TabLayout.Tab tab) {
        if (tab == null) {
            return;
        }

        CharSequence nativeText = tab.getContentDescription();
        if (TextUtils.isEmpty(nativeText)) {
            nativeText = tab.getText();
        }

        final String tooltipText = nativeText != null ? nativeText.toString() : "";

        TooltipCompat.setTooltipText(tab.view, null);

        tab.view.setOnLongClickListener(v -> {
            if (!tooltipText.isEmpty()) {
                CustomTooltip.showAbove(v, getGeneralTypeface(), getDisplayMetrics(), tooltipText, false);
            }

            return true;
        });
    }

    private void showCreateAlarmCategoryDialog() {
        CategoryDialogFragment dialog = CategoryDialogFragment.newInstance();
        CategoryDialogFragment.show(getParentFragmentManager(), dialog);
    }

    private void navigateCategory(boolean forward) {
        if (mBinding == null) {
            return;
        }

        int tabCount = mBinding.alarmCategoryTabs.getTabCount();
        if (tabCount <= 1) {
            return;
        }

        int currentPos = mBinding.alarmCategoryTabs.getSelectedTabPosition();
        int targetPos = forward ? (currentPos + 1) : (currentPos - 1);

        // Infinite loop
        if (targetPos >= tabCount) {
            targetPos = 0;
        } else if (targetPos < 0) {
            targetPos = tabCount - 1;
        }

        TabLayout.Tab targetTab = mBinding.alarmCategoryTabs.getTabAt(targetPos);
        if (targetTab != null) {
            targetTab.select();
        }
    }

    private void selectAlarmTab(long targetCategoryId) {
        selectAlarmTab(targetCategoryId, true);
    }

    /**
     * Visually forces the selection of a specific tab (useful when cancelling the click on the "+" icon)
     */
    private void selectAlarmTab(long targetCategoryId, boolean animate) {
        if (!animate) {
            mCurrentCategoryId = targetCategoryId;
            mShouldAnimateCategoryChange = false;
            mBinding.alarmRecyclerView.animate().cancel();
            mBinding.alarmRecyclerView.setAlpha(1f);
        }

        for (int i = 0; i < mBinding.alarmCategoryTabs.getTabCount(); i++) {
            TabLayout.Tab tab = mBinding.alarmCategoryTabs.getTabAt(i);

            if (tab != null) {
                Object tag = tab.getTag();
                if (tag instanceof Long && (Long) tag == targetCategoryId) {
                    if (!tab.isSelected()) {
                        tab.select();
                    } else {
                        updateTabTypeface(tab, true);
                    }

                    if (!animate) {
                        final int selectedPos = i;
                        mBinding.alarmCategoryTabs.post(() -> {
                            if (mBinding != null) {
                                mBinding.alarmCategoryTabs.setScrollPosition(selectedPos, 0f, true);
                            }
                        });
                    }
                    break;
                }
            }
        }

        if (!animate) {
            mCursorLoader = LoaderManager.getInstance(this).restartLoader(0, null, this);
        }
    }

    private boolean isCategoryMissing(long categoryId, long[] alarmCategoryIds) {
        if (alarmCategoryIds == null) {
            return true;
        }

        for (long id : alarmCategoryIds) {
            if (id == categoryId)
                return false;
        }

        return true;
    }

    /**
     * Restores the positive button click listener for the Material time picker.
     *
     * <p>This ensures that the time selection callback is not lost and remains
     * functional after a configuration change, such as a screen rotation.</p>
     */
    private void restoreMaterialTimePickerListener() {
        FragmentManager fragmentManager = getParentFragmentManager();

        Fragment fragment = fragmentManager.findFragmentByTag(AlarmTimeClickHandler.TAG);

        if (fragment instanceof MaterialTimePicker materialTimePicker) {
            materialTimePicker.clearOnPositiveButtonClickListeners();

            materialTimePicker.addOnPositiveButtonClickListener(dialog -> {
                Bundle result = new Bundle();
                result.putInt(MaterialTimePickerDialogFragment.BUNDLE_KEY_HOURS, materialTimePicker.getHour());
                result.putInt(MaterialTimePickerDialogFragment.BUNDLE_KEY_MINUTES, materialTimePicker.getMinute());

                fragmentManager.setFragmentResult(MaterialTimePickerDialogFragment.REQUEST_KEY, result);
            });
        }
    }

    /**
     * Updates the adapters items, deferring the update until the current animation is finished or
     * if no animation is running then the listener will be automatically be invoked immediately.
     *
     * @param items       the new list of {@link AlarmItemHolder} to use
     * @param updateToken a monotonically increasing value used to preserve ordering of deferred
     *                    updates
     */
    private void setAdapterItems(@NonNull List<AlarmItemHolder> items, long updateToken) {
        if (mBinding == null || !isAdded() || mIsReordering) {
            return;
        }

        if (updateToken < mCurrentUpdateToken) {
            LogUtils.v("Ignoring adapter update: %d < %d", updateToken, mCurrentUpdateToken);
            return;
        }

        RecyclerView.ItemAnimator animator = mBinding.alarmRecyclerView.getItemAnimator();
        if (animator != null && animator.isRunning()) {
            // RecyclerView is currently animating -> defer update.
            animator.isRunning(() -> setAdapterItems(items, updateToken));
        } else if (mBinding.alarmRecyclerView.isComputingLayout()) {
            // RecyclerView is currently computing a layout -> defer update.
            mBinding.alarmRecyclerView.post(() -> {
                if (mBinding != null) {
                    setAdapterItems(items, updateToken);
                }
            });
        } else {
            mCurrentUpdateToken = updateToken;

            fetchGlobalStateAndUpdateUI(items, updateToken);
        }
    }

    /**
     * The central synchronization hub for the Alarm UI.
     * Asynchronously fetches the global state from the database (active alarms, category badge counts,
     * and the next firing time) with built-in protections against database race conditions.
     * It then strictly sequences the updates on the main thread: refreshing the adapter, updating
     * the remaining time text, applying badges, and finally triggering global UI animations.
     *
     * @param items The completely loaded and sorted list of alarms provided by the CursorLoader.
     */
    private void fetchGlobalStateAndUpdateUI(@NonNull List<AlarmItemHolder> items, long updateToken) {
        final boolean wasSortedByCategory = !mIsSearchMode && mAreSortedByCategory;
        final long expectedCategoryId = mCurrentCategoryId;

        Context appContext = requireContext().getApplicationContext();
        Context localizedContext = Utils.getLocalizedContext(appContext, SettingsDAO.getLanguageCode(getPrefs()));

        AppExecutors.getDiskIO().execute(() -> {
            List<Alarm> enabledAlarms = Alarm.getEnabledAlarms(appContext);
            final boolean hasActive = !enabledAlarms.isEmpty();
            final Map<Long, Integer> activeAlarmsCount = getActiveAlarmsCount(enabledAlarms);

            AlarmInstance nextInstance = AlarmInstance.getNextFiringAlarm(appContext);
            long nextTimeInMillis = -1;
            String nextAlarmFormattedTime = null;

            if (nextInstance != null) {
                // Normal behavior: the instance exists
                nextTimeInMillis = nextInstance.getAlarmTime().getTimeInMillis();
                Calendar alarmCalendar = Calendar.getInstance(nextInstance.getTimeZone());
                alarmCalendar.setTimeInMillis(nextTimeInMillis);
                nextAlarmFormattedTime = AlarmUtils.getFormattedTime(localizedContext, alarmCalendar);
            } else if (hasActive) {
                // Case where the instance is null, for example, after closing the BottomSheet because this recreates the instance
                // and consequently updates the database: we calculate the time of the next alarm on the fly from our list in memory.
                Calendar now = Calendar.getInstance();
                for (AlarmItemHolder holder : items) {
                    if (holder.item.enabled) {
                        Calendar calendar = holder.item.getSortableNextAlarmTime(appContext, holder.getAlarmInstance(), now);

                        if (calendar != null) {
                            if (nextTimeInMillis == -1 || calendar.getTimeInMillis() < nextTimeInMillis) {
                                nextTimeInMillis = calendar.getTimeInMillis();
                                Calendar alarmCalendar = Calendar.getInstance(holder.item.getTimeZone());

                                alarmCalendar.setTimeInMillis(nextTimeInMillis);

                                nextAlarmFormattedTime = AlarmUtils.getFormattedTime(localizedContext, alarmCalendar);
                            }
                        }
                    }
                }
            }

            final long finalNextTime = nextTimeInMillis;
            final String finalNextAlarmFormattedTime = nextAlarmFormattedTime;

            AppExecutors.getMainThread().post(() -> {
                if (mBinding == null || !isAdded() || updateToken != mCurrentUpdateToken) {
                    return;
                }

                if (wasSortedByCategory && expectedCategoryId != mCurrentCategoryId) {
                    return;
                }

                mGlobalHasActiveAlarms = hasActive;
                mNextAlarmTimeInMillis = finalNextTime;

                final boolean shouldAnimate = mShouldAnimateCategoryChange;
                final boolean animationsEnabled = !ThemeUtils.areSystemAnimationsDisabled(requireContext());
                final boolean wasEmpty = mEmptyViewController.isEmpty();

                if (wasEmpty) {
                    mBinding.alarmRecyclerView.animate().cancel();
                    mBinding.alarmRecyclerView.setAlpha(1f);
                }

                final RecyclerView.ItemAnimator savedAnimator = (shouldAnimate && animationsEnabled)
                    ? mBinding.alarmRecyclerView.getItemAnimator()
                    : null;

                if (savedAnimator != null) {
                    mBinding.alarmRecyclerView.setItemAnimator(null);
                }

                mItemAdapter.setItems(items);

                if (mIsSearchMode && !TextUtils.isEmpty(mCurrentSearchQuery)) {
                    mItemAdapter.filter(mCurrentSearchQuery);
                }

                if (shouldAnimate) {
                    mShouldAnimateCategoryChange = false;

                    if (mScrollToAlarmId == Alarm.INVALID_ID) {
                        mBinding.alarmRecyclerView.scrollToPosition(0);
                    }

                    final boolean isNowEmpty = mItemAdapter.getItemCount() == 0;

                    if (animationsEnabled && !wasEmpty && !isNowEmpty) {
                        mBinding.alarmRecyclerView.post(() -> {
                            if (mBinding == null || !isAdded()) {
                                return;
                            }

                            if (savedAnimator != null) {
                                mBinding.alarmRecyclerView.setItemAnimator(savedAnimator);
                            }
                            mBinding.alarmRecyclerView.animate().cancel();
                            mBinding.alarmRecyclerView.animate()
                                .alpha(1f)
                                .setDuration(AnimatorUtils.DEFAULT_ANIMATION_DURATION)
                                .setInterpolator(AnimatorUtils.INTERPOLATOR_FAST_OUT_SLOW_IN)
                                .start();
                        });
                    } else {
                        if (savedAnimator != null) {
                            mBinding.alarmRecyclerView.setItemAnimator(savedAnimator);
                        }

                        if (!isNowEmpty) {
                            mBinding.alarmRecyclerView.setAlpha(1f);
                        }
                    }
                }

                mBinding.timeRemainingUntilNextAlarmText.removeCallbacks(mNextAlarmUpdater);

                if (mNextAlarmTimeInMillis > 0 && mIsTimeRemainingUntilNextAlarmDisplayed) {
                    mBinding.nextAlarmTimeText.setText(finalNextAlarmFormattedTime);
                    mNextAlarmUpdater.run();
                }

                updateCategoryBadges(activeAlarmsCount);

                // Scroll to the selected alarm.
                if (mScrollToAlarmId != Alarm.INVALID_ID) {
                    scrollToAlarm(mScrollToAlarmId);
                    setSmoothScrollStableId(Alarm.INVALID_ID);
                }

                // Check if a newly created alarm is waiting to be edited.
                if (mPendingAlarmToEdit != null) {
                    final Alarm alarmToOpen = mPendingAlarmToEdit;
                    mPendingAlarmToEdit = null;
                    openBottomSheetWhenIdle(alarmToOpen);
                }
            });
        });
    }

    private void updateCategoryBadges(@Nullable Map<Long, Integer> activeAlarmsCount) {
        int tabPadding = (int) dpToPx(16, getDisplayMetrics());

        if (!mIsEnabledAlarmBadgeDisplayed) {
            if (mBinding != null) {
                for (int i = 0; i < mBinding.alarmCategoryTabs.getTabCount(); i++) {
                    TabLayout.Tab tab = mBinding.alarmCategoryTabs.getTabAt(i);
                    if (tab != null) {
                        tab.removeBadge();
                        tab.view.setPaddingRelative(tabPadding, 0, tabPadding, 0);
                    }
                }
            }

            return;
        }

        for (int i = 0; i < mBinding.alarmCategoryTabs.getTabCount(); i++) {
            TabLayout.Tab tab = mBinding.alarmCategoryTabs.getTabAt(i);
            int paddingEnd = (int) dpToPx(30, getDisplayMetrics());

            if (tab != null && tab.getTag() instanceof Long) {
                long categoryId = (Long) tab.getTag();

                if (activeAlarmsCount != null) {
                    Integer count = activeAlarmsCount.get(categoryId);

                    if (count != null && count > 0) {
                        tab.view.setPaddingRelative(tabPadding, 0, paddingEnd, 0);

                        BadgeDrawable badge = tab.getOrCreateBadge();
                        badge.setNumber(count);

                        int horizontalOffset = (int) dpToPx(4, getDisplayMetrics());
                        badge.setHorizontalOffset(-horizontalOffset);
                    } else {
                        tab.removeBadge();
                        tab.view.setPaddingRelative(tabPadding, 0, tabPadding, 0);
                    }
                }
            }
        }
    }

    /**
     * @param alarmId identifies the alarm to be displayed
     */
    private void scrollToAlarm(long alarmId) {
        final int alarmCount = mItemAdapter.getItemCount();
        int alarmPosition = RecyclerView.NO_POSITION;
        for (int i = 0; i < alarmCount; i++) {
            long id = mItemAdapter.getItemId(i);
            if (id == alarmId) {
                alarmPosition = i;
                break;
            }
        }

        if (alarmPosition != RecyclerView.NO_POSITION) {
            final int finalPosition = alarmPosition;
            mBinding.alarmRecyclerView.post(() -> {
                if (mBinding != null) {
                    mBinding.alarmRecyclerView.smoothScrollToPosition(finalPosition);
                }
            });
        } else {
            // Trying to display a deleted alarm should only happen from a missed notification for
            // an alarm that has been marked deleted after use.
            Context appContext = requireContext().getApplicationContext();
            ContentResolver cr = appContext.getContentResolver();

            AppExecutors.getDiskIO().execute(() -> {
                Alarm alarm = Alarm.getAlarm(cr, alarmId);

                if (alarm == null) {
                    AppExecutors.getMainThread().post(() -> {
                        if (mBinding != null && isAdded()) {
                            SnackbarManager.show(Snackbar.make(
                                mBinding.alarmRootView, R.string.missed_alarm_has_been_deleted, Snackbar.LENGTH_LONG), getGeneralTypeface()
                            );
                        }
                    });
                }
            });
        }
    }

    private void hideSideButtonsWithFabAnimation() {
        if (mSideButtonsVisible) {
            mSideButtonsVisible = false;
            updateFab(FAB_AND_BUTTONS_SHRINK_AND_EXPAND);
        }
    }

    public void hideSideButtonsOnlyAnimated() {
        if (mSideButtonsVisible) {
            mSideButtonsVisible = false;
            updateFab(BUTTONS_SHRINK_AND_EXPAND);
        }
    }

    public void resetFabAndButtonsState() {
        if (mSideButtonsVisible) {
            mSideButtonsVisible = false;
            updateFab(FAB_AND_BUTTONS_IMMEDIATE);
        }
    }

    private void startCreatingAlarm() {
        // Clear the currently selected alarm.
        mAlarmTimeClickHandler.setSelectedAlarm(null);

        final Calendar calendar = Calendar.getInstance();
        int currentHour = calendar.get(Calendar.HOUR_OF_DAY);
        int currentMinute = calendar.get(Calendar.MINUTE);

        if (SettingsDAO.getMaterialTimePickerStyle(getPrefs()).equals(SPINNER_TIME_PICKER_STYLE)) {
            mAlarmTimeClickHandler.showSpinnerTimePickerDialog(currentHour, currentMinute);
        } else {
            mAlarmTimeClickHandler.showMaterialTimePicker(currentHour, currentMinute);
        }
    }

    private void startCreatingAlarmWithDelay() {
        // Clear the currently selected alarm.
        mAlarmTimeClickHandler.setSelectedAlarm(null);
        mAlarmTimeClickHandler.showAlarmDelayPickerDialog();
    }

    @NonNull
    private Alarm buildNewAlarm(int hour, int minute) {
        final Alarm alarm = new Alarm();
        final AudioManager audioManager = requireContext().getApplicationContext().getSystemService(AudioManager.class);

        alarm.hour = hour;
        alarm.minutes = minute;
        alarm.syncByLabel = false;
        alarm.enabled = true;
        alarm.vibrate = SettingsDAO.areAlarmVibrationsEnabledByDefault(getPrefs());
        alarm.vibrationPattern = SettingsDAO.getVibrationPattern(getPrefs());
        alarm.flash = SettingsDAO.shouldTurnOnBackFlashForTriggeredAlarm(getPrefs());
        alarm.deleteAfterUse = SettingsDAO.isOccasionalAlarmDeletedByDefault(getPrefs());
        alarm.autoSilenceDuration = SettingsDAO.getAlarmTimeout(getPrefs());
        alarm.snoozeDuration = SettingsDAO.getSnoozeLength(getPrefs());
        alarm.missedAlarmRepeatLimit = SettingsDAO.getMissedAlarmRepeatLimit(getPrefs());
        alarm.crescendoDuration = SettingsDAO.getAlarmVolumeCrescendoDuration(getPrefs());
        alarm.alarmVolume = audioManager.getStreamVolume(STREAM_ALARM);
        alarm.backgroundImage = DEFAULT_ALARM_BACKGROUND_IMAGE;
        alarm.blurIntensity = SettingsDAO.getAlarmBlurIntensity(getPrefs());
        alarm.mathHardnessLevel = SettingsDAO.getAlarmMathHardnessLevel(getPrefs());
        alarm.lock = false;
        alarm.timeZone = "";
        alarm.categoryIds = new long[]{mCurrentCategoryId};
        alarm.taskName = "";
        alarm.taskUrl = "";
        alarm.disableDND = SettingsDAO.shouldDisableDNDForTriggeredAlarm(getPrefs());

        return alarm;
    }

    /**
     * Safely initiates the process to open the BottomSheet for a newly created alarm.
     *
     * <p>It handles potential race conditions between the database Loader and the async callback.</p>
     */
    public void setPendingAlarmToEdit(@NonNull Alarm newAlarm) {
        if (isCategoryMissing(mCurrentCategoryId, newAlarm.categoryIds)) {
            selectAlarmTab(newAlarm.categoryIds[0]);
        }

        // Check if the database Loader has already updated the adapter before this callback.
        boolean alreadyInList = false;
        for (int i = 0; i < mItemAdapter.getItemCount(); i++) {
            if (mItemAdapter.getItemId(i) == newAlarm.id) {
                alreadyInList = true;
                break;
            }
        }

        if (alreadyInList) {
            // The Loader was faster than the callback; the list is already up-to-date.
            // We can trigger the scroll and wait for the animation to open the BottomSheet.
            scrollToAlarm(newAlarm.id);
            setSmoothScrollStableId(Alarm.INVALID_ID);

            mBinding.alarmRecyclerView.post(() -> {
                if (mBinding != null) {
                    openBottomSheetWhenIdle(newAlarm);
                }
            });
        } else {
            // The callback was faster than the Loader; 'setAdapterItems' will handle it once the Loader finishes.
            mPendingAlarmToEdit = newAlarm;
            setSmoothScrollStableId(newAlarm.id);
        }
    }

    /**
     * Waits for the RecyclerView's smooth scrolling to finish before proceeding.
     */
    private void openBottomSheetWhenIdle(@NonNull Alarm alarm) {
        // Check if the list scrolls to the new alarm.
        if (mBinding.alarmRecyclerView.getScrollState() != RecyclerView.SCROLL_STATE_IDLE) {
            mBinding.alarmRecyclerView.addOnScrollListener(new RecyclerView.OnScrollListener() {
                @Override
                public void onScrollStateChanged(@NonNull RecyclerView recyclerView, int newState) {
                    if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                        recyclerView.removeOnScrollListener(this);
                        checkAnimatorAndOpen(alarm);
                    }
                }
            });
        } else {
            // No scrolling in progress, proceed directly.
            checkAnimatorAndOpen(alarm);
        }
    }

    /**
     * Waits for both global UI transitions (EmptyView) and RecyclerView item animations to finish.
     */
    private void checkAnimatorAndOpen(@NonNull Alarm alarm) {
        // Check if a global layout transition (like Fade IN/OUT of the empty view) is running.
        if (mIsUiTransitioning) {
            // Check again on the next rendering frame.
            mBinding.alarmRecyclerView.postOnAnimation(() -> checkAnimatorAndOpen(alarm));
            return;
        }

        // Check if a RecyclerView-specific item animation (insertion/expansion) is running.
        RecyclerView.ItemAnimator animator = mBinding.alarmRecyclerView.getItemAnimator();
        if (animator != null && animator.isRunning()) {
            animator.isRunning(() -> displayBottomSheet(alarm));
        } else {
            // The list is perfectly static and fully rendered.
            displayBottomSheet(alarm);
        }
    }

    /**
     * Final trigger to safely display the BottomSheet.
     */
    private void displayBottomSheet(@NonNull Alarm alarm) {
        if (isAdded()) {
            mAlarmTimeClickHandler.displayBottomSheetDialog(alarm, true);
        }
    }

    public void removeItem(@NonNull AlarmItemHolder itemHolder) {
        mItemAdapter.removeItem(itemHolder);
    }

    private void saveManualSortOrder() {
        List<AlarmItemHolder> currentItems = mItemAdapter.getItems();

        Context context = getContext();
        if (context == null) {
            return;
        }

        Context appContext = context.getApplicationContext();
        ContentResolver cr = appContext.getContentResolver();

        AppExecutors.getDiskIO().execute(() -> {
            for (int i = 0; i < currentItems.size(); i++) {
                Alarm alarm = currentItems.get(i).item;

                if (alarm.manualSortOrder != i) {
                    alarm.manualSortOrder = i;

                    alarm.updateAlarm(cr);
                }
            }

            AppExecutors.getMainThread().post(() -> {
                mIsReordering = false;

                if (mCursorLoader != null) {
                    mCursorLoader.forceLoad();
                }
            });
        });
    }

    private void refreshSettings() {
        mCardStyle = new UiConfig.CardStyle(
            SettingsDAO.isCardBackgroundDisplayed(getPrefs()),
            SettingsDAO.isCardBorderDisplayed(getPrefs()),
            SettingsDAO.getDarkMode(getPrefs()).equals(AMOLED_DARK_MODE)
        );

        String newFontPath = SettingsDAO.getAlarmFont(getPrefs());

        if (!Objects.equals(mAlarmFontPath, newFontPath)) {
            mAlarmFontPath = newFontPath;
            mAlarmTypeface = null;
        }

        mWeekdayOrder = SettingsDAO.getWeekdayOrder(getPrefs());
        mSortingPref = SettingsDAO.getAlarmSorting(getPrefs());
        mAreEnabledAlarmsFirst = SettingsDAO.areEnabledAlarmsDisplayedFirst(getPrefs());
        mAreLockedAlarmsFirst = SettingsDAO.areLockedAlarmsDisplayedFirst(getPrefs());
        mAreSortedByCategory = SettingsDAO.areAlarmsSortedByCategory(getPrefs());
        mShouldSwitchToNewCategory = SettingsDAO.shouldSwitchToNewCategory(getPrefs());
        mIsEnabledAlarmBadgeDisplayed = SettingsDAO.isEnabledAlarmBadgeDisplayed(getPrefs());
        mDeleteAlarmsWithCategory = SettingsDAO.areAlarmsDeletedWithCategory(getPrefs());
        mAreCategoryNavigationButtonsDisplayed = SettingsDAO.areCategoryNavigationButtonsDisplayed(getPrefs());
        mIsTimeRemainingUntilNextAlarmDisplayed = SettingsDAO.isTimeRemainingUntilNextAlarmDisplayed(getPrefs());
        mIs24HourFormat = getDataModel().is24HourFormat();
        mIsFabLongPressEnabled = SettingsDAO.isAlarmFabLongPressEnabled(getPrefs());
        mIsLowAlarmVolumeWarningEnabled = SettingsDAO.isLowAlarmVolumeWarningDisplayed(getPrefs());
        mStatusIconsToDisplay = new HashSet<>(SettingsDAO.getStatusIconsToDisplay(getPrefs()));
    }

    private void applySettingsChanges() {
        boolean wasSortedByCategory = mAreSortedByCategory;
        boolean wasFabLongPressEnabled = mIsFabLongPressEnabled;
        boolean wereCategoryNavigationButtonsDisplayed = mAreCategoryNavigationButtonsDisplayed;

        refreshSettings();

        if (mItemAdapter != null) {
            mItemAdapter.updateConfiguration(getFontsConfig(), mIs24HourFormat, mWeekdayOrder, mStatusIconsToDisplay);
        }

        if (wasSortedByCategory != mAreSortedByCategory) {
            setupAlarmCategoryTabs();

            mCursorLoader = LoaderManager.getInstance(this).restartLoader(0, null, this);
        } else {
            if (mItemAdapter != null) {
                fetchGlobalStateAndUpdateUI(new ArrayList<>(mItemAdapter.getAllItems()), mCurrentUpdateToken);
            }
        }

        if (wasFabLongPressEnabled != mIsFabLongPressEnabled
            || wasSortedByCategory != mAreSortedByCategory
            || wereCategoryNavigationButtonsDisplayed != mAreCategoryNavigationButtonsDisplayed) {
            updateFab(FAB_AND_BUTTONS_IMMEDIATE);
        }

        mAreSettingsChanged = false;
    }

    @Nullable
    private Map<Long, Integer> getActiveAlarmsCount(@NonNull List<Alarm> enabledAlarms) {
        final Map<Long, Integer> activeAlarmsCount;
        if (mIsEnabledAlarmBadgeDisplayed) {
            activeAlarmsCount = new HashMap<>();

            for (Alarm alarm : enabledAlarms) {
                if (alarm.categoryIds != null) {
                    for (long categoryId : alarm.categoryIds) {
                        Integer count = activeAlarmsCount.get(categoryId);
                        activeAlarmsCount.put(categoryId, count == null ? 1 : count + 1);
                    }
                }
            }
        } else {
            activeAlarmsCount = null;
        }

        return activeAlarmsCount;
    }

    /**
     * Lazy loading for the alarm font.
     *
     * @return the bold alarm font.
     */
    private Typeface getAlarmBoldTypeface() {
        if (mAlarmTypeface == null) {
            mAlarmTypeface = ThemeUtils.boldTypeface(mAlarmFontPath);
        }

        return mAlarmTypeface;
    }

    /**
     * A custom {@link RecyclerView.ItemDecoration} that applies consistent and even spacing
     * between items in a grid layout for tablets.
     *
     * <p>It dynamically calculates the item offsets to ensure that both the internal
     * spacing between columns/rows and the outer edges of the grid are perfectly aligned.
     * This decoration only affects the layout if the {@link RecyclerView} uses a
     * {@link GridLayoutManager}.</p>
     */
    private static class GridSpacingItemDecoration extends RecyclerView.ItemDecoration {

        private final int margin;
        private final int bottomMargin;
        private final boolean mIsRTL;

        public GridSpacingItemDecoration(@NonNull DisplayMetrics displayMetrics, boolean isRtl) {
            this.margin = (int) dpToPx(10, displayMetrics);
            this.bottomMargin = (int) dpToPx(2, displayMetrics);
            this.mIsRTL = isRtl;
        }

        @Override
        public void getItemOffsets(@NonNull Rect outRect, @NonNull View view, @NonNull RecyclerView parent,
                                   @NonNull RecyclerView.State state) {

            int position = parent.getChildAdapterPosition(view);

            if (position == RecyclerView.NO_POSITION) {
                position = parent.getChildLayoutPosition(view);
            }

            if (position < 0) {
                return;
            }

            RecyclerView.LayoutManager layoutManager = parent.getLayoutManager();
            if (layoutManager instanceof GridLayoutManager gridLayoutManager) {
                int spanCount = gridLayoutManager.getSpanCount();
                int column = position % spanCount;

                // Formula for having, for example, 10dp on the outside and 5dp on the inside
                int standardLeft = margin - column * margin / spanCount;
                int standardRight = (column + 1) * margin / spanCount;

                outRect.left = mIsRTL ? standardRight : standardLeft;
                outRect.right = mIsRTL ? standardLeft : standardRight;
                outRect.bottom = margin;
            } else {
                outRect.left = margin;
                outRect.right = margin;
                outRect.bottom = bottomMargin;
            }
        }
    }

    /**
     * This runnable executes at midnight and refreshes the display of all alarms. Collapsed alarms
     * that do no repeat will have their "Tomorrow" strings updated to say "Today".
     */
    private final class MidnightRunnable implements Runnable {
        @Override
        public void run() {
            int itemCount = mItemAdapter.getItemCount();
            if (itemCount > 0) {
                mItemAdapter.notifyItemRangeChanged(0, itemCount);
            }
        }
    }
}
