/*
 * Copyright (C) 2009 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.best.deskclock.widgets;

import static com.best.deskclock.settings.PreferencesDefaultValues.ANALOG_WIDGET_CLOCK_DIAL_FLOWER;
import static com.best.deskclock.settings.PreferencesDefaultValues.ANALOG_WIDGET_CLOCK_DIAL_SUN;
import static com.best.deskclock.settings.PreferencesDefaultValues.ANALOG_WIDGET_CLOCK_DIAL_WITHOUT_NUMBERS;
import static com.best.deskclock.settings.PreferencesDefaultValues.ANALOG_WIDGET_CLOCK_DIAL_WITH_NUMBERS;
import static com.best.deskclock.settings.PreferencesDefaultValues.ANALOG_WIDGET_CLOCK_DIAL_WITH_ROMAN_NUMBERS;
import static com.best.deskclock.settings.PreferencesDefaultValues.CLOCK_SECOND_HAND_LOLLIPOP;
import static com.best.deskclock.settings.PreferencesDefaultValues.CLOCK_SECOND_HAND_VINTAGE;

import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.drawable.Icon;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.R;
import com.best.deskclock.data.WidgetDAO;
import com.best.deskclock.utils.SdkUtils;

/**
 * Simple widget to show an analog clock (with or without the second hand for Android12+).
 */
public class AnalogAppWidgetProvider extends BaseAnalogAppWidgetProvider {

    @Override
    protected int getLayoutId(@NonNull SharedPreferences prefs) {
        if (SdkUtils.isAtLeastAndroid12()) {
            return R.layout.appwidget_analog_default;
        }

        return switch (WidgetDAO.getAnalogWidgetClockDial(prefs)) {
            case ANALOG_WIDGET_CLOCK_DIAL_WITH_NUMBERS -> R.layout.appwidget_analog_dial_with_number;
            case ANALOG_WIDGET_CLOCK_DIAL_WITHOUT_NUMBERS -> R.layout.appwidget_analog_dial_without_number;
            case ANALOG_WIDGET_CLOCK_DIAL_WITH_ROMAN_NUMBERS -> R.layout.appwidget_analog_dial_with_roman_numbers;
            case ANALOG_WIDGET_CLOCK_DIAL_SUN -> R.layout.appwidget_analog_dial_sun;
            case ANALOG_WIDGET_CLOCK_DIAL_FLOWER -> R.layout.appwidget_analog_dial_flower;
            default -> R.layout.appwidget_analog_default;
        };
    }

    @Override
    protected int getWidgetViewId() {
        return R.id.analogAppwidget;
    }

    @Override
    protected Icon getDialIcon(@NonNull SharedPreferences prefs) {
        final Context appContext = DeskClockApplication.getAppContext();

        return switch (WidgetDAO.getAnalogWidgetClockDial(prefs)) {
            case ANALOG_WIDGET_CLOCK_DIAL_WITH_NUMBERS -> Icon.createWithResource(appContext, R.drawable.analog_clock_dial_with_numbers);
            case ANALOG_WIDGET_CLOCK_DIAL_WITHOUT_NUMBERS -> Icon.createWithResource(appContext, R.drawable.analog_clock_dial_without_numbers);
            case ANALOG_WIDGET_CLOCK_DIAL_WITH_ROMAN_NUMBERS -> Icon.createWithResource(appContext, R.drawable.analog_clock_dial_with_roman_numbers);
            case ANALOG_WIDGET_CLOCK_DIAL_SUN -> Icon.createWithResource(appContext, R.drawable.analog_clock_dial_sun);
            case ANALOG_WIDGET_CLOCK_DIAL_FLOWER -> Icon.createWithResource(appContext, R.drawable.analog_clock_dial_flower);
            default -> Icon.createWithResource(appContext, R.drawable.analog_clock_dial);
        };
    }

    @Override
    protected Icon getHourHandIcon(@NonNull SharedPreferences prefs) {
        final Context appContext = DeskClockApplication.getAppContext();

        return switch (WidgetDAO.getAnalogWidgetClockDial(prefs)) {
            case ANALOG_WIDGET_CLOCK_DIAL_SUN, ANALOG_WIDGET_CLOCK_DIAL_FLOWER ->
                Icon.createWithResource(appContext, R.drawable.analog_clock_hour_rounded);
            case ANALOG_WIDGET_CLOCK_DIAL_WITH_ROMAN_NUMBERS -> Icon.createWithResource(appContext, R.drawable.analog_clock_roman_hour);
            default -> Icon.createWithResource(appContext, R.drawable.analog_clock_hour);
        };
    }

    @Override
    protected Icon getMinuteHandIcon(@NonNull SharedPreferences prefs) {
        final Context appContext = DeskClockApplication.getAppContext();

        return switch (WidgetDAO.getAnalogWidgetClockDial(prefs)) {
            case ANALOG_WIDGET_CLOCK_DIAL_SUN, ANALOG_WIDGET_CLOCK_DIAL_FLOWER ->
                Icon.createWithResource(appContext, R.drawable.analog_clock_minute_rounded);
            case ANALOG_WIDGET_CLOCK_DIAL_WITH_ROMAN_NUMBERS -> Icon.createWithResource(appContext, R.drawable.analog_clock_roman_minute);
            default -> Icon.createWithResource(appContext, R.drawable.analog_clock_minute);
        };
    }

    @Override
    protected Icon getSecondHandIcon(@NonNull SharedPreferences prefs) {
        final Context appContext = DeskClockApplication.getAppContext();

        String clockDial = WidgetDAO.getAnalogWidgetClockDial(prefs);

        if (clockDial.equals(ANALOG_WIDGET_CLOCK_DIAL_SUN) || clockDial.equals(ANALOG_WIDGET_CLOCK_DIAL_FLOWER)) {
            return Icon.createWithResource(appContext, R.drawable.analog_clock_second_circle);
        } else {
            return switch (WidgetDAO.getAnalogWidgetClockSecondHand(prefs)) {
                case CLOCK_SECOND_HAND_VINTAGE -> Icon.createWithResource(appContext, R.drawable.analog_clock_second_vintage);
                case CLOCK_SECOND_HAND_LOLLIPOP -> Icon.createWithResource(appContext, R.drawable.analog_clock_second_lollipop);
                default -> Icon.createWithResource(appContext, R.drawable.analog_clock_second);
            };
        }
    }

    @Override
    protected boolean isSecondHandDisplayed(@NonNull SharedPreferences prefs) {
        return WidgetDAO.isSecondHandDisplayedOnAnalogWidget(prefs);
    }

    @Override
    protected void applyDialColor(@NonNull Icon dialIcon, @NonNull SharedPreferences prefs) {
        if (!WidgetDAO.isAnalogWidgetDefaultDialColor(prefs)) {
            dialIcon.setTint(WidgetDAO.getAnalogWidgetDialColor(prefs));
        }
    }

    @Override
    protected void applyHourHandColor(@NonNull Icon hourHandIcon, @NonNull SharedPreferences prefs) {
        if (!WidgetDAO.isAnalogWidgetDefaultHourHandColor(prefs)) {
            hourHandIcon.setTint(WidgetDAO.getAnalogWidgetHourHandColor(prefs));
        }
    }

    @Override
    protected void applyMinuteHandColor(@NonNull Icon minuteHandIcon, @NonNull SharedPreferences prefs) {
        if (!WidgetDAO.isAnalogWidgetDefaultMinuteHandColor(prefs)) {
            minuteHandIcon.setTint(WidgetDAO.getAnalogWidgetMinuteHandColor(prefs));
        }
    }

    @Override
    protected void applySecondHandColor(@NonNull Icon secondHandIcon, @NonNull SharedPreferences prefs) {
        if (!WidgetDAO.isAnalogWidgetDefaultSecondHandColor(prefs)) {
            secondHandIcon.setTint(WidgetDAO.getAnalogWidgetSecondHandColor(prefs));
        }
    }

    @Keep
    public static void updateAppWidget(@NonNull AppWidgetManager wm, int widgetId) {
        new AnalogAppWidgetProvider().updateAnalogWidget(wm, widgetId);
    }

}
