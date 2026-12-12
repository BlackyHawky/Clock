/*
 * Copyright (C) 2009 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.qwibbler.salarm;

import static android.text.format.DateUtils.SECOND_IN_MILLIS;
import static android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
import static androidx.viewpager.widget.ViewPager.SCROLL_STATE_DRAGGING;
import static androidx.viewpager.widget.ViewPager.SCROLL_STATE_IDLE;
import static androidx.viewpager.widget.ViewPager.SCROLL_STATE_SETTLING;
import static com.qwibbler.salarm.SalarmApplication.getDefaultSharedPreferences;
import static com.qwibbler.salarm.settings.PreferencesDefaultValues.AMOLED_DARK_MODE;
import static com.qwibbler.salarm.settings.PreferencesDefaultValues.TAB_ANIMATION_CUBE;
import static com.qwibbler.salarm.settings.PreferencesDefaultValues.TAB_ANIMATION_DEPTH;
import static com.qwibbler.salarm.settings.PreferencesDefaultValues.TAB_ANIMATION_FLIP;
import static com.qwibbler.salarm.settings.PreferencesDefaultValues.TAB_ANIMATION_GATE;
import static com.qwibbler.salarm.settings.PreferencesDefaultValues.TAB_ANIMATION_ZOOM_OUT;
import static com.qwibbler.salarm.settings.PreferencesDefaultValues.TAB_TITLE_VISIBILITY_NEVER;
import static com.qwibbler.salarm.settings.PreferencesKeys.*;
import static com.qwibbler.salarm.utils.AnimatorUtils.getScaleAnimator;
import static com.qwibbler.salarm.utils.NotificationUtils.EXTRA_UPDATE_ALARM_NOTIFICATIONS;
import static com.qwibbler.salarm.utils.WidgetUtils.EXTRA_UPDATE_WIDGETS;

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
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.location.Address;
import android.location.Geocoder;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.Toast;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.graphics.drawable.DrawableCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.viewpager.widget.ViewPager;
import androidx.viewpager.widget.ViewPager.OnPageChangeListener;

import com.google.android.material.color.MaterialColors;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.tabs.TabLayout;
import com.qwibbler.salarm.alarms.AlarmFragment;
import com.qwibbler.salarm.base.AppExecutors;
import com.qwibbler.salarm.base.BaseActivity;

import com.qwibbler.salarm.base.RunnableFragment;
import com.qwibbler.salarm.base.SalarmFragment;
import com.qwibbler.salarm.data.DataModel;
import com.qwibbler.salarm.data.DataModel.SilentSetting;
import com.qwibbler.salarm.data.OnSilentSettingsListener;
import com.qwibbler.salarm.data.SettingsDAO;
import com.qwibbler.salarm.databinding.SalarmActivityBinding;
import com.qwibbler.salarm.events.Events;
import com.qwibbler.salarm.salah.SalahUtils;
import com.qwibbler.salarm.salah.Masjid;
import com.qwibbler.salarm.salah.MasjidEvent;
import com.qwibbler.salarm.salah.MasjidQrCodec;
import com.qwibbler.salarm.salah.SalahAlarmSyncManager;
import com.qwibbler.salarm.salah.SalahDatabase;
import com.qwibbler.salarm.salah.SalahLocationManager;
import com.qwibbler.salarm.settings.PreferencesDefaultValues;
import com.qwibbler.salarm.uidata.UiDataModel;
import com.qwibbler.salarm.utils.LogUtils;
import com.qwibbler.salarm.uicomponents.CustomDialog;
import com.qwibbler.salarm.settings.PermissionsManagementActivity;
import com.qwibbler.salarm.settings.SettingsActivity;
import com.qwibbler.salarm.setup.FirstLaunch;
import com.qwibbler.salarm.stopwatch.StopwatchFragment;
import com.qwibbler.salarm.stopwatch.StopwatchService;
import com.qwibbler.salarm.timer.TimerService;
import com.qwibbler.salarm.uicomponents.CustomTooltip;
import com.qwibbler.salarm.uicomponents.FabContainer;
import com.qwibbler.salarm.uicomponents.FragmentTabPagerAdapter;
import com.qwibbler.salarm.uicomponents.pagetransformers.CubePageTransformer;
import com.qwibbler.salarm.uicomponents.pagetransformers.DepthPageTransformer;
import com.qwibbler.salarm.uicomponents.pagetransformers.FlipPageTransformer;
import com.qwibbler.salarm.uicomponents.pagetransformers.GatePageTransformer;
import com.qwibbler.salarm.uicomponents.pagetransformers.ZoomOutPageTransformer;
import com.qwibbler.salarm.uicomponents.toast.SnackbarManager;
import com.qwibbler.salarm.uidata.TabListener;
import com.qwibbler.salarm.uidata.UiDataModel;
import com.qwibbler.salarm.utils.InsetsUtils;
import com.qwibbler.salarm.utils.LogUtils;
import com.qwibbler.salarm.utils.NotificationUtils;
import com.qwibbler.salarm.utils.PermissionUtils;
import com.qwibbler.salarm.utils.ThemeUtils;
import com.qwibbler.salarm.utils.Utils;
import com.qwibbler.salarm.utils.WidgetUtils;

import java.util.List;
import java.util.Map;

/**
 * The main activity of the application which displays 4 different tabs contains alarms, world
 * clocks, timers and stopwatch.
 */
public class SalarmActivity extends BaseActivity implements FabContainer {

    private static final long MIN_CLICK_INTERVAL = 500;
    /**
     * List of supported preference keys used to monitor UI and behavior changes within
     * {@link #registerPrefListener()}.
     *
     * <p>This ensures that only relevant keys are tracked to optimize performance and avoid
     * unnecessary activity recreation.</p>
     */
    private static final List<String> SUPPORTED_PREF_KEYS = List.of(
        // Interface
        KEY_TOOLBAR_TITLE, KEY_TAB_TITLE_VISIBILITY, KEY_TAB_INDICATOR, KEY_TAB_TO_DISPLAY, KEY_TAB_ANIMATION, KEY_VIBRATIONS,
        KEY_KEEP_SCREEN_ON, KEY_VISIBLE_TABS,
        // Permission
        KEY_ESSENTIAL_PERMISSIONS_GRANTED
    );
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
    private SalarmActivityBinding mBinding;
    private SharedPreferences mPrefs;
    private Typeface mRegularTypeface;
    private String mFontPath;
    private boolean mIsToolBarDisplayed;
    private long mLastFabClickTime = 0;
    private AlertDialog mKeepAndroidOpenDialog = null;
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
     * Listener registered to observe changes in relevant app settings.
     * Used to trigger activity recreation only when relevant values actually change.
     */
    private SharedPreferences.OnSharedPreferenceChangeListener mPrefListener;

    @Override
    public void onNewIntent(@NonNull Intent newIntent) {
        super.onNewIntent(newIntent);
        LogUtils.i("onNewIntent: received newIntent=%s, data=%s", newIntent, newIntent.getData());
        mLastProcessedIntentUri = null;

        // Fragments may query the latest intent for information, so update the intent.
        setIntent(newIntent);
        handleQrIntent(newIntent);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        Intent intent = getIntent();
        if (intent != null) {
            if (intent.getBooleanExtra(EXTRA_UPDATE_WIDGETS, false)) {
                WidgetUtils.updateAllWidgets(this);
                intent.removeExtra(EXTRA_UPDATE_WIDGETS);
            }

            if (intent.getBooleanExtra(EXTRA_UPDATE_ALARM_NOTIFICATIONS, false)) {
                NotificationUtils.updateAlarmNotifications(this);
                intent.removeExtra(EXTRA_UPDATE_ALARM_NOTIFICATIONS);
            }
        }

        mBinding = SalarmActivityBinding.inflate(getLayoutInflater());

        mPrefs = getDefaultSharedPreferences(this);

        if (isFirstLaunch()) {
            return;
        }

        mFontPath = SettingsDAO.getGeneralFont(mPrefs);
        mIsToolBarDisplayed = SettingsDAO.isToolbarTitleDisplayed(mPrefs);

        // To manually manage insets
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);

        ThemeUtils.allowDisplayCutout(getWindow());

        setContentView(mBinding.getRoot());

        applyWindowInsets();

        configureViewPager();

        configureFabAndButtons();

        configureBottomNavigationView();

        displayKeepAndroidOpenDialogIfUnread();

        registerPrefListener();

        AppExecutors.getDiskIO().execute(() -> {
            mRegularTypeface = ThemeUtils.loadFont(mFontPath);
            ThemeUtils.boldTypeface(mFontPath);
            ThemeUtils.loadFont(SettingsDAO.getDigitalClockFont(mPrefs));
            ThemeUtils.loadFont(SettingsDAO.getTimerDurationFont(mPrefs));
            ThemeUtils.boldTypeface(SettingsDAO.getAlarmFont(mPrefs));
            ThemeUtils.loadFont(SettingsDAO.getStopwatchFont(mPrefs));

            AppExecutors.getMainThread().post(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }

                configureToolbar();

                String tabTitleVisibility = SettingsDAO.getTabTitleVisibility(mPrefs);
                if (!tabTitleVisibility.equals(TAB_TITLE_VISIBILITY_NEVER) && mFontPath != null) {
                    updateBottomNavTypeface();
                }

                applyBottomNavTooltips();
            });
        });

        if (intent != null) {
            handleQrIntent(intent);
        }
    }

    private String mLastProcessedIntentUri = null;

    private void handleQrIntent(Intent intent) {
        LogUtils.i("handleQrIntent: ENTERED. intent=%s, data=%s, action=%s", intent, intent != null ? intent.getData() : null, intent != null ? intent.getAction() : null);
        if (intent == null || intent.getData() == null) {
            LogUtils.i("handleQrIntent: intent or data is null");
            return;
        }
        String uriStr = intent.getData().toString();
        LogUtils.i("handleQrIntent: Incoming URI = %s", uriStr);
        if (!uriStr.contains("salarm.meafar.com/mc")) {
            LogUtils.i("handleQrIntent: URI does not contain salarm.meafar.com/mc");
            return;
        }
        if (uriStr.equals(mLastProcessedIntentUri)) {
            LogUtils.i("handleQrIntent: URI equals mLastProcessedIntentUri (%s). Skipping duplicate processing.", mLastProcessedIntentUri);
            return;
        }
        mLastProcessedIntentUri = uriStr;
        intent.setAction(null);
        intent.setData(null);

        SharedPreferences prefs = mPrefs != null ? mPrefs : getDefaultSharedPreferences(this);
        Set<String> visibleTabs = SettingsDAO.getVisibleTabs(prefs);
        LogUtils.i("handleQrIntent: visibleTabs from prefs=%s", visibleTabs);
        if (!visibleTabs.contains(PreferencesDefaultValues.VISIBLE_TAB_MASJID)) {
            LogUtils.i("handleQrIntent: Masjid tab not visible, enabling and refreshing UI directly");
            Set<String> newTabs = new HashSet<>(visibleTabs);
            newTabs.add(PreferencesDefaultValues.VISIBLE_TAB_MASJID);
            prefs.edit().putStringSet(KEY_VISIBLE_TABS, newTabs).apply();
            LogUtils.i("handleQrIntent: VISIBLE_TAB_MASJID persisted successfully");
            UiDataModel.getUiDataModel().updateActiveTabs();
            if (mFragmentTabPagerAdapter != null) {
                mFragmentTabPagerAdapter.clearCache();
                mFragmentTabPagerAdapter.notifyDataSetChanged();
            }
            configureBottomNavigationView();
        }

        LogUtils.i("handleQrIntent: selecting Masjid tab");
        UiDataModel.getUiDataModel().setSelectedTab(UiDataModel.Tab.MASJID);

        Context appContext = getApplicationContext();
        AppExecutors.getDiskIO().execute(() -> {
            LogUtils.i("handleQrIntent: MasjidQrCodec.decode() STARTING for uriStr=%s", uriStr);
            try {
                String extractedN = null;
                try {
                    Uri uri = Uri.parse(uriStr);
                    extractedN = uri.getQueryParameter("n");
                } catch (Throwable t) {
                    LogUtils.e("handleQrIntent: failed to extract 'n' parameter", t);
                }
                LogUtils.i("handleQrIntent: Extracted 'n' parameter = %s", extractedN);

                MasjidQrCodec.ParsedMasjidResult result = MasjidQrCodec.decode(appContext, uriStr);
                LogUtils.i("handleQrIntent: MasjidQrCodec.decode() COMPLETED successfully. result=%s", result);

                if (result == null || result.masjid == null) {
                    LogUtils.e("handleQrIntent: Decoding failed - returned null result or null masjid. result=%s", result);
                    AppExecutors.getMainThread().post(() ->
                        Toast.makeText(appContext, R.string.masjid_import_qr_invalid_toast, Toast.LENGTH_SHORT).show()
                    );
                    return;
                }

                MasjidQrCodec.fillMissingLocationDetails(appContext, result.masjid);

                LogUtils.i("handleQrIntent: Masjid object is NOT null. Name=%s, City=%s, Country=%s, CalcMethod=%s, Lat=%f, Lon=%f, EventsCount=%d",
                    result.masjid.name, result.masjid.cityName, result.masjid.countryName, result.masjid.calcMethod,
                    result.masjid.latitude, result.masjid.longitude, result.events != null ? result.events.size() : 0);

                String confirmMessage = MasjidQrCodec.getConfirmMessage(result);

                AppExecutors.getMainThread().post(() -> {
                    LogUtils.i("handleQrIntent: Main-thread callback EXECUTED");
                    boolean finishing = isFinishing();
                    boolean destroyed = isDestroyed();
                    LogUtils.i("handleQrIntent: Activity state - isFinishing=%s, isDestroyed=%s", finishing, destroyed);
                    if (finishing || destroyed) {
                        LogUtils.i("handleQrIntent: Activity is finishing or destroyed, aborting dialog display");
                        return;
                    }

                    LogUtils.i("handleQrIntent: Reached CustomDialog.create()");
                    try {
                        AlertDialog dialog = CustomDialog.create(
                            SalarmActivity.this,
                            null,
                            null,
                            getString(R.string.masjid_import_qr_title),
                            confirmMessage,
                            null,
                            null,
                            CustomDialog.SoftInputMode.NONE,
                            new CustomDialog.DialogButton(getString(android.R.string.cancel), (d, w) -> d.dismiss()),
                            new CustomDialog.DialogButton("Add Masjid", (d, w) -> executeIntentImport(result))
                        );
                        LogUtils.i("handleQrIntent: CustomDialog.create() returned dialog=%s. Calling dialog.show()...", dialog);
                        dialog.show();
                        LogUtils.i("handleQrIntent: Dialog show() called successfully. Dialog is now VISIBLE.");
                    } catch (Throwable dt) {
                        LogUtils.e("handleQrIntent: Exception while creating or showing CustomDialog", dt);
                    }
                });
            } catch (Throwable t) {
                LogUtils.e("handleQrIntent: EXCEPTION caught during Masjid decode/import flow", t);
                AppExecutors.getMainThread().post(() ->
                    Toast.makeText(appContext, R.string.masjid_import_qr_invalid_toast, Toast.LENGTH_SHORT).show()
                );
            }
        });
    }

    private void executeIntentImport(MasjidQrCodec.ParsedMasjidResult result) {
        Context appContext = getApplicationContext();
        AppExecutors.getDiskIO().execute(() -> {
            try {
                LogUtils.i("executeIntentImport: starting database insert for masjid name=%s", result.masjid.name);
                SalahDatabase db = SalahDatabase.getDatabase(appContext);
                List<Masjid> existingMasjids = db.masjidDao().getAll();
                boolean exists = false;
                for (Masjid m : existingMasjids) {
                    if (m.name != null && result.masjid.name != null && m.name.equalsIgnoreCase(result.masjid.name.trim())) {
                        exists = true;
                        break;
                    }
                }

                if (exists) {
                    LogUtils.i("executeIntentImport: Masjid already exists: %s", result.masjid.name);
                    AppExecutors.getMainThread().post(() ->
                        Toast.makeText(appContext, "Masjid already exists", Toast.LENGTH_SHORT).show()
                    );
                    return;
                }

                result.masjid.fillMissingValuesWithDefaults(appContext);
                MasjidQrCodec.fillMissingLocationDetails(appContext, result.masjid);
                long newMasjidId = db.masjidDao().insert(result.masjid);
                LogUtils.i("executeIntentImport: Masjid inserted successfully with ID=%d", newMasjidId);

                if (result.events != null) {
                    for (MasjidEvent event : result.events) {
                        event.masjidId = newMasjidId;
                        long eventId = db.masjidEventDao().insert(event);
                        LogUtils.i("executeIntentImport: MasjidEvent inserted with ID=%d for type=%s", eventId, event.salahType);
                    }
                }

                SalahAlarmSyncManager.syncSelectedRulesToAlarms(appContext);
                LogUtils.i("executeIntentImport: Salah alarms synchronized successfully");

                AppExecutors.getMainThread().post(() -> {
                    Toast.makeText(appContext, "Masjid added successfully.", Toast.LENGTH_SHORT).show();
                    Bundle resultBundle = new Bundle();
                    resultBundle.putLong("selected_masjid_id", newMasjidId);
                    try {
                        getSupportFragmentManager().setFragmentResult("masjid_updated", resultBundle);
                        getSupportFragmentManager().setFragmentResult("masjid_imported", resultBundle);
                    } catch (Exception e) {
                        LogUtils.e("Failed to set fragment result", e);
                    }
                    UiDataModel.getUiDataModel().setSelectedTab(UiDataModel.Tab.MASJID);
                });
            } catch (Throwable t) {
                LogUtils.e("Failed to import masjid from QR intent", t);
                AppExecutors.getMainThread().post(() ->
                    Toast.makeText(appContext, R.string.masjid_import_qr_invalid_toast, Toast.LENGTH_SHORT).show()
                );
            }
        });
    }

    @Override
    protected void onStart() {
        super.onStart();

        DataModel.getDataModel().addSilentSettingsListener(mSilentSettingChangeWatcher);
        WidgetUtils.updateAllWidgets(this);
    }

    @Override
    protected void onResume() {
        super.onResume();

        // Remember the current tab
        UiDataModel.Tab oldTab = UiDataModel.getUiDataModel().getSelectedTab();

        // Remove the listener to prevent the ViewPager from crashing when the tabs visibility has been changed
        UiDataModel.getUiDataModel().removeTabListener(mTabChangeWatcher);

        final boolean tabsChanged = UiDataModel.getUiDataModel().updateActiveTabs();

        // Clear the fragment cache and notify the ViewPager if the tabs visibility has been changed
        if (tabsChanged) {
            mFragmentTabPagerAdapter.clearCache();
            mFragmentTabPagerAdapter.notifyDataSetChanged();

            mBinding.salarmActivityPager.setPageTransformer(false, null);
            updatePageTransformer();
        }

        if (mShouldRecreate) {
            mShouldRecreate = false;
            recreate();
            return;
        }

        refreshTabsVisibility(oldTab, tabsChanged);

        showTabFromNotifications();

        updateKeepScreenOn();



        if (SalahLocationManager.getLocationMode(this) == SalahLocationManager.LocationMode.GPS) {
            SalahLocationManager.requestGpsUpdate(this);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();

        UiDataModel.getUiDataModel().removeTabListener(mTabChangeWatcher);
    }

    @Override
    protected void onStop() {
        DataModel.getDataModel().removeSilentSettingsListener(mSilentSettingChangeWatcher);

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
        menu.add(0, Menu.NONE, 1, R.string.settings).setIcon(R.drawable.ic_settings).setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);

        if (PermissionUtils.areEssentialPermissionsNotGranted(this)) {
            final Drawable warningIcon = AppCompatResources.getDrawable(this, R.drawable.ic_error);
            if (warningIcon != null) {
                DrawableCompat.setTint(warningIcon, ContextCompat.getColor(this, R.color.colorAlert));
            }
            menu.add(0, Menu.FIRST, 0, R.string.denied_permission_label).setIcon(warningIcon).setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
        }

        mBinding.toolbar.post(() -> ThemeUtils.applyToolbarTooltips(mBinding.toolbar));

        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == 0) {
            final Intent settingIntent = new Intent(this, SettingsActivity.class);
            startActivity(settingIntent);
            return true;
        } else if (item.getItemId() == 1) {
            final Intent permissionManagementIntent = new Intent(this, PermissionsManagementActivity.class);
            startActivity(permissionManagementIntent);
            return true;
        }

        return super.onOptionsItemSelected(item);
    }

    /**
     * Listens for keyboard activity for the tab fragments to handle if necessary. A tab may want to
     * respond to key presses even if they are not currently focused.
     */
    @Override
    public boolean onKeyDown(int keyCode, @NonNull KeyEvent event) {
        return getSelectedSalarmFragment().onKeyDown(keyCode, event) || super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, @NonNull KeyEvent event) {
        return getSelectedSalarmFragment().onKeyUp(keyCode, event) || super.onKeyUp(keyCode, event);
    }

    @Override
    public void updateFab(@UpdateFabFlag int updateType) {
        final SalarmFragment f = getSelectedSalarmFragment();

        if (!f.isAdded() || f.getContext() == null) {
            return;
        }

        mBinding.fab.setOnClickListener(view -> f.onFabClick());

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

    /**
     * Check if this is the first time the application has been launched.
     */
    private boolean isFirstLaunch() {
        final boolean isFirstRun = mPrefs.getBoolean(KEY_IS_FIRST_LAUNCH, true);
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
        if (!mPrefs.getBoolean(KEY_DISPLAY_KEEP_ANDROID_OPEN_DIALOG, true)) {
            return;
        }

        mKeepAndroidOpenDialog = Utils.displayKeepAndroidOpenDialog(this, mPrefs, false);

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
                case KEY_TOOLBAR_TITLE, KEY_TAB_TITLE_VISIBILITY, KEY_TAB_INDICATOR, KEY_TAB_TO_DISPLAY, KEY_TAB_ANIMATION, KEY_VIBRATIONS,
                     KEY_KEEP_SCREEN_ON, KEY_VISIBLE_TABS, KEY_ESSENTIAL_PERMISSIONS_GRANTED -> mShouldRecreate = true;

            }
        };

        mPrefs.registerOnSharedPreferenceChangeListener(mPrefListener);
    }

    /**
     * Unregisters the internal listener to avoid memory leaks.
     */
    private void unregisterPrefListener() {
        if (mPrefListener != null) {
            mPrefs.unregisterOnSharedPreferenceChangeListener(mPrefListener);
        }
    }

    /**
     * Retrieves the value of the preference associated with the given key from SharedPreferences,
     * returning a suitable default value based on the key.
     *
     * @param key The preference key to retrieve.
     */
    private Object getPreferenceValue(String key) {
        return switch (key) {
            // Interface
            case KEY_TOOLBAR_TITLE -> SettingsDAO.isToolbarTitleDisplayed(mPrefs);
            case KEY_TAB_TITLE_VISIBILITY -> SettingsDAO.getTabTitleVisibility(mPrefs);
            case KEY_TAB_INDICATOR -> SettingsDAO.isTabIndicatorDisplayed(mPrefs);
            case KEY_TAB_TO_DISPLAY -> SettingsDAO.getTabToDisplay(mPrefs);
            case KEY_TAB_ANIMATION -> SettingsDAO.getTabAnimation(mPrefs);
            case KEY_VIBRATIONS -> SettingsDAO.isVibrationsEnabled(mPrefs);
            case KEY_KEEP_SCREEN_ON -> SettingsDAO.shouldScreenRemainOn(mPrefs);
            // Permission
            case KEY_ESSENTIAL_PERMISSIONS_GRANTED -> mPrefs.getBoolean(key, false);

            default -> null;
        };
    }


    /**
     * This method adjusts the space occupied by system elements (such as the status bar,
     * navigation bar or screen notch) and adjust the display of the application interface
     * accordingly.
     */
    private void applyWindowInsets() {
        InsetsUtils.doOnApplyWindowInsets(mBinding.salarmActivityRootView, (v, insets) -> {
            // Get the system bar and notch insets
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());

            v.setPadding(bars.left, bars.top, bars.right, 0);

            mBinding.salarmActivityBottomMenu.setPadding(0, 0, 0, bars.bottom);
        });
    }

    public SalarmActivityBinding getSalarmActivityBinding() {
        return mBinding;
    }

    /**
     * Configures the Toolbar.
     */
    private void configureToolbar() {
        setSupportActionBar(mBinding.toolbar);

        if (mIsToolBarDisplayed) {
            ThemeUtils.applyTypeface(mBinding.toolbar, mRegularTypeface);
        }
    }

    /**
     * Configures the buttons shared by the tabs.
     */
    private void configureFabAndButtons() {
        // Configure the buttons shared by the tabs.
        mBinding.fab.setOnClickListener(view -> {
            final SalarmFragment currentFragment = getSelectedSalarmFragment();
            long currentTime = SystemClock.elapsedRealtime();
            final boolean isStopwatch = currentFragment instanceof StopwatchFragment;

            if (isStopwatch || (currentTime - mLastFabClickTime >= MIN_CLICK_INTERVAL)) {
                mLastFabClickTime = currentTime;
                currentFragment.onFabClick();
            } else {
                LogUtils.v("Rapid FAB click ignored for Alarm/Timer to prevent double actions.");
            }
        });

        mBinding.leftButton.setOnLongClickListener(v -> {
            CustomTooltip.showAbove(v, mBinding.leftButton.getContentDescription().toString(), true);
            return true;
        });

        mBinding.rightButton.setOnLongClickListener(v -> {
            CustomTooltip.showAbove(v, mBinding.rightButton.getContentDescription().toString(), true);
            return true;
        });

        final long duration = getResources().getInteger(android.R.integer.config_shortAnimTime);

        final ValueAnimator hideFabAnimation = getScaleAnimator(mBinding.fab, 1f, 0f);
        final ValueAnimator showFabAnimation = getScaleAnimator(mBinding.fab, 0f, 1f);

        final ValueAnimator leftHideAnimation = getScaleAnimator(mBinding.leftButton, 1f, 0f);
        final ValueAnimator rightHideAnimation = getScaleAnimator(mBinding.rightButton, 1f, 0f);
        final ValueAnimator leftShowAnimation = getScaleAnimator(mBinding.leftButton, 0f, 1f);
        final ValueAnimator rightShowAnimation = getScaleAnimator(mBinding.rightButton, 0f, 1f);

        hideFabAnimation.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationStart(Animator animation) {
                mBinding.fab.setLayerType(View.LAYER_TYPE_HARDWARE, null);
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                mBinding.fab.setLayerType(View.LAYER_TYPE_NONE, null);

                getSelectedSalarmFragment().onUpdateFab(mBinding.fab);
            }
        });

        leftHideAnimation.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationStart(Animator animation) {
                mBinding.leftButton.setLayerType(View.LAYER_TYPE_HARDWARE, null);
                mBinding.rightButton.setLayerType(View.LAYER_TYPE_HARDWARE, null);
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                mBinding.leftButton.setLayerType(View.LAYER_TYPE_NONE, null);
                mBinding.rightButton.setLayerType(View.LAYER_TYPE_NONE, null);

                getSelectedSalarmFragment().onUpdateFabButtons(mBinding.leftButton, mBinding.rightButton);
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
        mFragmentTabPagerAdapter = new FragmentTabPagerAdapter(this);
        mBinding.salarmActivityPager.setAdapter(mFragmentTabPagerAdapter);

        // Set the number of pages to keep in the ViewPager base on the number of tabs displayed.
        int visibleTabsCount = UiDataModel.getUiDataModel().getTabCount();
        int offscreenLimit = Math.max(1, visibleTabsCount - 1);
        if (mBinding.salarmActivityPager.getOffscreenPageLimit() != offscreenLimit) {
            mBinding.salarmActivityPager.setOffscreenPageLimit(offscreenLimit);
        }

        // Set Accessibility Delegate to null so view pager doesn't intercept movements and
        // prevent the fab from being selected.
        mBinding.salarmActivityPager.setAccessibilityDelegate(null);

        // Mirror changes made to the selected page of the view pager into UiDataModel.
        mBinding.salarmActivityPager.addOnPageChangeListener(new PageChangeWatcher());

        // Set the animation when switching tabs.
        updatePageTransformer();
    }

    /**
     * Update the animation when switching tabs.
     */
    private void updatePageTransformer() {
        mBinding.salarmActivityPager.post(() -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }

            String tabAnimation = SettingsDAO.getTabAnimation(mPrefs);
            ViewPager.PageTransformer transformer = switch (tabAnimation) {
                case TAB_ANIMATION_CUBE -> new CubePageTransformer();
                case TAB_ANIMATION_DEPTH -> new DepthPageTransformer();
                case TAB_ANIMATION_FLIP -> new FlipPageTransformer();
                case TAB_ANIMATION_GATE -> new GatePageTransformer();
                case TAB_ANIMATION_ZOOM_OUT -> new ZoomOutPageTransformer();
                default -> null;
            };

            mBinding.salarmActivityPager.setPageTransformer(true, transformer);
        });
    }

    /**
     * Configures the {@link TabLayout}, such as the icon color, text color,
     * text visibility, font update, etc.
     */
    private void configureBottomNavigationView() {
        mBinding.salarmActivityBottomMenu.removeAllTabs();

        int totalTabs = UiDataModel.getUiDataModel().getTabCount();
        LinearLayout.LayoutParams scrollParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        );
        mBinding.salarmActivityBottomScrollView.setLayoutParams(scrollParams);
        mBinding.salarmActivityBottomScrollView.setFillViewport(true);

        boolean isLandscape = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        mBinding.salarmActivityBottomMenu.setTabGravity(TabLayout.GRAVITY_FILL);
        if (totalTabs <= 4 || isLandscape) {
            mBinding.salarmActivityBottomMenu.setTabMode(TabLayout.MODE_FIXED);
        } else {
            mBinding.salarmActivityBottomMenu.setTabMode(TabLayout.MODE_AUTO);
        }

        for (int i = 0; i < totalTabs; i++) {
            UiDataModel.Tab uiTabItem = UiDataModel.getUiDataModel().getTabAt(i);
            TabLayout.Tab tlTab = mBinding.salarmActivityBottomMenu.newTab();
            tlTab.setText(uiTabItem.getLabelResId());
            tlTab.setIcon(getTabIcon(uiTabItem));
            tlTab.setTag(uiTabItem);
            tlTab.setId(uiTabItem.getPageResId());
            mBinding.salarmActivityBottomMenu.addTab(tlTab);
        }

        final int primaryColor = MaterialColors.getColor(this, androidx.appcompat.R.attr.colorPrimary, Color.BLACK);
        final int surfaceColor = MaterialColors.getColor(this, com.google.android.material.R.attr.colorSurface, Color.BLACK);
        final int onBackgroundColor = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnBackground, Color.BLACK);

        mBinding.salarmActivityBottomMenu.setTabTextColors(onBackgroundColor, primaryColor);
        mBinding.salarmActivityBottomMenu.setTabIconTint(new ColorStateList(
            new int[][]{{android.R.attr.state_selected}, {android.R.attr.state_pressed}, {}},
            new int[]{primaryColor, primaryColor, onBackgroundColor}));
        mBinding.salarmActivityBottomMenu.setSelectedTabIndicatorColor(primaryColor);

        final int backgroundColor;
        if (ThemeUtils.isNight(getResources()) && SettingsDAO.getDarkMode(mPrefs).equals(AMOLED_DARK_MODE)) {
            backgroundColor = Color.BLACK;
            mBinding.salarmActivityBottomMenu.setTabTextColors(Color.WHITE, primaryColor);
        } else {
            final boolean isCardBackgroundDisplayed = SettingsDAO.isCardBackgroundDisplayed(mPrefs);

            if (isCardBackgroundDisplayed) {
                backgroundColor = surfaceColor;
            } else {
                backgroundColor = Color.TRANSPARENT;
            }
        }
        mBinding.salarmActivityBottomMenu.setBackgroundColor(backgroundColor);
        mBinding.salarmActivityBottomScrollView.setBackgroundColor(backgroundColor);

        mBinding.salarmActivityBottomMenu.clearOnTabSelectedListeners();
        mBinding.salarmActivityBottomMenu.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab tab) {
                if (tab.getTag() instanceof UiDataModel.Tab uiTab) {
                    if (UiDataModel.getUiDataModel().getSelectedTab() != uiTab) {
                        UiDataModel.getUiDataModel().setSelectedTab(uiTab);
                    }
                }
            }

            @Override
            public void onTabUnselected(TabLayout.Tab tab) {}

            @Override
            public void onTabReselected(TabLayout.Tab tab) {}
        });

        String tabTitleVisibility = SettingsDAO.getTabTitleVisibility(mPrefs);
        final boolean shouldUpdateTypeface = !tabTitleVisibility.equals(TAB_TITLE_VISIBILITY_NEVER) && mFontPath != null;

        if (shouldUpdateTypeface) {
            updateBottomNavTypeface();
        }

        mBinding.salarmActivityBottomMenu.post(() -> {
            if (isFinishing() || isDestroyed() || mBinding == null) {
                return;
            }

            applyBottomNavTooltips();
        });
    }

    private int getTabIcon(UiDataModel.Tab tab) {
        return switch (tab) {
            case ALARMS -> R.drawable.ic_tab_alarm;
            case CLOCKS -> R.drawable.ic_tab_clock;
            case TIMERS -> R.drawable.ic_tab_timer;
            case STOPWATCH -> R.drawable.ic_tab_stopwatch;
            case SALAH -> R.drawable.ic_tab_salah;
            case QIBLA -> R.drawable.ic_tab_qibla;
            case MASJID -> R.drawable.ic_masjid_timings;
        };
    }

    private void updateBottomNavTypeface() {
        if (mRegularTypeface == null) {
            return;
        }

        for (int i = 0; i < mBinding.salarmActivityBottomMenu.getTabCount(); i++) {
            TabLayout.Tab tab = mBinding.salarmActivityBottomMenu.getTabAt(i);
            if (tab != null) {
                ThemeUtils.applyTypeface(tab.view, mRegularTypeface);
            }
        }
    }

    private void applyBottomNavTooltips() {
        if (mBinding == null) {
            return;
        }

        for (int i = 0; i < mBinding.salarmActivityBottomMenu.getTabCount(); i++) {
            TabLayout.Tab tab = mBinding.salarmActivityBottomMenu.getTabAt(i);
            if (tab != null) {
                View itemView = tab.view;

                // Disable the system tooltip
                ViewCompat.setTooltipText(itemView, null);

                // Install the custom tooltip
                itemView.setOnLongClickListener(v -> {
                    CharSequence title = tab.getText();
                    if (title != null) {
                        CustomTooltip.showAbove(v, title.toString(), false);
                    }
                    return true;
                });
            }
        }
    }

    /**
     * Displays the right tab if the application has been closed and then reopened from the notification.
     */
    private void showTabFromNotifications() {
        final Intent intent = getIntent();
        if (intent != null) {
            final String action = intent.getAction();
            if (action != null) {
                int label = intent.getIntExtra(Events.EXTRA_EVENT_LABEL, R.string.label_intent);
                switch (action) {
                    case TimerService.ACTION_SHOW_TIMER -> {
                        Events.sendTimerEvent(R.string.action_show, label);
                        if (UiDataModel.getUiDataModel().isTabVisible(UiDataModel.Tab.TIMERS)) {
                            UiDataModel.getUiDataModel().setSelectedTab(UiDataModel.Tab.TIMERS);
                        }
                        // Consume the action to prevent it from being reused
                        intent.setAction(null);
                    }
                    case StopwatchService.ACTION_SHOW_STOPWATCH -> {
                        Events.sendStopwatchEvent(R.string.action_show, label);
                        if (UiDataModel.getUiDataModel().isTabVisible(UiDataModel.Tab.STOPWATCH)) {
                            UiDataModel.getUiDataModel().setSelectedTab(UiDataModel.Tab.STOPWATCH);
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
    private void refreshTabsVisibility(UiDataModel.Tab oldTab, boolean tabsChanged) {
        if (tabsChanged) {
            configureBottomNavigationView();
        }

        updateCurrentTab();

        if (!SettingsDAO.getTabTitleVisibility(mPrefs).equals(TAB_TITLE_VISIBILITY_NEVER) && mFontPath != null) {
            updateBottomNavTypeface();
        }

        applyBottomNavTooltips();

        // Re-enable the listener
        UiDataModel.getUiDataModel().addTabListener(mTabChangeWatcher);

        // Check to see if the tab has been modified after being hidden
        UiDataModel.Tab newTab = UiDataModel.getUiDataModel().getSelectedTab();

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
    @SuppressLint({"ResourceType", "RestrictedApi"})
    private void updateCurrentTab() {
        // Fetch the selected tab from the source of truth: UiDataModel.
        final UiDataModel.Tab selectedTab = UiDataModel.getUiDataModel().getSelectedTab();
        // Update the selected tab in the mBottomNavigation if it does not agree with UiDataModel.
        for (int i = 0; i < mBinding.salarmActivityBottomMenu.getTabCount(); i++) {
            TabLayout.Tab tab = mBinding.salarmActivityBottomMenu.getTabAt(i);
            if (tab != null && tab.getTag() == selectedTab) {
                if (!tab.isSelected()) {
                    tab.select();
                }
                break;
            }
        }

        // Update the selected fragment in the viewpager if it does not agree with UiDataModel.
        int targetIndex = -1;
        for (int i = 0; i < UiDataModel.getUiDataModel().getTabCount(); i++) {
            if (UiDataModel.getUiDataModel().getTabAt(i) == selectedTab) {
                targetIndex = i;
                break;
            }
        }

        if (targetIndex != -1 && mBinding.salarmActivityPager.getCurrentItem() != targetIndex) {
            // 'false' disables the scroll animation during recreation
            mBinding.salarmActivityPager.setCurrentItem(targetIndex, false);
        }

        if (targetIndex != -1) {
            final int finalTargetIndex = targetIndex;
            mBinding.salarmActivityBottomMenu.post(() -> {
                if (mBinding == null) {
                    return;
                }
                TabLayout.Tab tab = mBinding.salarmActivityBottomMenu.getTabAt(finalTargetIndex);
                if (tab != null) {
                    View itemView = tab.view;
                    int scrollX = itemView.getLeft() - (mBinding.salarmActivityBottomScrollView.getWidth() - itemView.getWidth()) / 2;
                    mBinding.salarmActivityBottomScrollView.smoothScrollTo(Math.max(0, scrollX), 0);
                }
            });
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
        boolean screenShouldStayOn = SettingsDAO.shouldScreenRemainOn(mPrefs);

        if (!screenShouldStayOn) {
            UiDataModel.Tab selectedTab = UiDataModel.getUiDataModel().getSelectedTab();

            switch (selectedTab) {
                case TIMERS -> screenShouldStayOn = DataModel.getDataModel().hasActiveTimer();
                case STOPWATCH -> screenShouldStayOn = DataModel.getDataModel().getStopwatch().isRunning();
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
    private void updateTabRunnable(UiDataModel.Tab oldTab, UiDataModel.Tab newTab) {
        // Stop the runnable from the previous tab (if it exists and is still visible)
        if (oldTab != null) {
            int oldIndex = UiDataModel.getUiDataModel().getTabIndex(oldTab);
            if (oldIndex != -1 && oldIndex < mFragmentTabPagerAdapter.getCount()) {
                SalarmFragment oldFragment = mFragmentTabPagerAdapter.getSalarmFragment(oldIndex);
                if (oldFragment instanceof RunnableFragment runnableOld) {
                    runnableOld.stopRunnable();
                }
            }
        }

        // Launch the new tab runnable
        if (newTab != null) {
            int newIndex = UiDataModel.getUiDataModel().getTabIndex(newTab);
            if (newIndex != -1 && newIndex < mFragmentTabPagerAdapter.getCount()) {
                SalarmFragment newFragment = mFragmentTabPagerAdapter.getSalarmFragment(newIndex);
                if (newFragment instanceof RunnableFragment runnableNew) {
                    runnableNew.startRunnable();
                }
            }
        }
    }

    /**
     * @return the SalarmFragment that is currently selected according to UiDataModel
     */
    private SalarmFragment getSelectedSalarmFragment() {
        for (int i = 0; i < mFragmentTabPagerAdapter.getCount(); i++) {
            final SalarmFragment fragment = mFragmentTabPagerAdapter.getSalarmFragment(i);
            if (fragment.isTabSelected()) {
                return fragment;
            }
        }
        final UiDataModel.Tab selectedTab = UiDataModel.getUiDataModel().getSelectedTab();
        throw new IllegalStateException("Unable to locate selected fragment (" + selectedTab + ")");
    }

    /**
     * @return a Snackbar that displays the message with the given id for 5 seconds
     */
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

        @SuppressLint("RestrictedApi")
        @Override
        public void onPageSelected(int position) {
            SalarmFragment fragment = mFragmentTabPagerAdapter.getSalarmFragment(position);
            fragment.selectTab();

            if (fragment instanceof AlarmFragment alarmFragment) {
                alarmFragment.hideSideButtonsOnlyAnimated();
            }

            if (mBinding != null) {
                final int finalPosition = position;
                mBinding.salarmActivityBottomMenu.post(() -> {
                    if (mBinding == null) {
                        return;
                    }
                    TabLayout.Tab tab = mBinding.salarmActivityBottomMenu.getTabAt(finalPosition);
                    if (tab != null) {
                        View itemView = tab.view;
                        int scrollX = itemView.getLeft() - (mBinding.salarmActivityBottomScrollView.getWidth() - itemView.getWidth()) / 2;
                        mBinding.salarmActivityBottomScrollView.smoothScrollTo(Math.max(0, scrollX), 0);
                    }
                });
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
        public void onSilentSettingsChange(SilentSetting after) {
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

        private ShowSilentSettingSnackbarRunnable(SilentSetting silentSetting) {
            mSilentSetting = silentSetting;
        }

        public void run() {
            // Create a snackbar with a message explaining the setting that is silencing alarms.
            final Snackbar snackbar = createSnackbar(mSilentSetting.getLabelResId());

            // Set the associated corrective action if one exists.
            if (mSilentSetting.isActionEnabled()) {
                final int actionResId = mSilentSetting.getActionResId();
                snackbar.setAction(actionResId, v -> mSilentSetting.executeAction(v.getContext()));
            }

            SnackbarManager.show(snackbar);
        }
    }

    /**
     * As the model reports changes to the selected tab, update the user interface.
     */
    private final class TabChangeWatcher implements TabListener {

        private UiDataModel.Tab mPreviousTab = null;

        @Override
        public void selectedTabChanged(UiDataModel.Tab newSelectedTab) {
            if (mPreviousTab == null) {
                mPreviousTab = UiDataModel.getUiDataModel().getSelectedTab();
            }

            // Update the view pager and tab layout to agree with the model.
            updateCurrentTab();

            updateKeepScreenOn();

            updateTabRunnable(mPreviousTab, newSelectedTab);
            mPreviousTab = newSelectedTab;

            // Avoid sending events for the initial tab selection on launch and re-selecting a tab
            // after a configuration change.
            if (DataModel.getDataModel().isApplicationInForeground()) {
                switch (newSelectedTab) {
                    case ALARMS -> Events.sendAlarmEvent(R.string.action_show, R.string.label_salarm);
                    case CLOCKS -> Events.sendClockEvent(R.string.action_show, R.string.label_salarm);
                    case TIMERS -> Events.sendTimerEvent(R.string.action_show, R.string.label_salarm);
                    case STOPWATCH -> Events.sendStopwatchEvent(R.string.action_show, R.string.label_salarm);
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
