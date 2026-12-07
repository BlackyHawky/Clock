/*
 * Copyright (C) 2015 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.best.deskclock.timer;

import static android.view.View.GONE;
import static android.view.View.INVISIBLE;
import static android.view.View.VISIBLE;
import static androidx.core.util.TypedValueCompat.dpToPx;
import static com.best.deskclock.settings.PreferencesDefaultValues.DEFAULT_BLUR_INTENSITY;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ActivityInfo;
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
import android.media.session.MediaSession;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.graphics.Insets;
import androidx.core.view.WindowInsetsCompat;
import androidx.transition.TransitionManager;

import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.base.BaseActivity;
import com.best.deskclock.data.SettingsDAO;
import com.best.deskclock.data.Timer;
import com.best.deskclock.data.TimerListener;
import com.best.deskclock.databinding.ExpiredTimersActivityBinding;
import com.best.deskclock.databinding.TimerItemBinding;
import com.best.deskclock.databinding.TimerItemCompactBinding;
import com.best.deskclock.uidata.UiConfig;
import com.best.deskclock.utils.AnimatorUtils;
import com.best.deskclock.utils.DeviceUtils;
import com.best.deskclock.utils.InsetsUtils;
import com.best.deskclock.utils.LogUtils;
import com.best.deskclock.utils.RingtoneUtils;
import com.best.deskclock.utils.SdkUtils;
import com.best.deskclock.utils.ThemeUtils;
import com.best.deskclock.utils.Utils;

import java.io.File;
import java.util.List;

/**
 * This activity is designed to be shown over the lock screen. As such, it displays the expired
 * timers and a single button to reset them all. Each expired timer can also be reset to one minute
 * with a button in the user interface. All other timer operations are disabled in this activity.
 */
public class ExpiredTimersActivity extends BaseActivity implements SensorEventListener {

    private ExpiredTimersActivityBinding mBinding;

    private UiConfig.CardStyle mCardStyleConfig;
    private String mTimerFontPath;
    private Typeface mTimerTimeTypeface;
    private boolean mAreTimerButtonPositionsInverted;
    private boolean mIsIndicatorStateDisplayed;
    private int mColorPaused;
    private int mColorRunning;
    private int mColorExpired;
    private int mColorMissed;
    private int mMargin10;
    private int mMargin2;
    private long mActivityStartTime;
    private MediaSession mMediaSession;
    private SensorManager mSensorManager;
    private Sensor mProximitySensor;
    private boolean mShouldLockTimerButtons;
    private boolean mPowerBtnReceiverRegistered = false;

    /**
     * Scheduled to update the timers while at least one is expired.
     */
    private final Runnable mTimeUpdateRunnable = new TimeUpdateRunnable();

    /**
     * Updates the timers displayed in this activity as the backing data changes.
     */
    private final TimerListener mTimerChangeWatcher = new TimerChangeWatcher();

    /**
     * The scene root for transitions when expired timers are added/removed from this container.
     */
    private ViewGroup mExpiredTimersScrollView;

    private final BroadcastReceiver mPowerBtnReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(@NonNull Context context, @NonNull Intent intent) {
            if (intent.getAction() != null) {
                if (intent.getAction().equals(Intent.ACTION_SCREEN_OFF)) {
                    // Ignore immediate screen-off events to prevent the proximity sensor from instantly dismissing
                    // the timer if the device wakes up in a pocket or face down.
                    if (Utils.elapsedRealtime() - mActivityStartTime < DeviceUtils.POWER_BUTTON_ACTIVATION_DELAY) {
                        LogUtils.v("Ignored ACTION_SCREEN_OFF due to grace period.");
                        return;
                    }

                    getDataModel().resetOrDeleteExpiredTimers(R.string.label_hardware_button);
                }
            }
        }
    };

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        mActivityStartTime = Utils.elapsedRealtime();

        mBinding = ExpiredTimersActivityBinding.inflate(getLayoutInflater());

        mCardStyleConfig = getCardStyleConfig();

        mShouldLockTimerButtons = SettingsDAO.shouldLockTimerButtonsWithProximitySensor(getPrefs());
        mTimerFontPath = SettingsDAO.getTimerDurationFont(getPrefs());
        mAreTimerButtonPositionsInverted = SettingsDAO.areTimerButtonPositionsInverted(getPrefs());
        mIsIndicatorStateDisplayed = SettingsDAO.isTimerStateIndicatorDisplayed(getPrefs());
        mColorPaused = SettingsDAO.getPausedTimerIndicatorColor(getPrefs());
        mColorRunning = SettingsDAO.getRunningTimerIndicatorColor(getPrefs());
        mColorExpired = SettingsDAO.getExpiredTimerIndicatorColor(getPrefs());
        mColorMissed = SettingsDAO.getMissedTimerIndicatorColor(getPrefs());
        mMargin10 = (int) dpToPx(10, getDisplayMetrics());
        mMargin2 = (int) dpToPx(2, getDisplayMetrics());

        // Register Power button (screen off) intent receiver
        if (SettingsDAO.isExpiredTimerResetWithPowerButton(getPrefs())) {
            IntentFilter powerFilter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
            if (SdkUtils.isAtLeastAndroid13()) {
                registerReceiver(mPowerBtnReceiver, powerFilter, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(mPowerBtnReceiver, powerFilter);
            }

            mPowerBtnReceiverRegistered = true;
        }

        mSensorManager = getApplicationContext().getSystemService(SensorManager.class);

        if (mSensorManager != null) {
            mProximitySensor = mSensorManager.getDefaultSensor(Sensor.TYPE_PROXIMITY);
        }

        initHeadphonesButton();

        final List<Timer> expiredTimers = getExpiredTimers();

        // If no expired timers, finish
        if (expiredTimers.isEmpty()) {
            LogUtils.i("No expired timers, skipping display.");
            finish();
            return;
        }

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

        getWindow().setBackgroundDrawable(new ColorDrawable(ThemeUtils.getNightBackgroundColor(this, getActiveAccentColor())));

        if (mBinding.expiredTimersScrollVertical != null) {
            mExpiredTimersScrollView = mBinding.expiredTimersScrollVertical;
        } else {
            mExpiredTimersScrollView = mBinding.expiredTimersScrollHorizontal;
        }

        if (SettingsDAO.isTimerRingtoneTitleDisplayed(getPrefs())) {
            displayRingtoneTitle(expiredTimers);
            mBinding.ringtoneLayout.setVisibility(VISIBLE);
        }

        initTimerBackground();

        // Create views for each of the expired timers.
        for (Timer timer : expiredTimers) {
            addTimer(timer);
        }

        ThemeUtils.hideSystemBars(getWindow(), getWindow().getDecorView());

        applyWindowInsets();

        // Update views in response to timer data changes.
        getDataModel().addTimerListener(mTimerChangeWatcher);
    }

    @Override
    protected void onResume() {
        super.onResume();

        if (mShouldLockTimerButtons) {
            if (mSensorManager != null && mProximitySensor != null) {
                mSensorManager.registerListener(this, mProximitySensor, SensorManager.SENSOR_DELAY_NORMAL);
            }
        }

        startUpdatingTime();
    }

    @Override
    protected void onPause() {
        super.onPause();

        if (mSensorManager != null && mProximitySensor != null) {
            mSensorManager.unregisterListener(this, mProximitySensor);
        }

        stopUpdatingTime();
    }

    @Override
    public void onDestroy() {
        if (mPowerBtnReceiverRegistered) {
            unregisterReceiver(mPowerBtnReceiver);
            mPowerBtnReceiverRegistered = false;
        }

        getDataModel().removeTimerListener(mTimerChangeWatcher);

        mTimerTimeTypeface = null;

        mExpiredTimersScrollView = null;

        mBinding = null;

        if (mMediaSession != null) {
            mMediaSession.setActive(false);
            mMediaSession.release();
            mMediaSession = null;
        }

        super.onDestroy();
    }

    @Override
    public boolean dispatchKeyEvent(@NonNull KeyEvent event) {
        switch (event.getKeyCode()) {
            case KeyEvent.KEYCODE_VOLUME_UP,
                 KeyEvent.KEYCODE_VOLUME_DOWN,
                 KeyEvent.KEYCODE_VOLUME_MUTE,
                 KeyEvent.KEYCODE_CAMERA,
                 KeyEvent.KEYCODE_FOCUS -> {
                if (SettingsDAO.isExpiredTimerResetWithVolumeButtons(getPrefs())) {
                    if (event.getAction() == KeyEvent.ACTION_UP) {
                        getDataModel().resetOrDeleteExpiredTimers(R.string.label_hardware_button);
                    }
                    return true;
                }
            }

            case KeyEvent.KEYCODE_HEADSETHOOK -> {
                if (SettingsDAO.isExpiredTimerResetWithHeadphonesButton(getPrefs())) {
                    if (event.getAction() == KeyEvent.ACTION_UP) {
                        getDataModel().resetOrDeleteExpiredTimers(R.string.label_hardware_button);
                    }
                    return true;
                }
            }
        }

        return super.dispatchKeyEvent(event);
    }

    @Override
    public void onSensorChanged(@NonNull SensorEvent event) {
        if (!mShouldLockTimerButtons) {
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
            null,
            getTimerTypeface(),
            null,
            null
        );
    }

    private void initTimerBackground() {
        final boolean isTransparent = SettingsDAO.isTimerBackgroundTransparent(getPrefs());
        final String imagePath = SettingsDAO.getTimerBackgroundImage(getPrefs());

        if (isTransparent) {
            mBinding.timerBackgroundImage.setVisibility(View.GONE);
            getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            return;
        }

        if (TextUtils.isEmpty(imagePath)) {
            mBinding.timerBackgroundImage.setVisibility(View.GONE);
            return;
        }

        final float blurIntensity = SettingsDAO.getTimerBlurIntensity(getPrefs());

        mBinding.timerBackgroundImage.setVisibility(View.GONE);

        AppExecutors.getBackgroundPool().execute(() -> {
            File imageFile = new File(imagePath);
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
                    mBinding.timerBackgroundImage.setVisibility(View.VISIBLE);
                    mBinding.timerBackgroundImage.setImageBitmap(finalBitmap);

                    if (SdkUtils.isAtLeastAndroid12() && blurIntensity != DEFAULT_BLUR_INTENSITY) {
                        RenderEffect blur = RenderEffect.createBlurEffect(blurIntensity, blurIntensity, Shader.TileMode.CLAMP);
                        mBinding.timerBackgroundImage.setRenderEffect(blur);
                    }
                } else {
                    LogUtils.e("Image file not found or Bitmap null for path: " + imagePath);
                }
            });
        });
    }

    private void initHeadphonesButton() {
        boolean isAutoRouting = SettingsDAO.isAutoRoutingToExternalAudioDevice(getPrefs());
        boolean isExpiredTimerResetWithHeadphonesButton = SettingsDAO.isExpiredTimerResetWithHeadphonesButton(getPrefs());

        if (isAutoRouting && isExpiredTimerResetWithHeadphonesButton) {
            mMediaSession = RingtoneUtils.createMediaSession(this, "TimerMediaSession", () ->
                getDataModel().resetOrDeleteExpiredTimers(R.string.label_hardware_button)
            );
        }
    }

    /**
     * This method adjusts the space occupied by system elements (such as the status bar,
     * navigation bar or screen notch) and adjust the display of the application interface
     * accordingly.
     */
    private void applyWindowInsets() {
        InsetsUtils.doOnApplyWindowInsets(mExpiredTimersScrollView, (v, insets) -> {
            // Get the system bar and notch insets
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());

            v.setPadding(bars.left, bars.top, bars.right, 0);
        });
    }

    /**
     * Display ringtone title if enabled in Timer settings.
     */
    private void displayRingtoneTitle(@NonNull List<Timer> expiredTimers) {
        Uri ringtoneUri = TimerKlaxon.getCurrentRingtoneUri();

        if (ringtoneUri == null && !expiredTimers.isEmpty()) {
            ringtoneUri = expiredTimers.get(expiredTimers.size() - 1).getRingtoneUri();
        }

        if (ringtoneUri == null) {
            ringtoneUri = getDataModel().getTimerRingtoneUri();
        }

        final String title = getDataModel().getDefaultTimerRingtoneUri().equals(ringtoneUri)
            ? getString(R.string.default_timer_ringtone_title)
            : getDataModel().getRingtoneTitle(ringtoneUri);

        final Drawable iconRingtone = RingtoneUtils.RINGTONE_SILENT.equals(ringtoneUri)
            ? AppCompatResources.getDrawable(this, R.drawable.ic_ringtone_silent)
            : AppCompatResources.getDrawable(this, R.drawable.ic_music_note);
        int iconRingtoneSize = (int) dpToPx(24, getDisplayMetrics());

        final int ringtoneTitleColor = SettingsDAO.getTimerRingtoneTitleColor(getPrefs());
        final int shadowOffset = SettingsDAO.getTimerShadowOffset(getPrefs());
        final float shadowRadius = shadowOffset * 0.5f;
        final int shadowColor = SettingsDAO.getTimerShadowColor(getPrefs());

        if (iconRingtone != null) {
            iconRingtone.setTint(ringtoneTitleColor);

            if (SettingsDAO.isTimerTextShadowDisplayed(getPrefs())) {
                // Convert the drawable to a bitmap
                Bitmap iconBitmap = Bitmap.createBitmap(iconRingtoneSize, iconRingtoneSize, Bitmap.Config.ARGB_8888);
                Canvas iconCanvas = new Canvas(iconBitmap);
                iconRingtone.setBounds(0, 0, iconRingtoneSize, iconRingtoneSize);
                iconRingtone.draw(iconCanvas);

                // Create the alpha mask for the shadow
                Bitmap shadowBitmap = iconBitmap.extractAlpha();
                Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                shadowPaint.setColor(shadowColor);
                shadowPaint.setMaskFilter(new BlurMaskFilter(shadowRadius * 1.5f, BlurMaskFilter.Blur.NORMAL));

                // Create the final bitmap with space for the shadow
                int finalWidth = iconRingtoneSize + shadowOffset;
                int finalHeight = iconRingtoneSize + shadowOffset;
                Bitmap finalBitmap = Bitmap.createBitmap(finalWidth, finalHeight, Bitmap.Config.ARGB_8888);
                Canvas finalCanvas = new Canvas(finalBitmap);

                // Draw the blurred shadow with an offset
                finalCanvas.drawBitmap(shadowBitmap, shadowOffset, shadowOffset, shadowPaint);

                // Draw the normal icon on top
                finalCanvas.drawBitmap(iconBitmap, 0, 0, null);

                // Apply the result to the ImageView
                mBinding.ringtoneIcon.setImageBitmap(finalBitmap);

                mBinding.ringtoneTitle.setShadowLayer(shadowRadius, shadowOffset, shadowOffset, shadowColor);
            } else {
                mBinding.ringtoneIcon.setImageDrawable(iconRingtone);
            }
        }

        mBinding.ringtoneTitle.setText(title);
        mBinding.ringtoneTitle.setTypeface(getGeneralBoldTypeface());
        mBinding.ringtoneTitle.setTextColor(ringtoneTitleColor);
        // Allow text scrolling (all other attributes are indicated in the "expired_timers_activity.xml" file)
        mBinding.ringtoneTitle.setSelected(true);
    }

    /**
     * Post the first runnable to update times within the UI. It will reschedule itself as needed.
     */
    private void startUpdatingTime() {
        // Ensure only one copy of the runnable is ever scheduled by first stopping updates.
        stopUpdatingTime();
        mBinding.expiredTimersList.post(mTimeUpdateRunnable);
    }

    /**
     * Remove the runnable that updates times within the UI.
     */
    private void stopUpdatingTime() {
        mBinding.expiredTimersList.removeCallbacks(mTimeUpdateRunnable);
    }

    /**
     * Create and add a new view that corresponds with the given {@code timer}.
     */
    private void addTimer(@NonNull Timer timer) {
        TransitionManager.beginDelayedTransition(mExpiredTimersScrollView);

        final int timerId = timer.getId();
        final boolean isCompact = SettingsDAO.isCompactTimersDisplayed(getPrefs()) && !SettingsDAO.isSingleTimerModeEnabled(getPrefs());
        final boolean useCompactLayout = isPortrait() && isCompact;
        UiConfig.Fonts fonts = getFontsConfig();
        Typeface timerFont = fonts.timerFont() != null ? fonts.timerFont() : fonts.bold();

        final BaseTimerItem timerView;
        final TextView labelView;
        final View addTimeButton;
        final View resetButton;
        final View playPauseButton;
        final View stopButton;

        if (useCompactLayout) {
            TimerItemCompactBinding compactBinding = TimerItemCompactBinding.inflate(
                getLayoutInflater(), mBinding.expiredTimersList, false);

            TimerItemCompact compactView = compactBinding.getRoot();
            compactView.setButtonPosition(mAreTimerButtonPositionsInverted, isRtl());

            timerView = compactView;
            labelView = compactBinding.timerLabel;
            addTimeButton = compactBinding.timerAddTimeButton;
            resetButton = compactBinding.resetButton;
            playPauseButton = compactBinding.playPauseButton;
            stopButton = compactBinding.stopButton;
        } else {
            TimerItemBinding normalBinding = TimerItemBinding.inflate(
                getLayoutInflater(), mBinding.expiredTimersList, false);

            TimerItem normalView = normalBinding.getRoot();
            normalView.setButtonPosition(mAreTimerButtonPositionsInverted, isTablet(), !isPortrait(), false, isRtl());

            timerView = normalView;
            labelView = normalBinding.timerLabel;
            addTimeButton = normalBinding.timerAddTimeButton;
            resetButton = normalBinding.resetButton;
            playPauseButton = normalBinding.playPauseButton;
            stopButton = null;
        }

        timerView.checkIsLandscapePhone(isLandscape() && !isTablet());
        timerView.checkIsSingleTimer(false);
        timerView.setGeneralFonts(getGeneralTypeface(), getGeneralBoldTypeface());
        timerView.setTimerTimeFont(timerFont);
        timerView.displayDeleteButton(false);
        timerView.setIndicatorStateDisplay(mIsIndicatorStateDisplayed);
        timerView.setIndicatorColors(mColorPaused, mColorRunning, mColorExpired, mColorMissed);
        timerView.bindTimer(timer, false);

        // Store the timer id as a tag on the view so it can be located on delete.
        timerView.setId(timerId);

        mBinding.expiredTimersList.addView(timerView);

        // Hide the label hint for expired timers.
        labelView.setVisibility(TextUtils.isEmpty(timer.getLabel()) ? GONE : VISIBLE);

        // Add logic to the "Add Minute Or Hour" button.
        addTimeButton.setOnClickListener(v -> {
            final Timer timer1 = getDataModel().getTimer(timerId);
            getDataModel().addCustomTimeToTimer(timer1);
        });

        // Add logic to hide the "Reset" buttons
        resetButton.setVisibility(INVISIBLE);

        // Add logic to the "Stop" button
        View.OnClickListener resetOrDeleteExpiredTimersListener = v -> {
            final Timer timer1 = getDataModel().getTimer(timerId);
            getDataModel().resetOrDeleteExpiredTimers(R.string.label_deskclock);
            removeTimer(timer1);
        };

        playPauseButton.setOnClickListener(resetOrDeleteExpiredTimersListener);

        if (stopButton != null) {
            stopButton.setOnClickListener(resetOrDeleteExpiredTimersListener);
        }

        // If the first timer was just added, center it.
        final List<Timer> expiredTimers = getExpiredTimers();
        if (expiredTimers.size() == 1) {
            centerFirstTimer();
        } else if (expiredTimers.size() == 2) {
            uncenterFirstTimer();
        }

        updateAllTimerBackgrounds();
    }

    /**
     * Remove an existing view that corresponds with the given {@code timer}.
     */
    private void removeTimer(@NonNull Timer timer) {
        TransitionManager.beginDelayedTransition(mExpiredTimersScrollView);

        final int timerId = timer.getId();
        final int count = mBinding.expiredTimersList.getChildCount();
        for (int i = 0; i < count; ++i) {
            final View timerView = mBinding.expiredTimersList.getChildAt(i);
            if (timerView.getId() == timerId) {
                mBinding.expiredTimersList.removeView(timerView);
                break;
            }
        }

        // If the second last timer was just removed, center the last timer.
        final List<Timer> expiredTimers = getExpiredTimers();
        if (expiredTimers.isEmpty()) {
            finish();
        } else if (expiredTimers.size() == 1) {
            centerFirstTimer();
        }

        updateAllTimerBackgrounds();
    }

    /**
     * Center the single timer.
     */
    private void centerFirstTimer() {
        final FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) mBinding.expiredTimersList.getLayoutParams();
        lp.gravity = Gravity.CENTER;
        mBinding.expiredTimersList.requestLayout();
    }

    /**
     * Display the multiple timers as a scrollable list.
     */
    private void uncenterFirstTimer() {
        final FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) mBinding.expiredTimersList.getLayoutParams();
        lp.gravity = Gravity.NO_GRAVITY;
        mBinding.expiredTimersList.requestLayout();
    }

    private void updateAllTimerBackgrounds() {
        final int totalCount = mBinding.expiredTimersList.getChildCount();

        if (totalCount == 0) {
            return;
        }

        final boolean isPhoneInLandscapeMode = !isTablet() && !isPortrait();
        final boolean isTabletOrPortrait = isTablet() || isPortrait();

        for (int i = 0; i < totalCount; i++) {
            View child = mBinding.expiredTimersList.getChildAt(i);
            child.setBackground(isPhoneInLandscapeMode
                ? ThemeUtils.expressiveCardBackgroundForLandscape(
                    this,
                    getDisplayMetrics(),
                    mCardStyleConfig.isBackgroundDisplayed(),
                    mCardStyleConfig.isBorderDisplayed(),
                    mCardStyleConfig.isAmoledDarkMode(),
                    i,
                    totalCount)
                : ThemeUtils.expressiveCardBackground(
                    this,
                    getDisplayMetrics(),
                    mCardStyleConfig.isBackgroundDisplayed(),
                    mCardStyleConfig.isBorderDisplayed(),
                    mCardStyleConfig.isAmoledDarkMode(),
                    i,
                    totalCount)
            );

            if (child.getLayoutParams() instanceof ViewGroup.MarginLayoutParams layoutParams) {
                if (isTabletOrPortrait) {
                    layoutParams.leftMargin = mMargin10;
                    layoutParams.rightMargin = mMargin10;
                    layoutParams.topMargin = (i > 0) ? mMargin2 : 0;
                } else {
                    layoutParams.leftMargin = (i > 0) ? mMargin2 : 0;
                    layoutParams.rightMargin = 0;
                    layoutParams.topMargin = 0;
                }

                layoutParams.bottomMargin = 0;

                child.setLayoutParams(layoutParams);
            }
        }
    }

    /**
     * Lazy loading for the bold timer font.
     *
     * @return the bold timer font.
     */
    protected final Typeface getTimerTypeface() {
        if (mTimerTimeTypeface == null) {
            mTimerTimeTypeface = ThemeUtils.boldTypeface(mTimerFontPath);
        }

        return mTimerTimeTypeface;
    }

    private List<Timer> getExpiredTimers() {
        return getDataModel().getExpiredTimers();
    }

    /**
     * Periodically refreshes the state of each timer.
     */
    private class TimeUpdateRunnable implements Runnable {
        @Override
        public void run() {
            final int count = mBinding.expiredTimersList.getChildCount();

            for (int i = 0; i < count; ++i) {
                final View child = mBinding.expiredTimersList.getChildAt(i);

                final int timerId = child.getId();
                final Timer timer = getDataModel().getTimer(timerId);

                if (timer != null && child instanceof BaseTimerItem timerView) {
                    timerView.updateTimeDisplay(timer, false);
                }
            }

            // Try to maintain a consistent period of time between redraws.
            mBinding.expiredTimersList.postDelayed(this, AnimatorUtils.BLINK_INTERVAL_MS);
        }
    }

    /**
     * Adds and removes expired timers from this activity based on their state changes.
     */
    private class TimerChangeWatcher implements TimerListener {
        @Override
        public void timerAdded(@NonNull Timer timer) {
            if (timer.isExpired()) {
                addTimer(timer);

                if (SettingsDAO.isTimerRingtoneTitleDisplayed(getPrefs())) {
                    displayRingtoneTitle(getExpiredTimers());
                }
            }
        }

        @Override
        public void timerUpdated(@NonNull Timer before, @NonNull Timer after) {
            if (!before.isExpired() && after.isExpired()) {
                addTimer(after);

                if (SettingsDAO.isTimerRingtoneTitleDisplayed(getPrefs())) {
                    displayRingtoneTitle(getExpiredTimers());
                }
            } else if (before.isExpired() && !after.isExpired()) {
                removeTimer(before);
            }
        }

        @Override
        public void timerRemoved(@NonNull Timer timer) {
            if (timer.isExpired()) {
                removeTimer(timer);
            }
        }
    }
}
