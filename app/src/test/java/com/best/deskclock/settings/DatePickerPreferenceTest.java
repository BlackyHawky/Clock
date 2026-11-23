/*
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.best.deskclock.settings;

import static com.best.deskclock.settings.PreferencesDefaultValues.SPINNER_DATE_PICKER_STYLE;
import static com.best.deskclock.settings.PreferencesDefaultValues.TEXT_DATE_PICKER_STYLE;
import static org.junit.Assert.assertEquals;

import android.content.Context;
import android.content.SharedPreferences;

import com.best.deskclock.data.SettingsDAO;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36)
public class DatePickerPreferenceTest {

    private SharedPreferences mPreferences;

    @Before
    public void setUp() {
        mPreferences = RuntimeEnvironment.getApplication()
            .getSharedPreferences("DatePickerPreferenceTest", Context.MODE_PRIVATE);
        mPreferences.edit().clear().commit();
    }

    @Test
    public void defaultsToSpinnerDatePicker() {
        assertEquals(SPINNER_DATE_PICKER_STYLE, SettingsDAO.getMaterialDatePickerStyle(mPreferences));
    }

    @Test
    public void preservesExplicitTextDatePickerSelection() {
        mPreferences.edit().putString(PreferencesKeys.KEY_MATERIAL_DATE_PICKER_STYLE,
            TEXT_DATE_PICKER_STYLE).commit();

        assertEquals(TEXT_DATE_PICKER_STYLE, SettingsDAO.getMaterialDatePickerStyle(mPreferences));
    }

    @Test
    public void legacyCalendarSelectionFallsBackToSpinner() {
        mPreferences.edit().putString(PreferencesKeys.KEY_MATERIAL_DATE_PICKER_STYLE, "calendar").commit();

        assertEquals(SPINNER_DATE_PICKER_STYLE, SettingsDAO.getMaterialDatePickerStyle(mPreferences));
    }
}
