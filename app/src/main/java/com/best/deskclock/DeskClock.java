/*
 * Copyright (C) 2009 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.best.deskclock;

import static android.text.format.DateUtils.SECOND_IN_MILLIS;
import static android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
import static androidx.core.util.TypedValueCompat.dpToPx;
import static androidx.viewpager.widget.ViewPager.SCROLL_STATE_DRAGGING;
import static androidx.viewpager.widget.ViewPager.SCROLL_STATE_IDLE;
import static androidx.viewpager.widget.ViewPager.SCROLL_STATE_SETTLING;
import static com.best.deskclock.settings.PreferencesDefaultValues.AMOLED_DARK_MODE;
import static com.best.deskclock.settings.PreferencesDefaultValues.DEFAULT_TAB_TITLE_VISIBILITY;
import static com.best.deskclock.settings.PreferencesDefaultValues.TAB_ANIMATION_CUBE;
import static com.best.deskclock.settings.PreferencesDefaultValues.TAB_ANIMATION_DEPTH;
import static com.best.deskclock.settings.PreferencesDefaultValues.TAB_ANIMATION_FLIP;
import static com.best.deskclock.settings.PreferencesDefaultValues.TAB_ANIMATION_GATE;
import static com.best.deskclock.settings.PreferencesDefaultValues.TAB_ANIMATION_ZOOM_OUT;
import static com.best.deskclock.settings.PreferencesDefaultValues.TAB_TITLE_VISIBILITY_NEVER;
import static com.best.deskclock.settings.PreferencesDefaultValues.VISIBLE_TAB_ALARM;
import static com.best.deskclock.settings.PreferencesKeys.*;
import static com.best.deskclock.utils.AnimatorUtils.getScaleAnimator;
import static com.best.deskclock.utils.NotificationUtils.EXTRA_UPDATE_ALARM_NOTIFICATIONS;
import static com.best.deskclock.utils.WidgetUtils.EXTRA_UPDATE_WIDGETS;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.util.DisplayMetrics;
import android.view.KeyEvent;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.WindowManager;
import android.view.WindowMetrics;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.graphics.drawable.DrawableCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.viewpager.widget.ViewPager;
import androidx.viewpager.widget.ViewPager.OnPageChangeListener;

import com.best.deskclock.alarms.AlarmFragment;
import com.best.deskclock.alarms.AlarmStateManager;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.base.BaseActivity;
import com.best.deskclock.base.DeskClockFragment;
import com.best.deskclock.base.KeepAliveService;
import com.best.deskclock.base.RunnableFragment;
import com.best.deskclock.data.DataModel.SilentSetting;
import com.best.deskclock.data.OnSilentSettingsListener;
import com.best.deskclock.data.SettingsDAO;
import com.best.deskclock.databinding.DeskClockBinding;
import com.best.deskclock.events.Events;
import com.best.deskclock.settings.PermissionsManagementActivity;
import com.best.deskclock.settings.SettingsActivity;
import com.best.deskclock.setup.FirstLaunch;
import com.best.deskclock.stopwatch.StopwatchFragment;
import com.best.deskclock.stopwatch.StopwatchReceiver;
import com.best.deskclock.timer.TimerFragment;
import com.best.deskclock.timer.TimerService;
import com.best.deskclock.uicomponents.CustomTooltip;
import com.best.deskclock.uicomponents.FabContainer;
import com.best.deskclock.uicomponents.FragmentTabPagerAdapter;
import com.best.deskclock.uicomponents.pagetransformers.CubePageTransformer;
import com.best.deskclock.uicomponents.pagetransformers.DepthPageTransformer;
import com.best.deskclock.uicomponents.pagetransformers.FlipPageTransformer;
import com.best.deskclock.uicomponents.pagetransformers.GatePageTransformer;
import com.best.deskclock.uicomponents.pagetransformers.ZoomOutPageTransformer;
import com.best.deskclock.uicomponents.toast.CustomToast;
import com.best.deskclock.uicomponents.toast.SnackbarManager;
import com.best.deskclock.uidata.TabListener;
import com.best.deskclock.uidata.UiDataModel;
import com.best.deskclock.utils.AnimatorUtils;
import com.best.deskclock.utils.InsetsUtils;
import com.best.deskclock.utils.LogUtils;
import com.best.deskclock.utils.NotificationUtils;
import com.best.deskclock.utils.PermissionUtils;
import com.best.deskclock.utils.SdkUtils;
import com.best.deskclock.utils.ThemeUtils;
import com.best.deskclock.utils.Utils;
import com.best.deskclock.utils.WidgetUtils;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.bottomnavigation.BottomNavigationItemView;
import com.google.android.material.bottomnavigation.BottomNavigationMenuView;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.navigation.NavigationBarView;
import com.google.android.material.snackbar.Snackbar;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The main activity of the application which displays 4 different tabs contains alarms, world
 * clocks, timers and stopwatch.
 */
public class DeskClock extends BaseActivity implements FabContainer {

    public static final String ACTION_SHOW_ALARMS_FROM_NEXT_ALARM_WIDGET = "com.best.deskclock.action.SHOW_ALARMS_FROM_NEXT_ALARM_WIDGET";

    private DeskClockBinding mBinding;

    private Typeface mGeneralTypeface;
    private String mFontPath;
    private boolean mIsToolBarDisplayed;
    private long mLastFabClickTime = 0;

    private AlertDialog mKeepAndroidOpenDialog = null;

    /**
     * Shrinks the FAB, left FAB and right FAB to nothing.
     */
    private final AnimatorSet mHideAnimation = new AnimatorSet();

    /**
     * Grows the FAB, left FAB and right FAB to natural sizes.
     */
    private final AnimatorSet mShowAnimation = new AnimatorSet();

    /**
     * Hides, updates, and shows only the FAB; the buttons are untouched.
     */
    private final AnimatorSet mUpdateFabOnlyAnimation = new AnimatorSet();

    /**
     * Hides, updates, and shows only the left FAB and right FAB.
     */
    private final AnimatorSet mUpdateButtonsOnlyAnimation = new AnimatorSet();

    /**
     * Automatically starts the {@link #mShowAnimation} after {@link #mHideAnimation} ends.
     */
    private final AnimatorListenerAdapter mAutoStartShowListener = new AutoStartShowListener();

    /**
     * Updates the user interface to reflect the selected tab from the backing model.
     */
    private final TabListener mTabChangeWatcher = new TabChangeWatcher();

    /**
     * Shows/hides a snackbar explaining which setting is suppressing alarms from firing.
     */
    private final OnSilentSettingsListener mSilentSettingChangeWatcher = new SilentSettingChangeWatcher();

    /**
     * Displays a snackbar explaining why alarms may not fire or may fire silently.
     */
    private Runnable mShowSilentSettingSnackbarRunnable;

    /**
     * The current display state of the FAB.
     */
    private FabState mFabState = FabState.SHOWING;

    /**
     * Generates the fragments that are displayed by the FragmentTabPager.
     */
    private FragmentTabPagerAdapter mFragmentTabPagerAdapter;

    /**
     * {@code true} when a settings change necessitates recreating this activity.
     */
    private boolean mShouldRecreate = false;

    /**
     * {@code true} to ignore the next menu invalidation.
     *
     * <p>This acts as a workaround for an Android framework bug where dismissing a
     * DialogFragment (or BottomSheetDialogFragment) incorrectly triggers a menu
     * invalidation on the host Activity, causing expanded action views (like a
     * SearchView) to unexpectedly collapse.</p>
     *
     * @see <a href="https://issuetracker.google.com/issues/244854449#comment3">Google Issue Tracker #244854449</a>
     */
    private boolean mIgnoreNextMenuInvalidation = false;

    /**
     * Clears {@link #mIgnoreNextMenuInvalidation} if no menu invalidation consumed it, so that a request made by
     * {@link #setIgnoreNextMenuInvalidation(boolean)} cannot swallow a later invalidation that has nothing to do with
     * the dialog.
     */
    private final Runnable mClearIgnoreMenuInvalidation = () -> mIgnoreNextMenuInvalidation = false;

    /**
     * {@code true} when the user is actively scrolling between tabs.
     */
    private boolean mIsScrollingTabs = false;

    /**
     * List of supported preference keys used to monitor UI and behavior changes within
     * {@link #registerPrefListener()}.
     *
     * <p>This ensures that only relevant keys are tracked to optimize performance and avoid
     * unnecessary activity recreation.</p>
     */
    private static final List<String> SUPPORTED_PREF_KEYS = List.of(
        // Interface
        KEY_TOOLBAR_TITLE, KEY_CENTRAL_FAB_SIZE, KEY_SIDE_FAB_SIZE, KEY_TAB_TITLE_VISIBILITY, KEY_TAB_INDICATOR, KEY_TAB_ANIMATION,
        KEY_KEEP_SCREEN_ON,
        // Permission
        KEY_ESSENTIAL_PERMISSIONS_GRANTED
    );

    /**
     * Listener registered to observe changes in relevant app settings.
     * Used to trigger activity recreation only when relevant values actually change.
     */
    private SharedPreferences.OnSharedPreferenceChangeListener mPrefListener;

    @Override
    protected void attachBaseContext(@NonNull Context newBase) {
        super.attachBaseContext(newBase);

        Configuration override = getConfigurationForAreaAboveCutout(newBase);
        if (override != null) {
            try {
                applyOverrideConfiguration(override);
            } catch (IllegalStateException e) {
                // The resources are already in use, keep the default layouts
                LogUtils.e("Unable to use the area above the display cutout", e);
            }
        }
    }

    /**
     * On the cover screen of some flip phones, the window covers the cameras at the bottom.
     * The part above the cameras is then wider than tall, but the window is portrait,
     * so the portrait layouts get squashed. In that case, choose the layouts like for a
     * landscape window that ends above the cameras.
     *
     * @return the configuration to apply, or {@code null} if the window does not need it.
     */
    @Nullable
    private static Configuration getConfigurationForAreaAboveCutout(@NonNull Context context) {
        if (!SdkUtils.isAtLeastAndroid11()) {
            return null;
        }

        WindowManager windowManager = context.getSystemService(WindowManager.class);
        if (windowManager == null) {
            return null;
        }

        WindowMetrics windowMetrics = windowManager.getCurrentWindowMetrics();
        Rect bounds = windowMetrics.getBounds();
        int usableHeight = bounds.height() - InsetsUtils.getBottomCutoutHeight(windowMetrics);

        boolean isPortraitWindow = bounds.height() > bounds.width();
        if (!isPortraitWindow || usableHeight <= 0 || usableHeight >= bounds.width()) {
            return null;
        }

        int densityDpi = context.getResources().getConfiguration().densityDpi;
        if (densityDpi <= 0) {
            return null;
        }

        int widthDp = bounds.width() * DisplayMetrics.DENSITY_DEFAULT / densityDpi;
        int usableHeightDp = usableHeight * DisplayMetrics.DENSITY_DEFAULT / densityDpi;

        Configuration override = new Configuration();
        override.orientation = Configuration.ORIENTATION_LANDSCAPE;
        override.screenHeightDp = usableHeightDp;
        override.smallestScreenWidthDp = Math.min(widthDp, usableHeightDp);
        return override;
    }

    @Override
    protected void onNewIntent(@NonNull Intent newIntent) {
        super.onNewIntent(newIntent);

        // Fragments may query the latest intent for information, so update the intent.
        setIntent(newIntent);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (isFirstLaunch()) {
            return;
        }

        restoreStateAfterDebugDeployment();

        Intent intent = getIntent();
        if (intent != null) {
            if (intent.getBooleanExtra(EXTRA_UPDATE_WIDGETS, false)) {
                WidgetUtils.updateAllWidgets();
                intent.removeExtra(EXTRA_UPDATE_WIDGETS);
            }

            if (intent.getBooleanExtra(EXTRA_UPDATE_ALARM_NOTIFICATIONS, false)) {
                NotificationUtils.updateAlarmNotifications(SettingsDAO.getGlobalIntentId(getPrefs()));
                intent.removeExtra(EXTRA_UPDATE_ALARM_NOTIFICATIONS);
            }
        }

        mBinding = DeskClockBinding.inflate(getLayoutInflater());

        mFontPath = SettingsDAO.getGeneralFont(getPrefs());
        final String digitalClockFont = SettingsDAO.getDigitalClockFont(getPrefs());
        final String timerDurationFont = SettingsDAO.getTimerDurationFont(getPrefs());
        final String alarmFont = SettingsDAO.getAlarmFont(getPrefs());
        final String stopwatchFont = SettingsDAO.getStopwatchFont(getPrefs());

        mIsToolBarDisplayed = SettingsDAO.isToolbarTitleDisplayed(getPrefs());

        setContentView(mBinding.getRoot());

        applyWindowInsets();

        if (savedInstanceState == null && intent != null && Intent.ACTION_MAIN.equals(intent.getAction())) {
            getUiDataModel().applyDefaultTabPreference();
        }

        configureViewPager();

        configureFabAndButtons();

        displayKeepAndroidOpenDialogIfUnread();

        registerPrefListener();

        // Asynchronously preload all fonts into ThemeUtils's memory cache.
        // This prevents UI freezing (jank) on the main thread at startup, and allows BaseActivity
        // and Fragments to instantly retrieve these fonts later without heavy disk I/O.
        AppExecutors.getBackgroundPool().execute(() -> {
            mGeneralTypeface = ThemeUtils.loadFont(mFontPath);
            ThemeUtils.boldTypeface(mFontPath);
            ThemeUtils.loadFont(digitalClockFont);
            ThemeUtils.loadFont(timerDurationFont);
            ThemeUtils.boldTypeface(alarmFont);
            ThemeUtils.loadFont(stopwatchFont);

            AppExecutors.getMainThread().post(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }

                configureToolbar();

                configureBottomNavigationView();

                applyBottomNavTooltips();
            });
        });
    }

    @Override
    protected void onStart() {
        super.onStart();

        getDataModel().addSilentSettingsListener(mSilentSettingChangeWatcher);
    }

    @Override
    protected void onResume() {
        super.onResume();

        // Remember the current tab
        UiDataModel.Tab oldTab = getUiDataModel().getSelectedTab();

        // Remove the listener to prevent the ViewPager from crashing when the tabs visibility has been changed
        getUiDataModel().removeTabListener(mTabChangeWatcher);

        final boolean tabsChanged = getUiDataModel().updateActiveTabs();

        // Clear the fragment cache and notify the ViewPager if the tabs visibility has been changed
        if (tabsChanged) {
            mFragmentTabPagerAdapter.clearCache();
            mFragmentTabPagerAdapter.notifyDataSetChanged();

            mBinding.deskClockPager.setPageTransformer(false, null);
            updatePageTransformer();
        }

        if (mShouldRecreate) {
            mShouldRecreate = false;
            recreate();
            return;
        }

        refreshTabsVisibility(oldTab, tabsChanged);

        showTabFromIntent();

        updateKeepScreenOn();

        if (SettingsDAO.isForegroundServiceEnabled(getPrefs())) {
            ContextCompat.startForegroundService(this, new Intent(this, KeepAliveService.class));
        }
    }

    @Override
    protected void onPause() {
        super.onPause();

        getUiDataModel().removeTabListener(mTabChangeWatcher);
    }

    @Override
    protected void onStop() {
        getDataModel().removeSilentSettingsListener(mSilentSettingChangeWatcher);

        super.onStop();
    }

    @Override
    protected void onDestroy() {
        unregisterPrefListener();

        if (mKeepAndroidOpenDialog != null && mKeepAndroidOpenDialog.isShowing()) {
            mKeepAndroidOpenDialog.dismiss();
            mKeepAndroidOpenDialog = null;
        }

        super.onDestroy();
    }

    @SuppressLint("AlwaysShowAction")
    @Override
    public boolean onCreateOptionsMenu(@NonNull Menu menu) {
        menu.add(0, R.id.menu_settings, 2, R.string.settings)
            .setIcon(R.drawable.ic_settings)
            .setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);

        if (PermissionUtils.areEssentialPermissionsNotGranted()) {
            final Drawable warningIcon = AppCompatResources.getDrawable(this, R.drawable.ic_error);
            if (warningIcon != null) {
                DrawableCompat.setTint(warningIcon, ContextCompat.getColor(this, R.color.colorAlert));
            }

            menu.add(0, R.id.menu_permission, 1, R.string.denied_permission_label)
                .setIcon(warningIcon)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
        }

        mBinding.toolbar.post(() -> ThemeUtils.applyToolbarTooltips(mBinding.toolbar, mGeneralTypeface, getDisplayMetrics()));

        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == R.id.menu_settings) {
            final Intent settingIntent = new Intent(this, SettingsActivity.class);
            ThemeUtils.startActivityWithFadeTransition(this, settingIntent, isFadeTransitionEnabled());
            return true;
        } else if (item.getItemId() == R.id.menu_permission) {
            final Intent permissionManagementIntent = new Intent(this, PermissionsManagementActivity.class);
            ThemeUtils.startActivityWithFadeTransition(this, permissionManagementIntent, isFadeTransitionEnabled());
            return true;
        }

        return super.onOptionsItemSelected(item);
    }

    @Override
    public void invalidateOptionsMenu() {
        if (mIgnoreNextMenuInvalidation) {
            mIgnoreNextMenuInvalidation = false;
            return;
        }
        super.invalidateOptionsMenu();
    }

    @Override
    public void invalidateMenu() {
        if (mIgnoreNextMenuInvalidation) {
            mIgnoreNextMenuInvalidation = false;
            return;
        }
        super.invalidateMenu();
    }

    /**
     * Listens for keyboard activity for the tab fragments to handle if necessary. A tab may want to
     * respond to key presses even if they are not currently focused.
     */
    @Override
    public boolean onKeyDown(int keyCode, @NonNull KeyEvent event) {
        return getSelectedDeskClockFragment().onKeyDown(keyCode, event) || super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, @NonNull KeyEvent event) {
        return getSelectedDeskClockFragment().onKeyUp(keyCode, event) || super.onKeyUp(keyCode, event);
    }

    @Override
    public void updateFab(@UpdateFabFlag int updateType) {
        final DeskClockFragment f = getSelectedDeskClockFragment();

        if (!f.isAdded() || f.getContext() == null) {
            return;
        }

        switch (updateType & FAB_ANIMATION_MASK) {
            case FAB_SHRINK_AND_EXPAND -> mUpdateFabOnlyAnimation.start();
            case FAB_IMMEDIATE -> f.onUpdateFab(mBinding.fab);
            case FAB_MORPH -> f.onMorphFab(mBinding.fab);
        }
        if ((updateType & FAB_REQUEST_FOCUS_MASK) == FAB_REQUEST_FOCUS) {
            mBinding.fab.requestFocus();
        }
        switch (updateType & BUTTONS_ANIMATION_MASK) {
            case BUTTONS_IMMEDIATE -> f.onUpdateFabButtons(mBinding.leftButton, mBinding.rightButton);
            case BUTTONS_SHRINK_AND_EXPAND -> mUpdateButtonsOnlyAnimation.start();
        }
        if ((updateType & BUTTONS_DISABLE_MASK) == BUTTONS_DISABLE) {
            mBinding.leftButton.setClickable(false);
            mBinding.rightButton.setClickable(false);
        }
        switch (updateType & FAB_AND_BUTTONS_SHRINK_EXPAND_MASK) {
            case FAB_AND_BUTTONS_SHRINK -> mHideAnimation.start();
            case FAB_AND_BUTTONS_EXPAND -> mShowAnimation.start();
        }
    }

    private void restoreStateAfterDebugDeployment() {
        if (!Utils.isDebugBuild()) {
            return;
        }

        AppExecutors.getDiskIO().execute(() -> {
            LogUtils.i("Debug deployment: fixAlarmInstances called.");
            AlarmStateManager.fixAlarmInstances(getPrefs());
        });

        AppExecutors.getMainThread().post(() -> {
            if (getDataModel().hasActiveTimer() || getDataModel().getStopwatch().isRunning()) {
                LogUtils.i("Debug deployment: Restoring timers and stopwatch.");
                getDataModel().updateAfterReboot();
            }
        });
    }

    /**
     * Check if this is the first time the application has been launched.
     */
    private boolean isFirstLaunch() {
        final boolean isFirstRun = getPrefs().getBoolean(KEY_IS_FIRST_LAUNCH, true);
        if (isFirstRun) {
            startActivity(new Intent(this, FirstLaunch.class));
            finish();
            return true;
        }
        return false;
    }

    /**
     * Display dialog related to Google's announcement about app development if unread.
     *
     * <p>Note: Clicking the "OK" button will no longer display this dialog box.</p>
     */
    private void displayKeepAndroidOpenDialogIfUnread() {
        if (!SettingsDAO.isKeepAndroidOpenDialogDisplayed(getPrefs())) {
            return;
        }

        mKeepAndroidOpenDialog = Utils.displayKeepAndroidOpenDialog(this, false, () ->
            SettingsDAO.setKeepAndroidOpenDialogDisplayed(getPrefs()));

        mKeepAndroidOpenDialog.show();
    }

    /**
     * Registers a SharedPreferences listener to monitor relevant app settings.
     *
     * <p>When a supported preference changes and its value is different from the cached one,
     * the activity is recreated to reflect the updated setting.</p>
     */
    private void registerPrefListener() {
        // Important: we use a cached map of preference values to avoid unnecessary activity recreation
        // when initializing the preference screen.
        // Without this check, any preference change (even with the same value) triggers recreate(),
        // which causes significant slowdown when opening the settings screen,
        // especially on low-end devices due to how Preferences are initialized.
        Map<String, Object> cachedValues = Utils.initCachedValues(SUPPORTED_PREF_KEYS, this::getPreferenceValue);

        mPrefListener = (sharedPreferences, key) -> {
            if (key == null || !cachedValues.containsKey(key)) {
                return;
            }

            Object oldValue = cachedValues.get(key);
            Object newValue = getPreferenceValue(key);

            boolean changed = (newValue == null && oldValue != null) || (newValue != null && !newValue.equals(oldValue));

            if (!changed) {
                return;
            }

            cachedValues.put(key, newValue);

            switch (key) {
                case KEY_TOOLBAR_TITLE, KEY_CENTRAL_FAB_SIZE, KEY_SIDE_FAB_SIZE, KEY_TAB_TITLE_VISIBILITY, KEY_TAB_INDICATOR,
                     KEY_TAB_ANIMATION, KEY_KEEP_SCREEN_ON, KEY_ESSENTIAL_PERMISSIONS_GRANTED -> mShouldRecreate = true;

            }
        };

        getPrefs().registerOnSharedPreferenceChangeListener(mPrefListener);
    }

    /**
     * Unregisters the internal listener to avoid memory leaks.
     */
    private void unregisterPrefListener() {
        if (mPrefListener != null) {
            getPrefs().unregisterOnSharedPreferenceChangeListener(mPrefListener);
        }
    }

    /**
     * Retrieves the value of the preference associated with the given key from SharedPreferences,
     * returning a suitable default value based on the key.
     *
     * @param key The preference key to retrieve.
     */
    @Nullable
    private Object getPreferenceValue(@NonNull String key) {
        return switch (key) {
            // Interface
            case KEY_TOOLBAR_TITLE -> SettingsDAO.isToolbarTitleDisplayed(getPrefs());
            case KEY_CENTRAL_FAB_SIZE -> SettingsDAO.getCentralFabSize(getPrefs());
            case KEY_SIDE_FAB_SIZE -> SettingsDAO.getSideFabSize(getPrefs());
            case KEY_TAB_TITLE_VISIBILITY -> SettingsDAO.getTabTitleVisibility(getPrefs());
            case KEY_TAB_INDICATOR -> SettingsDAO.isTabIndicatorDisplayed(getPrefs());
            case KEY_TAB_ANIMATION -> SettingsDAO.getTabAnimation(getPrefs());
            case KEY_KEEP_SCREEN_ON -> SettingsDAO.shouldScreenRemainOn(getPrefs());
            // Permission
            case KEY_ESSENTIAL_PERMISSIONS_GRANTED -> getPrefs().getBoolean(key, false);

            default -> null;
        };
    }

    private final NavigationBarView.OnItemSelectedListener mNavigationListener = item -> {
        UiDataModel.Tab tab = null;
        int itemId = item.getItemId();
        if (itemId == R.id.page_alarm) {
            tab = UiDataModel.Tab.ALARMS;
        } else if (itemId == R.id.page_clock) {
            tab = UiDataModel.Tab.CLOCKS;
        } else if (itemId == R.id.page_timer) {
            tab = UiDataModel.Tab.TIMERS;
        } else if (itemId == R.id.page_stopwatch) {
            tab = UiDataModel.Tab.STOPWATCH;
        }

        if (tab != null) {
            getUiDataModel().setSelectedTab(tab);
            return true;
        }

        return false;
    };

    /**
     * This method adjusts the space occupied by system elements (such as the status bar,
     * navigation bar or screen notch) and adjust the display of the application interface
     * accordingly.
     */
    private void applyWindowInsets() {
        InsetsUtils.doOnApplyWindowInsets(mBinding.deskClockRootView, (v, insets) -> {
            // Get the system bar and notch insets
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());

            v.setPadding(bars.left, bars.top, bars.right, 0);

            int cutoutHeight = InsetsUtils.getBottomCutoutHeight();
            int bottomInset = Math.max(bars.bottom, cutoutHeight);
            mBinding.deskClockBottomMenu.setPadding(0, 0, 0, bottomInset);

        });
    }

    public DeskClockBinding getDeskClockBinding() {
        return mBinding;
    }

    /**
     * Configures the Toolbar.
     */
    private void configureToolbar() {
        setSupportActionBar(mBinding.toolbar);

        if (mIsToolBarDisplayed) {
            ThemeUtils.applyTypeface(mBinding.toolbar, mGeneralTypeface);
        }
    }

    /**
     * Configures the buttons shared by the tabs.
     */
    private void configureFabAndButtons() {
        // Configure the button sizes
        mBinding.fab.setCustomSize((int) dpToPx(SettingsDAO.getCentralFabSize(getPrefs()), getDisplayMetrics()));
        mBinding.leftButton.setCustomSize((int) dpToPx(SettingsDAO.getSideFabSize(getPrefs()), getDisplayMetrics()));
        mBinding.rightButton.setCustomSize((int) dpToPx(SettingsDAO.getSideFabSize(getPrefs()), getDisplayMetrics()));

        // Configure the buttons shared by the tabs.
        mBinding.fab.setOnClickListener(view -> {
            final DeskClockFragment currentFragment = getSelectedDeskClockFragment();
            long elapsedRealtime = Utils.elapsedRealtime();
            final boolean isStopwatch = currentFragment instanceof StopwatchFragment;

            if (isStopwatch || (elapsedRealtime - mLastFabClickTime >= Utils.MIN_CLICK_INTERVAL)) {
                mLastFabClickTime = elapsedRealtime;
                currentFragment.onFabClick();
            } else {
                LogUtils.v("Rapid FAB click ignored for Alarm/Timer to prevent double actions.");
            }
        });

        final long duration = AnimatorUtils.SHORT_ANIMATION_DURATION;

        final ValueAnimator hideFabAnimation = getScaleAnimator(mBinding.fab, 1f, 0f);
        final ValueAnimator showFabAnimation = getScaleAnimator(mBinding.fab, 0f, 1f);

        final ValueAnimator leftHideAnimation = getScaleAnimator(mBinding.leftButton, 1f, 0f);
        final ValueAnimator rightHideAnimation = getScaleAnimator(mBinding.rightButton, 1f, 0f);
        final ValueAnimator leftShowAnimation = getScaleAnimator(mBinding.leftButton, 0f, 1f);
        final ValueAnimator rightShowAnimation = getScaleAnimator(mBinding.rightButton, 0f, 1f);

        hideFabAnimation.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationStart(@NonNull Animator animation) {
                mBinding.fab.setLayerType(View.LAYER_TYPE_HARDWARE, null);
            }

            @Override
            public void onAnimationEnd(@NonNull Animator animation) {
                mBinding.fab.setLayerType(View.LAYER_TYPE_NONE, null);

                DeskClockFragment fragment = getSelectedDeskClockFragment();
                if (fragment.isAdded() && fragment.getContext() != null) {
                    fragment.onUpdateFab(mBinding.fab);
                }
            }
        });

        showFabAnimation.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationStart(@NonNull Animator animation) {
                mBinding.fab.setLayerType(View.LAYER_TYPE_HARDWARE, null);
            }

            @Override
            public void onAnimationEnd(@NonNull Animator animation) {
                mBinding.fab.setLayerType(View.LAYER_TYPE_NONE, null);
            }
        });

        leftHideAnimation.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationStart(@NonNull Animator animation) {
                mBinding.leftButton.setLayerType(View.LAYER_TYPE_HARDWARE, null);
                mBinding.rightButton.setLayerType(View.LAYER_TYPE_HARDWARE, null);
            }

            @Override
            public void onAnimationEnd(@NonNull Animator animation) {
                mBinding.leftButton.setLayerType(View.LAYER_TYPE_NONE, null);
                mBinding.rightButton.setLayerType(View.LAYER_TYPE_NONE, null);

                DeskClockFragment fragment = getSelectedDeskClockFragment();
                if (fragment.isAdded() && fragment.getContext() != null) {
                    fragment.onUpdateFabButtons(mBinding.leftButton, mBinding.rightButton);
                }
            }
        });

        leftShowAnimation.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationStart(@NonNull Animator animation) {
                mBinding.leftButton.setLayerType(View.LAYER_TYPE_HARDWARE, null);
                mBinding.rightButton.setLayerType(View.LAYER_TYPE_HARDWARE, null);
            }

            @Override
            public void onAnimationEnd(@NonNull Animator animation) {
                mBinding.leftButton.setLayerType(View.LAYER_TYPE_NONE, null);
                mBinding.rightButton.setLayerType(View.LAYER_TYPE_NONE, null);
            }
        });

        // Build the reusable animations that hide and show the fab and left/right buttons.
        // These may be used independently or be chained together.
        mHideAnimation
            .setDuration(duration)
            .play(hideFabAnimation)
            .with(leftHideAnimation)
            .with(rightHideAnimation);

        mShowAnimation
            .setDuration(duration)
            .play(showFabAnimation)
            .with(leftShowAnimation)
            .with(rightShowAnimation);

        // Build the reusable animation that hides and shows only the fab.
        mUpdateFabOnlyAnimation
            .setDuration(duration)
            .play(showFabAnimation)
            .after(hideFabAnimation);

        // Build the reusable animation that hides and shows only the buttons.
        mUpdateButtonsOnlyAnimation
            .setDuration(duration)
            .play(leftShowAnimation)
            .with(rightShowAnimation)
            .after(leftHideAnimation)
            .after(rightHideAnimation);
    }

    /**
     * Configures the ViewPager.
     */
    private void configureViewPager() {
        // Customize the view pager.
        mFragmentTabPagerAdapter = new FragmentTabPagerAdapter(this, getUiDataModel());
        mBinding.deskClockPager.setAdapter(mFragmentTabPagerAdapter);

        // Set the number of pages to keep in the ViewPager base on the number of tabs displayed.
        int visibleTabsCount = getUiDataModel().getTabCount();
        int offscreenLimit = Math.max(1, visibleTabsCount - 1);
        if (mBinding.deskClockPager.getOffscreenPageLimit() != offscreenLimit) {
            mBinding.deskClockPager.setOffscreenPageLimit(offscreenLimit);
        }

        // Set Accessibility Delegate to null so view pager doesn't intercept movements and
        // prevent the fab from being selected.
        mBinding.deskClockPager.setAccessibilityDelegate(null);

        // Mirror changes made to the selected page of the view pager into UiDataModel.
        mBinding.deskClockPager.addOnPageChangeListener(new PageChangeWatcher());

        // Set the animation when switching tabs.
        updatePageTransformer();
    }

    /**
     * Update the animation when switching tabs.
     */
    private void updatePageTransformer() {
        mBinding.deskClockPager.post(() -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }

            String tabAnimation = SettingsDAO.getTabAnimation(getPrefs());
            ViewPager.PageTransformer transformer = switch (tabAnimation) {
                case TAB_ANIMATION_CUBE -> new CubePageTransformer();
                case TAB_ANIMATION_DEPTH -> new DepthPageTransformer();
                case TAB_ANIMATION_FLIP -> new FlipPageTransformer();
                case TAB_ANIMATION_GATE -> new GatePageTransformer();
                case TAB_ANIMATION_ZOOM_OUT -> new ZoomOutPageTransformer();
                default -> null;
            };

            mBinding.deskClockPager.setPageTransformer(true, transformer);
        });
    }

    /**
     * Configures the {@link BottomNavigationView}, such as the icon color, text color,
     * text visibility, font update, etc.
     */
    private void configureBottomNavigationView() {
        updateBottomNavigationVisibility();

        if (mBinding.deskClockBottomMenu.getVisibility() == View.GONE) {
            return;
        }

        final int primaryColor = MaterialColors.getColor(this, androidx.appcompat.R.attr.colorPrimary, Color.BLACK);
        final int surfaceColor = MaterialColors.getColor(this, com.google.android.material.R.attr.colorSurface, Color.BLACK);
        final int onBackgroundColor = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnBackground, Color.BLACK);
        final boolean isIndicatorDisplayed = SettingsDAO.isTabIndicatorDisplayed(getPrefs());

        String tabTitleVisibility = SettingsDAO.getTabTitleVisibility(getPrefs());
        final boolean shouldUpdateTypeface = !tabTitleVisibility.equals(TAB_TITLE_VISIBILITY_NEVER) && mFontPath != null;

        if (shouldUpdateTypeface) {
            updateBottomNavTypeface();
        }

        mBinding.deskClockBottomMenu.setOnItemSelectedListener(item -> {
            if (shouldUpdateTypeface) {
                mBinding.deskClockBottomMenu.post(this::updateBottomNavTypeface);
            }

            return mNavigationListener.onNavigationItemSelected(item);
        });

        mBinding.deskClockBottomMenu.setItemActiveIndicatorEnabled(isIndicatorDisplayed);

        if (isIndicatorDisplayed) {
            mBinding.deskClockBottomMenu.setItemRippleColor(
                AppCompatResources.getColorStateList(this, R.color.ripple_color_primary));
        } else {
            mBinding.deskClockBottomMenu.setItemRippleColor(ColorStateList.valueOf(Color.TRANSPARENT));
        }

        if (tabTitleVisibility.equals(DEFAULT_TAB_TITLE_VISIBILITY)) {
            mBinding.deskClockBottomMenu.setLabelVisibilityMode(NavigationBarView.LABEL_VISIBILITY_LABELED);
        } else if (tabTitleVisibility.equals(TAB_TITLE_VISIBILITY_NEVER)) {
            mBinding.deskClockBottomMenu.setLabelVisibilityMode(NavigationBarView.LABEL_VISIBILITY_UNLABELED);
        } else {
            mBinding.deskClockBottomMenu.setLabelVisibilityMode(NavigationBarView.LABEL_VISIBILITY_SELECTED);
        }

        mBinding.deskClockBottomMenu.setItemIconTintList(new ColorStateList(
            new int[][]{{android.R.attr.state_selected}, {}},
            new int[]{primaryColor, onBackgroundColor}));

        if (isNight() && SettingsDAO.getDarkMode(getPrefs()).equals(AMOLED_DARK_MODE)) {
            mBinding.deskClockBottomMenu.setBackgroundColor(Color.BLACK);
            mBinding.deskClockBottomMenu.setItemTextColor(new ColorStateList(
                new int[][]{{android.R.attr.state_selected}, {}},
                new int[]{primaryColor, Color.WHITE}));
        } else {
            final boolean isCardBackgroundDisplayed = SettingsDAO.isCardBackgroundDisplayed(getPrefs());

            if (isCardBackgroundDisplayed) {
                mBinding.deskClockBottomMenu.setBackgroundColor(surfaceColor);
            } else {
                mBinding.deskClockBottomMenu.setBackgroundColor(Color.TRANSPARENT);
            }

            mBinding.deskClockBottomMenu.setItemTextColor(new ColorStateList(
                new int[][]{{android.R.attr.state_selected}, {}},
                new int[]{primaryColor, onBackgroundColor}));
        }
    }

    /**
     * Displays the bottom navigation bar only if there is strictly more than one tab.
     */
    private void updateBottomNavigationVisibility() {
        boolean isBottomNavDisplayed = getUiDataModel().getTabCount() > 1;

        mBinding.deskClockBottomMenu.setVisibility(isBottomNavDisplayed ? View.VISIBLE : View.GONE);
    }

    /**
     * Updates the typeface of each item in the {@link BottomNavigationView}.
     *
     * <p>The selected item receives the bold typeface, while all other items
     * receive the regular typeface. TextView lookup is cached for performance.</p>
     */
    @SuppressLint("RestrictedApi")
    private void updateBottomNavTypeface() {
        if (mGeneralTypeface == null) {
            return;
        }

        BottomNavigationMenuView menuView = (BottomNavigationMenuView) mBinding.deskClockBottomMenu.getChildAt(0);

        for (int i = 0; i < menuView.getChildCount(); i++) {
            View itemView = menuView.getChildAt(i);

            ThemeUtils.applyTypeface(itemView, mGeneralTypeface);
        }
    }

    /**
     * Installs custom tooltips on all items of the {@link BottomNavigationView}.
     *
     * <p>The system tooltips are disabled and replaced with custom tooltips
     * displayed above each navigation icon when long‑pressed.</p>
     */
    @SuppressLint("RestrictedApi")
    private void applyBottomNavTooltips() {
        for (int i = 0; i < mBinding.deskClockBottomMenu.getChildCount(); i++) {
            View child = mBinding.deskClockBottomMenu.getChildAt(i);

            if (child instanceof BottomNavigationMenuView menuView) {
                for (int j = 0; j < menuView.getChildCount(); j++) {
                    View itemView = menuView.getChildAt(j);

                    // Disable the system tooltip
                    ViewCompat.setTooltipText(itemView, null);

                    // Install the custom tooltip
                    itemView.setOnLongClickListener(v -> {
                        MenuItem item = ((BottomNavigationItemView) v).getItemData();

                        CharSequence title;
                        if (item != null) {
                            title = item.getTitle();
                            if (title != null) {
                                CustomTooltip.showAbove(v, mGeneralTypeface, getDisplayMetrics(), title.toString(), false);
                            }
                        }

                        return true;
                    });
                }
            }
        }
    }

    /**
     * Displays the right tab if the application has been closed and then reopened from the notification.
     */
    private void showTabFromIntent() {
        final Intent intent = getIntent();
        if (intent != null) {
            if (intent.hasExtra(AlarmFragment.SCROLL_TO_ALARM_INTENT_EXTRA)) {
                getUiDataModel().setSelectedTab(UiDataModel.Tab.ALARMS);
            }

            final String action = intent.getAction();
            if (action != null) {
                int label = intent.getIntExtra(Events.EXTRA_EVENT_LABEL, R.string.label_intent);
                switch (action) {
                    case ACTION_SHOW_ALARMS_FROM_NEXT_ALARM_WIDGET -> {
                        // If the Alarm tab is hidden in the settings, re-enable it.
                        if (!getUiDataModel().isTabVisible(UiDataModel.Tab.ALARMS)) {
                            Set<String> visibleTabs = SettingsDAO.getVisibleTabs(getPrefs());
                            Set<String> newTabs = new HashSet<>(visibleTabs);

                            newTabs.add(VISIBLE_TAB_ALARM);

                            getPrefs().edit().putStringSet(KEY_VISIBLE_TABS, newTabs).apply();

                            if (getUiDataModel().updateActiveTabs()) {
                                mFragmentTabPagerAdapter.clearCache();
                                mFragmentTabPagerAdapter.notifyDataSetChanged();
                                mBinding.deskClockPager.setPageTransformer(false, null);
                                updatePageTransformer();
                                refreshTabsVisibility(getUiDataModel().getSelectedTab(), true);
                            }
                        }

                        // Open the app to the Alarm tab.
                        getUiDataModel().setSelectedTab(UiDataModel.Tab.ALARMS);

                        intent.setAction(null);
                    }

                    case TimerService.ACTION_SHOW_TIMER -> {
                        Events.sendTimerEvent(R.string.action_show, label);
                        if (getUiDataModel().isTabVisible(UiDataModel.Tab.TIMERS)) {
                            getUiDataModel().setSelectedTab(UiDataModel.Tab.TIMERS);
                        }
                        // Consume the action to prevent it from being reused
                        intent.setAction(null);
                    }

                    case StopwatchReceiver.ACTION_SHOW_STOPWATCH -> {
                        Events.sendStopwatchEvent(R.string.action_show, label);
                        if (getUiDataModel().isTabVisible(UiDataModel.Tab.STOPWATCH)) {
                            getUiDataModel().setSelectedTab(UiDataModel.Tab.STOPWATCH);
                        }
                        // Consume the action to prevent it from being reused
                        intent.setAction(null);
                    }
                }
            }
        }
    }

    /**
     * Refreshes the visibility of the tabs in the user interface based on current user preferences.
     *
     * <p>This method synchronizes the BottomNavigationView items and the ViewPager. If the currently active tab is hidden by the new
     * preferences, it automatically falls back to the first available tab.</p>
     */
    private void refreshTabsVisibility(@NonNull UiDataModel.Tab oldTab, boolean tabsChanged) {
        // Update the menu icons
        Menu menu = mBinding.deskClockBottomMenu.getMenu();
        boolean menuChanged = false;

        boolean showAlarm = getUiDataModel().isTabVisible(UiDataModel.Tab.ALARMS);
        boolean showClock = getUiDataModel().isTabVisible(UiDataModel.Tab.CLOCKS);
        boolean showTimer = getUiDataModel().isTabVisible(UiDataModel.Tab.TIMERS);
        boolean showStopwatch = getUiDataModel().isTabVisible(UiDataModel.Tab.STOPWATCH);

        if (menu.findItem(R.id.page_alarm).isVisible() != showAlarm) {
            menu.findItem(R.id.page_alarm).setVisible(showAlarm);
            menuChanged = true;
        }

        if (menu.findItem(R.id.page_clock).isVisible() != showClock) {
            menu.findItem(R.id.page_clock).setVisible(showClock);
            menuChanged = true;
        }

        if (menu.findItem(R.id.page_timer).isVisible() != showTimer) {
            menu.findItem(R.id.page_timer).setVisible(showTimer);
            menuChanged = true;
        }

        if (menu.findItem(R.id.page_stopwatch).isVisible() != showStopwatch) {
            menu.findItem(R.id.page_stopwatch).setVisible(showStopwatch);
            menuChanged = true;
        }

        final boolean finalMenuChanged = menuChanged;

        if (tabsChanged) {
            updateBottomNavigationVisibility();
        }

        // Indicate in the menu which tab is currently active to force the Material indicator to redraw
        // when the tabs visibility has been changed
        mBinding.deskClockBottomMenu.post(() -> {
            if (mBinding.deskClockBottomMenu.getVisibility() == View.GONE) {
                return;
            }

            UiDataModel.Tab currentTab = getUiDataModel().getSelectedTab();
            int currentItemId = switch (currentTab) {
                case ALARMS -> R.id.page_alarm;
                case CLOCKS -> R.id.page_clock;
                case TIMERS -> R.id.page_timer;
                case STOPWATCH -> R.id.page_stopwatch;
            };

            MenuItem activeItem = mBinding.deskClockBottomMenu.getMenu().findItem(currentItemId);
            if (activeItem != null) {
                if (finalMenuChanged) {
                    // Workaround to redraw the pill display on the current tab
                    activeItem.setChecked(false);
                    activeItem.setChecked(true);
                } else if (!activeItem.isChecked()) {
                    activeItem.setChecked(true);
                }
            }

            if (!SettingsDAO.getTabTitleVisibility(getPrefs()).equals(TAB_TITLE_VISIBILITY_NEVER) && mFontPath != null) {
                updateBottomNavTypeface();
            }

            applyBottomNavTooltips();
        });

        // Re-enable the listener
        getUiDataModel().addTabListener(mTabChangeWatcher);

        // Check to see if the tab has been modified after being hidden
        UiDataModel.Tab newTab = getUiDataModel().getSelectedTab();

        if (oldTab != newTab) {
            // The active tab has been hidden: select the first visible tab
            mTabChangeWatcher.selectedTabChanged(newTab);
        } else {
            // The active tab has not been hidden: update only the interface
            updateCurrentTab();

            if (!tabsChanged) {
                // If the ViewPager has not been destroyed, the fragment is properly attached. So, force the FAB to appear immediately,
                // for example, when the screen rotates.
                updateFab(FAB_AND_BUTTONS_IMMEDIATE);
            }
        }
    }

    /**
     * Configure the Bottom Navigation Menu to display UiDataModel's selected tab.
     */
    @SuppressLint("ResourceType")
    private void updateCurrentTab() {
        // Fetch the selected tab from the source of truth: UiDataModel.
        final UiDataModel.Tab selectedTab = getUiDataModel().getSelectedTab();
        // Update the selected tab in the mBottomNavigation if it does not agree with UiDataModel.
        if (mBinding.deskClockBottomMenu.getSelectedItemId() != selectedTab.getPageResId()) {
            mBinding.deskClockBottomMenu.setSelectedItemId(selectedTab.getPageResId());
        }

        // Update the selected fragment in the viewpager if it does not agree with UiDataModel.
        int targetIndex = -1;
        for (int i = 0; i < getUiDataModel().getTabCount(); i++) {
            if (getUiDataModel().getTabAt(i) == selectedTab) {
                targetIndex = i;
                break;
            }
        }

        if (targetIndex != -1 && mBinding.deskClockPager.getCurrentItem() != targetIndex) {
            // 'false' disables the scroll animation during recreation
            mBinding.deskClockPager.setCurrentItem(targetIndex, false);
        }

        if (mIsToolBarDisplayed) {
            mBinding.toolbar.setTitle(selectedTab.getLabelResId());
        } else {
            mBinding.toolbar.setTitle("");
        }
    }

    /**
     * Update screen state based on selected tab and user preferences.
     * <p>
     * If the active tab requires the screen to remain on (e.g. timer in progress, stopwatch active,
     * or user preference enabled), apply the {@code FLAG_KEEP_SCREEN_ON} flag.
     */
    public void updateKeepScreenOn() {
        boolean screenShouldStayOn = SettingsDAO.shouldScreenRemainOn(getPrefs());

        if (!screenShouldStayOn) {
            UiDataModel.Tab selectedTab = getUiDataModel().getSelectedTab();

            switch (selectedTab) {
                case TIMERS -> screenShouldStayOn = getDataModel().hasActiveTimer();
                case STOPWATCH -> screenShouldStayOn = getDataModel().getStopwatch().isRunning();
            }
        }

        if (screenShouldStayOn) {
            getWindow().addFlags(FLAG_KEEP_SCREEN_ON);
        } else {
            getWindow().clearFlags(FLAG_KEEP_SCREEN_ON);
        }
    }

    /**
     * Updates the runnable state when switching between tabs.
     * <p>
     * This method stops the runnable associated with the previously selected tab
     * and starts the runnable for the newly selected tab, if applicable.
     * It ensures that only the active tab's fragment continues its periodic updates.
     *
     * @param oldTab the previously selected tab
     * @param newTab the newly selected tab
     */
    private void updateTabRunnable(@Nullable UiDataModel.Tab oldTab, @Nullable UiDataModel.Tab newTab) {
        // Stop the runnable from the previous tab (if it exists and is still visible)
        if (oldTab != null) {
            int oldIndex = getUiDataModel().getTabIndex(oldTab);
            if (oldIndex != -1 && oldIndex < mFragmentTabPagerAdapter.getCount()) {
                DeskClockFragment oldFragment = mFragmentTabPagerAdapter.getDeskClockFragment(oldIndex);
                if (oldFragment instanceof RunnableFragment runnableOld) {
                    runnableOld.stopRunnable();
                }
            }
        }

        // Launch the new tab runnable
        if (newTab != null) {
            int newIndex = getUiDataModel().getTabIndex(newTab);
            if (newIndex != -1 && newIndex < mFragmentTabPagerAdapter.getCount()) {
                DeskClockFragment newFragment = mFragmentTabPagerAdapter.getDeskClockFragment(newIndex);
                if (newFragment instanceof RunnableFragment runnableNew) {
                    runnableNew.startRunnable();
                }
            }
        }
    }

    /**
     * @return the DeskClockFragment that is currently selected according to UiDataModel
     */
    @NonNull
    private DeskClockFragment getSelectedDeskClockFragment() {
        for (int i = 0; i < mFragmentTabPagerAdapter.getCount(); i++) {
            final DeskClockFragment fragment = mFragmentTabPagerAdapter.getDeskClockFragment(i);
            if (fragment.isTabSelected()) {
                return fragment;
            }
        }
        final UiDataModel.Tab selectedTab = getUiDataModel().getSelectedTab();
        throw new IllegalStateException("Unable to locate selected fragment (" + selectedTab + ")");
    }

    /**
     * Sets whether the next menu invalidation must be ignored.
     *
     * <p>Rebuilding the toolbar menu collapses the {@code SearchView} of the Alarm and Timer screens, which clears the text
     * typed by the user and its focus. Android requests such a rebuild when a dialog is dismissed, so callers
     * arm this flag just before that happens.</p>
     *
     * <p>The flag is single-use: the next call to {@link #invalidateMenu()} or {@link #invalidateOptionsMenu()} is swallowed,
     * whoever requested it, and the flag is then cleared. If no invalidation occurs within 500 ms, the flag is cleared
     * automatically so that it cannot swallow an unrelated, legitimate invalidation later (for example when the
     * selected tab changes). Calling this method again restarts the delay.</p>
     *
     * @param ignore {@code true} to ignore the next menu invalidation, {@code false} to cancel a pending request.
     * @see Utils#ignoreNextMenuInvalidation(android.app.Activity)
     */
    public void setIgnoreNextMenuInvalidation(boolean ignore) {
        mIgnoreNextMenuInvalidation = ignore;

        final View decorView = getWindow().getDecorView();
        decorView.removeCallbacks(mClearIgnoreMenuInvalidation);

        if (ignore) {
            // The automatic invalidation follows the dismissal within a few frames: do not let a flag
            // that was never consumed swallow a legitimate invalidation later.
            decorView.postDelayed(mClearIgnoreMenuInvalidation, 500);
        }
    }

    /**
     * Returns whether the tabs are currently being scrolled.
     *
     * @return {@code true} if the user is actively scrolling between tabs.
     */
    public boolean isScrollingTabs() {
        return mIsScrollingTabs;
    }

    @NonNull
    public MaterialToolbar getToolBar() {
        return mBinding.toolbar;
    }

    /**
     * @return a Snackbar that displays the message with the given id for 5 seconds
     */
    @NonNull
    private Snackbar createSnackbar(@StringRes int messageId) {
        return Snackbar.make(mBinding.contentView, messageId, 5000);
    }

    /**
     * Models the interesting state of display the FAB button may inhabit.
     */
    private enum FabState {SHOWING, HIDE_ARMED, HIDING}

    /**
     * As the view pager changes the selected page, update the model to record the new selected tab.
     */
    private final class PageChangeWatcher implements OnPageChangeListener {

        /**
         * The last reported page scroll state; used to detect exotic state changes.
         */
        private int mPriorState = SCROLL_STATE_IDLE;

        public void onPageScrolled(int position, float positionOffset, int positionOffsetPixels) {
            // Only hide the fab when a non-zero drag distance is detected. This prevents
            // over-scrolling from needlessly hiding the fab.
            if (mFabState == FabState.HIDE_ARMED && positionOffsetPixels > 5) {
                mFabState = FabState.HIDING;
                mHideAnimation.start();
            }
        }

        @Override
        public void onPageScrollStateChanged(int state) {
            // Instantly hide the Search button when scrolling tabs
            boolean isScrolling = (state != SCROLL_STATE_IDLE);

            if (mIsScrollingTabs != isScrolling) {
                mIsScrollingTabs = isScrolling;
                invalidateOptionsMenu();
            }

            if (mPriorState == SCROLL_STATE_IDLE && state == SCROLL_STATE_SETTLING) {
                // The user has tapped a tab button; play the hide and show animations linearly.
                mHideAnimation.removeListener(mAutoStartShowListener);
                mHideAnimation.addListener(mAutoStartShowListener);
                mHideAnimation.start();
                mFabState = FabState.HIDING;
            } else if (mPriorState == SCROLL_STATE_SETTLING && state == SCROLL_STATE_DRAGGING) {
                // The user has interrupted settling on a tab and the fab button must be re-hidden.
                if (mShowAnimation.isStarted()) {
                    mShowAnimation.cancel();
                }
                if (mHideAnimation.isStarted()) {
                    // Let the hide animation finish naturally; don't auto show when it ends.
                    mHideAnimation.removeListener(mAutoStartShowListener);
                } else {
                    // Start and immediately end the hide animation to jump to the hidden state.
                    mHideAnimation.start();
                    mHideAnimation.end();
                }
                mFabState = FabState.HIDING;

            } else if (state != SCROLL_STATE_DRAGGING && mFabState == FabState.HIDING) {
                // The user has lifted their finger; show the buttons now or after hide ends.
                if (mHideAnimation.isStarted()) {
                    // Finish the hide animation and then start the show animation.
                    mHideAnimation.removeListener(mAutoStartShowListener);
                    mHideAnimation.addListener(mAutoStartShowListener);
                } else {
                    updateFab(FAB_AND_BUTTONS_IMMEDIATE);
                    mShowAnimation.start();

                    // The animation to show the fab has begun; update the state to showing.
                    mFabState = FabState.SHOWING;
                }
            } else if (state == SCROLL_STATE_DRAGGING) {
                // The user has started a drag so arm the hide animation.
                mFabState = FabState.HIDE_ARMED;
            }

            // Update the last known state.
            mPriorState = state;
        }

        @Override
        public void onPageSelected(int position) {
            DeskClockFragment fragment = mFragmentTabPagerAdapter.getDeskClockFragment(position);

            fragment.selectTab();

            // Re-evaluate the Timer's back callback whenever the selected tab changes, whether we arrive on the
            // Timer tab or leave it. Otherwise, a callback left enabled while the timer setup view is displayed
            // would stay active on the other tabs and prevent the predictive back-to-home animation.
            // The fragment is only fetched if it already exists, to avoid instantiating it needlessly.
            TimerFragment timerFragment = mFragmentTabPagerAdapter.getExistingTimerFragment();
            if (timerFragment != null) {
                timerFragment.updateBackCallback();
            }

            if (fragment instanceof AlarmFragment alarmFragment) {
                alarmFragment.hideSideButtonsOnlyAnimated();
            }
        }
    }

    /**
     * If this listener is attached to {@link #mHideAnimation} when it ends, the corresponding
     * {@link #mShowAnimation} is automatically started.
     */
    private final class AutoStartShowListener extends AnimatorListenerAdapter {
        @Override
        public void onAnimationEnd(@NonNull Animator animation) {
            // Prepare the hide animation for its next use; by default do not auto-show after hide.
            mHideAnimation.removeListener(mAutoStartShowListener);

            // Update the buttons now that they are no longer visible.
            updateFab(FAB_AND_BUTTONS_IMMEDIATE);

            // Automatically start the growth animation now that shrinking is complete.
            mShowAnimation.start();

            // The animation to show the fab has begun; update the state to showing.
            mFabState = FabState.SHOWING;
        }
    }

    /**
     * Shows/hides a snackbar as silencing settings are enabled/disabled.
     */
    private final class SilentSettingChangeWatcher implements OnSilentSettingsListener {
        @Override
        public void onSilentSettingsChange(@Nullable SilentSetting after) {
            if (mShowSilentSettingSnackbarRunnable != null) {
                mBinding.contentView.removeCallbacks(mShowSilentSettingSnackbarRunnable);
                mShowSilentSettingSnackbarRunnable = null;
            }

            if (after == null) {
                SnackbarManager.dismiss();
            } else {
                mShowSilentSettingSnackbarRunnable = new ShowSilentSettingSnackbarRunnable(after);
                mBinding.contentView.postDelayed(mShowSilentSettingSnackbarRunnable, SECOND_IN_MILLIS);
            }
        }
    }

    /**
     * Displays a snackbar that indicates a system setting is currently silencing alarms.
     */
    private final class ShowSilentSettingSnackbarRunnable implements Runnable {

        private final SilentSetting mSilentSetting;

        private ShowSilentSettingSnackbarRunnable(@NonNull SilentSetting silentSetting) {
            mSilentSetting = silentSetting;
        }

        public void run() {
            // Create a snackbar with a message explaining the setting that is silencing alarms.
            final Snackbar snackbar = createSnackbar(mSilentSetting.getLabelResId());

            // Set the associated corrective action if one exists.
            if (mSilentSetting.isActionEnabled()) {
                final int actionResId = mSilentSetting.getActionResId();

                snackbar.setAction(actionResId, v -> {
                    boolean success = mSilentSetting.executeAction(v.getContext());

                    if (!success) {
                        SharedPreferences prefs = getPrefs();
                        final int style = ThemeUtils.getAccentStyle(DeskClock.this,
                            SettingsDAO.isAutoNightAccentColorEnabled(prefs),
                            SettingsDAO.getAccentColor(prefs),
                            SettingsDAO.getNightAccentColor(prefs));

                        CustomToast.show(DeskClock.this, style, mGeneralTypeface, R.string.app_message_error);
                    }
                });
            }

            SnackbarManager.show(snackbar, mGeneralTypeface);
        }
    }

    /**
     * As the model reports changes to the selected tab, update the user interface.
     */
    private final class TabChangeWatcher implements TabListener {

        private UiDataModel.Tab mPreviousTab = null;

        @Override
        public void selectedTabChanged(@NonNull UiDataModel.Tab newSelectedTab) {
            if (mPreviousTab == null) {
                mPreviousTab = getUiDataModel().getSelectedTab();
            }

            // Update the view pager and tab layout to agree with the model.
            updateCurrentTab();

            updateKeepScreenOn();

            updateTabRunnable(mPreviousTab, newSelectedTab);
            mPreviousTab = newSelectedTab;

            // Avoid sending events for the initial tab selection on launch and re-selecting a tab
            // after a configuration change.
            if (getDataModel().isApplicationInForeground()) {
                switch (newSelectedTab) {
                    case ALARMS -> Events.sendAlarmEvent(R.string.action_show, R.string.label_deskclock);
                    case CLOCKS -> Events.sendClockEvent(R.string.action_show, R.string.label_deskclock);
                    case TIMERS -> Events.sendTimerEvent(R.string.action_show, R.string.label_deskclock);
                    case STOPWATCH -> Events.sendStopwatchEvent(R.string.action_show, R.string.label_deskclock);
                }
            }

            // If the hide animation has already completed, the buttons must be updated now when the
            // new tab is known; otherwise they are updated at the end of the hide animation.
            if (!mHideAnimation.isStarted()) {
                updateFab(FAB_AND_BUTTONS_IMMEDIATE);
            }
        }
    }
}
