// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.widgets;

import static com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.drawable.Icon;
import android.widget.RemoteViews;

import androidx.annotation.NonNull;

import com.best.deskclock.DeskClock;
import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.R;
import com.best.deskclock.data.WidgetDAO;
import com.best.deskclock.utils.LogUtils;
import com.best.deskclock.utils.SdkUtils;
import com.best.deskclock.utils.WidgetUtils;

/**
 * Abstract base class for analog app widget providers.
 * <p>
 * This class encapsulates the shared logic for rendering analog clock widgets,
 * including layout inflation and view configuration.
 * </p>
 */
public abstract class BaseAnalogAppWidgetProvider extends AppWidgetProvider {

    protected abstract int getLayoutId(@NonNull SharedPreferences prefs);

    protected abstract int getWidgetViewId();

    protected abstract Icon getDialIcon(@NonNull SharedPreferences prefs);

    protected abstract Icon getHourHandIcon(@NonNull SharedPreferences prefs);

    protected abstract Icon getMinuteHandIcon(@NonNull SharedPreferences prefs);

    protected abstract Icon getSecondHandIcon(@NonNull SharedPreferences prefs);

    protected abstract boolean isSecondHandDisplayed(@NonNull SharedPreferences prefs);

    protected abstract void applyDialColor(@NonNull Icon dialIcon, @NonNull SharedPreferences prefs);

    protected abstract void applyHourHandColor(@NonNull Icon hourHandIcon, @NonNull SharedPreferences prefs);

    protected abstract void applyMinuteHandColor(@NonNull Icon minuteHandIcon, @NonNull SharedPreferences prefs);

    protected abstract void applySecondHandColor(@NonNull Icon secondHandIcon, @NonNull SharedPreferences prefs);

    protected void updateAnalogWidget(@NonNull AppWidgetManager wm, int widgetId) {
        SharedPreferences prefs = getDefaultSharedPreferences();
        RemoteViews views = relayoutWidget(prefs, wm, widgetId);
        wm.updateAppWidget(widgetId, views);
    }

    protected RemoteViews relayoutWidget(@NonNull SharedPreferences prefs, @NonNull AppWidgetManager wm, int widgetId) {
        Context appContext = DeskClockApplication.getAppContext();
        RemoteViews rv = new RemoteViews(appContext.getPackageName(), getLayoutId(prefs));

        // Tapping on the widget opens the app (if not on the lock screen).
        if (WidgetUtils.isWidgetClickable(wm, widgetId)) {
            Intent openApp = new Intent(appContext, DeskClock.class);
            PendingIntent pi = PendingIntent.getActivity(appContext, 0, openApp, PendingIntent.FLAG_IMMUTABLE);
            rv.setOnClickPendingIntent(getWidgetViewId(), pi);
        }

        // Configure child views of the remote view for Android 12+.
        if (SdkUtils.isAtLeastAndroid12()) {
            Icon dialIcon = getDialIcon(prefs);
            Icon hourHandIcon = getHourHandIcon(prefs);
            Icon minuteHandIcon = getMinuteHandIcon(prefs);
            Icon secondHandIcon = getSecondHandIcon(prefs);

            rv.setIcon(getWidgetViewId(), "setDial", dialIcon);
            rv.setIcon(getWidgetViewId(), "setHourHand", hourHandIcon);
            rv.setIcon(getWidgetViewId(), "setMinuteHand", minuteHandIcon);

            applyDialColor(dialIcon, prefs);
            applyHourHandColor(hourHandIcon, prefs);
            applyMinuteHandColor(minuteHandIcon, prefs);

            if (isSecondHandDisplayed(prefs)) {
                rv.setIcon(getWidgetViewId(), "setSecondHand", secondHandIcon);
                applySecondHandColor(secondHandIcon, prefs);
            } else {
                rv.setIcon(getWidgetViewId(), "setSecondHand", null);
            }
        }

        return rv;
    }

    /**
     * Called when widgets must provide remote views.
     */
    @Override
    public void onUpdate(@NonNull Context context, @NonNull AppWidgetManager wm, @NonNull int[] widgetIds) {
        for (int widgetId : widgetIds) {
            updateAnalogWidget(wm, widgetId);
        }
    }

    @Override
    public void onReceive(@NonNull Context context, @NonNull Intent intent) {
        LogUtils.i(getClass().getSimpleName() + " - onReceive: " + intent);

        super.onReceive(context, intent);

        AppWidgetManager wm = AppWidgetManager.getInstance(context);
        if (wm == null) {
            return;
        }

        ComponentName provider = new ComponentName(context, getClass());
        int widgetCount = wm.getAppWidgetIds(provider).length;
        int delta = WidgetDAO.updateWidgetCount(getDefaultSharedPreferences(), getClass(), widgetCount);

        WidgetUtils.updateWidgetCount(delta, R.string.category_analog_widget);
    }
}

