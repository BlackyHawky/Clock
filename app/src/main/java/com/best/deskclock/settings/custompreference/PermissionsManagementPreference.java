// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.settings.custompreference;

import static android.view.View.GONE;
import static android.view.View.VISIBLE;
import static com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences;
import static com.best.deskclock.settings.PreferencesKeys.KEY_COVER_SCREEN_PERMISSION;
import static com.best.deskclock.settings.PreferencesKeys.KEY_DND_PERMISSION;
import static com.best.deskclock.settings.PreferencesKeys.KEY_FULL_SCREEN_NOTIFICATION_PERMISSION;
import static com.best.deskclock.settings.PreferencesKeys.KEY_IGNORE_BATTERY_OPTIMIZATIONS;
import static com.best.deskclock.settings.PreferencesKeys.KEY_MOTOROLA_COVER_SCREEN_ACCESS;
import static com.best.deskclock.settings.PreferencesKeys.KEY_NOTIFICATION_PERMISSION;
import static com.best.deskclock.settings.PreferencesKeys.KEY_SHOW_LOCKSCREEN_PERMISSION;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Parcel;
import android.os.Parcelable;
import android.util.AttributeSet;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.content.ContextCompat;
import androidx.preference.Preference;
import androidx.preference.PreferenceViewHolder;

import com.best.deskclock.R;
import com.best.deskclock.alarms.CoverScreenAlarmLauncher;
import com.best.deskclock.data.SettingsDAO;
import com.best.deskclock.databinding.SettingsPreferencePermissionBinding;
import com.best.deskclock.uicomponents.CustomDialog;
import com.best.deskclock.utils.PermissionUtils;
import com.best.deskclock.utils.ThemeUtils;
import com.google.android.material.color.MaterialColors;

public class PermissionsManagementPreference extends Preference {

    private SettingsPreferencePermissionBinding mBinding;

    private final Typeface mRegularTypeface;

    private AlertDialog mActiveDialog = null;

    public PermissionsManagementPreference(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);

        mRegularTypeface = ThemeUtils.loadFont(SettingsDAO.getGeneralFont(getDefaultSharedPreferences(context)));
    }

    @Override
    public void onBindViewHolder(@NonNull PreferenceViewHolder holder) {
        if (holder.itemView.isInEditMode()) {
            // Skip logic during Android Studio preview
            return;
        }

        super.onBindViewHolder(holder);

        mBinding = SettingsPreferencePermissionBinding.bind(holder.itemView);

        mBinding.requirementTitle.setTypeface(mRegularTypeface);
        mBinding.requirementAdvice.setTypeface(mRegularTypeface);
        mBinding.statusTitle.setTypeface(mRegularTypeface);
        mBinding.statusState.setTypeface(mRegularTypeface);

        setAdviceText();

        if (isShowLockScreenPermissionPreference()) {
            mBinding.statusTitle.setText(getContext().getString(R.string.permission_info_title));
            mBinding.statusState.setVisibility(GONE);
        } else {
            mBinding.statusTitle.setText(getContext().getString(R.string.permission_status_title));

            if (isIgnoreBatteryOptimizationsPreference()) {
                setStatusText(PermissionUtils.isIgnoringBatteryOptimizations(getContext()));
            } else if (isDNDPermissionPreference()) {
                setStatusText(PermissionUtils.isDNDPermissionEnabled(getContext()));
            } else if (isNotificationPermissionPreference()) {
                setStatusText(PermissionUtils.areNotificationsEnabled(getContext()));
            } else if (isFullScreenNotificationPermissionPreference()) {
                setStatusText(PermissionUtils.areFullScreenNotificationsEnabled(getContext()));
            } else if (isCoverScreenPermissionPreference()) {
                setStatusText(PermissionUtils.canDrawOverlays(getContext()));
            } else if (isMotorolaCoverScreenAccessPreference()) {
                // The cover display is only listed when the app is allowed on it.
                setStatusText(CoverScreenAlarmLauncher.hasBuiltInSecondDisplay(getContext()));
            }

            mBinding.statusState.setVisibility(VISIBLE);
        }

        mBinding.detailsButton.setOnClickListener(v -> displayPermissionDetailsDialog());
    }

    @Override
    protected Parcelable onSaveInstanceState() {
        final Parcelable superState = super.onSaveInstanceState();

        if (mActiveDialog == null || !mActiveDialog.isShowing()) {
            return superState;
        }

        final SavedState myState = new SavedState(superState);
        myState.isDialogShowing = true;
        return myState;
    }

    @Override
    protected void onRestoreInstanceState(@Nullable Parcelable state) {
        if (state == null || !state.getClass().equals(SavedState.class)) {
            super.onRestoreInstanceState(state);
            return;
        }

        SavedState myState = (SavedState) state;
        super.onRestoreInstanceState(myState.getSuperState());

        if (myState.isDialogShowing) {
            displayPermissionDetailsDialog();
        }
    }

    @Override
    public void onDetached() {
        if (mActiveDialog != null && mActiveDialog.isShowing()) {
            mActiveDialog.dismiss();
            mActiveDialog = null;
        }
        super.onDetached();
    }

    /**
     * Sets the permission status text.
     */
    private void setStatusText(boolean isGranted) {
        if (isGranted) {
            mBinding.statusState.setText(getContext().getString(R.string.permission_granted));
            mBinding.statusState.setTextColor(ContextCompat.getColor(getContext(), R.color.colorGranted));
        } else {
            mBinding.statusState.setText(getContext().getString(R.string.permission_denied));
            mBinding.statusState.setTextColor(ContextCompat.getColor(getContext(), R.color.colorAlert));
        }
    }

    private void setAdviceText() {
        if (isDNDPermissionPreference()
            || isCoverScreenPermissionPreference()
            || isMotorolaCoverScreenAccessPreference()) {
            mBinding.requirementAdvice.setText(getContext().getString(R.string.permission_optional));
            mBinding.requirementAdvice.setTextColor(MaterialColors.getColor(getContext(), android.R.attr.textColorPrimary, Color.BLACK));
        } else {
            mBinding.requirementAdvice.setText(getContext().getString(R.string.permission_highly_recommended));
            mBinding.requirementAdvice.setTextColor(ContextCompat.getColor(getContext(), R.color.colorAlert));
        }
    }

    /**
     * @return {@code true} if the current preference is related to the battery optimizations;
     * {@code false} otherwise.
     */
    private boolean isIgnoreBatteryOptimizationsPreference() {
        return getKey().equals(KEY_IGNORE_BATTERY_OPTIMIZATIONS);
    }

    /**
     * @return {@code true} if the current preference is related to the notification permission;
     * {@code false} otherwise.
     */
    private boolean isNotificationPermissionPreference() {
        return getKey().equals(KEY_NOTIFICATION_PERMISSION);
    }

    /**
     * @return {@code true} if the current preference is related to the "Do Not Disturb" permission;
     * {@code false} otherwise.
     */
    private boolean isDNDPermissionPreference() {
        return getKey().equals(KEY_DND_PERMISSION);
    }

    /**
     * @return {@code true} if the current preference is related to the full screen notification
     * permission; {@code false} otherwise.
     */
    private boolean isFullScreenNotificationPermissionPreference() {
        return getKey().equals(KEY_FULL_SCREEN_NOTIFICATION_PERMISSION);
    }

    /**
     * @return {@code true} if the current preference is related to the "Display over other apps"
     * permission used for the cover screen; {@code false} otherwise.
     */
    private boolean isCoverScreenPermissionPreference() {
        return getKey().equals(KEY_COVER_SCREEN_PERMISSION);
    }

    /**
     * @return {@code true} if the current preference is related to the Motorola setting that allows
     * the app on the cover screen; {@code false} otherwise.
     */
    private boolean isMotorolaCoverScreenAccessPreference() {
        return getKey().equals(KEY_MOTOROLA_COVER_SCREEN_ACCESS);
    }

    /**
     * @return {@code true} if the current preference is related to the "Show lockscreen" permission
     * for MIUI devices; {@code false} otherwise.
     */
    private boolean isShowLockScreenPermissionPreference() {
        return getKey().equals(KEY_SHOW_LOCKSCREEN_PERMISSION);
    }

    /**
     * Display dialog when user wants to read the permission details.
     */
    private void displayPermissionDetailsDialog() {
        int iconId;
        int titleId;
        int messageId;

        if (isIgnoreBatteryOptimizationsPreference()) {
            iconId = R.drawable.ic_battery_settings;
            titleId = R.string.ignore_battery_optimizations_dialog_title;
            messageId = R.string.ignore_battery_optimizations_dialog_text;
        } else if (isNotificationPermissionPreference()) {
            iconId = R.drawable.ic_notifications;
            titleId = R.string.notifications_dialog_title;
            messageId = R.string.notifications_dialog_text;
        } else if (isDNDPermissionPreference()) {
            iconId = R.drawable.ic_bedtime;
            titleId = R.string.dnd_dialog_title;
            messageId = R.string.dnd_dialog_text;
        } else if (isFullScreenNotificationPermissionPreference()) {
            iconId = R.drawable.ic_fullscreen;
            titleId = R.string.FSN_dialog_title;
            messageId = R.string.FSN_dialog_text;
        } else if (isCoverScreenPermissionPreference()) {
            iconId = R.drawable.ic_devices_fold;
            titleId = R.string.cover_screen_dialog_title;
            messageId = R.string.cover_screen_dialog_text;
        } else if (isMotorolaCoverScreenAccessPreference()) {
            iconId = R.drawable.ic_devices_fold;
            titleId = R.string.motorola_cover_screen_access_dialog_title;
            messageId = R.string.motorola_cover_screen_access_dialog_text;
        } else {
            iconId = R.drawable.ic_screen_lock;
            titleId = R.string.show_lockscreen_dialog_title;
            messageId = R.string.show_lockscreen_dialog_text;
        }

        mActiveDialog = CustomDialog.create(
            getContext(),
            null,
            AppCompatResources.getDrawable(getContext(), iconId),
            getContext().getString(titleId),
            getContext().getString(messageId),
            null,
            getContext().getString(R.string.dialog_close),
            null,
            null,
            null,
            null,
            null,
            null,
            CustomDialog.SoftInputMode.NONE
        );

        mActiveDialog.show();
    }

    public void refreshState() {
        notifyChanged();
    }

    private static class SavedState extends BaseSavedState {
        boolean isDialogShowing;

        public SavedState(@Nullable Parcelable superState) {
            super(superState);
        }

        public SavedState(@NonNull Parcel source) {
            super(source);

            isDialogShowing = source.readInt() == 1;
        }

        @Override
        public void writeToParcel(@NonNull Parcel dest, int flags) {
            super.writeToParcel(dest, flags);

            dest.writeInt(isDialogShowing ? 1 : 0);
        }

        public static final Parcelable.Creator<SavedState> CREATOR =
            new Parcelable.Creator<>() {
                @Override
                public SavedState[] newArray(int size) {
                    return new SavedState[size];
                }

                @Override
                public SavedState createFromParcel(@NonNull Parcel source) {
                    return new SavedState(source);
                }
            };
    }

}
