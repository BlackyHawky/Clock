/*
 * Copyright (C) 2014 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.best.deskclock.timer;

import static android.view.View.ALPHA;
import static android.view.View.GONE;
import static android.view.View.INVISIBLE;
import static android.view.View.TRANSLATION_Y;
import static android.view.View.VISIBLE;
import static androidx.core.util.TypedValueCompat.dpToPx;
import static com.best.deskclock.settings.PreferencesDefaultValues.DEFAULT_SORT_TIMER_MANUALLY;
import static com.best.deskclock.settings.PreferencesDefaultValues.TIMER_CREATION_VIEW_SPINNER_STYLE;
import static com.best.deskclock.settings.PreferencesKeys.*;
import static com.best.deskclock.uidata.UiDataModel.Tab.TIMERS;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.ImageView;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.os.BundleCompat;
import androidx.core.view.HapticFeedbackConstantsCompat;
import androidx.core.view.ViewCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.SimpleItemAnimator;
import androidx.transition.TransitionManager;

import com.best.deskclock.DeskClock;
import com.best.deskclock.R;
import com.best.deskclock.base.DeskClockFragment;
import com.best.deskclock.base.RunnableFragment;
import com.best.deskclock.data.SettingsDAO;
import com.best.deskclock.data.Timer;
import com.best.deskclock.data.TimerListener;
import com.best.deskclock.databinding.TimerFragmentBinding;
import com.best.deskclock.events.Events;
import com.best.deskclock.uicomponents.CustomTooltip;
import com.best.deskclock.uidata.UiConfig;
import com.best.deskclock.utils.AnimatorUtils;
import com.best.deskclock.utils.ClockUtils;
import com.best.deskclock.utils.RingtoneUtils;
import com.best.deskclock.utils.SdkUtils;
import com.best.deskclock.utils.ThemeUtils;
import com.best.deskclock.utils.Utils;

import java.io.Serializable;
import java.util.List;
import java.util.Objects;

/**
 * Displays a vertical list of timers in all states.
 */
public final class TimerFragment extends DeskClockFragment implements RunnableFragment {

    private static final String EXTRA_TIMER_SETUP = "com.best.deskclock.action.TIMER_SETUP";

    private static final String KEY_TIMER_SETUP_STATE = "timer_setup_input";

    private boolean mAreSettingsChanged = false;
    private final SharedPreferences.OnSharedPreferenceChangeListener mPrefListener = (prefs, key) -> {
        if (key != null) {
            switch (key) {
                case KEY_DISPLAY_LOW_ALARM_VOLUME_WARNING, KEY_TIMER_DURATION_FONT, KEY_DISPLAY_COMPACT_TIMERS,
                     KEY_DISPLAY_TIMER_DELETE_BUTTON, KEY_DISPLAY_TIMER_END_TIME, KEY_INVERT_TIMER_BUTTON_POSITIONS, KEY_SINGLE_TIMER_MODE,
                     KEY_SORT_TIMER, KEY_DISPLAY_TIMER_STATE_INDICATOR, KEY_RUNNING_TIMER_INDICATOR_COLOR, KEY_PAUSED_TIMER_INDICATOR_COLOR,
                     KEY_EXPIRED_TIMER_INDICATOR_COLOR, KEY_MISSED_TIMER_INDICATOR_COLOR -> {

                    mAreSettingsChanged = true;

                    if (isResumed()) {
                        applySettingsChanges();
                    }
                }
            }
        }
    };

    private TimerFragmentBinding mBinding;

    private final TimerSettings mSettings = new TimerSettings();
    private String mTimerFontPath;
    private Typeface mTimerTimeTypeface;
    private boolean mIsManualSorting;
    private Serializable mTimerSetupState;
    private TimerAdapter mAdapter;
    private ViewGroup mCurrentView;
    private TimerItemTouchHelper mTouchHelperCallback;
    private ItemTouchHelper mItemTouchHelper;

    /**
     * Updates the FABs in response to timers being added or removed.
     */
    private final TimerListener mTimerWatcher = new TimerWatcher();

    /**
     * {@code true} while this fragment is creating a new timer; {@code false} otherwise.
     */
    private boolean mCreatingTimer;

    /**
     * {@code true} when the value is greater than zero; {@code false} otherwise.
     * Useful for updating the FAB only once, rather than every time the spinner value changes.
     */
    private boolean isTimerValueValid = false;

    /**
     * @return an Intent that selects the timers tab with the setup screen for a new timer in place.
     */
    @NonNull
    public static Intent createTimerSetupIntent(@NonNull Context context) {
        return new Intent(context, DeskClock.class)
            .setAction(TimerService.ACTION_SHOW_TIMER)
            .putExtra(EXTRA_TIMER_SETUP, true);
    }

    private final Handler mVolumeHandler = new Handler(Looper.getMainLooper());
    private final Runnable mVolumeRunnable = this::updateWarningBannerVisibility;
    private final BroadcastReceiver mVolumeReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(@NonNull Context context, @NonNull Intent intent) {
            if (RingtoneUtils.VOLUME_CHANGED_ACTION.equals(intent.getAction())) {
                mVolumeHandler.removeCallbacks(mVolumeRunnable);
                mVolumeHandler.postDelayed(mVolumeRunnable, RingtoneUtils.VOLUME_UPDATE_DELAY_MS);
            }
        }
    };

    /**
     * The public no-arg constructor required by all fragments.
     */
    public TimerFragment() {
        super(TIMERS);
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        refreshSettings();
    }

    @NonNull
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        super.onCreateView(inflater, container, savedInstanceState);

        mBinding = TimerFragmentBinding.inflate(inflater, container, false);

        mBinding.timerVolumeBanner.volumeWarningButton.setOnClickListener(v -> {
            Utils.performHapticFeedback(v, isVibrationsEnabled(), HapticFeedbackConstantsCompat.VIRTUAL_KEY);
            RingtoneUtils.fixAlarmStreamLow(requireContext());
        });

        mBinding.timerRecyclerView.setLayoutManager(getLayoutManager(requireContext()));
        mBinding.timerRecyclerView.addItemDecoration(new GridSpacingItemDecoration(getDisplayMetrics(), isRtl()));

        ThemeUtils.applyFabPaddingToRecyclerView(requireContext(), mBinding.timerRecyclerView, getFabClearancePx());

        RecyclerView.ItemAnimator animator = mBinding.timerRecyclerView.getItemAnimator();
        if (animator instanceof SimpleItemAnimator) {
            // Disable flash/blinking during updates (notifyItemChanged)
            ((SimpleItemAnimator) animator).setSupportsChangeAnimations(false);
        }

        mBinding.timerSetupView.setFabContainer(this);
        mBinding.timerSpinnerSetupView.setOnChangeListener(() -> {
            if (hasValidInput() != isTimerValueValid) {
                isTimerValueValid = hasValidInput();
                updateFab(FAB_SHRINK_AND_EXPAND);
            }
        });

        if (savedInstanceState != null) {
            // If timer setup state is present, retrieve it to be later honored.
            mTimerSetupState = BundleCompat.getSerializable(savedInstanceState, KEY_TIMER_SETUP_STATE, int[].class);
        }

        requireActivity().getOnBackPressedDispatcher().addCallback(
            getViewLifecycleOwner(), new OnBackPressedCallback(true) {
                @Override
                public void handleOnBackPressed() {
                    if (isTabSelected() && mCurrentView != mBinding.timerContentView && hasTimers()) {
                        animateToView(mBinding.timerContentView, false);
                    } else {
                        setEnabled(false);
                        requireActivity().getOnBackPressedDispatcher().onBackPressed();
                        setEnabled(true);
                    }
                }
            });

        boolean createTimer = false;
        int showTimerId = -1;
        final Intent intent = requireActivity().getIntent();
        if (intent != null) {
            createTimer = intent.getBooleanExtra(EXTRA_TIMER_SETUP, false);
            showTimerId = intent.getIntExtra(TimerService.EXTRA_TIMER_ID, -1);
        }

        if (showTimerId != -1) {
            mCurrentView = mBinding.timerContentView;
        } else if (!hasTimers() || createTimer || mTimerSetupState != null) {
            mCurrentView = getTimerCreationView();

            if (mTimerSetupState != null) {
                mBinding.timerSetupView.setState(mTimerSetupState);
            }
        } else {
            mCurrentView = mBinding.timerContentView;
        }

        if (mCurrentView == mBinding.timerContentView) {
            mBinding.timerContentView.setVisibility(View.VISIBLE);
            mBinding.timerSetupView.setVisibility(View.GONE);
            mBinding.timerSpinnerSetupView.setVisibility(View.GONE);
        } else {
            mBinding.timerContentView.setVisibility(View.GONE);
            mCurrentView.setVisibility(View.VISIBLE);
        }

        return mBinding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        mBinding.timerSetupView.updateTimerSetupTimeFont(getTimerBoldTypeface());

        mBinding.timerVolumeBanner.volumeWarningText.setTypeface(getGeneralBoldTypeface());
        mBinding.timerVolumeBanner.volumeWarningButton.setTypeface(getGeneralBoldTypeface());

        mAdapter = new TimerAdapter(requireContext(), getDataModel(), new TimerClickHandler(this, getDataModel()),
            getFontsConfig(), getScreenConfig(), getCardStyleConfig(), getHapticsConfig(), getLocale(), mSettings, newOrder -> {

            SharedPreferences.Editor editor = getPrefs().edit();
            if (newOrder == null) {
                editor.remove(KEY_TIMER_ORDER);
            } else {
                editor.putString(KEY_TIMER_ORDER, newOrder);
            }
            editor.apply();

            mSettings.savedTimerOrder = newOrder;
        });

        mBinding.timerRecyclerView.setAdapter(mAdapter);
        mAdapter.loadTimersAsync();
        getDataModel().addTimerListener(mAdapter);

        getDataModel().addTimerListener(mTimerWatcher);

        mTouchHelperCallback = new TimerItemTouchHelper(mAdapter, mBinding.timerRecyclerView, getScreenConfig(), mIsManualSorting);
        mItemTouchHelper = new ItemTouchHelper(mTouchHelperCallback);
        handleItemTouchHelper();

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

        if (mAreSettingsChanged || mSettings.is24HourFormat != isSystem24Hour) {
            applySettingsChanges();
        }

        // Examine the intent of the parent activity to determine which view to display.
        final Intent intent = requireActivity().getIntent();
        if (intent != null) {
            // These extras are single-use; remove them after honoring them.
            boolean createTimer = intent.getBooleanExtra(EXTRA_TIMER_SETUP, false);
            int showTimerId = intent.getIntExtra(TimerService.EXTRA_TIMER_ID, -1);

            intent.removeExtra(EXTRA_TIMER_SETUP);
            intent.removeExtra(TimerService.EXTRA_TIMER_ID);

            if (showTimerId != -1) {
                mCurrentView = mBinding.timerContentView;
            } else if (createTimer) {
                mCurrentView = getTimerCreationView();
            }
        }

        if (getView() != null) {
            getView().post(() -> {
                if (!isAdded()) {
                    return;
                }

                // Choose the view to display in this fragment.
                if (mCurrentView == mBinding.timerContentView) {
                    showTimersView(FAB_AND_BUTTONS_IMMEDIATE);
                } else {
                    showCreateTimerView(FAB_AND_BUTTONS_IMMEDIATE);

                    if (mTimerSetupState != null) {
                        mBinding.timerSetupView.setState(mTimerSetupState);
                        mTimerSetupState = null;
                    }
                }
            });
        }
    }

    @Override
    public void onPause() {
        super.onPause();

        stopUpdatingTime();
    }

    @Override
    public void onStop() {
        super.onStop();

        requireContext().unregisterReceiver(mVolumeReceiver);
    }

    @Override
    public void onDestroyView() {
        getDataModel().removeTimerListener(mAdapter);
        getDataModel().removeTimerListener(mTimerWatcher);

        getPrefs().unregisterOnSharedPreferenceChangeListener(mPrefListener);

        mVolumeHandler.removeCallbacks(mVolumeRunnable);

        mBinding.timerSpinnerSetupView.setOnChangeListener(null);

        mBinding.timerRecyclerView.setAdapter(null);

        mAreSettingsChanged = false;

        mBinding = null;

        super.onDestroyView();
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);

        // If the timer creation view is visible, store the input for later restoration.
        if (mBinding != null && mCurrentView != mBinding.timerContentView) {
            mTimerSetupState = mBinding.timerSetupView.getState();
            outState.putSerializable(KEY_TIMER_SETUP_STATE, mTimerSetupState);
        }
    }

    @Override
    public void startRunnable() {
        startUpdatingTime();
    }

    @Override
    public void stopRunnable() {
        stopUpdatingTime();
    }

    @Override
    public void onUpdateFab(@NonNull ImageView fab) {
        updateFab(fab);

        fab.setOnLongClickListener(v -> {
            CustomTooltip.showAbove(v, getGeneralTypeface(), getDisplayMetrics(), fab.getContentDescription().toString(), true);
            return true;
        });
    }

    @Override
    public void onMorphFab(@NonNull ImageView fab) {
        // Update the fab's drawable to match the current timer state.
        updateFab(fab);
    }

    @Override
    public void onUpdateFabButtons(@NonNull ImageView left, @NonNull ImageView right) {
        if (mCurrentView == mBinding.timerContentView) {
            left.setVisibility(INVISIBLE);
            right.setVisibility(INVISIBLE);

        } else if (mCurrentView == getTimerCreationView()) {
            right.setVisibility(INVISIBLE);

            left.setClickable(true);
            left.setImageDrawable(AppCompatResources.getDrawable(requireContext(), R.drawable.ic_cancel));
            left.setContentDescription(getString(android.R.string.cancel));
            // If no timers yet exist, the user is forced to create the first one.
            left.setVisibility(hasTimers() ? VISIBLE : INVISIBLE);
            left.setOnClickListener(v -> {
                Utils.performHapticFeedback(v, isVibrationsEnabled(), HapticFeedbackConstantsCompat.CLOCK_TICK);
                resetTimerCreationViews();
                animateToView(mBinding.timerContentView, false);
                ViewCompat.setStateDescription(left, getString(R.string.timer_canceled));
            });
        }
    }

    @Override
    public void onFabClick() {
        if (mCurrentView == mBinding.timerContentView) {
            if (mSettings.isSingleTimerMode) {
                List<Timer> timers = getDataModel().getTimers();

                if (!getDataModel().getTimers().isEmpty()) {
                    Utils.performHapticFeedback(getView(), isVibrationsEnabled(), HapticFeedbackConstantsCompat.VIRTUAL_KEY);

                    getDataModel().removeTimer(timers.get(0), R.string.label_deskclock);
                }
            } else {
                animateToView(getTimerCreationView(), true);
            }
        } else if (mCurrentView == getTimerCreationView()) {
            mCreatingTimer = true;

            try {
                Utils.performHapticFeedback(getView(), isVibrationsEnabled(), HapticFeedbackConstantsCompat.VIRTUAL_KEY);

                // Create the new timer.
                final long timerLength = getTimeInMillis();
                String defaultLabel = Utils.buildDefaultTimerLabel(requireContext(), timerLength);
                String defaultTimeToAddToTimer = String.valueOf(SettingsDAO.getDefaultTimeToAddToTimer(getPrefs()));
                String defaultTimeToRemoveToTimer = String.valueOf(SettingsDAO.getDefaultTimeToRemoveToTimer(getPrefs()));
                String vibrationPattern = SettingsDAO.getTimerVibrationPattern(getPrefs());
                Uri ringtoneUri = getDataModel().getTimerRingtoneUri();
                int autoSilenceDuration = SettingsDAO.getTimerAutoSilenceDuration(getPrefs());
                int volumeCrescendoDuration = SettingsDAO.getTimerVolumeCrescendoDuration(getPrefs());
                boolean isVibrate = SettingsDAO.isTimerVibrate(getPrefs());
                boolean isFlashOn = SettingsDAO.shouldTurnOnBackFlashForExpiredTimer(getPrefs());

                final Timer timer = getDataModel().addTimer(
                    timerLength,
                    defaultLabel,
                    defaultTimeToAddToTimer,
                    defaultTimeToRemoveToTimer,
                    ringtoneUri,
                    autoSilenceDuration,
                    volumeCrescendoDuration,
                    isVibrate,
                    vibrationPattern,
                    isFlashOn,
                    false,
                    mSettings.isSingleTimerMode
                );

                Events.sendTimerEvent(R.string.action_create, R.string.label_deskclock);

                // Start the new timer.
                getDataModel().startTimer(timer);
                Events.sendTimerEvent(R.string.action_start, R.string.label_deskclock);
            } finally {
                mCreatingTimer = false;
            }

            // Return to the list of timers.
            animateToView(mBinding.timerContentView, false);
        }
    }

    @Override
    public boolean onKeyDown(int keyCode, @NonNull KeyEvent event) {
        if (mCurrentView == mBinding.timerSetupView) {
            return mBinding.timerSetupView.onKeyDown(keyCode, event);
        }
        return super.onKeyDown(keyCode, event);
    }

    @NonNull
    @Override
    protected UiConfig.Fonts getFontsConfig() {
        return new UiConfig.Fonts(getGeneralTypeface(), getGeneralBoldTypeface(), null, getTimerBoldTypeface(), null, null);
    }

    /**
     * Display the view that creates a new timer.
     */
    private void showCreateTimerView(int updateTypes) {
        // Stop periodic updates for active timers.
        stopUpdatingTime();

        // Show the creation view; hide the timer view.
        mBinding.timerContentView.setVisibility(GONE);

        // Reset all possible time picker views to be hidden in order to only show one of them later
        mBinding.timerSetupView.setVisibility(GONE);
        mBinding.timerSpinnerSetupView.setVisibility(GONE);

        // Record the fact that the create view is visible.
        mCurrentView = getTimerCreationView();
        mCurrentView.setVisibility(VISIBLE);

        // Update the fab and buttons.
        updateFab(updateTypes);
    }

    /**
     * Display the view that lists all existing timers.
     */
    private void showTimersView(int updateTypes) {
        // Clear any defunct timer creation state; the next timer creation starts fresh.
        mTimerSetupState = null;

        // Show the timer view; hide the creation view.
        mBinding.timerContentView.setVisibility(VISIBLE);
        mBinding.timerSetupView.setVisibility(GONE);
        mBinding.timerSpinnerSetupView.setVisibility(GONE);

        // Record the fact that the create view is visible.
        mCurrentView = mBinding.timerContentView;

        // Start periodic updates for active timers.
        startUpdatingTime();

        // Update the fab and buttons.
        updateFab(updateTypes);

        updateWarningBannerVisibility();
    }

    /**
     * @param toView      one of "timerView" or "timerSetup"
     * @param animateDown {@code true} if the views should animate upwards, otherwise downwards
     */
    private void animateToView(@NonNull View toView, boolean animateDown) {
        if (mCurrentView == toView) {
            return;
        }

        final boolean toTimers = toView == mBinding.timerContentView;
        if (toTimers) {
            mBinding.timerContentView.setVisibility(VISIBLE);
        } else {
            getTimerCreationView().setVisibility(VISIBLE);
        }
        // Avoid double-taps by enabling/disabling the set of buttons active on the new view.
        updateFab(BUTTONS_DISABLE);

        final ViewTreeObserver viewTreeObserver = toView.getViewTreeObserver();
        viewTreeObserver.addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                if (viewTreeObserver.isAlive()) {
                    viewTreeObserver.removeOnPreDrawListener(this);
                }

                if (!isAdded() || getView() == null || mBinding == null) {
                    return true;
                }

                final float distanceY = requireView().getHeight() + requireView().getY();
                final float translationDistance = animateDown ? -distanceY : distanceY;

                toView.setTranslationY(-translationDistance);
                mCurrentView.setTranslationY(0f);
                toView.setAlpha(0f);
                mCurrentView.setAlpha(1f);

                final Animator translateCurrent = ObjectAnimator.ofFloat(mCurrentView, TRANSLATION_Y, translationDistance);
                final Animator translateNew = ObjectAnimator.ofFloat(toView, TRANSLATION_Y, 0f);
                final AnimatorSet translationAnimatorSet = new AnimatorSet();
                translationAnimatorSet.playTogether(translateCurrent, translateNew);
                translationAnimatorSet.setDuration(AnimatorUtils.LONG_ANIMATION_DURATION);
                translationAnimatorSet.setInterpolator(AnimatorUtils.INTERPOLATOR_FAST_OUT_SLOW_IN);

                final Animator fadeOutAnimator = ObjectAnimator.ofFloat(mCurrentView, ALPHA, 0f);
                fadeOutAnimator.setDuration(AnimatorUtils.DEFAULT_ANIMATION_DURATION);
                fadeOutAnimator.addListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationStart(@NonNull Animator animation) {
                        super.onAnimationStart(animation);

                        if (!isAdded() || mBinding == null) {
                            return;
                        }

                        // The fade-out animation and fab-shrinking animation should run together.
                        updateFab(FAB_AND_BUTTONS_SHRINK);
                    }

                    @Override
                    public void onAnimationEnd(@NonNull Animator animation) {
                        super.onAnimationEnd(animation);

                        if (!isAdded() || mBinding == null) {
                            return;
                        }

                        if (toTimers) {
                            showTimersView(FAB_AND_BUTTONS_EXPAND);

                            resetTimerCreationViews();
                        } else {
                            showCreateTimerView(FAB_AND_BUTTONS_EXPAND);
                        }

                        // Update the fab and button states now that the correct view is visible and
                        // before the animation to expand the fab and buttons starts.
                        updateFab(FAB_AND_BUTTONS_IMMEDIATE);
                    }
                });

                final Animator fadeInAnimator = ObjectAnimator.ofFloat(toView, ALPHA, 1f);
                fadeInAnimator.setDuration(AnimatorUtils.DEFAULT_ANIMATION_DURATION);
                fadeInAnimator.setStartDelay(AnimatorUtils.DEFAULT_ANIMATION_DURATION);

                final AnimatorSet animatorSet = new AnimatorSet();
                animatorSet.playTogether(fadeOutAnimator, fadeInAnimator, translationAnimatorSet);
                animatorSet.addListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(@NonNull Animator animation) {
                        super.onAnimationEnd(animation);

                        if (!isAdded() || mBinding == null) {
                            return;
                        }

                        mBinding.timerContentView.setTranslationY(0f);
                        mBinding.timerSetupView.setTranslationY(0f);
                        mBinding.timerSpinnerSetupView.setTranslationY(0f);
                        mBinding.timerContentView.setAlpha(1f);
                        mBinding.timerSetupView.setAlpha(1f);
                        mBinding.timerSpinnerSetupView.setAlpha(1f);
                    }
                });

                animatorSet.start();

                return true;
            }
        });
    }

    private void updateFab(@NonNull ImageView fab) {
        if (mCurrentView == mBinding.timerContentView) {
            if (mSettings.isSingleTimerMode) {
                fab.setImageResource(R.drawable.ic_delete);
                fab.setContentDescription(getString(R.string.delete));
            } else {
                fab.setImageResource(R.drawable.ic_add);
                fab.setContentDescription(getString(R.string.timer_add_timer));
            }

            fab.setVisibility(VISIBLE);
        } else if (mCurrentView == getTimerCreationView()) {
            if (hasValidInput()) {
                fab.setImageResource(R.drawable.ic_fab_play);
                fab.setContentDescription(getString(R.string.timer_start));
                fab.setVisibility(VISIBLE);
            } else {
                fab.setContentDescription(null);
                fab.setVisibility(INVISIBLE);
            }
        }
    }

    private boolean hasValidInput() {
        if (isSpinnerCreationView()) {
            return mBinding.timerSpinnerSetupView.getValue().toMillis() != 0;
        } else {
            return mBinding.timerSetupView.hasValidInput();
        }
    }

    private long getTimeInMillis() {
        if (isSpinnerCreationView()) {
            return mBinding.timerSpinnerSetupView.getValue().toMillis();
        } else {
            return mBinding.timerSetupView.getTimeInMillis();
        }
    }

    private ViewGroup getTimerCreationView() {
        if (isSpinnerCreationView()) {
            return mBinding.timerSpinnerSetupView;
        } else {
            return mBinding.timerSetupView;
        }
    }

    /**
     * Reset the state of timer creation views.
     */
    private void resetTimerCreationViews() {
        if (isSpinnerCreationView()) {
            mBinding.timerSpinnerSetupView.reset();
            isTimerValueValid = false;
        } else {
            mBinding.timerSetupView.reset();
        }
    }

    private boolean isSpinnerCreationView() {
        return SettingsDAO.getTimerCreationViewStyle(getPrefs()).equals(TIMER_CREATION_VIEW_SPINNER_STYLE);
    }

    public void startUpdatingTime() {
        if (!isTabSelected() || !getDataModel().hasActiveTimer()) {
            return;
        }

        if (mAdapter != null) {
            mAdapter.updateTime();
        }
    }

    public void stopUpdatingTime() {
        if (mAdapter != null) {
            mAdapter.stopAllUpdating();
        }
    }

    private void refreshSettings() {
        String newFontPath = SettingsDAO.getTimerDurationFont(getPrefs());

        if (!Objects.equals(mTimerFontPath, newFontPath)) {
            mTimerFontPath = newFontPath;
            mTimerTimeTypeface = null;
        }

        mSettings.is24HourFormat = getDataModel().is24HourFormat();

        Typeface amPmTypeface = Typeface.create(getGeneralTypeface(), Typeface.ITALIC);
        mSettings.timerEndTimeFormatPattern = mSettings.is24HourFormat
            ? ClockUtils.get24ModeFormat(false, false)
            : ClockUtils.get12ModeFormat(false, 0.8f, amPmTypeface, "sans-serif", Typeface.ITALIC, false);

        mSettings.isSingleTimerMode = SettingsDAO.isSingleTimerModeEnabled(getPrefs());
        mSettings.isCompactTimersDisplayed = SettingsDAO.isCompactTimersDisplayed(getPrefs());
        mSettings.savedTimerOrder = getPrefs().getString(KEY_TIMER_ORDER, null);
        mSettings.isDeleteButtonDisplayed = SettingsDAO.isTimerDeleteButtonDisplayed(getPrefs());
        mSettings.isTimerEndTimeDisplayed = SettingsDAO.isTimerEndTimeDisplayed(getPrefs());
        mSettings.areTimerButtonPositionsInverted = SettingsDAO.areTimerButtonPositionsInverted(getPrefs());
        mSettings.isIndicatorStateDisplay = SettingsDAO.isTimerStateIndicatorDisplayed(getPrefs());

        mSettings.colorPaused = SettingsDAO.getPausedTimerIndicatorColor(getPrefs());
        mSettings.colorRunning = SettingsDAO.getRunningTimerIndicatorColor(getPrefs());
        mSettings.colorExpired = SettingsDAO.getExpiredTimerIndicatorColor(getPrefs());
        mSettings.colorMissed = SettingsDAO.getMissedTimerIndicatorColor(getPrefs());

        mSettings.timerSorting = SettingsDAO.getTimerSortingPreference(getPrefs());
        mIsManualSorting = mSettings.timerSorting.equals(DEFAULT_SORT_TIMER_MANUALLY);
    }

    private void applySettingsChanges() {
        refreshSettings();

        if (mAdapter != null) {
            mAdapter.updateConfiguration(mSettings, getFontsConfig());
        }

        if (mBinding != null) {
            mBinding.timerSetupView.updateTimerSetupTimeFont(getTimerBoldTypeface());
        }

        if (mTouchHelperCallback != null) {
            mTouchHelperCallback.setManualSorting(mIsManualSorting);
        }

        mAreSettingsChanged = false;
    }

    /**
     * Lazy loading for the timer font.
     *
     * @return the bold timer font.
     */
    private Typeface getTimerBoldTypeface() {
        if (mTimerTimeTypeface == null) {
            mTimerTimeTypeface = ThemeUtils.boldTypeface(mTimerFontPath);
        }

        return mTimerTimeTypeface;
    }

    private boolean hasTimers() {
        return !getDataModel().getTimers().isEmpty();
    }

    private boolean hasMultipleTimers() {
        return getDataModel().getTimers().size() > 1;
    }

    @NonNull
    private RecyclerView.LayoutManager getLayoutManager(@NonNull Context context) {
        if (isTablet()) {
            int spanCount = hasMultipleTimers() ? (isLandscape() ? 3 : 2) : 1;
            return new GridLayoutManager(context, spanCount);
        }

        return new LinearLayoutManager(context, isLandscape()
            ? LinearLayoutManager.HORIZONTAL
            : LinearLayoutManager.VERTICAL, false);
    }

    private void handleItemTouchHelper() {
        if (hasMultipleTimers()) {
            mItemTouchHelper.attachToRecyclerView(mBinding.timerRecyclerView);
        } else {
            mItemTouchHelper.attachToRecyclerView(null);
        }
    }

    private void adjustWakeLock() {
        if (isAdded() && getActivity() instanceof DeskClock deskClock) {
            deskClock.updateKeepScreenOn();
        }
    }

    /**
     * Updates the visibility of the volume warning banner.
     */
    public void updateWarningBannerVisibility() {
        boolean isStreamLow = RingtoneUtils.isAlarmStreamLow(requireContext());
        boolean shouldShow = SettingsDAO.isLowAlarmVolumeWarningDisplayed(getPrefs())
            && isStreamLow
            && getDataModel().hasRunningTimer();

        int targetVisibility = shouldShow ? VISIBLE : GONE;

        if (mBinding.timerVolumeBanner.volumeWarningBanner.getVisibility() != targetVisibility) {
            mBinding.timerRecyclerView.post(() -> {
                TransitionManager.beginDelayedTransition(mBinding.timerContentView);
                mBinding.timerVolumeBanner.volumeWarningBanner.setVisibility(targetVisibility);
            });
        }
    }

    /**
     * Update the fab in response to the visible timer changing.
     */
    private class TimerWatcher implements TimerListener {
        @Override
        public void timerAdded(@NonNull Timer timer) {
            // Ensure the timer list is displayed if the UI loaded faster than the database during app launch,
            // or if a timer was added externally.
            if (mCurrentView != mBinding.timerContentView && !mCreatingTimer) {
                showTimersView(FAB_AND_BUTTONS_IMMEDIATE);
            }

            // If the timer is being created via this fragment avoid adjusting the fab.
            // Timer setup view is about to be animated away in response to this timer creation.
            // Changes to the fab immediately preceding that animation are jarring.
            if (!mCreatingTimer) {
                updateFab(FAB_AND_BUTTONS_IMMEDIATE);
            }

            // Required to adjust the layout for tablets that use either a GridLayoutManager or a LinearLayoutManager.
            if (isTablet() && mBinding.timerRecyclerView.getLayoutManager() instanceof GridLayoutManager gridLayoutManager) {
                int newSpanCount = hasMultipleTimers() ? (isLandscape() ? 3 : 2) : 1;

                if (gridLayoutManager.getSpanCount() != newSpanCount) {
                    gridLayoutManager.setSpanCount(newSpanCount);
                }
            }

            // Scroll to the newly created or duplicated timer.
            mBinding.timerRecyclerView.smoothScrollToPosition(mAdapter.getTimerPosition(timer.getId()));

            // Required to attach the ItemTouchHelper when there is more than one timer.
            handleItemTouchHelper();
        }

        @Override
        public void timerUpdated(@NonNull Timer before, @NonNull Timer after) {
            int position = mAdapter.getTimers().indexOf(after);
            boolean justStarted = before.isReset() && !after.isReset();
            boolean justPaused = !before.isPaused() && after.isPaused();
            boolean justReset = !before.isReset() && after.isReset();
            boolean justResumed = before.isPaused() && !after.isPaused();
            boolean justExpired = !before.isExpired() && after.isExpired();
            boolean timeAdded = before.getTotalLength() != after.getTotalLength();
            boolean stoppedExpired = (before.isExpired() && !after.isExpired()) || (before.isMissed() && !after.isMissed());

            RecyclerView.LayoutManager layoutManager = mBinding.timerRecyclerView.getLayoutManager();

            if (layoutManager != null && hasMultipleTimers() && position != RecyclerView.NO_POSITION) {
                if (justReset || stoppedExpired) {
                    if (isTablet() && layoutManager instanceof LinearLayoutManager linearLayoutManager) {
                        int firstVisible = linearLayoutManager.findFirstVisibleItemPosition();
                        View firstView = linearLayoutManager.findViewByPosition(firstVisible);
                        int offset = (firstView != null) ? firstView.getTop() : 0;

                        linearLayoutManager.scrollToPositionWithOffset(firstVisible, offset);
                    }
                } else if (justStarted || timeAdded || justResumed || justExpired) {
                    layoutManager.scrollToPosition(position);
                } else if ((justPaused) && layoutManager instanceof LinearLayoutManager linearLayoutManager) {
                    int firstVisible = linearLayoutManager.findFirstVisibleItemPosition();
                    View firstView = linearLayoutManager.findViewByPosition(firstVisible);
                    int offset = (firstView != null) ? firstView.getTop() : 0;

                    linearLayoutManager.scrollToPositionWithOffset(firstVisible, offset);
                }
            }

            updateWarningBannerVisibility();

            adjustWakeLock();
        }

        @Override
        public void timerRemoved(@NonNull Timer timer) {
            updateFab(FAB_AND_BUTTONS_IMMEDIATE);

            if (mCurrentView == mBinding.timerContentView && mAdapter.getItemCount() == 0) {
                animateToView(getTimerCreationView(), true);
            }

            // Required to adjust the layout for tablets that use either a GridLayoutManager or a LinearLayoutManager.
            if (isTablet() && mBinding.timerRecyclerView.getLayoutManager() instanceof GridLayoutManager gridLayoutManager) {
                int newSpanCount = hasMultipleTimers() ? (isLandscape() ? 3 : 2) : 1;

                if (gridLayoutManager.getSpanCount() != newSpanCount) {
                    gridLayoutManager.setSpanCount(newSpanCount);
                }
            }

            // Required to detach the ItemTouchHelper when there is only one timer left.
            handleItemTouchHelper();

            updateWarningBannerVisibility();

            adjustWakeLock();
        }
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
        private final int spacing;
        private final boolean mIsRTL;

        public GridSpacingItemDecoration(@NonNull DisplayMetrics displayMetrics, boolean isRtl) {
            this.margin = (int) dpToPx(10, displayMetrics);
            this.spacing = (int) dpToPx(2, displayMetrics);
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
            } else if (layoutManager instanceof LinearLayoutManager linearLayoutManager) {
                if (linearLayoutManager.getOrientation() == RecyclerView.HORIZONTAL) {
                    int standardLeft = (position == 0) ? margin : spacing;
                    int itemCount = state.getItemCount();
                    int standardRight = (position == itemCount - 1) ? margin : 0;

                    outRect.left = mIsRTL ? standardRight : standardLeft;
                    outRect.right = mIsRTL ? standardLeft : standardRight;
                    outRect.bottom = margin;
                } else {
                    outRect.left = margin;
                    outRect.right = margin;
                    outRect.bottom = spacing;
                }
            }
        }
    }

}
