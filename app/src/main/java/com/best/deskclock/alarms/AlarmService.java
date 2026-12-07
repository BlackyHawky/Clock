/*
 * Copyright (C) 2013 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.best.deskclock.alarms;

import static com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences;
import static com.best.deskclock.settings.PreferencesDefaultValues.VISIBLE_MATH_HARDNESS_LEVEL;
import static com.best.deskclock.settings.PreferencesDefaultValues.VISIBLE_VIBRATION_PATTERN;
import static com.best.deskclock.settings.PreferencesDefaultValues.VISIBLE_VOLUME;
import static com.best.deskclock.settings.PreferencesKeys.KEY_ADVANCED_AUDIO_PLAYBACK;
import static com.best.deskclock.settings.PreferencesKeys.KEY_AUTO_ROUTING_TO_EXTERNAL_AUDIO_DEVICE;

import android.annotation.SuppressLint;
import android.app.NotificationManager;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.hardware.camera2.CameraManager;
import android.net.Uri;
import android.os.Binder;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Vibrator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.ServiceCompat;

import com.best.deskclock.R;
import com.best.deskclock.base.AlarmAlertWakeLock;
import com.best.deskclock.data.SettingsDAO;
import com.best.deskclock.events.Events;
import com.best.deskclock.provider.Alarm;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.ringtone.RingtonePlayer;
import com.best.deskclock.utils.AlarmUtils;
import com.best.deskclock.utils.DeviceUtils;
import com.best.deskclock.utils.LogUtils;
import com.best.deskclock.utils.PermissionUtils;
import com.best.deskclock.utils.SdkUtils;
import com.best.deskclock.utils.Utils;

import java.util.Arrays;
import java.util.LinkedList;
import java.util.Queue;
import java.util.concurrent.TimeUnit;

/**
 * This service is in charge of starting/stopping the alarm. It will bring up and manage the
 * {@link AlarmActivity} as well as {@link AlarmKlaxon}.
 * <p>
 * Registers a broadcast receiver to listen for snooze/dismiss intents. The broadcast receiver
 * exits early if AlarmActivity is bound to prevent double-processing of the snooze/dismiss intents.
 */
public class AlarmService extends Service {

    /**
     * Internal action used to start firing an alarm in this service.
     */
    public static final String START_ALARM_ACTION = "com.best.deskclock.START_ALARM_ACTION";

    /**
     * Internal broadcast action listened to by {@link AlarmActivity} and {@link AlarmService}
     * (when unbound) to snooze the firing alarm.
     */
    public static final String ALARM_SNOOZE_ACTION = "com.best.deskclock.ALARM_SNOOZE";

    /**
     * Internal broadcast action listened to by {@link AlarmActivity} and {@link AlarmService}
     * to dismiss the firing alarm.
     */
    public static final String ALARM_DISMISS_ACTION = "com.best.deskclock.ALARM_DISMISS";

    /**
     * Internal broadcast action listened to by {@link AlarmActivity} and {@link AlarmService}
     * to mute the firing alarm without changing its state.
     */
    public static final String ALARM_MUTE_ACTION = "com.best.deskclock.ALARM_MUTE";

    /**
     * Public action broadcast by {@link AlarmService} when an alarm starts firing.
     * Can be intercepted by external automation apps (e.g. Tasker, MacroDroid).
     * Includes {@link #EXTRA_ALARM_ID} and {@link #EXTRA_ALARM_LABEL}.
     */
    public static final String ALARM_ALERT_ACTION = "com.best.deskclock.ALARM_ALERT";

    /**
     * Public action broadcast by {@link AlarmService} when the firing alarm stops for any reason.
     * Can be intercepted by external automation apps (e.g. Tasker, MacroDroid).
     * Includes {@link #EXTRA_ALARM_ID} and {@link #EXTRA_ALARM_LABEL}.
     */
    public static final String ALARM_DONE_ACTION = "com.best.deskclock.ALARM_DONE";

    /**
     * Internal broadcast action sent to {@link AlarmActivity} when the firing alarm stops.
     */
    public static final String ALARM_DONE_INTERNAL_ACTION = "com.best.deskclock.ALARM_DONE_INTERNAL";

    /**
     * Private action used to stop an alarm with this service.
     */
    private static final String STOP_ALARM_ACTION = "com.best.deskclock.STOP_ALARM";

    /**
     * Private action used to stop an alarm with a double vibrations when the alarm is snoozed with this service.
     */
    private static final String STOP_ALARM_WITH_DOUBLE_VIBRATION_ACTION = "com.best.deskclock.STOP_ALARM_WITH_DOUBLE_VIBRATION";

    /**
     * Private action used to stop an alarm with a single vibration when the alarm is dismissed with this service.
     */
    private static final String STOP_ALARM_WITH_SINGLE_VIBRATION_ACTION = "com.best.deskclock.STOP_ALARM_WITH_SINGLE_VIBRATION";

    /**
     * Internal broadcast action used to reset flip/shake sensors when the math challenge is canceled.
     */
    public static final String ALARM_RESET_SENSORS_ACTION = "com.best.deskclock.ALARM_RESET_SENSORS_ACTION";

    /**
     * Extra containing the parent alarm ID ({@code long}) attached to {@link #ALARM_ALERT_ACTION}
     * and {@link #ALARM_DONE_ACTION} broadcasts.
     */
    public static final String EXTRA_ALARM_ID = "com.best.deskclock.EXTRA_ALARM_ID";

    /**
     * Extra containing the alarm label ({@code String}) attached to {@link #ALARM_ALERT_ACTION}
     * and {@link #ALARM_DONE_ACTION} broadcasts.
     */
    public static final String EXTRA_ALARM_LABEL = "com.best.deskclock.EXTRA_ALARM_LABEL";

    /**
     * Constant for No action
     */
    private static final int ALARM_NO_ACTION = 0;

    /**
     * Constant for Snooze
     */
    private static final int ALARM_SNOOZE = 1;

    /**
     * Constant for Dismiss
     */
    private static final int ALARM_DISMISS = 2;

    /**
     * Constant for Mute
     */
    private static final int ALARM_MUTE = 3;

    /**
     * Binder given to {@link AlarmActivity}.
     */
    private final IBinder mBinder = new Binder();

    /**
     * Whether the service is currently bound to {@link AlarmActivity}
     */
    private boolean mIsBound = false;

    /**
     * Whether the internal actions broadcast receiver is currently registered.
     */
    private boolean mIsRegistered = false;

    /**
     * Whether an instance of {@link AlarmService} is currently running.
     */
    private static volatile boolean sIsRunning = false;

    private SharedPreferences mPrefs;
    private String mMathHardnessLevel;
    private boolean mIsPerAlarmMathHardnessLevelDisabled;
    private Vibrator mVibrator;
    private CameraManager mCameraManager;
    private String mCameraId;
    private boolean mFlashState = false;
    private boolean mIsFlashActive = false;
    private boolean mIsUserFlashlightOn = false;
    private boolean mIsTorchStateKnown = false;
    private CameraManager.TorchCallback mTorchCallback;
    private Handler mHandler;
    private Runnable mFlashRunnable;

    private final Queue<Long> mPendingAlarmIds = new LinkedList<>();
    private AlarmInstance mCurrentAlarm = null;
    // Cover screen launch still waiting for the hinge angle or display state, null if none.
    @Nullable
    private CoverScreenAlarmLauncher.PendingLaunch mCoverScreenLaunch;

    private final SharedPreferences.OnSharedPreferenceChangeListener mPrefListener =
        (sharedPreferences, key) -> {
            if (KEY_ADVANCED_AUDIO_PLAYBACK.equals(key) || KEY_AUTO_ROUTING_TO_EXTERNAL_AUDIO_DEVICE.equals(key)) {
                boolean enabled = SettingsDAO.isAutoRoutingToExternalAudioDevice(sharedPreferences);
                AlarmKlaxon.setAutoRoutingEnabled(enabled);
            }
        };

    private final BroadcastReceiver mActionsReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(@NonNull Context context, @NonNull Intent intent) {
            final String action = intent.getAction();
            LogUtils.i("AlarmService received intent %s", action);
            if (mCurrentAlarm == null || mCurrentAlarm.mAlarmState != AlarmInstance.FIRED_STATE) {
                LogUtils.i("No valid firing alarm");
                return;
            }

            if (mIsBound && !ALARM_RESET_SENSORS_ACTION.equals(action)) {
                LogUtils.i("AlarmActivity bound; AlarmService no-op");
                return;
            }

            if ((ALARM_SNOOZE_ACTION.equals(action) || ALARM_DISMISS_ACTION.equals(action))
                && AlarmUtils.hasMathMission(context, mCurrentAlarm, mMathHardnessLevel, mIsPerAlarmMathHardnessLevelDisabled)) {
                LogUtils.i("Math challenge required; ignoring %s", action);
                return;
            }

            if (action != null) {
                switch (action) {
                    case ALARM_RESET_SENSORS_ACTION -> {
                        LogUtils.i("Resetting sensors because math challenge was cancelled");
                        if (mFlipListener != null) {
                            mFlipListener.reset();
                        }

                        if (mShakeListener != null) {
                            mShakeListener.reset();
                        }
                    }

                    case ALARM_SNOOZE_ACTION -> {
                        // Set the alarm state to snooze.
                        // If this broadcast receiver is handling the snooze intent then AlarmActivity
                        // must not be showing, so always show snooze toast.
                        AlarmStateManager.setSnoozeState(context, mPrefs, mCurrentAlarm, true);
                        Events.sendAlarmEvent(R.string.action_snooze, R.string.label_intent);
                    }

                    case ALARM_DISMISS_ACTION -> {
                        // Set the alarm state to dismissed.
                        AlarmStateManager.deleteInstanceAndUpdateParent(context, mPrefs, mCurrentAlarm, true);
                        Events.sendAlarmEvent(R.string.action_dismiss, R.string.label_intent);

                        Alarm alarm = Alarm.getAlarm(context.getContentResolver(), mCurrentAlarm.mAlarmId);
                        if (alarm != null) {
                            AlarmUtils.launchTask(context, alarm);
                        }
                    }

                    case ALARM_MUTE_ACTION -> {
                        stopAlarmKlaxon();
                        stopFlash();
                        Events.sendAlarmEvent(R.string.action_mute, R.string.label_intent);
                    }
                }
            }
        }
    };

    private SensorManager mSensorManager;
    private int mFlipAction;
    private final ResettableSensorEventListener mFlipListener = new ResettableSensorEventListener() {
        // Accelerometers are not quite accurate.
        private static final float GRAVITY_UPPER_THRESHOLD = 1.3f * SensorManager.STANDARD_GRAVITY;
        private static final float GRAVITY_LOWER_THRESHOLD = 0.7f * SensorManager.STANDARD_GRAVITY;
        private static final int SENSOR_SAMPLES = 3;
        private final boolean[] mSamples = new boolean[SENSOR_SAMPLES];
        private boolean mStopped;
        private boolean mWasFaceUp;
        private int mSampleIndex;

        @Override
        public void onAccuracyChanged(@NonNull Sensor sensor, int acc) {
        }

        @Override
        public void reset() {
            mWasFaceUp = false;
            mStopped = false;
            Arrays.fill(mSamples, false);
        }

        private boolean filterSamples() {
            boolean allPass = true;
            for (boolean sample : mSamples) {
                allPass = allPass && sample;
            }

            return allPass;
        }

        @Override
        public void onSensorChanged(@NonNull SensorEvent event) {
            // Add a sample overwriting the oldest one. Several samples are used to avoid
            // the erroneous values the sensor sometimes returns.
            float z = event.values[2];

            if (mStopped) {
                return;
            }

            if (!mWasFaceUp) {
                // Check if its face up enough.
                mSamples[mSampleIndex] = (z > GRAVITY_LOWER_THRESHOLD) &&
                    (z < GRAVITY_UPPER_THRESHOLD);

                // Face up
                if (filterSamples()) {
                    mWasFaceUp = true;
                    Arrays.fill(mSamples, false);
                }
            } else {
                // Check if its face down enough.
                mSamples[mSampleIndex] = (z < -GRAVITY_LOWER_THRESHOLD) &&
                    (z > -GRAVITY_UPPER_THRESHOLD);

                // Face down
                if (filterSamples()) {
                    mStopped = true;
                    handleAction(mFlipAction);
                }
            }

            mSampleIndex = ((mSampleIndex + 1) % SENSOR_SAMPLES);
        }
    };

    private int mShakeAction;
    private final ResettableSensorEventListener mShakeListener = new ResettableSensorEventListener() {
        private static final int BUFFER = 5;
        private final float[] gravity = new float[3];
        private float average = 0;
        private int fill = 0;
        private boolean mStopped;
        private boolean mInitialized = false;

        @Override
        public void onAccuracyChanged(@NonNull Sensor sensor, int acc) {
        }

        @Override
        public void reset() {
            mStopped = false;
            mInitialized = false;
            average = 0;
            fill = 0;
            Arrays.fill(gravity, 0f);
        }

        public void onSensorChanged(@NonNull SensorEvent event) {
            if (mStopped) {
                return;
            }

            // On the first pass, capture the actual gravity and ignore the calculation.
            if (!mInitialized) {
                gravity[0] = event.values[0];
                gravity[1] = event.values[1];
                gravity[2] = event.values[2];
                mInitialized = true;
                return;
            }

            final float alpha = 0.8F;

            for (int i = 0; i < 3; i++) {
                gravity[i] = alpha * gravity[i] + (1 - alpha) * event.values[i];
            }

            float x = event.values[0] - gravity[0];
            float y = event.values[1] - gravity[1];
            float z = event.values[2] - gravity[2];

            float sensitivity = SettingsDAO.getShakeIntensity(mPrefs);

            if (fill <= BUFFER) {
                average += Math.abs(x) + Math.abs(y) + Math.abs(z);
                fill++;
            } else {
                if (average / BUFFER >= sensitivity) {
                    mStopped = true;
                    handleAction(mShakeAction);
                }
                average = 0;
                fill = 0;
            }
        }
    };

    @Nullable
    @Override
    public IBinder onBind(@NonNull Intent intent) {
        mIsBound = true;
        return mBinder;
    }

    @Override
    public boolean onUnbind(@NonNull Intent intent) {
        mIsBound = false;
        return super.onUnbind(intent);
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    @Override
    public void onCreate() {
        super.onCreate();

        sIsRunning = true;

        mPrefs = getDefaultSharedPreferences(this);

        mPrefs.registerOnSharedPreferenceChangeListener(mPrefListener);

        mMathHardnessLevel = SettingsDAO.getAlarmMathHardnessLevel(mPrefs);
        mIsPerAlarmMathHardnessLevelDisabled = !SettingsDAO.getAlarmFeaturesToDisplay(mPrefs).contains(VISIBLE_MATH_HARDNESS_LEVEL);

        // Setup for flip and shake actions
        mFlipAction = SettingsDAO.getFlipAction(mPrefs);
        mShakeAction = SettingsDAO.getShakeAction(mPrefs);

        if (mFlipAction != ALARM_NO_ACTION || mShakeAction != ALARM_NO_ACTION) {
            mSensorManager = getApplicationContext().getSystemService(SensorManager.class);
        }

        // Register the broadcast receiver
        final IntentFilter filter = new IntentFilter(ALARM_SNOOZE_ACTION);
        filter.addAction(ALARM_DISMISS_ACTION);
        filter.addAction(ALARM_MUTE_ACTION);
        filter.addAction(ALARM_RESET_SENSORS_ACTION);

        if (SdkUtils.isAtLeastAndroid13()) {
            registerReceiver(mActionsReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(mActionsReceiver, filter);
        }

        mIsRegistered = true;

        mVibrator = getApplicationContext().getSystemService(Vibrator.class);
    }

    @Override
    public int onStartCommand(@Nullable Intent intent, int flags, int startId) {
        LogUtils.v("AlarmService.onStartCommand() with %s", intent);

        if (intent == null) {
            return Service.START_NOT_STICKY;
        }

        final Uri dataUri = intent.getData();
        final String action = intent.getAction();

        if (dataUri == null || action == null) {
            LogUtils.e("AlarmService started with missing data URI or action");
            if (mCurrentAlarm == null) {
                AlarmAlertWakeLock.releaseCpuLock();
                stopSelf();
            }
            return Service.START_NOT_STICKY;
        }

        final long instanceId = AlarmInstance.getId(dataUri);

        switch (action) {
            case START_ALARM_ACTION -> {
                final AlarmInstance instance = AlarmInstance.getInstance(getContentResolver(), instanceId);

                if (instance == null) {
                    LogUtils.e("No instance found to start alarm: %d", instanceId);

                    if (mCurrentAlarm == null) {
                        AlarmAlertWakeLock.releaseCpuLock();
                        stopSelf();
                    }
                    break;
                }

                if (mCurrentAlarm != null && mCurrentAlarm.mId == instanceId) {
                    LogUtils.e("Alarm already started for instance: %d", instanceId);
                    break;
                }

                startAlarm(instance);
            }

            case STOP_ALARM_ACTION -> {
                if (mCurrentAlarm == null) {
                    stopSelf();
                    break;
                }

                if (mCurrentAlarm.mId != instanceId) {
                    LogUtils.e("Can't stop alarm for instance: %d because current alarm is: %d", instanceId, mCurrentAlarm.mId);
                    break;
                }

                stopCurrentAlarm();
            }

            case STOP_ALARM_WITH_DOUBLE_VIBRATION_ACTION -> {
                if (mCurrentAlarm == null) {
                    stopSelf();
                    break;
                }

                if (mCurrentAlarm.mId != instanceId) {
                    LogUtils.e("Can't perform double vibration and stop alarm for instance: %d because current alarm is: %d",
                        instanceId, mCurrentAlarm.mId);
                    break;
                }

                LogUtils.v("AlarmService.stop with double vibration");

                stopCurrentAlarm();

                // Double vibration
                Utils.executeVibrations(mVibrator, new long[]{300, 200, 100, 500}, -1);
            }

            case STOP_ALARM_WITH_SINGLE_VIBRATION_ACTION -> {
                if (mCurrentAlarm == null) {
                    stopSelf();
                    break;
                }

                if (mCurrentAlarm.mId != instanceId) {
                    LogUtils.e("Can't perform single vibration and stop alarm for instance: %d because current alarm is: %d",
                        instanceId, mCurrentAlarm.mId);
                    break;
                }

                LogUtils.v("AlarmService.stop with single vibration");

                stopCurrentAlarm();

                // Single vibration
                Utils.executeVibrations(mVibrator, new long[]{300, 500}, -1);
            }

            case ALARM_MUTE_ACTION -> {
                // Stop hardware without changing the alarm state
                stopAlarmKlaxon();
                stopFlash();
            }
        }

        return Service.START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        LogUtils.v("AlarmService.onDestroy() called");

        sIsRunning = false;

        if (mPrefs != null) {
            mPrefs.unregisterOnSharedPreferenceChangeListener(mPrefListener);
        }

        mPendingAlarmIds.clear();

        if (mCurrentAlarm != null) {
            cleanupCurrentAlarm();
        }

        cancelCoverScreenLaunch();

        stopFlash();

        if (mCameraManager != null && mTorchCallback != null) {
            mCameraManager.unregisterTorchCallback(mTorchCallback);
        }

        if (mIsRegistered) {
            unregisterReceiver(mActionsReceiver);
            mIsRegistered = false;
        }

        AlarmAlertWakeLock.releaseCpuLock();

        super.onDestroy();
    }

    /**
     * @return {@code true} if the given instance is not the alarm ringing now; {@code false} otherwise.
     * Used by the delayed cover screen launch. Main thread only.
     */
    boolean isNotFiring(long instanceId) {
        return mCurrentAlarm == null || mCurrentAlarm.mId != instanceId;
    }

    private void startAlarm(@NonNull AlarmInstance instance) {
        LogUtils.v("AlarmService.start with instance: " + instance.mId);
        if (mCurrentAlarm != null) {
            if (mCurrentAlarm.mId == instance.mId) {
                return;
            }

            LogUtils.i("An alarm is already ringing. Adding instance %d to the queue.", instance.mId);
            if (!mPendingAlarmIds.contains(instance.mId)) {
                mPendingAlarmIds.offer(instance.mId);
            }

            return;
        }

        AlarmAlertWakeLock.acquireCpuWakeLock(this);

        mCurrentAlarm = instance;
        // A snoozed alarm rings again with the same id, so let its alarm screens handle it again.
        AlarmActivity.onInstanceFired(instance.mId);

        disableDNDIfNeeded(this, instance);

        AlarmNotifications.showAlarmNotification(
            this, mCurrentAlarm, SettingsDAO.getLanguageCode(mPrefs), SettingsDAO.getGlobalIntentId(mPrefs));

        // Experimental: open AlarmActivity on the cover screen of a folded flip phone.
        mCoverScreenLaunch = CoverScreenAlarmLauncher.launchIfFolded(this, mCurrentAlarm);

        RingtonePlayer.Config playerConfig = new RingtonePlayer.Config(
            SettingsDAO.isAutoRoutingToExternalAudioDevice(mPrefs),
            SettingsDAO.shouldUseCustomMediaVolume(mPrefs),
            SettingsDAO.getExternalAudioDeviceVolumeValue(mPrefs)
        );

        AlarmKlaxon.Config klaxonConfig = new AlarmKlaxon.Config(
            SettingsDAO.isAdvancedAudioPlaybackEnabled(mPrefs),
            SettingsDAO.getAlarmFeaturesToDisplay(mPrefs).contains(VISIBLE_VOLUME),
            SettingsDAO.getVibrationStartDelay(mPrefs),
            SettingsDAO.getAlarmFeaturesToDisplay(mPrefs).contains(VISIBLE_VIBRATION_PATTERN),
            SettingsDAO.getVibrationPattern(mPrefs),
            playerConfig
        );

        AlarmKlaxon.start(klaxonConfig, mCurrentAlarm);

        if (mCurrentAlarm.mFlash) {
            setupFlashIfNeeded();

            if (mIsTorchStateKnown) {
                if (mIsUserFlashlightOn) {
                    LogUtils.v("Flashlight is already on by user. Bypassing alarm flash.");
                    mIsFlashActive = false;
                } else {
                    startFlash();
                }
            }
        } else {
            mIsFlashActive = false;
        }

        Intent intent = new Intent(ALARM_ALERT_ACTION)
            .addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            .putExtra(EXTRA_ALARM_ID, mCurrentAlarm.mAlarmId != null ? mCurrentAlarm.mAlarmId : Alarm.INVALID_ID)
            .putExtra(EXTRA_ALARM_LABEL, mCurrentAlarm.mLabel);
        sendBroadcast(intent);

        attachListeners();
    }

    private void setupFlashIfNeeded() {
        if (!DeviceUtils.hasBackFlash(this)) {
            return;
        }

        if (mTorchCallback != null) {
            return;
        }

        if (mCameraManager == null) {
            mCameraManager = getApplicationContext().getSystemService(CameraManager.class);
        }

        if (mCameraManager == null) {
            return;
        }

        mCameraId = DeviceUtils.getBackCameraId(mCameraManager);
        if (mCameraId == null) {
            return;
        }

        if (mHandler == null) {
            mHandler = new Handler(Looper.getMainLooper());
        }

        mFlashRunnable = new Runnable() {
            @Override
            public void run() {
                // Toggle flash state
                mFlashState = !mFlashState;
                DeviceUtils.toggleFlash(mCameraManager, mCameraId, mFlashState);

                // Repeat action after 500ms
                mHandler.postDelayed(this, DeviceUtils.FLASH_TOGGLE_INTERVAL_MS);
            }
        };

        mTorchCallback = new CameraManager.TorchCallback() {
            @Override
            public void onTorchModeChanged(@NonNull String cameraId, boolean enabled) {
                super.onTorchModeChanged(cameraId, enabled);
                if (mCameraId != null && mCameraId.equals(cameraId)) {
                    // Update the initial state if it is not the alarm that is causing the flash to blink.
                    if (!mIsFlashActive) {
                        mIsUserFlashlightOn = enabled;
                    }

                    if (!mIsTorchStateKnown) {
                        mIsTorchStateKnown = true;

                        if (mCurrentAlarm != null && mCurrentAlarm.mFlash && !mIsUserFlashlightOn) {
                            startFlash();
                        }
                    }
                }
            }
        };

        mCameraManager.registerTorchCallback(mTorchCallback, mHandler);
    }

    private void disableDNDIfNeeded(@NonNull Context context, @NonNull AlarmInstance instance) {
        NotificationManager notificationManager = context.getApplicationContext().getSystemService(NotificationManager.class);

        if (notificationManager == null) {
            return;
        }

        if (notificationManager.getCurrentInterruptionFilter() == NotificationManager.INTERRUPTION_FILTER_ALL) {
            LogUtils.i("DND already disabled by the alarm");
            return;
        }

        Alarm alarm = Alarm.getAlarm(context.getContentResolver(), instance.mAlarmId);

        if (alarm != null && alarm.disableDND) {
            if (PermissionUtils.isDNDPermissionEnabled(this)) {
                try {
                    notificationManager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL);
                    LogUtils.i("DND disabled by the alarm");
                } catch (SecurityException e) {
                    LogUtils.e("Permission error when disabling DND", e);
                }
            } else {
                LogUtils.w("Cannot disable DND: missing ACCESS_NOTIFICATION_POLICY permission");
            }
        }
    }

    private void startFlash() {
        if (mIsUserFlashlightOn || mIsFlashActive || mCameraId == null || !DeviceUtils.hasBackFlash(this)) {
            return;
        }

        mIsFlashActive = true;
        mFlashState = false;
        mHandler.post(mFlashRunnable);
    }

    private void stopCurrentAlarm() {
        if (mCurrentAlarm == null) {
            LogUtils.v("There is no current alarm to stop");
            stopSelf();
            return;
        }

        cleanupCurrentAlarm();

        boolean alarmStarted = false;

        while (!mPendingAlarmIds.isEmpty()) {
            Long nextId = mPendingAlarmIds.poll();

            if (nextId == null) {
                continue;
            }

            AlarmInstance next = AlarmInstance.getInstance(getContentResolver(), nextId);

            if (next != null && next.mAlarmState == AlarmInstance.FIRED_STATE) {
                LogUtils.i("Launching the pending alarm: " + nextId);
                startAlarm(next);

                alarmStarted = true;
                break;
            }
        }

        if (!alarmStarted) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
            AlarmAlertWakeLock.releaseCpuLock();
            stopSelf();
        }
    }

    private void cleanupCurrentAlarm() {
        cancelCoverScreenLaunch();

        stopFlash();

        stopAlarmKlaxon();

        // Internal: AlarmActivity is guaranteed to close (RECEIVER_NOT_EXPORTED)
        Intent internalDoneIntent = new Intent(ALARM_DONE_INTERNAL_ACTION)
            .setPackage(getPackageName())
            .addFlags(Intent.FLAG_RECEIVER_FOREGROUND);
        sendBroadcast(internalDoneIntent);

        // Public : for external automation apps (e.g. Tasker, MacroDroid)
        Intent publicDoneIntent = new Intent(ALARM_DONE_ACTION)
            .addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            .putExtra(EXTRA_ALARM_ID, mCurrentAlarm.mAlarmId != null ? mCurrentAlarm.mAlarmId : Alarm.INVALID_ID)
            .putExtra(EXTRA_ALARM_LABEL, mCurrentAlarm.mLabel);
        sendBroadcast(publicDoneIntent);

        mCurrentAlarm = null;
        detachListeners();
    }

    private void cancelCoverScreenLaunch() {
        if (mCoverScreenLaunch != null) {
            mCoverScreenLaunch.cancel();
            mCoverScreenLaunch = null;
        }
    }

    private void stopFlash() {
        if (mHandler != null && mFlashRunnable != null) {
            mHandler.removeCallbacks(mFlashRunnable);
        }

        if (mIsFlashActive && DeviceUtils.hasBackFlash(this)) {
            DeviceUtils.toggleFlash(mCameraManager, mCameraId, false);
        }

        mIsFlashActive = false;
        mFlashState = false;
    }

    private void stopAlarmKlaxon() {
        AlarmKlaxon.stop();
        AlarmKlaxon.releaseResources();
    }

    /**
     * Utility method to help stop an alarm properly. Nothing will happen, if alarm is not firing
     * or using a different instance.
     *
     * @param context  application context
     * @param instance you are trying to stop
     */
    public static void stopAlarm(@NonNull Context context, @NonNull AlarmInstance instance) {
        if (!sIsRunning) {
            return;
        }

        final Intent intent = AlarmInstance.createIntent(context, AlarmService.class, instance.mId).setAction(STOP_ALARM_ACTION);

        // We don't need a wake lock here, since we are trying to kill an alarm
        context.startService(intent);
    }

    /**
     * Utility method to help stop an alarm properly and perform a double vibration when the alarm is snoozed.
     * Nothing will happen, if alarm is not firing or using a different instance.
     *
     * @param context  application context
     * @param instance you are trying to stop
     */
    public static void stopAlarmWithDoubleVibration(@NonNull Context context, @NonNull AlarmInstance instance) {
        if (!sIsRunning) {
            return;
        }

        final Intent intent = AlarmInstance.createIntent(context, AlarmService.class, instance.mId);
        intent.setAction(STOP_ALARM_WITH_DOUBLE_VIBRATION_ACTION);

        // We don't need a wake lock here, since we are trying to kill an alarm
        context.startService(intent);
    }

    /**
     * Utility method to help stop an alarm properly and perform a single vibration when the alarm is dismissed.
     * Nothing will happen, if alarm is not firing or using a different instance.
     *
     * @param context  application context
     * @param instance you are trying to stop
     */
    public static void stopAlarmWithSingleVibration(@NonNull Context context, @NonNull AlarmInstance instance) {
        if (!sIsRunning) {
            return;
        }

        final Intent intent = AlarmInstance.createIntent(context, AlarmService.class, instance.mId);
        intent.setAction(STOP_ALARM_WITH_SINGLE_VIBRATION_ACTION);

        // We don't need a wake lock here, since we are trying to kill an alarm
        context.startService(intent);
    }

    private void attachListeners() {
        if (mSensorManager == null) {
            return;
        }

        if (mFlipAction != ALARM_NO_ACTION) {
            mFlipListener.reset();
            mSensorManager.registerListener(mFlipListener,
                mSensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER),
                SensorManager.SENSOR_DELAY_NORMAL, 0);
        }

        if (mShakeAction != ALARM_NO_ACTION) {
            mShakeListener.reset();
            mSensorManager.registerListener(mShakeListener,
                mSensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER),
                SensorManager.SENSOR_DELAY_GAME, (int) TimeUnit.MILLISECONDS.toMicros(50)); // Batch every 50 milliseconds
        }
    }

    private void detachListeners() {
        if (mSensorManager == null) {
            return;
        }

        if (mFlipAction != ALARM_NO_ACTION) {
            mSensorManager.unregisterListener(mFlipListener);
        }
        if (mShakeAction != ALARM_NO_ACTION) {
            mSensorManager.unregisterListener(mShakeListener);
        }
    }

    private void handleAction(int action) {
        if ((action == ALARM_SNOOZE || action == ALARM_DISMISS)
            && AlarmUtils.hasMathMission(this, mCurrentAlarm, mMathHardnessLevel, mIsPerAlarmMathHardnessLevelDisabled)) {

            // If a math challenge is required, flipping or shaking the device should open the Dialog of that challenge
            // before dismissing/snoozing the alarm.
            if (mIsBound) {
                final Intent requestIntent = new Intent(action == ALARM_SNOOZE ? ALARM_SNOOZE_ACTION : ALARM_DISMISS_ACTION);
                requestIntent.setPackage(getPackageName());
                requestIntent.addFlags(Intent.FLAG_RECEIVER_FOREGROUND);
                sendBroadcast(requestIntent);
            } else {
                LogUtils.i("Screen not ready yet. Resetting sensors.");
                mFlipListener.reset();
                mShakeListener.reset();
            }

            return;
        }

        switch (action) {
            case ALARM_SNOOZE -> {
                Intent snoozeIntent = AlarmStateManager.createStateChangeIntent(
                    this,
                    mCurrentAlarm,
                    AlarmStateManager.ALARM_SNOOZE_TAG,
                    AlarmInstance.SNOOZE_STATE,
                    SettingsDAO.getGlobalIntentId(mPrefs)
                );

                snoozeIntent.addFlags(Intent.FLAG_RECEIVER_FOREGROUND);

                sendBroadcast(snoozeIntent);
            }

            case ALARM_DISMISS -> {
                Intent dismissIntent = AlarmStateManager.createStateChangeIntent(
                    this,
                    mCurrentAlarm,
                    AlarmStateManager.ALARM_DISMISS_TAG,
                    AlarmInstance.DISMISSED_STATE,
                    SettingsDAO.getGlobalIntentId(mPrefs)
                );

                dismissIntent.addFlags(Intent.FLAG_RECEIVER_FOREGROUND);

                sendBroadcast(dismissIntent);

                Alarm alarm = Alarm.getAlarm(getContentResolver(), mCurrentAlarm.mAlarmId);
                if (alarm != null) {
                    AlarmUtils.launchTask(this, alarm);
                }
            }

            case ALARM_MUTE -> {
                stopAlarmKlaxon();
                stopFlash();
            }
        }
    }

    private interface ResettableSensorEventListener extends SensorEventListener {
        void reset();
    }
}
