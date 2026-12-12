package com.qwibbler.salarm.salah;

import static com.qwibbler.salarm.SalarmApplication.getDefaultSharedPreferences;
import static com.qwibbler.salarm.settings.PreferencesDefaultValues.DEFAULT_INTERNET_ACCESS_ALLOWED;
import static com.qwibbler.salarm.settings.PreferencesKeys.KEY_INTERNET_ACCESS_ALLOWED;

import android.content.Context;
import android.content.SharedPreferences;
import android.location.Address;
import android.os.Looper;
import android.text.format.DateFormat;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.batoulapps.adhan.CalculationMethod;
import com.batoulapps.adhan.CalculationParameters;
import com.batoulapps.adhan.HighLatitudeRule;
import com.batoulapps.adhan.Madhab;
import com.qwibbler.salarm.R;
import com.qwibbler.salarm.SalarmApplication;
import com.qwibbler.salarm.base.AppExecutors;
import com.qwibbler.salarm.data.City;
import com.qwibbler.salarm.data.DataModel;
import com.qwibbler.salarm.data.SettingsDAO;
import com.qwibbler.salarm.settings.PreferencesDefaultValues;
import com.qwibbler.salarm.settings.PreferencesKeys;
import com.qwibbler.salarm.utils.LogUtils;
import com.qwibbler.salarm.widgets.SalahWidgetUpdateReceiver;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Shared utility methods for Salah features.
 */
public class SalahUtils {
    private static Map<String, Object[]> sBuiltInCoords;

    /**
     * Retrieves the current Salah coordinates from preferences.
     */
    public static double[] getCoordinates(Context context) {
        SharedPreferences prefs = getDefaultSharedPreferences(context);
        String latStr = prefs.getString(PreferencesKeys.KEY_SALAH_LATITUDE, PreferencesDefaultValues.DEFAULT_SALAH_LATITUDE);
        String lonStr = prefs.getString(PreferencesKeys.KEY_SALAH_LONGITUDE, PreferencesDefaultValues.DEFAULT_SALAH_LONGITUDE);
        try {
            double lat = Double.parseDouble(latStr);
            double lon = Double.parseDouble(lonStr);
            return new double[]{lat, lon};
        } catch (NumberFormatException e) {
            LogUtils.e("Error parsing coordinates from preferences", e);
            return new double[]{0.0, 0.0};
        }
    }

    /**
     * Retrieves the current Salah calculation method from preferences.
     */
    public static CalculationMethod getCalculationMethod(Context context) {
        Context ctx = (context != null) ? context : SalarmApplication.getAppContext();
        SharedPreferences prefs = (ctx != null) ? getDefaultSharedPreferences(ctx) : null;
        String methodStr = prefs != null ? prefs.getString(PreferencesKeys.KEY_SALAH_CALC_METHOD, PreferencesDefaultValues.DEFAULT_SALAH_CALC_METHOD) : PreferencesDefaultValues.DEFAULT_SALAH_CALC_METHOD;
        try {
            return CalculationMethod.valueOf(methodStr);
        } catch (IllegalArgumentException e) {
            LogUtils.e("Invalid calculation method in preferences: " + methodStr, e);
            return CalculationMethod.valueOf(PreferencesDefaultValues.DEFAULT_SALAH_CALC_METHOD);
        }
    }

    public static class CustomCalcParams {
        public double fajrAngle;
        public double ishaAngle;
        public int ishaInterval;

        public CustomCalcParams(double fajrAngle, double ishaAngle, int ishaInterval) {
            this.fajrAngle = fajrAngle;
            this.ishaAngle = ishaAngle;
            this.ishaInterval = ishaInterval;
        }
    }

    public static String encodeCustomCalcMethod(double fajrAngle, double ishaAngle, int ishaInterval) {
        String fajrStr = formatAngleValue(fajrAngle);
        if (ishaInterval > 0) {
            return "f" + fajrStr + "i" + ishaInterval + "s";
        } else {
            return "f" + fajrStr + "i" + formatAngleValue(ishaAngle) + "d";
        }
    }

    public static CustomCalcParams parseCustomCalcMethod(String str) {
        if (str == null || str.trim().isEmpty()) {
            return null;
        }
        String s = str.trim().toLowerCase(Locale.US);
        if (!s.startsWith("f")) {
            return null;
        }
        try {
            int iIdx = s.indexOf('i');
            if (iIdx < 0) return null;

            String fajrStr = s.substring(1, iIdx);
            double fajr = Double.parseDouble(fajrStr);

            String ishaPart = s.substring(iIdx + 1);
            boolean isInterval = ishaPart.endsWith("s");
            boolean isDegree = ishaPart.endsWith("d");

            if (isInterval || isDegree) {
                ishaPart = ishaPart.substring(0, ishaPart.length() - 1);
            }

            double ishaAngle = 18.0;
            int ishaInterval = 0;

            if (isInterval) {
                ishaInterval = Integer.parseInt(ishaPart);
            } else {
                ishaAngle = Double.parseDouble(ishaPart);
            }

            return new CustomCalcParams(fajr, ishaAngle, ishaInterval);
        } catch (Exception e) {
            return null;
        }
    }

    public static CalculationParameters getCalculationParameters(Context context, CalculationMethod method, String calcMethodStr) {
        return getCalculationParameters(context, method, calcMethodStr, null);
    }

    public static CalculationParameters getCalculationParameters(Context context, CalculationMethod method, String calcMethodStr, String highLatRuleStr) {
        CustomCalcParams custom = parseCustomCalcMethod(calcMethodStr);
        CalculationParameters params;
        if (custom != null) {
            params = new CalculationParameters(custom.fajrAngle, custom.ishaAngle);
            params.method = CalculationMethod.OTHER;
            if (custom.ishaInterval > 0) {
                params.ishaInterval = custom.ishaInterval;
            }
        } else {
            Context ctx = (context != null) ? context : SalarmApplication.getAppContext();
            if (method == null && calcMethodStr != null) {
                try {
                    method = CalculationMethod.valueOf(calcMethodStr);
                } catch (Exception ignored) {}
            }
            if (method == null) {
                method = (ctx != null) ? getCalculationMethod(ctx) : CalculationMethod.MUSLIM_WORLD_LEAGUE;
            }

            if (method == CalculationMethod.OTHER) {
                SharedPreferences prefs = (ctx != null) ? getDefaultSharedPreferences(ctx) : null;
                double fajrAngle = parseDoubleOrDefault(prefs != null ? prefs.getString(PreferencesKeys.KEY_SALAH_CUSTOM_FAJR_ANGLE, PreferencesDefaultValues.DEFAULT_SALAH_CUSTOM_FAJR_ANGLE) : null, 18.0);
                double ishaAngle = parseDoubleOrDefault(prefs != null ? prefs.getString(PreferencesKeys.KEY_SALAH_CUSTOM_ISHA_ANGLE, PreferencesDefaultValues.DEFAULT_SALAH_CUSTOM_ISHA_ANGLE) : null, 18.0);
                int ishaInterval = parseIntOrDefault(prefs != null ? prefs.getString(PreferencesKeys.KEY_SALAH_CUSTOM_ISHA_INTERVAL, PreferencesDefaultValues.DEFAULT_SALAH_CUSTOM_ISHA_INTERVAL) : null, 0);

                params = new CalculationParameters(fajrAngle, ishaAngle);
                params.method = CalculationMethod.OTHER;
                if (ishaInterval > 0) {
                    params.ishaInterval = ishaInterval;
                }
            } else {
                params = method.getParameters();
            }
        }

        Context ctx = (context != null) ? context : SalarmApplication.getAppContext();
        if (highLatRuleStr == null || "AUTO".equalsIgnoreCase(highLatRuleStr.trim())) {
            if (ctx != null) {
                SharedPreferences prefs = getDefaultSharedPreferences(ctx);
                highLatRuleStr = prefs.getString(PreferencesKeys.KEY_SALAH_HIGH_LATITUDE_RULE, PreferencesDefaultValues.DEFAULT_SALAH_HIGH_LATITUDE_RULE);
            }
        }

        if (highLatRuleStr != null && !"AUTO".equalsIgnoreCase(highLatRuleStr.trim())) {
            try {
                params.highLatitudeRule = HighLatitudeRule.valueOf(highLatRuleStr.trim());
            } catch (Exception ignored) {}
        }

        return params;
    }

    private static double parseDoubleOrDefault(String val, double defaultVal) {
        if (val == null) return defaultVal;
        try {
            return Double.parseDouble(val.trim());
        } catch (NumberFormatException e) {
            return defaultVal;
        }
    }

    private static int parseIntOrDefault(String val, int defaultVal) {
        if (val == null) return defaultVal;
        try {
            return Integer.parseInt(val.trim());
        } catch (NumberFormatException e) {
            return defaultVal;
        }
    }

    /**
     * Returns a summary string showing the Fajr and Isha angles/intervals used by a CalculationMethod.
     * Example: "Fajr: 18°, Isha: 17°" or "Fajr: 18.5°, Isha: 90 min"
     */
    public static String getAngleSummary(Context context, CalculationMethod method) {
        return getAngleSummary(context, method, null);
    }

    public static String getAngleSummary(Context context, CalculationMethod method, String calcMethodStr) {
        CalculationParameters params = getCalculationParameters(context, method, calcMethodStr);
        Context ctx = (context != null) ? context : SalarmApplication.getAppContext();

        String fajrVal = formatAngleValue(params.fajrAngle);

        if (ctx != null) {
            String fajrStr = ctx.getString(R.string.salah_calc_angle_degrees_format, fajrVal);
            String ishaStr = (params.ishaInterval > 0)
                    ? ctx.getString(R.string.salah_calc_angle_minutes_format, params.ishaInterval)
                    : ctx.getString(R.string.salah_calc_angle_degrees_format, formatAngleValue(params.ishaAngle));
            return ctx.getString(R.string.salah_calc_angle_summary_format, fajrStr, ishaStr);
        } else {
            String fajrStr = fajrVal + "°";
            String ishaStr = (params.ishaInterval > 0)
                    ? params.ishaInterval + " min"
                    : formatAngleValue(params.ishaAngle) + "°";
            return "Fajr: " + fajrStr + ", Isha: " + ishaStr;
        }
    }

    private static String formatAngleValue(double angle) {
        if (angle == (long) angle) {
            return String.format(Locale.US, "%d", (long) angle);
        } else {
            return String.format(Locale.US, "%.1f", angle);
        }
    }

    public static String getCalcMethodDisplayName(Context context, CalculationMethod method, String calcMethodStr) {
        if (parseCustomCalcMethod(calcMethodStr) != null) {
            String[] entries = (context != null) ? context.getResources().getStringArray(R.array.salah_calc_method_entries) : null;
            if (entries != null && entries.length > 0) {
                return entries[entries.length - 1];
            }
            return "Custom";
        }
        if (context == null || method == null) return method != null ? method.name() : "";
        String[] entries = context.getResources().getStringArray(R.array.salah_calc_method_entries);
        String[] values = context.getResources().getStringArray(R.array.salah_calc_method_values);
        for (int i = 0; i < values.length; i++) {
            if (values[i].equals(method.name())) {
                return entries[i];
            }
        }
        return method.name();
    }

    public static String getCalcMethodDisplayNameWithSummary(Context context, CalculationMethod method) {
        return getCalcMethodDisplayNameWithSummary(context, method, null);
    }

    public static String getCalcMethodDisplayNameWithSummary(Context context, CalculationMethod method, String calcMethodStr) {
        String name = getCalcMethodDisplayName(context, method, calcMethodStr);
        String angles = getAngleSummary(context, method, calcMethodStr);
        return name + " (" + angles + ")";
    }

    public static String getHighLatitudeRuleDisplayName(Context context, HighLatitudeRule rule) {
        if (rule == null) return "";
        Context ctx = (context != null) ? context : SalarmApplication.getAppContext();
        if (ctx == null) {
            return switch (rule) {
                case MIDDLE_OF_THE_NIGHT -> "Middle of the Night";
                case SEVENTH_OF_THE_NIGHT -> "Seventh of the Night";
                case TWILIGHT_ANGLE -> "Twilight Angle";
            };
        }
        return switch (rule) {
            case MIDDLE_OF_THE_NIGHT -> ctx.getString(R.string.salah_high_lat_rule_middle_of_the_night);
            case SEVENTH_OF_THE_NIGHT -> ctx.getString(R.string.salah_high_lat_rule_seventh_of_the_night);
            case TWILIGHT_ANGLE -> ctx.getString(R.string.salah_high_lat_rule_twilight_angle);
        };
    }

    public static HighLatitudeRule getHighLatitudeRule(Context context) {
        Context ctx = (context != null) ? context : SalarmApplication.getAppContext();
        SharedPreferences prefs = (ctx != null) ? getDefaultSharedPreferences(ctx) : null;
        String ruleStr = (prefs != null) ? prefs.getString(PreferencesKeys.KEY_SALAH_HIGH_LATITUDE_RULE, PreferencesDefaultValues.DEFAULT_SALAH_HIGH_LATITUDE_RULE) : PreferencesDefaultValues.DEFAULT_SALAH_HIGH_LATITUDE_RULE;
        if (!"AUTO".equalsIgnoreCase(ruleStr.trim())) {
            try {
                return HighLatitudeRule.valueOf(ruleStr.trim());
            } catch (Exception ignored) {}
        }
        CalculationMethod method = (ctx != null) ? getCalculationMethod(ctx) : CalculationMethod.MUSLIM_WORLD_LEAGUE;
        CalculationParameters params = method != null ? method.getParameters() : null;
        return (params != null) ? params.highLatitudeRule : HighLatitudeRule.MIDDLE_OF_THE_NIGHT;
    }

    public static String getHighLatitudeRuleSummary(Context context) {
        return getHighLatitudeRuleSummary(context, null);
    }

    public static String getHighLatitudeRuleSummary(Context context, CalculationMethod method) {
        Context ctx = (context != null) ? context : SalarmApplication.getAppContext();
        SharedPreferences prefs = (ctx != null) ? getDefaultSharedPreferences(ctx) : null;
        String ruleStr = (prefs != null) ? prefs.getString(PreferencesKeys.KEY_SALAH_HIGH_LATITUDE_RULE, PreferencesDefaultValues.DEFAULT_SALAH_HIGH_LATITUDE_RULE) : PreferencesDefaultValues.DEFAULT_SALAH_HIGH_LATITUDE_RULE;

        if ("AUTO".equals(ruleStr)) {
            if (method == null) {
                method = (ctx != null) ? getCalculationMethod(ctx) : CalculationMethod.MUSLIM_WORLD_LEAGUE;
            }
            if (method == CalculationMethod.MOON_SIGHTING_COMMITTEE) {
                return (ctx != null) ? ctx.getString(R.string.salah_high_lat_rule_auto_seasonal) : "Auto (Seasonal)";
            }
            CalculationParameters params = method != null ? method.getParameters() : null;
            HighLatitudeRule defaultRule = (params != null) ? params.highLatitudeRule : null;
            if (defaultRule != null && ctx != null) {
                return ctx.getString(R.string.salah_high_lat_rule_auto_format, getHighLatitudeRuleDisplayName(ctx, defaultRule));
            } else if (ctx != null) {
                return ctx.getString(R.string.salah_high_lat_rule_auto_none);
            } else {
                return "Auto (Middle of the Night)";
            }
        } else {
            try {
                HighLatitudeRule rule = HighLatitudeRule.valueOf(ruleStr);
                return getHighLatitudeRuleDisplayName(ctx, rule);
            } catch (Exception e) {
                return (ctx != null) ? ctx.getString(R.string.salah_high_lat_rule_auto_none) : "Auto (None)";
            }
        }
    }

    /**
     * Retrieves the current Madhab from preferences.
     */
    public static Madhab getMadhab(Context context) {
        SharedPreferences prefs = getDefaultSharedPreferences(context);
        String madhabStr = prefs.getString(PreferencesKeys.KEY_SALAH_MADHAB, PreferencesDefaultValues.DEFAULT_SALAH_MADHAB);
        try {
            return Madhab.valueOf(madhabStr);
        } catch (IllegalArgumentException e) {
            LogUtils.e("Invalid madhab in preferences: " + madhabStr, e);
            return Madhab.valueOf(PreferencesDefaultValues.DEFAULT_SALAH_MADHAB);
        }
    }

    /**
     * Unified reverse geocoding to get a city name from coordinates.
     */
    public static void updateCityNameFromCoords(Context context, double lat, double lon) {
        final Context appContext = context.getApplicationContext();

        AppExecutors.getNetworkIO().execute(() -> {
            try {
                // 1. Try local cache/JSON first (Priority 1 & 2)
                OfflineCity match = findNearestOfflineCity(appContext, lat, lon);
                if (match != null) {
                    String displayName = match.isNear ? appContext.getString(R.string.salarm_near_city, match.name) : match.name;
                    getDefaultSharedPreferences(appContext).edit().putString(PreferencesKeys.KEY_SALAH_CITY_NAME, displayName).apply();
                    SalahWidgetUpdateReceiver.updateWidgetsAndSchedule(appContext);
                    return;
                }

                // 2. Try online lookup if allowed (Priority 3)
                if (getDefaultSharedPreferences(appContext).getBoolean(KEY_INTERNET_ACCESS_ALLOWED, DEFAULT_INTERNET_ACCESS_ALLOWED)) {
                    NominatimClient.SearchResult res = NominatimClient.reverseGeocodeFull(lat, lon);
                    if (res != null) {
                        String locationName = res.toString();
                        getDefaultSharedPreferences(appContext).edit().putString(PreferencesKeys.KEY_SALAH_CITY_NAME, locationName).apply();

                        // Save successful online lookup to Room cache (normalized)
                        double normLat = Math.round(lat * 1000.0) / 1000.0;
                        double normLon = Math.round(lon * 1000.0) / 1000.0;
                        String nameKey = String.format(Locale.US, "%s|%s|%s", res.name, res.province, res.country);

                        CityCoordinate cached = new CityCoordinate(nameKey, res.name, res.province, res.country, normLat, normLon, res.countryCode, SalahTimezoneUtils.guessTimezone(locationName));
                        SalahDatabase.getDatabase(appContext).cityCoordinateDao().insert(cached);
                        SalahWidgetUpdateReceiver.updateWidgetsAndSchedule(appContext);
                        return;
                    }
                }

                // 3. Fallback (Priority 4)
                String fallbackName = String.format(Locale.getDefault(), "Lat: %.4f, Lon: %.4f", lat, lon);
                getDefaultSharedPreferences(appContext).edit().putString(PreferencesKeys.KEY_SALAH_CITY_NAME, fallbackName).apply();
                SalahWidgetUpdateReceiver.updateWidgetsAndSchedule(appContext);
            } catch (Throwable t) {
                LogUtils.e("Error resolving city name from coordinates", t);
            }
        });
    }

    /**
     * Extracts ONLY the street/building address component from an Address object,
     * excluding city, state/province, postal code, and country.
     */
    @NonNull
    public static String extractStreetAddress(@Nullable Address a) {
        if (a == null) return "";

        String city = a.getLocality() != null ? a.getLocality() : a.getSubAdminArea();
        String subAdmin = a.getSubAdminArea();
        String admin = a.getAdminArea();
        String country = a.getCountryName();
        String countryCode = a.getCountryCode();
        String postal = a.getPostalCode();

        String fullLine = a.getAddressLine(0);
        if (fullLine != null && !fullLine.trim().isEmpty()) {
            String[] parts = fullLine.split(",");
            StringBuilder sb = new StringBuilder();
            for (String part : parts) {
                String trimmed = part.trim();
                if (trimmed.isEmpty()) continue;

                if (isCityOrRegionComponent(trimmed, city, subAdmin, admin, country, countryCode, postal)) {
                    continue;
                }

                if (sb.length() > 0) sb.append(", ");
                sb.append(trimmed);
            }
            String extracted = sb.toString().trim();
            if (!extracted.isEmpty()) {
                return extracted;
            }
        }

        // Fallback: Try thoroughfare & subThoroughfare & featureName
        String street = null;
        if (a.getThoroughfare() != null && !a.getThoroughfare().trim().isEmpty()) {
            street = (a.getSubThoroughfare() != null && !a.getSubThoroughfare().trim().isEmpty() ? a.getSubThoroughfare().trim() + " " : "") + a.getThoroughfare().trim();
        }

        String feature = a.getFeatureName();
        if (feature != null && !feature.trim().isEmpty()) {
            feature = feature.trim();
            boolean isRedundant = (a.getSubThoroughfare() != null && feature.equalsIgnoreCase(a.getSubThoroughfare().trim()))
                || (a.getThoroughfare() != null && feature.equalsIgnoreCase(a.getThoroughfare().trim()))
                || isCityOrRegionComponent(feature, city, subAdmin, admin, country, countryCode, postal);

            if (!isRedundant) {
                if (street != null && !street.toLowerCase(Locale.ROOT).contains(feature.toLowerCase(Locale.ROOT))) {
                    street = feature + ", " + street;
                } else if (street == null) {
                    street = feature;
                }
            }
        }

        return street != null ? street.trim() : "";
    }

    private static boolean isCityOrRegionComponent(
        String segment,
        @Nullable String city,
        @Nullable String subAdmin,
        @Nullable String admin,
        @Nullable String country,
        @Nullable String countryCode,
        @Nullable String postal
    ) {
        if (segment == null || segment.trim().isEmpty()) return true;
        String segLower = segment.trim().toLowerCase(Locale.ROOT);

        if (city != null && !city.trim().isEmpty() && segLower.equals(city.trim().toLowerCase(Locale.ROOT))) {
            return true;
        }
        if (subAdmin != null && !subAdmin.trim().isEmpty() && segLower.equals(subAdmin.trim().toLowerCase(Locale.ROOT))) {
            return true;
        }
        if (admin != null && !admin.trim().isEmpty() && segLower.equals(admin.trim().toLowerCase(Locale.ROOT))) {
            return true;
        }
        if (country != null && !country.trim().isEmpty() && segLower.equals(country.trim().toLowerCase(Locale.ROOT))) {
            return true;
        }
        if (countryCode != null && !countryCode.trim().isEmpty() && segLower.equals(countryCode.trim().toLowerCase(Locale.ROOT))) {
            return true;
        }
        if (postal != null && !postal.trim().isEmpty() && segLower.contains(postal.trim().toLowerCase(Locale.ROOT))) {
            return true;
        }

        String cleaned = segLower;
        if (city != null && !city.trim().isEmpty()) {
            cleaned = cleaned.replace(city.trim().toLowerCase(Locale.ROOT), "");
        }
        if (subAdmin != null && !subAdmin.trim().isEmpty()) {
            cleaned = cleaned.replace(subAdmin.trim().toLowerCase(Locale.ROOT), "");
        }
        if (admin != null && !admin.trim().isEmpty()) {
            cleaned = cleaned.replace(admin.trim().toLowerCase(Locale.ROOT), "");
        }
        if (country != null && !country.trim().isEmpty()) {
            cleaned = cleaned.replace(country.trim().toLowerCase(Locale.ROOT), "");
        }
        if (countryCode != null && !countryCode.trim().isEmpty()) {
            cleaned = cleaned.replace(countryCode.trim().toLowerCase(Locale.ROOT), "");
        }
        if (postal != null && !postal.trim().isEmpty()) {
            cleaned = cleaned.replace(postal.trim().toLowerCase(Locale.ROOT), "");
        }

        cleaned = cleaned.replaceAll("[\\s\\d\\-_,]", "");
        return cleaned.isEmpty();
    }

    private static Map<String, Object[]> getBuiltInCoords(Context context) {
        if (sBuiltInCoords == null) {
            sBuiltInCoords = new HashMap<>();
            try (InputStream is = context.getAssets().open("city_coordinates.json")) {
                ByteArrayOutputStream result = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                int length;
                while ((length = is.read(buffer)) != -1) {
                    result.write(buffer, 0, length);
                }
                String json = result.toString("UTF-8");
                JSONObject obj = new JSONObject(json);
                Iterator<String> keys = obj.keys();
                while (keys.hasNext()) {
                    String key = keys.next();
                    try {
                        JSONObject coord = obj.getJSONObject(key);
                        sBuiltInCoords.put(key, new Object[]{coord.getDouble("lat"), coord.getDouble("lon"), coord.optString("tz", "")});
                    } catch (Exception ignored) {
                    }
                }
            } catch (Exception e) {
                LogUtils.e("Error loading built-in coordinates", e);
            }
        }
        return sBuiltInCoords;
    }

    /**
     * Calculates distance between two points in meters using Haversine formula.
     */
    public static double calculateDistance(double lat1, double lon1, double lat2, double lon2) {
        final int R = 6371000; // Radius of the earth in meters
        double latDistance = Math.toRadians(lat2 - lat1);
        double lonDistance = Math.toRadians(lon2 - lon1);
        double a = Math.sin(latDistance / 2) * Math.sin(latDistance / 2) + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * Math.sin(lonDistance / 2) * Math.sin(lonDistance / 2);
        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
        return R * c;
    }

    public static OfflineCity findNearestOfflineCity(Context context, double lat, double lon) {
        OfflineCity bestMatch = null;
        double minDistance = 80467; // 50 miles threshold

        // 1. Check local database cache (Priority 1) if not on main thread
        if (context != null && Looper.getMainLooper() != Looper.myLooper()) {
            try {
                List<CityCoordinate> cachedResults = SalahDatabase.getDatabase(context).cityCoordinateDao().getAll();
                for (CityCoordinate cached : cachedResults) {
                    double distance = calculateDistance(lat, lon, cached.latitude, cached.longitude);
                    if (distance < minDistance) {
                        minDistance = distance;
                        bestMatch = new OfflineCity();
                        bestMatch.name = cached.cityName + (cached.country != null && !cached.country.isEmpty() ? ", " + cached.country : "");
                        bestMatch.latitude = cached.latitude;
                        bestMatch.longitude = cached.longitude;
                        bestMatch.timezoneId = cached.timeZoneId;
                        bestMatch.isNear = distance > 32187; // > 20 miles
                    }
                }
            } catch (Exception e) {
                LogUtils.e("Error querying cached city coordinates", e);
            }
        }

        if (bestMatch != null) return bestMatch;

        // 2. Check built-in cities (Priority 2)
        final List<City> cities = new ArrayList<>();
        try {
            DataModel.getDataModel().run(() -> cities.addAll(DataModel.getDataModel().getAllCities()));
        } catch (Exception e) {
            LogUtils.e("Error fetching cities from DataModel", e);
        }

        Map<String, Object[]> builtInCoords = getBuiltInCoords(context);
        for (City c : cities) {
            Object[] data = builtInCoords.get(c.getId());
            if (data != null) {
                double cLat = (double) data[0];
                double cLon = (double) data[1];
                String tz = (data.length > 2 && data[2] instanceof String s && !s.isEmpty()) ? s : c.getTimeZone().getID();

                double distance = calculateDistance(lat, lon, cLat, cLon);
                if (distance < minDistance) {
                    minDistance = distance;
                    bestMatch = new OfflineCity();
                    bestMatch.name = c.getName();
                    bestMatch.latitude = cLat;
                    bestMatch.longitude = cLon;
                    bestMatch.timezoneId = tz;
                    bestMatch.isNear = distance > 32187; // > 20 miles
                }
            }
        }

        return bestMatch;
    }

    /**
     * Finds the time of the next prayer relative to now.
     * Used for scheduling widget updates.
     */
    public static long getNextPrayerTime(Context context) {
        SharedPreferences prefs = getDefaultSharedPreferences(context);
        String latStr = prefs.getString(PreferencesKeys.KEY_SALAH_LATITUDE, null);
        String lonStr = prefs.getString(PreferencesKeys.KEY_SALAH_LONGITUDE, null);
        if (latStr == null || lonStr == null) return -1;

        double[] coords = getCoordinates(context);
        CalculationMethod method = getCalculationMethod(context);
        Madhab madhab = getMadhab(context);

        Date now = new Date();
        SalahCalculator.SalahTimes times = SalahCalculator.calculateAllSalahTimes(context, now, coords[0], coords[1], method);

        Date asrTime = (madhab == Madhab.SHAFI) ? times.asrShafi : times.asrHanafi;

        long nowMs = now.getTime();
        if (nowMs < times.fajr.getTime()) return times.fajr.getTime();
        if (nowMs < times.sunrise.getTime()) return times.sunrise.getTime();
        if (nowMs < times.dhuhr.getTime()) return times.dhuhr.getTime();
        if (nowMs < asrTime.getTime()) return asrTime.getTime();
        if (nowMs < times.maghrib.getTime()) return times.maghrib.getTime();
        if (nowMs < times.isha.getTime()) return times.isha.getTime();

        // Tomorrow's Fajr
        Calendar cal = Calendar.getInstance();
        cal.add(Calendar.DAY_OF_YEAR, 1);
        SalahCalculator.SalahTimes tomorrowTimes = SalahCalculator.calculateAllSalahTimes(context, cal.getTime(), coords[0], coords[1], method);
        return tomorrowTimes.fajr.getTime();
    }

    public static String getLocalizedSalahName(Context context, String type) {
        if (type == null) return "";
        return switch (type) {
            case "FAJR" -> context.getString(R.string.fajr_label);
            case "DHUHR" -> context.getString(R.string.dhuhr_label);
            case "ASR" -> context.getString(R.string.asr_label);
            case "MAGHRIB" -> context.getString(R.string.maghrib_label);
            case "ISHA" -> context.getString(R.string.isha_label);
            case "SUNRISE" -> context.getString(R.string.sunrise_label);
            case "JUMA" -> context.getString(R.string.juma_label);
            default -> type;
        };
    }

    /**
     * Formats the next Salah event info string (countdown or time) according to
     * the user's "key_salah_display_next_event_info" preference.
     * Returns null if "nothing" is selected or if no next event time is available.
     */
    public static String getNextEventInfoText(Context context) {
        try {
            SharedPreferences prefs = getDefaultSharedPreferences(context);
            String showSetting = SettingsDAO.getSalahShowNextEventInfo(prefs);
            if ("nothing".equals(showSetting)) {
                return null;
            }

            double[] coords = getCoordinates(context);
            if (coords[0] == 0.0 && coords[1] == 0.0) {
                return null;
            }

            CalculationMethod method = getCalculationMethod(context);
            Madhab madhab = getMadhab(context);
            boolean showBothAsr = prefs.getBoolean(PreferencesKeys.KEY_SALAH_SHOW_BOTH_ASR, false) && prefs.getBoolean(PreferencesKeys.KEY_SALAH_SHOW_BOTH_ASR_IN_ALARM_EVENTS, false);
            long now = System.currentTimeMillis();

            Calendar cal = Calendar.getInstance();
            SalahCalculator.SalahTimes times = SalahCalculator.calculateAllSalahTimes(context, cal.getTime(), coords[0], coords[1], method);

            List<RelationalRule.AnchorEvent> events = new ArrayList<>();
            events.add(RelationalRule.AnchorEvent.FAJR);
            events.add(RelationalRule.AnchorEvent.SUNRISE);
            events.add(RelationalRule.AnchorEvent.DHUHR);

            if (showBothAsr) {
                events.add(RelationalRule.AnchorEvent.ASR_SHAFI);
                events.add(RelationalRule.AnchorEvent.ASR_HANAFI);
            } else {
                events.add(madhab == Madhab.HANAFI ? RelationalRule.AnchorEvent.ASR_HANAFI : RelationalRule.AnchorEvent.ASR_SHAFI);
            }

            events.add(RelationalRule.AnchorEvent.MAGHRIB);
            events.add(RelationalRule.AnchorEvent.ISHA);

            RelationalRule.AnchorEvent nextEvent = null;
            Date nextEventTime = null;

            // Find next event today
            for (RelationalRule.AnchorEvent event : events) {
                Date time = SalahCalculator.getEventTime(event, times);
                if (time != null && time.getTime() > now) {
                    if (nextEventTime == null || time.before(nextEventTime)) {
                        nextEventTime = time;
                        nextEvent = event;
                    }
                }
            }

            // If no more events today, find first event tomorrow
            if (nextEventTime == null) {
                cal.add(Calendar.DAY_OF_YEAR, 1);
                times = SalahCalculator.calculateAllSalahTimes(context, cal.getTime(), coords[0], coords[1], method);
                for (RelationalRule.AnchorEvent event : events) {
                    Date time = SalahCalculator.getEventTime(event, times);
                    if (time != null) {
                        if (nextEventTime == null || time.before(nextEventTime)) {
                            nextEventTime = time;
                            nextEvent = event;
                        }
                    }
                }
            }

            if (nextEventTime == null) {
                return null;
            }

            String eventName = RelationalRule.getEventName(context, nextEvent);
            long remainingMillis = nextEventTime.getTime() - now;

            if ("time".equals(showSetting)) {
                String formattedTime = DateFormat.getTimeFormat(context).format(nextEventTime);
                return String.format(Locale.getDefault(), context.getString(R.string.salah_next_event_info_time_format), eventName, formattedTime);
            } else {
                // countdown
                boolean showSeconds = SettingsDAO.areClockSecondsDisplayed(prefs);
                long remainingSeconds = (remainingMillis + 999) / 1000;
                int hours = (int) (remainingSeconds / 3600);
                int minutes = (int) ((remainingSeconds % 3600) / 60);
                int seconds = (int) (remainingSeconds % 60);

                String countdown;
                if (hours > 0) {
                    if (showSeconds) {
                        countdown = String.format(Locale.getDefault(), "%d:%02d:%02d", hours, minutes, seconds);
                    } else {
                        countdown = String.format(Locale.getDefault(), "%d:%02d", hours, minutes);
                    }
                } else {
                    if (showSeconds) {
                        countdown = String.format(Locale.getDefault(), "%02d:%02d", minutes, seconds);
                    } else {
                        countdown = String.format(Locale.getDefault(), "%d min", minutes);
                    }
                }

                return String.format(Locale.getDefault(), context.getString(R.string.salah_next_event_info_countdown_format), countdown, eventName);
            }
        } catch (Throwable t) {
            LogUtils.e("Error calculating next Salah event info", t);
            return null;
        }
    }

    public static class OfflineCity {
        public String name;
        public String timezoneId;
        public double latitude;
        public double longitude;
        public boolean isNear;
    }
}
