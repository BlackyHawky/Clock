// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.settings.custompreference;

import android.content.Context;
import android.util.AttributeSet;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.DialogPreference;

import com.best.deskclock.data.DataModel;

import java.util.TimeZone;

/**
 * A custom {@link DialogPreference} that allows users to select a home time zone.
 * <p>This preference persists the selected home time zone as a {@link String}</p>.
 */
public class TimeZonePreference extends DialogPreference {

    public TimeZonePreference(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        setPersistent(true);
    }

    @Override
    public CharSequence getSummary() {
        final String timeZoneId = getTimeZone();

        final CharSequence displayName = DataModel.getDataModel().getTimeZoneDisplayName(getTimeZone());

        return displayName != null ? displayName : timeZoneId;
    }

    /**
     * Retrieves the currently persisted home time zone key.
     *
     * @return The key corresponding to the selected home time zone, or a default value if none has been set.
     */
    public String getTimeZone() {
        return getPersistedString(TimeZone.getDefault().getID());
    }

    /**
     * Persists the given home time zone key.
     *
     * @param timeZoneId The key of the home time zone to store.
     */
    public void setTimeZone(@NonNull String timeZoneId) {
        persistString(timeZoneId);
        notifyChanged();
    }

    public void refreshSummary() {
        notifyChanged();
    }
}
