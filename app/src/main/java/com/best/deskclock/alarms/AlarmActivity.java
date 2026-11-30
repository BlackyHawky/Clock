/*
 * Copyright (C) 2014 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.best.deskclock.alarms;

import static android.view.View.GONE;
import static android.view.View.INVISIBLE;
import static android.view.View.VISIBLE;
import static androidx.core.util.TypedValueCompat.dpToPx;
import static com.best.deskclock.settings.PreferencesDefaultValues.ALARM_SNOOZE_DURATION_DISABLED;
import static com.best.deskclock.settings.PreferencesDefaultValues.AMOLED_DARK_MODE;
import static com.best.deskclock.settings.PreferencesDefaultValues.DEFAULT_BLUR_INTENSITY;
import static com.best.deskclock.settings.PreferencesDefaultValues.DEFAULT_MATH_HARDNESS_LEVEL;
import static com.best.deskclock.settings.PreferencesDefaultValues.VISIBLE_BACKGROUND_IMAGE;
import static com.best.deskclock.settings.PreferencesDefaultValues.VISIBLE_MATH_HARDNESS_LEVEL;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.annotation.SuppressLint;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.ServiceConnection;
import android.content.pm.ActivityInfo;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.media.AudioManager;
import android.media.session.MediaSession;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Display;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.animation.AccelerateDecelerateInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.graphics.ColorUtils;
import androidx.core.graphics.Insets;
import androidx.core.graphics.drawable.DrawableCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.widget.TextViewCompat;

import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.base.BaseActivity;
import com.best.deskclock.controller.AlarmMathMissionController;
import com.best.deskclock.data.DataModel;
import com.best.deskclock.data.DataModel.HeadphonesButtonBehavior;
import com.best.deskclock.data.DataModel.PowerButtonBehavior;
import com.best.deskclock.data.DataModel.VolumeButtonBehavior;
import com.best.deskclock.data.SettingsDAO;
import com.best.deskclock.databinding.AlarmActivityBinding;
import com.best.deskclock.events.Events;
import com.best.deskclock.provider.Alarm;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.uicomponents.AnalogClock;
import com.best.deskclock.uicomponents.PillView;
import com.best.deskclock.uidata.UiConfig;
import com.best.deskclock.utils.AlarmUtils;
import com.best.deskclock.utils.AnimatorUtils;
import com.best.deskclock.utils.ClockUtils;
import com.best.deskclock.utils.InsetsUtils;
import com.best.deskclock.utils.LogUtils;
import com.best.deskclock.utils.RingtoneUtils;
import com.best.deskclock.utils.SdkUtils;
import com.best.deskclock.utils.ThemeUtils;
import com.google.android.material.button.MaterialButton;

import java.io.File;
import java.util.HashSet;
import java.util.Random;
import java.util.Set;

public class AlarmActivity extends BaseActivity implements View.OnClickListener, View.OnTouchListener, SensorEventListener {

    private static final LogUtils.Logger LOGGER = new LogUtils.Logger("AlarmActivity");

    private static final long POWER_BUTTON_ACTIVATION_DELAY = 1500;
    private static final float TEXT_FADE_START_THRESHOLD = 0.5f;
    private static final int TRANSLATION_DURATION_START_DELAY = 1000;
    private static final int TRANSLATION_DURATION_DELAY = 1000;
    private static final int TRANSLATION_DURATION_MILLIS = 1000;
    private static final int ALPHA_DURATION_MILLIS = 400;
    private static final int ALERT_REVEAL_DURATION_MILLIS = 500;
    private static final int ALERT_DISMISS_DELAY_MILLIS = 2500;

    public static final int MISSION_ACTION_SNOOZE = 1;
    public static final int MISSION_ACTION_DISMISS = 2;

    /**
     * Keys ("instanceId@displayId") of alarm instances that have a started AlarmActivity on a display.
     * Only used on the main thread. The full-screen notification and the cover screen launch can both
     * start this activity for the same alarm. We only drop a copy when the same display already shows
     * one, so the guard never hides an alarm screen the user might be looking at.
     */
    private static final Set<String> sShownKeys = new HashSet<>();

    /**
     * Ids of alarm instances already snoozed or dismissed by a copy of this activity, so another copy
     * doesn't do it again. Main thread only. AlarmService removes the id when the instance rings again.
     */
    private static final Set<Long> sHandledInstanceIds = new HashSet<>();

    private static int sLiveActivityCount = 0;

    private final ServiceConnection mConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            LOGGER.i("Finished binding to AlarmService");
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            LOGGER.i("Disconnected from AlarmService");
        }
    };

    private AlarmActivityBinding mBinding;

    private String mAlarmFontPath;
    private Typeface mAlarmTypeface;
    private Typeface mAlarmBoldTypeface;
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private Alarm mAlarm;
    private AlarmInstance mAlarmInstance;
    private boolean mAlarmHandled;
    // Key this activity added to sShownKeys, null if none.
    private String mShownKey;
    private VolumeButtonBehavior mVolumeBehavior;
    private PowerButtonBehavior mPowerBehavior;
    private HeadphonesButtonBehavior mHeadphonesButtonBehavior;
    private MediaSession mMediaSession;
    private SensorManager mSensorManager;
    private Sensor mProximitySensor;
    private long mActivityStartTime;
    private float mAlarmTitleFontSize;
    private int mAlarmTitleColor;
    private int mAlarmButtonColor;
    private int mDismissTitleColor;
    private int mSnoozeTitleColor;
    private boolean mIsTextShadowDisplayed;
    private int mShadowColor;
    private int mShadowOffset;
    private float mShadowRadius;
    private boolean mIsSwipeActionEnabled;
    private boolean mReceiverRegistered = false;
    private boolean mPowerBtnReceiverRegistered = false;
    private boolean mServiceBound;
    private boolean mShouldLockAlarmButtons;
    private boolean mIsSnoozeSelectorDisplayed;
    private String[] mSnoozeSelectorEntries;
    private int[] mSnoozeSelectorValues;
    private int mSnoozeSelectorIndex = 0;
    private int mSnoozeMinusButtonColor;
    private int mSnoozePlusButtonColor;
    private int mSnoozeMinusSymbolColor;
    private int mSnoozePlusSymbolColor;
    private int mDefaultSnoozeMinutes;

    private Animator mTranslationAnimator;
    private int mInitialPointerIndex = MotionEvent.INVALID_POINTER_ID;
    private float mInitialTouchX = 0;

    private final Random mMissionRandom = new Random();
    private AlarmMathMissionController mMathMissionController;
    private String mMathHardnessLevel;
    private boolean mIsPerAlarmMathHardnessLevelDisabled;

    private final BroadcastReceiver mReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(@NonNull Context context, @NonNull Intent intent) {
            final String action = intent.getAction();
            LOGGER.v("Received broadcast: %s", action);

            if (!mAlarmHandled) {
                if (action != null) {
                    switch (action) {
                        case AlarmService.ALARM_SNOOZE_ACTION -> requestAlarmAction(MISSION_ACTION_SNOOZE);
                        case AlarmService.ALARM_DISMISS_ACTION -> requestAlarmAction(MISSION_ACTION_DISMISS);
                        case AlarmService.ALARM_MUTE_ACTION -> mute();
                        case AlarmService.ALARM_DONE_INTERNAL_ACTION -> finish();
                        default -> LOGGER.i("Unknown broadcast: %s", action);
                    }
                }
            } else {
                LOGGER.v("Ignored broadcast: %s", action);
            }
        }
    };

    private final BroadcastReceiver mPowerBtnReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(@NonNull Context context, @NonNull Intent intent) {
            final String action = intent.getAction();
            LOGGER.v("Received broadcast: %s", action);

            if (Intent.ACTION_SCREEN_OFF.equals(action)) {
                // Ignore immediate screen-off events to prevent the proximity sensor from instantly dismissing
                // the alarm if the device wakes up in a pocket or face down.
                if (SystemClock.elapsedRealtime() - mActivityStartTime < POWER_BUTTON_ACTIVATION_DELAY) {
                    LOGGER.v("Ignored ACTION_SCREEN_OFF due to grace period.");
                    return;
                }

                // Power keys dismiss the alarm.
                if (!mAlarmHandled && !isFinishing()) {
                    if (mPowerBehavior == PowerButtonBehavior.SNOOZE) {
                        requestAlarmAction(MISSION_ACTION_SNOOZE);
                    } else if (mPowerBehavior == PowerButtonBehavior.DISMISS) {
                        requestAlarmAction(MISSION_ACTION_DISMISS);
                    } else if (mPowerBehavior == PowerButtonBehavior.MUTE) {
                        mute();
                    }
                }
            }
        }
    };

    @SuppressLint("ClickableViewAccessibility")
    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        sLiveActivityCount++;

        final long instanceId = getIntentInstanceId();
        final int displayId = getCurrentDisplayId();
        if (instanceId != -1 && isAlreadyClaimedByAnotherCopy(instanceId, displayId)
            && AlarmNotifications.ACTION_FULLSCREEN_ACTIVITY.equals(getIntent().getAction())) {
            LOGGER.i("Instance %d is already shown on displayId=%d, closing duplicate on displayId=%d",
                instanceId, displayId, displayId);
            finish();
            return;
        }

        LOGGER.i("Showing instance %d on displayId=%d", instanceId, displayId);

        mActivityStartTime = SystemClock.elapsedRealtime();

        mBinding = AlarmActivityBinding.inflate(getLayoutInflater());

        final String darkMode = SettingsDAO.getDarkMode(getPrefs());
        final boolean isAmoledMode = isNight() && darkMode.equals(AMOLED_DARK_MODE);
        int alarmBackgroundColor = isAmoledMode
            ? SettingsDAO.getAlarmBackgroundAmoledColor(getPrefs())
            : SettingsDAO.getAlarmBackgroundColor(getPrefs(), this);
        mAlarmFontPath = SettingsDAO.getAlarmFont(getPrefs());
        mIsSwipeActionEnabled = SettingsDAO.isSwipeActionEnabled(getPrefs());
        mIsSnoozeSelectorDisplayed = SettingsDAO.isSnoozeSelectorDisplayed(getPrefs());
        mAlarmTitleFontSize = SettingsDAO.getAlarmTitleFontSize(getPrefs());
        mAlarmTitleColor = SettingsDAO.getAlarmTitleColor(getPrefs());
        mAlarmButtonColor = SettingsDAO.getAlarmButtonColor(getPrefs(), this);
        mDismissTitleColor = SettingsDAO.getDismissTitleColor(getPrefs());
        mSnoozeTitleColor = SettingsDAO.getSnoozeTitleColor(getPrefs());
        mSnoozeMinusButtonColor = SettingsDAO.getSnoozeMinusButtonColor(getPrefs());
        mSnoozePlusButtonColor = SettingsDAO.getSnoozePlusButtonColor(getPrefs());
        mSnoozeMinusSymbolColor = SettingsDAO.getSnoozeMinusSymbolColor(getPrefs());
        mSnoozePlusSymbolColor = SettingsDAO.getSnoozePlusSymbolColor(getPrefs());
        mIsTextShadowDisplayed = SettingsDAO.isAlarmTextShadowDisplayed(getPrefs());
        mShadowColor = SettingsDAO.getAlarmShadowColor(getPrefs());
        mShadowOffset = SettingsDAO.getAlarmShadowOffset(getPrefs());
        mShadowRadius = mShadowOffset * 0.5f;
        mVolumeBehavior = SettingsDAO.getAlarmVolumeButtonBehavior(getPrefs());
        mPowerBehavior = SettingsDAO.getAlarmPowerButtonBehavior(getPrefs());
        mHeadphonesButtonBehavior = SettingsDAO.getHeadphonesButtonBehavior(getPrefs());
        mMathHardnessLevel = SettingsDAO.getAlarmMathHardnessLevel(getPrefs());
        mIsPerAlarmMathHardnessLevelDisabled = !SettingsDAO.getAlarmFeaturesToDisplay(getPrefs()).contains(VISIBLE_MATH_HARDNESS_LEVEL);
        mShouldLockAlarmButtons = SettingsDAO.shouldLockAlarmButtonsWithProximitySensor(getPrefs());

        getWindow().setBackgroundDrawable(new ColorDrawable(alarmBackgroundColor));

        mMathMissionController = new AlarmMathMissionController(this, getGeneralBoldTypeface(), getDisplayMetrics(),
            SettingsDAO.isVibrationsEnabled(getPrefs()), new AlarmMathMissionController.Callback() {
            @Override
            public void onMissionResolved(int action) {
                if (action == MISSION_ACTION_SNOOZE) {
                    snooze();
                } else {
                    dismiss();
                }
            }

            @Override
            public void onMissionCancelled() {
                LOGGER.v("Math challenge cancelled, resetting sensors.");

                Intent resetIntent = new Intent(AlarmService.ALARM_RESET_SENSORS_ACTION);
                resetIntent.setPackage(getPackageName());
                resetIntent.addFlags(Intent.FLAG_RECEIVER_FOREGROUND);

                sendBroadcast(resetIntent);
            }
        });

        // Register Power button (screen off) intent receiver
        if (mPowerBehavior != PowerButtonBehavior.NOTHING) {
            IntentFilter powerFilter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
            if (SdkUtils.isAtLeastAndroid13()) {
                registerReceiver(mPowerBtnReceiver, powerFilter, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(mPowerBtnReceiver, powerFilter);
            }

            mPowerBtnReceiverRegistered = true;
        }

        initHeadphonesButton();

        mSensorManager = getApplicationContext().getSystemService(SensorManager.class);

        if (mSensorManager != null) {
            mProximitySensor = mSensorManager.getDefaultSensor(Sensor.TYPE_PROXIMITY);
        }

        setVolumeControlStream(AudioManager.STREAM_ALARM);

        if (SdkUtils.isAtLeastAndroid81()) {
            setTurnScreenOn(true);
            setShowWhenLocked(true);
        } else {
            //noinspection deprecation
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        }

        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        // Honor rotation on tablets; fix the orientation on phones.
        if (isPortrait()) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_NOSENSOR);
        }

        setContentView(mBinding.getRoot());

        applyWindowInsets();

        ThemeUtils.hideSystemBars(getWindow(), getWindow().getDecorView());

        initAlarmAndInstance();

        if (isFinishing()) {
            return;
        }

        bindAlarmService();
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    @Override
    protected void onResume() {
        super.onResume();

        final Uri dataUri = getIntent().getData();

        if (dataUri == null) {
            LOGGER.e("No data URI provided in intent");
            finish();
            return;
        }

        // Re-query for AlarmInstance in case the state has changed externally
        final long instanceId = AlarmInstance.getId(dataUri);
        ContentResolver cr = getApplicationContext().getContentResolver();

        mAlarmInstance = AlarmInstance.getInstance(cr, instanceId);

        if (mAlarmInstance == null) {
            LOGGER.i("No alarm instance for instanceId: %d", instanceId);
            finish();
            return;
        }

        // Verify that the alarm is still firing before showing the activity
        if (mAlarmInstance.mAlarmState != AlarmInstance.FIRED_STATE) {
            LOGGER.i("Skip displaying alarm for instance: %s", mAlarmInstance);
            finish();
            return;
        }

        if (mShouldLockAlarmButtons) {
            if (mSensorManager != null && mProximitySensor != null) {
                mSensorManager.registerListener(this, mProximitySensor, SensorManager.SENSOR_DELAY_NORMAL);
            }
        }

        if (!mReceiverRegistered) {
            // Register to get the alarm done/snooze/dismiss intent.
            final IntentFilter filter = new IntentFilter(AlarmService.ALARM_DONE_INTERNAL_ACTION);
            filter.addAction(AlarmService.ALARM_SNOOZE_ACTION);
            filter.addAction(AlarmService.ALARM_DISMISS_ACTION);
            filter.addAction(AlarmService.ALARM_MUTE_ACTION);

            if (SdkUtils.isAtLeastAndroid13()) {
                registerReceiver(mReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(mReceiver, filter);
            }

            mReceiverRegistered = true;
        }

        resetAnimations();
    }

    @Override
    protected void onPause() {
        super.onPause();

        if (mSensorManager != null && mProximitySensor != null) {
            mSensorManager.unregisterListener(this, mProximitySensor);
        }

        // Skip if register didn't happen to avoid IllegalArgumentException
        if (mReceiverRegistered) {
            unregisterReceiver(mReceiver);
            mReceiverRegistered = false;
        }
    }

    @Override
    protected void onStart() {
        super.onStart();

        // Claim again after onStop() released it. If another copy took it meanwhile, keep running:
        // this activity may already be visible, so we never close it here.
        final long instanceId = getIntentInstanceId();
        if (instanceId != -1 && !isFinishing() && !mAlarmHandled) {
            final int displayId = getCurrentDisplayId();
            if (isAlreadyClaimedByAnotherCopy(instanceId, displayId)) {
                LOGGER.i("Instance %d is already claimed on displayId=%d, keeping this copy anyway", instanceId, displayId);
            }
        }
    }

    @Override
    protected void onStop() {
        // A stopped activity may never get finished (e.g. alarm snoozed from the notification),
        // so it must not block a later full-screen launch of the same instance.
        releaseShownInstance();

        super.onStop();
    }

    @Override
    public void finish() {
        releaseShownInstance();
        super.finish();
    }

    @Override
    protected void onDestroy() {
        releaseShownInstance();

        if (--sLiveActivityCount <= 0) {
            sLiveActivityCount = 0;
            sHandledInstanceIds.clear();
        }

        unbindAlarmService();

        if (mPowerBtnReceiverRegistered) {
            unregisterReceiver(mPowerBtnReceiver);
            mPowerBtnReceiverRegistered = false;
        }

        if (mHandler != null) {
            mHandler.removeCallbacksAndMessages(null);
        }

        if (mMediaSession != null) {
            mMediaSession.setActive(false);
            mMediaSession.release();
            mMediaSession = null;
        }

        super.onDestroy();
    }

    @Override
    public boolean dispatchKeyEvent(@NonNull KeyEvent keyEvent) {
        // Do this in dispatch to intercept a few of the system keys.
        LOGGER.v("dispatchKeyEvent: %s", keyEvent);

        final int keyCode = keyEvent.getKeyCode();
        switch (keyCode) {
            // Volume keys and camera keys dismiss the alarm.
            case KeyEvent.KEYCODE_VOLUME_UP,
                 KeyEvent.KEYCODE_VOLUME_DOWN,
                 KeyEvent.KEYCODE_VOLUME_MUTE,
                 KeyEvent.KEYCODE_CAMERA,
                 KeyEvent.KEYCODE_FOCUS -> {
                if (!mAlarmHandled) {
                    switch (mVolumeBehavior) {
                        case NOTHING -> {
                            return keyEvent.getAction() != KeyEvent.ACTION_UP;
                        }

                        case SNOOZE -> {
                            if (keyEvent.getAction() == KeyEvent.ACTION_UP) {
                                requestAlarmAction(MISSION_ACTION_SNOOZE);
                            }
                            return true;
                        }

                        case DISMISS -> {
                            if (keyEvent.getAction() == KeyEvent.ACTION_UP) {
                                requestAlarmAction(MISSION_ACTION_DISMISS);
                            }
                            return true;
                        }

                        case MUTE -> {
                            if (keyEvent.getAction() == KeyEvent.ACTION_UP) {
                                mute();
                            }
                            return true;
                        }

                        case CHANGE_VOLUME -> { /* Do nothing */ }
                    }
                }
            }

            case KeyEvent.KEYCODE_HEADSETHOOK -> {
                if (!mAlarmHandled) {
                    switch (mHeadphonesButtonBehavior) {
                        case NOTHING -> {
                            return keyEvent.getAction() != KeyEvent.ACTION_UP;
                        }
                        case SNOOZE -> {
                            if (keyEvent.getAction() == KeyEvent.ACTION_UP) {
                                requestAlarmAction(MISSION_ACTION_SNOOZE);
                            }
                            return true;
                        }
                        case DISMISS -> {
                            if (keyEvent.getAction() == KeyEvent.ACTION_UP) {
                                requestAlarmAction(MISSION_ACTION_DISMISS);
                            }
                            return true;
                        }
                        case MUTE -> {
                            if (keyEvent.getAction() == KeyEvent.ACTION_UP) {
                                mute();
                            }
                            return true;
                        }
                    }
                }
            }
        }

        return super.dispatchKeyEvent(keyEvent);
    }

    @Override
    public void onClick(@NonNull View view) {
        if (mAlarmHandled) {
            LOGGER.v("onClick ignored: %s", view);
            return;
        }
        LOGGER.v("onClick: %s", view);

        // If alarm swiping is disabled in settings, allow snooze/dismiss by tapping on respective text.
        if (!mIsSwipeActionEnabled) {
            if (view == mBinding.snoozeButton) {
                requestAlarmAction(MISSION_ACTION_SNOOZE);
                return;
            } else if (view == mBinding.dismissButton) {
                requestAlarmAction(MISSION_ACTION_DISMISS);
                return;
            } else if (view == mBinding.dismissOnlyButton) {
                if (isSnoozeDisabledForAlarmInstance()) {
                    requestAlarmAction(MISSION_ACTION_DISMISS);
                } else {
                    requestAlarmAction(MISSION_ACTION_SNOOZE);
                }
                return;
            }
        }

        if (mIsSnoozeSelectorDisplayed) {
            boolean indexChanged = false;

            if (view == mBinding.snoozeSelectorPlus && mSnoozeSelectorIndex < mSnoozeSelectorEntries.length - 1) {
                mSnoozeSelectorIndex++;
                indexChanged = true;
            } else if (view == mBinding.snoozeSelectorMinus && mSnoozeSelectorIndex > 0) {
                mSnoozeSelectorIndex--;
                indexChanged = true;
            }

            if (indexChanged) {
                int selectedValue = mSnoozeSelectorValues[mSnoozeSelectorIndex];
                mAlarmInstance.mSnoozeDuration = (selectedValue == -1) ? mDefaultSnoozeMinutes : selectedValue;

                updateSnoozeTexts();
                updateSnoozeButtonsState();

                ContentResolver cr = getApplicationContext().getContentResolver();
                AppExecutors.getDiskIO().execute(() -> mAlarmInstance.updateInstance(cr));
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouch(@NonNull View view, @NonNull MotionEvent event) {
        if (mAlarmHandled) {
            LOGGER.v("onTouch ignored: %s", event);
            return false;
        }

        final int action = event.getActionMasked();

        if (action == MotionEvent.ACTION_DOWN) {
            LOGGER.v("onTouch started: %s", event);

            // Track the pointer that initiated the touch sequence.
            mInitialPointerIndex = event.getPointerId(event.getActionIndex());

            // Stop the translation
            if (mTranslationAnimator != null && (mTranslationAnimator.isRunning() || mTranslationAnimator.isStarted())) {
                mTranslationAnimator.cancel();
            }

            final int[] contentLocation = {0, 0};
            mBinding.contentView.getLocationOnScreen(contentLocation);

            mInitialTouchX = event.getRawX() - contentLocation[0];
        } else if (action == MotionEvent.ACTION_CANCEL) {
            LOGGER.v("onTouch canceled: %s", event);

            // Clear the pointer index.
            mInitialPointerIndex = MotionEvent.INVALID_POINTER_ID;

            // Reset everything.
            resetAnimations();
            return true;
        }

        final int actionIndex = event.getActionIndex();
        if (mInitialPointerIndex == MotionEvent.INVALID_POINTER_ID || mInitialPointerIndex != event.getPointerId(actionIndex)) {
            // Ignore any pointers other than the initial one, bail early.
            return true;
        }

        final int[] contentLocation = {0, 0};
        mBinding.contentView.getLocationOnScreen(contentLocation);

        final float x = event.getRawX() - contentLocation[0];

        float deltaX = x - mInitialTouchX;

        // Limit movement within the parent
        float maxDeltaX = (getAvailableSlideZoneWidth() - mBinding.alarmButton.getWidth()) / 2f;
        deltaX = Math.max(-maxDeltaX, Math.min(deltaX, maxDeltaX));
        mBinding.alarmButton.setTranslationX(deltaX);

        if (Math.abs(deltaX) >= maxDeltaX) {
            if (mTranslationAnimator != null && (mTranslationAnimator.isRunning() || mTranslationAnimator.isStarted())) {
                mTranslationAnimator.cancel();
            }
        }

        updateTextAlpha(deltaX);

        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP) {
            LOGGER.v("onTouch ended: %s", event);

            mInitialPointerIndex = MotionEvent.INVALID_POINTER_ID;

            if (mBinding.contentView.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL) {
                if (deltaX <= -maxDeltaX) {
                    requestAlarmAction(MISSION_ACTION_DISMISS); // Left = Dismiss in RTL
                } else if (deltaX >= maxDeltaX) {
                    requestAlarmAction(MISSION_ACTION_SNOOZE); // Right = Snooze en RTL
                } else {
                    resetAnimations();
                }
            } else {
                if (deltaX >= maxDeltaX) {
                    requestAlarmAction(MISSION_ACTION_DISMISS); // Right = Dismiss in RTL
                } else if (deltaX <= -maxDeltaX) {
                    requestAlarmAction(MISSION_ACTION_SNOOZE); // Left = Snooze in LTR
                } else {
                    resetAnimations();
                }
            }
        }

        return true;
    }

    @Override
    public void onSensorChanged(@NonNull SensorEvent event) {
        if (!mShouldLockAlarmButtons) {
            return;
        }

        if (event.sensor.getType() == Sensor.TYPE_PROXIMITY) {
            float distance = event.values[0];
            boolean isCovered = distance < mProximitySensor.getMaximumRange();

            if (isCovered) {
                getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
                LogUtils.v("Proximity sensor covered: Touch DISABLED");
            } else {
                getWindow().clearFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
                LogUtils.v("Proximity sensor cleared: Touch ENABLED");
            }
        }
    }

    @Override
    public void onAccuracyChanged(@NonNull Sensor sensor, int accuracy) {
    }

    @NonNull
    @Override
    protected UiConfig.Fonts getFontsConfig() {
        return new UiConfig.Fonts(
            getGeneralTypeface(),
            getGeneralBoldTypeface(),
            getAlarmTypeface(),
            null,
            null,
            null
        );
    }

    /**
     * This method adjusts the space occupied by the status bar, and adjust the display of the clock layout accordingly.
     */
    private void applyWindowInsets() {
        InsetsUtils.doOnApplyWindowInsets(mBinding.clockLayout, (v, insets) -> {
            // Get the system bar and notch insets
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.displayCutout());

            v.setPadding(0, bars.top, 0, 0);
        });
    }

    /**
     * @return the alarm instance id from the intent data, or -1 if there is none.
     */
    private long getIntentInstanceId() {
        final Intent intent = getIntent();
        final Uri dataUri = intent != null ? intent.getData() : null;
        return dataUri != null ? AlarmInstance.getId(dataUri) : -1;
    }

    /**
     * @return the id of the display this activity is on.
     */
    @SuppressWarnings("deprecation")
    private int getCurrentDisplayId() {
        if (SdkUtils.isAtLeastAndroid11()) {
            final Display display = getDisplay();
            if (display != null) {
                return display.getDisplayId();
            }
        }

        return getWindowManager().getDefaultDisplay().getDisplayId();
    }

    /**
     * Marks this activity as the one showing the given alarm instance on the given display,
     * unless another copy on the same display already holds the key.
     *
     * @return {@code true} if another copy on the same display already holds the key;
     *         {@code false} if this activity holds it.
     */
    private boolean isAlreadyClaimedByAnotherCopy(long instanceId, int displayId) {
        final String key = instanceId + "@" + displayId;
        if (key.equals(mShownKey)) {
            return false;
        }

        if (!sShownKeys.add(key)) {
            return true;
        }

        // The activity may have moved to another display since its last claim.
        releaseShownInstance();
        mShownKey = key;
        return false;
    }

    /**
     * Removes the key registered by this activity, if any.
     */
    private void releaseShownInstance() {
        if (mShownKey != null) {
            sShownKeys.remove(mShownKey);
            mShownKey = null;
        }
    }

    /**
     * Called by AlarmService when an instance starts ringing. A snoozed alarm rings again with the
     * same id, so its alarm screens must be able to handle it again.
     */
    static void onInstanceFired(long instanceId) {
        sHandledInstanceIds.remove(instanceId);
    }

    /**
     * Closes this copy if another copy already snoozed or dismissed the alarm.
     *
     * @return {@code true} if it was already handled.
     */
    private boolean closeIfHandledElsewhere() {
        if (mAlarmInstance == null || !sHandledInstanceIds.contains(mAlarmInstance.mId)) {
            return false;
        }

        LOGGER.i("Instance %d was already snoozed or dismissed by another copy, closing this one",
            mAlarmInstance.mId);
        mAlarmHandled = true;
        unbindAlarmService();
        finish();
        return true;
    }

    private void initAlarmAndInstance() {
        final Intent intent = getIntent();
        final Uri dataUri = intent != null ? intent.getData() : null;

        if (dataUri == null) {
            LOGGER.e("No data URI provided in intent: %s", intent);
            finish();
            return;
        }

        final long instanceId = AlarmInstance.getId(dataUri);

        final AlarmInstance instance = AlarmInstance.getInstance(getContentResolver(), instanceId);
        final Alarm alarm = instance != null ? Alarm.getAlarm(getContentResolver(), instance.mAlarmId) : null;

        mAlarmInstance = instance;
        mAlarm = alarm;

        if (mAlarmInstance == null || mAlarmInstance.mAlarmState != AlarmInstance.FIRED_STATE) {
            LogUtils.i("AlarmActivity aborted: instance is null or no longer in FIRED_STATE.");
            finish();
            return;
        }

        if (mAlarm == null) {
            LogUtils.wtf("Failed to retrieve alarm for instance: " + mAlarmInstance.mId);

            final Context appContext = getApplicationContext();
            final AlarmInstance instanceToDelete = mAlarmInstance;

            AppExecutors.getDiskIO().execute(() ->
                    AlarmStateManager.deleteInstanceAndUpdateParent(appContext, getPrefs(), instanceToDelete, false)
            );

            finish();
            return;
        }

        initDefaultSnoozeValue();

        finishUiInitialization();
    }

    private void finishUiInitialization() {
        LOGGER.i("Displaying alarm for instance: %s", mAlarmInstance);

        initAlarmBackground();
        initAlarmClock();
        initAlarmTitle();

        if (mIsSwipeActionEnabled) {
            initSlideModeUI();
        } else {
            initButtonModeUI();
        }

        if (mIsSnoozeSelectorDisplayed) {
            initSnoozeSelector();
        } else {
            mBinding.snoozeSelectorLayout.setVisibility(GONE);
            mAlarmInstance.mSnoozeDuration = mDefaultSnoozeMinutes;

            ContentResolver cr = getApplicationContext().getContentResolver();
            AppExecutors.getDiskIO().execute(() -> mAlarmInstance.updateInstance(cr));
        }

        updateSnoozeTexts();
        initRingtoneTitle();
    }

    private void initDefaultSnoozeValue() {
        mDefaultSnoozeMinutes = mAlarm.snoozeDuration;
    }

    private void initHeadphonesButton() {
        boolean isAdvancedPlayback = SettingsDAO.isAdvancedAudioPlaybackEnabled(getPrefs());
        boolean isAutoRouting = SettingsDAO.isAutoRoutingToExternalAudioDevice(getPrefs());

        if (isAdvancedPlayback && isAutoRouting) {
            mMediaSession = RingtoneUtils.createMediaSession(this, "AlarmMediaSession", () -> {
                if (!mAlarmHandled) {
                    switch (mHeadphonesButtonBehavior) {
                        case SNOOZE -> requestAlarmAction(MISSION_ACTION_SNOOZE);
                        case DISMISS -> requestAlarmAction(MISSION_ACTION_DISMISS);
                        case NOTHING -> { /* Do nothing */ }
                    }
                }
            });
        }
    }

    /**
     * Initializes the background.
     */
    private void initAlarmBackground() {
        final boolean isPerAlarmBackgroundImageEnable =
            SettingsDAO.getAlarmFeaturesToDisplay(getPrefs()).contains(VISIBLE_BACKGROUND_IMAGE);
        String imagePath = SettingsDAO.getAlarmBackgroundImage(getPrefs());

        if (isPerAlarmBackgroundImageEnable && !TextUtils.isEmpty(mAlarm.backgroundImage)) {
            imagePath = mAlarm.backgroundImage;
        }

        // Apply a background image and a blur effect.
        if (TextUtils.isEmpty(imagePath)) {
            mBinding.alarmBackgroundImage.setVisibility(GONE);
            return;
        }

        final String finalImagePath = imagePath;
        final float blurIntensity = isPerAlarmBackgroundImageEnable
            ? mAlarm.blurIntensity
            : SettingsDAO.getAlarmBlurIntensity(getPrefs());

        AppExecutors.getBackgroundPool().execute(() -> {
            File imageFile = new File(finalImagePath);
            Bitmap bitmap = null;

            if (imageFile.exists()) {
                bitmap = BitmapFactory.decodeFile(imageFile.getAbsolutePath());
            }

            final Bitmap finalBitmap = bitmap;

            AppExecutors.getMainThread().post(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }

                if (finalBitmap != null) {
                    mBinding.alarmBackgroundImage.setVisibility(VISIBLE);
                    mBinding.alarmBackgroundImage.setImageBitmap(finalBitmap);

                    if (SdkUtils.isAtLeastAndroid12() && blurIntensity != DEFAULT_BLUR_INTENSITY) {
                        RenderEffect blur = RenderEffect.createBlurEffect(blurIntensity, blurIntensity, Shader.TileMode.CLAMP);
                        mBinding.alarmBackgroundImage.setRenderEffect(blur);
                    }
                } else {
                    LogUtils.e("Image file not found or Bitmap null for path: " + finalImagePath);
                }
            });
        });
    }

    /**
     * Initializes the digital or analog clock.
     */
    private void initAlarmClock() {
        final DataModel.ClockStyle alarmClockStyle = SettingsDAO.getAlarmClockStyle(getPrefs());
        final boolean isAlarmSecondHandDisplayed = SettingsDAO.isAlarmSecondHandDisplayed(getPrefs());
        final int alarmClockColor = SettingsDAO.getAlarmClockColor(getPrefs());
        final float alarmDigitalClockFontSize = SettingsDAO.getAlarmDigitalClockFontSize(getPrefs());

        AnalogClock analogClock = mBinding.analogClock;

        analogClock.configure(
            alarmClockStyle,
            SettingsDAO.getAlarmClockDial(getPrefs()),
            SettingsDAO.getAlarmClockDialMaterial(getPrefs()),
            SettingsDAO.getAlarmClockSecondHand(getPrefs()),
            getActiveAccentColor(),
            alarmClockColor,
            SettingsDAO.getAlarmSecondHandColor(getPrefs(), this),
            true
        );

        ClockUtils.setClockStyle(alarmClockStyle, mBinding.digitalClock, analogClock);

        if (alarmClockStyle == DataModel.ClockStyle.DIGITAL) {
            UiConfig.Fonts fonts = getFontsConfig();
            Typeface alarmFont = fonts.alarmClockFont() != null ? fonts.alarmClockFont() : fonts.general();
            Typeface amPmTypeface = getAlarmBoldTypeface();
            mBinding.digitalClock.setTypeface(alarmFont);
            ClockUtils.setDigitalClockTimeFormat(mBinding.digitalClock, false, 0.4f, amPmTypeface, "sans-serif", Typeface.BOLD, false);
            mBinding.digitalClock.applyUserPreferredTextSizeSp(alarmDigitalClockFontSize);
            mBinding.digitalClock.setTextColor(alarmClockColor);

            // Display a shadow if enabled in the settings
            if (mIsTextShadowDisplayed) {
                mBinding.digitalClock.setShadowLayer(mShadowRadius, mShadowOffset, mShadowOffset, mShadowColor);
            }
        } else {
            ClockUtils.adjustAnalogClockSize(mBinding.analogClock,
                getDisplayMetrics(),
                SettingsDAO.getAlarmAnalogClockSize(getPrefs()),
                false,
                isTablet(),
                isLandscape()
            );

            ClockUtils.setAnalogClockSecondsEnabled(alarmClockStyle, mBinding.analogClock, isAlarmSecondHandDisplayed);
        }
    }

    /**
     * Initializes the alarm title.
     */
    private void initAlarmTitle() {
        mBinding.alarmTitle.setText(mAlarmInstance.getLabelOrDefault(this));
        mBinding.alarmTitle.setTypeface(getGeneralBoldTypeface());
        mBinding.alarmTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, mAlarmTitleFontSize);
        mBinding.alarmTitle.setTextColor(mAlarmTitleColor);

        if (SettingsDAO.isAlarmTitleDisplayedOnSingleLine(getPrefs())) {
            TextViewCompat.setAutoSizeTextTypeWithDefaults(mBinding.alarmTitle, TextViewCompat.AUTO_SIZE_TEXT_TYPE_NONE);
            mBinding.alarmTitle.setSingleLine(true);
            mBinding.alarmTitle.setSelected(true); // Allow text scrolling
            mBinding.alarmTitle.setEllipsize(TextUtils.TruncateAt.MARQUEE);
            mBinding.alarmTitle.setMarqueeRepeatLimit(-1);
            mBinding.alarmTitle.setHorizontallyScrolling(true);
        } else {
            mBinding.alarmTitle.setSingleLine(false);
            mBinding.alarmTitle.setSelected(false);
            mBinding.alarmTitle.setEllipsize(null);
            mBinding.alarmTitle.setHorizontallyScrolling(false);

            TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                mBinding.alarmTitle,
                12,
                (int) mAlarmTitleFontSize,
                2,
                TypedValue.COMPLEX_UNIT_SP
            );
        }

        // Display a shadow if enabled in the settings
        if (mIsTextShadowDisplayed) {
            mBinding.alarmTitle.setShadowLayer(mShadowRadius, mShadowOffset, mShadowOffset, mShadowColor);
        }
    }

    /**
     * Initializes the slide mode.
     */
    private void initSlideModeUI() {
        final int slideZoneHeightPx = Math.round(dpToPx(SettingsDAO.getSlideZoneHeight(getPrefs()), getDisplayMetrics()));

        ViewGroup.LayoutParams zoneParams = mBinding.slideZoneLayout.getLayoutParams();
        if (zoneParams != null) {
            zoneParams.height = slideZoneHeightPx;
            mBinding.slideZoneLayout.setLayoutParams(zoneParams);
        }

        final int visualButtonHeightPx = slideZoneHeightPx
            - mBinding.slideZoneLayout.getPaddingTop()
            - mBinding.slideZoneLayout.getPaddingBottom()
            - mBinding.alarmButton.getInsetTop()
            - mBinding.alarmButton.getInsetBottom();

        mBinding.alarmButton.setMinWidth(Math.round(visualButtonHeightPx * 1.25f));

        mBinding.slideZoneLayout.setVisibility(VISIBLE);
        mBinding.snoozeButton.setVisibility(GONE);
        mBinding.dismissButton.setVisibility(GONE);
        mBinding.dismissOnlyButton.setVisibility(GONE);

        initSlideColors();
        initSlideTexts();
        initSlideAnimations();
    }

    /**
     * Initializes the slide mode colors.
     */
    private void initSlideColors() {
        int slideZoneColor = SettingsDAO.getSlideZoneColor(getPrefs());

        Drawable background = AppCompatResources.getDrawable(this, R.drawable.bg_alarm_slide_zone);
        if (background != null) {
            DrawableCompat.setTint(background, slideZoneColor);
        }

        mBinding.slideZoneLayout.setBackground(background);
        mBinding.alarmButton.setBackgroundColor(mAlarmButtonColor);
    }

    /**
     * Initializes the slide mode texts.
     */
    private void initSlideTexts() {
        mBinding.alarmButton.setContentDescription(getString(isSnoozeDisabledForAlarmInstance()
            ? (isOccasionalAlarmDeletedAfterUse()
            ? R.string.description_direction_both_for_occasional_non_repeatable_alarm
            : R.string.description_direction_both_for_non_repeatable_alarm)
            : (isOccasionalAlarmDeletedAfterUse()
            ? R.string.description_direction_both_for_occasional_alarm
            : R.string.description_direction_both)
        ));

        mBinding.snoozeText.setTypeface(getGeneralBoldTypeface());
        mBinding.snoozeText.setTextColor(mSnoozeTitleColor);
        int snoozeTextRes = isSnoozeDisabledForAlarmInstance()
            ? (isOccasionalAlarmDeletedAfterUse()
            ? R.string.delete
            : R.string.button_action_dismiss)
            : R.string.button_action_snooze;

        mBinding.snoozeText.setText(getString(snoozeTextRes));

        mBinding.dismissText.setText(getString(isOccasionalAlarmDeletedAfterUse()
            ? R.string.delete
            : R.string.button_action_dismiss
        ));
        mBinding.dismissText.setTypeface(getGeneralBoldTypeface());
        mBinding.dismissText.setTextColor(mDismissTitleColor);
    }

    /**
     * Initializes the slide mode animations.
     */
    private void initSlideAnimations() {
        mBinding.alarmButton.setOnTouchListener(this);

        mBinding.pill.setFillColor(ColorUtils.setAlphaComponent(mAlarmButtonColor, 128));

        mBinding.pill.post(() -> {
            mBinding.pill.setPillHeight(mBinding.alarmButton.getHeight()
                - mBinding.alarmButton.getInsetTop()
                - mBinding.alarmButton.getInsetBottom()
            );
            final float pillStretchWidth = getAvailableSlideZoneWidth() / 2f;
            final int originalFillColor = mBinding.pill.getFillColor();

            // Move to left
            AnimatorSet toLeftAnimator = new AnimatorSet();
            toLeftAnimator.playTogether(translationAnimator(mBinding.pill, pillStretchWidth,
                mBinding.pill.getPillCenterX() - pillStretchWidth / 2), alphaAnimator(mBinding.pill, originalFillColor)
            );
            toLeftAnimator.setStartDelay(TRANSLATION_DURATION_START_DELAY);
            toLeftAnimator.setDuration(TRANSLATION_DURATION_MILLIS);

            // Apply alpha
            Animator alphaLeft = alphaAnimator(mBinding.pill, ColorUtils.setAlphaComponent(originalFillColor, 0));
            alphaLeft.setDuration(ALPHA_DURATION_MILLIS);

            // Reset position and alpha
            AnimatorSet resetAndRestoreLeft = new AnimatorSet();
            resetAndRestoreLeft.playTogether(translationAnimator(mBinding.pill, 0, mBinding.pill.getPillCenterX()),
                alphaAnimator(mBinding.pill, originalFillColor)
            );
            resetAndRestoreLeft.setDuration(0);

            // Move to right
            Animator toRightAnimator = translationAnimator(
                mBinding.pill, pillStretchWidth, mBinding.pill.getPillCenterX() + pillStretchWidth / 2);
            toRightAnimator.setStartDelay(TRANSLATION_DURATION_DELAY);
            toRightAnimator.setDuration(TRANSLATION_DURATION_MILLIS);

            // Apply alpha
            Animator alphaRight = alphaAnimator(mBinding.pill, ColorUtils.setAlphaComponent(originalFillColor, 0));
            alphaRight.setDuration(ALPHA_DURATION_MILLIS);

            // Reset position and alpha
            AnimatorSet resetAndRestoreRight = new AnimatorSet();
            resetAndRestoreRight.playTogether(translationAnimator(mBinding.pill, 0, mBinding.pill.getPillCenterX()),
                alphaAnimator(mBinding.pill, originalFillColor)
            );
            resetAndRestoreRight.setDuration(0);

            // Sequence
            AnimatorSet translationSequence = new AnimatorSet();
            translationSequence.playSequentially(toLeftAnimator, alphaLeft, resetAndRestoreLeft, toRightAnimator,
                alphaRight, resetAndRestoreRight);
            translationSequence.setInterpolator(new AccelerateDecelerateInterpolator());

            // Listener to repeat animation if needed
            translationSequence.addListener(new AnimatorListenerAdapter() {
                private boolean wasCancelled = false;

                @Override
                public void onAnimationCancel(@NonNull Animator animation) {
                    mBinding.pill.setFillColor(Color.TRANSPARENT);

                    wasCancelled = true;
                }

                @Override
                public void onAnimationEnd(@NonNull Animator animation) {
                    if (!wasCancelled && mTranslationAnimator == animation) {
                        mTranslationAnimator.start();
                    }

                    wasCancelled = false;
                }
            });

            mTranslationAnimator = translationSequence;
            mTranslationAnimator.start();
        });
    }

    /**
     * Initializes the button mode.
     */
    private void initButtonModeUI() {
        mBinding.slideZoneLayout.setVisibility(INVISIBLE);

        if (isSnoozeDisabledForAlarm()) {
            initDismissOnlyButton();
        } else {
            initSnoozeAndDismissButtons();
        }
    }

    /**
     * Initializes the "Dismiss only" button.
     */
    private void initDismissOnlyButton() {
        mBinding.snoozeButton.setVisibility(GONE);
        mBinding.dismissButton.setVisibility(GONE);

        mBinding.dismissOnlyButton.setBackgroundColor(SettingsDAO.getDismissButtonColor(getPrefs(), this));
        mBinding.dismissOnlyButton.setTextColor(mDismissTitleColor);
        mBinding.dismissOnlyButton.setTypeface(getGeneralBoldTypeface());
        mBinding.dismissOnlyButton.setText(getString(isOccasionalAlarmDeletedAfterUse() ? R.string.delete : R.string.button_action_dismiss));
        mBinding.dismissOnlyButton.setContentDescription(getString(isOccasionalAlarmDeletedAfterUse()
            ? R.string.description_dismiss_button_for_occasional_alarm
            : R.string.description_dismiss_button
        ));

        mBinding.dismissOnlyButton.setVisibility(VISIBLE);
        mBinding.dismissOnlyButton.setOnClickListener(this);
        // Allow text scrolling (all other attributes are indicated in the "alarm_activity.xml" file)
        mBinding.dismissOnlyButton.setSelected(true);
    }

    /**
     * Initializes the "Snooze" and "Dismiss" buttons.
     */
    private void initSnoozeAndDismissButtons() {
        mBinding.dismissOnlyButton.setVisibility(GONE);

        mBinding.snoozeButton.setBackgroundColor(SettingsDAO.getSnoozeButtonColor(getPrefs(), this));
        mBinding.snoozeButton.setTextColor(mSnoozeTitleColor);
        mBinding.snoozeButton.setText(getString(R.string.button_action_snooze));
        mBinding.snoozeButton.setTypeface(getGeneralBoldTypeface());
        mBinding.snoozeButton.setContentDescription(getString(R.string.description_snooze_button));
        mBinding.snoozeButton.setVisibility(VISIBLE);
        mBinding.snoozeButton.setOnClickListener(this);

        mBinding.dismissButton.setBackgroundColor(SettingsDAO.getDismissButtonColor(getPrefs(), this));
        mBinding.dismissButton.setTextColor(mDismissTitleColor);
        mBinding.dismissButton.setText(getString(isOccasionalAlarmDeletedAfterUse() ? R.string.delete : R.string.button_action_dismiss));
        mBinding.dismissButton.setTypeface(getGeneralBoldTypeface());
        mBinding.dismissButton.setContentDescription(getString(isOccasionalAlarmDeletedAfterUse()
            ? R.string.description_dismiss_button_for_occasional_alarm
            : R.string.description_dismiss_button
        ));
        mBinding.dismissButton.setVisibility(VISIBLE);
        mBinding.dismissButton.setOnClickListener(this);

        // Allow text scrolling (all other attributes are indicated in the "alarm_activity.xml" file)
        mBinding.snoozeButton.setSelected(true);
        mBinding.dismissButton.setSelected(true);
    }

    /**
     * Initializes the snooze selector.
     */
    private void initSnoozeSelector() {
        mSnoozeSelectorValues = getResources().getIntArray(R.array.alarm_snooze_selector_values);
        mSnoozeSelectorEntries = new String[mSnoozeSelectorValues.length];

        for (int i = 0; i < mSnoozeSelectorValues.length; i++) {
            int snoozeValue = mSnoozeSelectorValues[i];

            if (snoozeValue == -1) {
                if (mDefaultSnoozeMinutes == ALARM_SNOOZE_DURATION_DISABLED) {
                    // "Default (None)"
                    mSnoozeSelectorEntries[i] =
                        String.format("%s (%s)", getString(R.string.label_default), getString(R.string.snooze_duration_none));
                } else {
                    // "Default (X min)"
                    String defaultTimeStr = AlarmUtils.getSnoozeText(this, mDefaultSnoozeMinutes, true);
                    mSnoozeSelectorEntries[i] = String.format("%s (%s)", getString(R.string.label_default), defaultTimeStr);
                }
            } else {
                // "Snooze X min"
                String timeStr = AlarmUtils.getSnoozeText(this, snoozeValue, true);
                mSnoozeSelectorEntries[i] = getString(R.string.alarm_alert_snooze_text) + " " + timeStr;
            }
        }

        initSnoozeSelectorStyle();
        initSnoozeSelectorListeners();

        mSnoozeSelectorIndex = findIndexForInstanceSnooze(mAlarmInstance.mSnoozeDuration, mDefaultSnoozeMinutes);

        updateSnoozeButtonsState();

        mBinding.snoozeSelectorLayout.setVisibility(VISIBLE);
    }

    /**
     * Initializes the snooze selector style.
     */
    private void initSnoozeSelectorStyle() {
        int snoozeZoneColor = SettingsDAO.getSnoozeZoneColor(getPrefs());
        int snoozeTextColor = SettingsDAO.getSnoozeSelectorTextColor(getPrefs());

        mBinding.snoozeSelectorText.setBackgroundTintList(ColorStateList.valueOf(snoozeZoneColor));
        mBinding.snoozeSelectorText.setTypeface(getGeneralBoldTypeface());
        mBinding.snoozeSelectorText.setTextColor(snoozeTextColor);

        styleSnoozeButton(mBinding.snoozeSelectorMinus, mSnoozeMinusButtonColor, mSnoozeMinusSymbolColor, true);

        styleSnoozeButton(mBinding.snoozeSelectorPlus, mSnoozePlusButtonColor, mSnoozePlusSymbolColor, true);
    }

    /**
     * Initializes the snooze selector listeners when the buttons are pressed and the selector area
     * is long-pressed.
     */
    private void initSnoozeSelectorListeners() {
        mBinding.snoozeSelectorText.setOnLongClickListener(v -> {
            requestAlarmAction(MISSION_ACTION_SNOOZE);
            return true;
        });

        mBinding.snoozeSelectorMinus.setOnClickListener(this);
        mBinding.snoozeSelectorPlus.setOnClickListener(this);
    }

    /**
     * Initializes the ringtone title.
     */
    private void initRingtoneTitle() {
        if (SettingsDAO.isRingtoneTitleDisplayed(getPrefs())) {
            mBinding.ringtoneLayout.setVisibility(VISIBLE);

            displayRingtoneTitle();
        } else {
            mBinding.ringtoneLayout.setVisibility(GONE);
        }
    }

    /**
     * Lazy loading for the standard alarm font.
     *
     * @return the alarm font.
     */
    protected final Typeface getAlarmTypeface() {
        if (mAlarmTypeface == null) {
            mAlarmTypeface = ThemeUtils.loadFont(mAlarmFontPath);
        }
        return mAlarmTypeface;
    }

    /**
     * Lazy loading for the bold alarm font (used for AM/PM).
     *
     * @return the bold alarm font.
     */
    protected final Typeface getAlarmBoldTypeface() {
        if (mAlarmBoldTypeface == null) {
            mAlarmBoldTypeface = ThemeUtils.boldTypeface(mAlarmFontPath);
        }
        return mAlarmBoldTypeface;
    }

    /**
     * Returns the selector index that matches the given snooze value.
     *
     * <p>Index 0 represents the "Default" option.</p>
     *
     * @param instanceValue the snooze value of the alarm instance
     * @param defaultValue  the default snooze value of the alarm
     * @return the matching index, or 0 if no match is found
     */
    private int findIndexForInstanceSnooze(int instanceValue, int defaultValue) {
        // If the instance value == the alarm's default value : "Default"
        if (instanceValue == defaultValue) {
            return 0;
        }

        // Otherwise, we look for an explicit match (ignoring the entry -1)
        for (int i = 1; i < mSnoozeSelectorValues.length; i++) {
            if (mSnoozeSelectorValues[i] == instanceValue) {
                return i;
            }
        }

        // If nothing is found, it falls back to the default
        return 0;
    }

    /**
     * Enables or disables the plus and minus buttons based on the current snooze selector index.
     */
    private void updateSnoozeButtonsState() {
        boolean minusEnabled = mSnoozeSelectorIndex > 0;
        boolean plusEnabled = mSnoozeSelectorIndex < mSnoozeSelectorEntries.length - 1;

        styleSnoozeButton(mBinding.snoozeSelectorMinus, mSnoozeMinusButtonColor, mSnoozeMinusSymbolColor, minusEnabled);

        styleSnoozeButton(mBinding.snoozeSelectorPlus, mSnoozePlusButtonColor, mSnoozePlusSymbolColor, plusEnabled);
    }

    /**
     * Applies visual styling to a snooze button, including background, symbol color, and
     * enabled/disabled state.
     *
     * @param button          the button to style
     * @param backgroundColor the background color when enabled
     * @param symbolColor     the symbol color when enabled
     * @param enabled         true to enable the button, false to disable it
     */
    private void styleSnoozeButton(@NonNull MaterialButton button, int backgroundColor, int symbolColor, boolean enabled) {
        button.setEnabled(enabled);
        button.setBackgroundTintList(ColorStateList.valueOf(enabled ? backgroundColor : Color.parseColor("#80808080")));
        button.setIconTint(ColorStateList.valueOf(enabled ? symbolColor : Color.parseColor("#60E6E0E9")));
    }

    /**
     * Updates the displayed snooze text and the action button text according to the current
     * selector index and alarm settings.
     */
    private void updateSnoozeTexts() {
        if (!mIsSnoozeSelectorDisplayed) {
            return;
        }

        mBinding.snoozeSelectorText.setText(mSnoozeSelectorEntries[mSnoozeSelectorIndex]);

        if (!isSnoozeDisabledForAlarm()) {
            // Nothing to change if snooze is enabled
            return;
        }

        boolean isDefault = mSnoozeSelectorIndex == 0;
        int textRes = isDefault
            ? isOccasionalAlarmDeletedAfterUse()
            ? R.string.delete
            : R.string.button_action_dismiss
            : R.string.button_action_snooze;

        if (mIsSwipeActionEnabled) {
            mBinding.snoozeText.setText(getString(textRes));
        } else {
            mBinding.dismissOnlyButton.setText(getString(textRes));
        }
    }

    /**
     * Returns the width available for animations or interactions in the slide area,
     * excluding the left and right paddings of the layout.
     */
    private float getAvailableSlideZoneWidth() {
        return mBinding.slideZoneLayout.getWidth() - mBinding.slideZoneLayout.getPaddingStart() - mBinding.slideZoneLayout.getPaddingEnd();
    }

    /**
     * Helper method to create a translation animation.
     */
    @NonNull
    private Animator translationAnimator(@NonNull View view, float targetWidth, float targetCenterX) {
        return ObjectAnimator.ofPropertyValuesHolder(view,
            PropertyValuesHolder.ofFloat(PillView.PILL_WIDTH, targetWidth),
            PropertyValuesHolder.ofFloat(PillView.PILL_CENTER_X, targetCenterX));
    }

    /**
     * Helper method to create an alpha color change animation.
     */
    @NonNull
    private Animator alphaAnimator(@NonNull View view, int alphaColor) {
        return ObjectAnimator.ofPropertyValuesHolder(view,
            PropertyValuesHolder.ofObject(PillView.FILL_COLOR, AnimatorUtils.ARGB_EVALUATOR, alphaColor));
    }

    /**
     * Apply transparency to "Snooze" and "Dismiss" texts based on movement direction.
     */
    private void updateTextAlpha(float deltaX) {
        final View parentView = (View) mBinding.alarmButton.getParent();
        int parentPaddingHorizontal = parentView.getPaddingStart() + parentView.getPaddingLeft();
        int parentWidth = parentView.getWidth() - (parentPaddingHorizontal);
        float maxDeltaX = parentWidth - mBinding.alarmButton.getWidth();
        maxDeltaX /= 2f; // since the displacement is centered

        float threshold = TEXT_FADE_START_THRESHOLD * maxDeltaX;
        float absDeltaX = Math.abs(deltaX);

        if (absDeltaX <= threshold) {
            mBinding.snoozeText.setAlpha(1.0f);
            mBinding.dismissText.setAlpha(1.0f);
            return;
        }

        float fadeFraction = (absDeltaX - threshold) / (maxDeltaX - threshold);
        fadeFraction = Math.min(fadeFraction, 1.0f);
        float alpha = 1.0f - fadeFraction;

        boolean isRTL = mBinding.contentView.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;

        if ((deltaX > 0 && !isRTL) || (deltaX < 0 && isRTL)) {
            // Swipe right (Dismiss right side in LTR, left in RTL)
            mBinding.dismissText.setAlpha(alpha);
            mBinding.snoozeText.setAlpha(1.0f);
        } else {
            // Swipe left (Snooze left in LTR, right in RTL)
            mBinding.snoozeText.setAlpha(alpha);
            mBinding.dismissText.setAlpha(1.0f);
        }
    }

    private void requestAlarmAction(int action) {
        if (mAlarmHandled || closeIfHandledElsewhere()) {
            return;
        }

        String mathHardnessLevel =
            AlarmUtils.getEffectiveMathHardnessLevel(mAlarm, mMathHardnessLevel, mIsPerAlarmMathHardnessLevelDisabled);

        if (mathHardnessLevel.equals(DEFAULT_MATH_HARDNESS_LEVEL)) {
            if (action == MISSION_ACTION_SNOOZE) {
                snooze();
            } else {
                dismiss();
            }

            return;
        }

        resetAnimations();

        mMathMissionController.requestMissionAction(action, mathHardnessLevel, mMissionRandom);
    }

    /**
     * Set animators to initial values, reset text transparency and restart translation on pill view.
     */
    private void resetAnimations() {
        mBinding.snoozeText.setAlpha(1.0f);
        mBinding.dismissText.setAlpha(1.0f);

        mBinding.alarmButton.animate()
            .translationX(0)
            .setDuration(AnimatorUtils.SHORT_ANIMATION_DURATION)
            .start();

        if (mTranslationAnimator != null && !mTranslationAnimator.isRunning()) {
            mTranslationAnimator.start();
        }
    }

    /**
     * Perform snooze animation and send dismiss intent if snooze duration has been set to "None";
     * otherwise, send snooze intent.
     */
    private void snooze() {
        if (closeIfHandledElsewhere()) {
            return;
        }

        sHandledInstanceIds.add(mAlarmInstance.mId);

        mAlarmHandled = true;

        // A copy showing the confirmation must not block the next firing of this instance.
        releaseShownInstance();

        LOGGER.v("Snoozed: %s", mAlarmInstance);

        final Context appContext = getApplicationContext();
        final AlarmInstance currentInstance = mAlarmInstance;

        // If snooze duration has been set to "None", simply dismiss the alarm.
        if (isSnoozeDisabledForAlarmInstance()) {
            int titleResId;
            int action;

            if (isOccasionalAlarmDeletedAfterUse()) {
                titleResId = R.string.alarm_alert_off_and_deleted_text;
                action = R.string.action_delete_alarm_after_use;
            } else {
                titleResId = R.string.alarm_alert_off_text;
                action = R.string.action_dismiss;
            }

            finishWithActionMessage(titleResId, null, getString(titleResId), true);

            AppExecutors.getDiskIO().execute(() ->
                AlarmStateManager.deleteInstanceAndUpdateParent(appContext, getPrefs(), currentInstance, false)
            );

            Events.sendAlarmEvent(action, R.string.label_deskclock);
        } else {
            int snoozeDuration = mAlarmInstance.mSnoozeDuration;
            final String snoozeText = AlarmUtils.getSnoozeText(this, snoozeDuration, false);
            final String accessibilityText = getString(R.string.alarm_alert_snooze_duration_message, snoozeText);

            finishWithActionMessage(R.string.alarm_alert_snoozed_text, snoozeText, accessibilityText, false);

            AppExecutors.getDiskIO().execute(() ->
                AlarmStateManager.setSnoozeState(appContext, getPrefs(), currentInstance, false)
            );

            Events.sendAlarmEvent(R.string.action_snooze, R.string.label_deskclock);
        }

        // Unbind here, otherwise alarm will keep ringing until activity finishes.
        unbindAlarmService();
    }

    /**
     * Perform dismiss animation and send dismiss intent.
     */
    private void dismiss() {
        if (closeIfHandledElsewhere()) {
            return;
        }

        sHandledInstanceIds.add(mAlarmInstance.mId);

        mAlarmHandled = true;

        // A copy showing the confirmation must not block the next firing of this instance.
        releaseShownInstance();

        LOGGER.v("Dismissed: %s", mAlarmInstance);

        final Context appContext = getApplicationContext();
        final AlarmInstance currentInstance = mAlarmInstance;

        int titleResId;
        int action;

        if (isOccasionalAlarmDeletedAfterUse()) {
            titleResId = R.string.alarm_alert_off_and_deleted_text;
            action = R.string.action_delete_alarm_after_use;
        } else {
            titleResId = R.string.alarm_alert_off_text;
            action = R.string.action_dismiss;
        }

        finishWithActionMessage(titleResId, null, getString(titleResId), true);

        AppExecutors.getDiskIO().execute(() ->
            AlarmStateManager.deleteInstanceAndUpdateParent(appContext, getPrefs(), currentInstance, false)
        );

        Events.sendAlarmEvent(action, R.string.label_deskclock);

        // Unbind here, otherwise alarm will keep ringing until activity finishes.
        unbindAlarmService();
    }

    private void mute() {
        mAlarmHandled = false;
        LOGGER.v("Muted: %s", mAlarmInstance);

        // Instruct the service to stop hardware directly to avoid broadcast loops.
        Intent muteIntent = new Intent(this, AlarmService.class);
        muteIntent.setAction(AlarmService.ALARM_MUTE_ACTION);
        // Reuse the exact same URI that launched the activity to satisfy onStartCommand checks.
        muteIntent.setData(getIntent().getData());
        startService(muteIntent);

        Events.sendAlarmEvent(R.string.action_mute, R.string.label_deskclock);
    }

    /**
     * @return {@code true} if snooze is disabled for the alarm. {@code false} otherwise.
     *
     * <p>Useful to know the default behavior of the alarm.</p>
     */
    private boolean isSnoozeDisabledForAlarm() {
        return mAlarm.snoozeDuration == ALARM_SNOOZE_DURATION_DISABLED;
    }

    /**
     * @return {@code true} if snooze is disabled for this alarm instance. {@code false} otherwise.
     *
     * <p>Useful to know what the alarm should do when it sounds.</p>
     */
    private boolean isSnoozeDisabledForAlarmInstance() {
        return mAlarmInstance.mSnoozeDuration == ALARM_SNOOZE_DURATION_DISABLED;
    }

    /**
     * @return {@code true} if the "Delete alarm once dismissed" button is ticked;
     * {@code false} otherwise.
     */
    private boolean isOccasionalAlarmDeletedAfterUse() {
        if (mAlarm.daysOfWeek.isRepeating()) {
            return false;
        }

        return mAlarm.deleteAfterUse;
    }

    /**
     * Bind AlarmService if not yet bound.
     */
    private void bindAlarmService() {
        if (!mServiceBound) {
            final Intent intent = new Intent(this, AlarmService.class);
            bindService(intent, mConnection, Context.BIND_AUTO_CREATE);
            mServiceBound = true;
        }
    }

    /**
     * Unbind AlarmService if bound.
     */
    private void unbindAlarmService() {
        if (mServiceBound) {
            unbindService(mConnection);
            mServiceBound = false;
        }
    }

    /**
     * Display ringtone title if enabled in <i>"Customize alarm display"</i> settings.
     */
    private void displayRingtoneTitle() {
        final boolean silent = RingtoneUtils.RINGTONE_SILENT.equals(mAlarm.alert);
        final String title = getDataModel().getRingtoneTitle(mAlarm.alert);
        final Drawable musicIcon = silent
            ? AppCompatResources.getDrawable(this, R.drawable.ic_ringtone_silent)
            : AppCompatResources.getDrawable(this, R.drawable.ic_music_note);
        int ringtoneIconSize = (int) dpToPx(24, getDisplayMetrics());
        final int ringtoneTitleColor = SettingsDAO.getRingtoneTitleColor(getPrefs());

        if (musicIcon != null) {
            musicIcon.setTint(ringtoneTitleColor);

            if (mIsTextShadowDisplayed) {
                // Convert the drawable to a bitmap
                Bitmap iconBitmap = Bitmap.createBitmap(ringtoneIconSize, ringtoneIconSize, Bitmap.Config.ARGB_8888);
                Canvas iconCanvas = new Canvas(iconBitmap);
                musicIcon.setBounds(0, 0, ringtoneIconSize, ringtoneIconSize);
                musicIcon.draw(iconCanvas);

                // Create the alpha mask for the shadow
                Bitmap shadowBitmap = iconBitmap.extractAlpha();
                Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                shadowPaint.setColor(mShadowColor);
                shadowPaint.setMaskFilter(new BlurMaskFilter(mShadowRadius * 1.5f, BlurMaskFilter.Blur.NORMAL));

                // Create the final bitmap with space for the shadow
                int finalWidth = ringtoneIconSize + mShadowOffset;
                int finalHeight = ringtoneIconSize + mShadowOffset;
                Bitmap finalBitmap = Bitmap.createBitmap(finalWidth, finalHeight, Bitmap.Config.ARGB_8888);
                Canvas finalCanvas = new Canvas(finalBitmap);

                // Draw the blurred shadow with an offset
                finalCanvas.drawBitmap(shadowBitmap, mShadowOffset, mShadowOffset, shadowPaint);

                // Draw the normal icon on top
                finalCanvas.drawBitmap(iconBitmap, 0, 0, null);

                // Apply the result to the ImageView
                mBinding.ringtoneIcon.setImageBitmap(finalBitmap);

                mBinding.ringtoneTitle.setShadowLayer(mShadowRadius, mShadowOffset, mShadowOffset, mShadowColor);
            } else {
                mBinding.ringtoneIcon.setImageDrawable(musicIcon);
            }
        }

        mBinding.ringtoneTitle.setText(title);
        mBinding.ringtoneTitle.setTypeface(getGeneralBoldTypeface());
        mBinding.ringtoneTitle.setTextColor(ringtoneTitleColor);
        // Allow text scrolling (all other attributes are indicated in the "alarm_activity.xml" file)
        mBinding.ringtoneTitle.setSelected(true);
    }

    /**
     * Displays a confirmation message after snoozing or dismissing the alarm.
     * Optionally launches the post-alarm task (e.g., opening a website or an app)
     * just before finishing the activity.
     *
     * @param titleResId        the resource ID of the title text to display
     * @param descriptionText   the description text to display, or null if none
     * @param accessibilityText the text to be spoken by accessibility services
     * @param shouldLaunchTask  {@code true} to launch the associated task before closing, {@code false} otherwise
     */
    private void finishWithActionMessage(int titleResId, @Nullable String descriptionText, @NonNull String accessibilityText,
                                         boolean shouldLaunchTask) {

        if (SettingsDAO.isAlarmActionMessageHidden(getPrefs())) {
            if (shouldLaunchTask) {
                AlarmUtils.launchTask(this, mAlarm);
            }

            finish();
            return;
        }

        mBinding.contentView.setVisibility(GONE);

        mBinding.actionMessageView.setVisibility(VISIBLE);

        mBinding.actionTitle.setText(titleResId);
        mBinding.actionTitle.setTypeface(getGeneralBoldTypeface());
        mBinding.actionTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, mAlarmTitleFontSize);
        mBinding.actionTitle.setTextColor(mAlarmTitleColor);

        if (descriptionText != null) {
            mBinding.actionDescription.setVisibility(VISIBLE);
            mBinding.actionDescription.setTypeface(getGeneralBoldTypeface());
            mBinding.actionDescription.setText(descriptionText);
            mBinding.actionDescription.setTextSize(TypedValue.COMPLEX_UNIT_SP, mAlarmTitleFontSize);
            mBinding.actionDescription.setTextColor(mAlarmTitleColor);
        }

        mBinding.actionMessageView.setAlpha(0f);
        mBinding.actionMessageView.animate()
            .alpha(1f)
            .setDuration(ALERT_REVEAL_DURATION_MILLIS)
            .withEndAction(() -> {
                ViewCompat.setStateDescription(mBinding.actionMessageView, accessibilityText);
                mHandler.postDelayed(() -> {
                    if (shouldLaunchTask) {
                        AlarmUtils.launchTask(this, mAlarm);
                    }

                    finish();
                }, ALERT_DISMISS_DELAY_MILLIS);
            })
            .start();
    }

}
