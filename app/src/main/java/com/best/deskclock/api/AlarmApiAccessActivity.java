// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.api;

import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.best.deskclock.R;
import com.best.deskclock.uicomponents.CollapsingToolbarBaseActivity;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * Lets the user authorize which installed apps can access the public alarms API.
 */
public class AlarmApiAccessActivity extends CollapsingToolbarBaseActivity {

    @Override
    protected String getActivityTitle() {
        return getString(R.string.alarm_api_access_title);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        ListView listView = new ListView(this);
        listView.setId(android.R.id.list);
        int padding = (int) (16 * getResources().getDisplayMetrics().density);
        listView.setPadding(0, padding / 2, 0, padding);
        listView.setClipToPadding(false);

        // Replace content frame contents with list
        ViewGroup content = findViewById(R.id.content_frame);
        content.removeAllViews();
        content.addView(listView, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        List<AppEntry> apps = loadApps();
        listView.setAdapter(new AppsAdapter(apps));
    }

    @NonNull
    private List<AppEntry> loadApps() {
        PackageManager pm = getPackageManager();
        Set<String> allowed = AlarmApiAccessStore.getAllowedPackages(this);
        java.util.LinkedHashMap<String, AppEntry> byPackage = new java.util.LinkedHashMap<>();
        String self = getPackageName();

        // Prefer launchable apps (works with package visibility).
        android.content.Intent launcher = new android.content.Intent(android.content.Intent.ACTION_MAIN);
        launcher.addCategory(android.content.Intent.CATEGORY_LAUNCHER);
        List<android.content.pm.ResolveInfo> launchables = pm.queryIntentActivities(launcher, 0);
        for (android.content.pm.ResolveInfo ri : launchables) {
            if (ri.activityInfo == null || ri.activityInfo.applicationInfo == null) continue;
            ApplicationInfo info = ri.activityInfo.applicationInfo;
            addEntry(pm, byPackage, allowed, self, info, false);
        }

        // Also include already-authorized apps (even if not launchable/system-hidden).
        for (String pkg : allowed) {
            if (byPackage.containsKey(pkg) || self.equals(pkg)) continue;
            try {
                ApplicationInfo info = pm.getApplicationInfo(pkg, 0);
                addEntry(pm, byPackage, allowed, self, info, true);
            } catch (PackageManager.NameNotFoundException ignored) {
                // Keep stale authorized package visible so user can revoke it.
                byPackage.put(pkg, new AppEntry(pkg, pkg, getDrawable(android.R.drawable.sym_def_app_icon), true));
            }
        }

        List<AppEntry> result = new ArrayList<>(byPackage.values());
        Collections.sort(result, (a, b) -> {
            if (a.allowed != b.allowed) return a.allowed ? -1 : 1;
            return a.label.compareToIgnoreCase(b.label);
        });
        return result;
    }

    private void addEntry(@NonNull PackageManager pm, @NonNull java.util.LinkedHashMap<String, AppEntry> byPackage,
                          @NonNull Set<String> allowed, @NonNull String self, @NonNull ApplicationInfo info, boolean force) {
        if (self.equals(info.packageName) || byPackage.containsKey(info.packageName)) {
            return;
        }
        boolean isSystem = (info.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
        boolean isAllowed = allowed.contains(info.packageName);
        if (isSystem && !isAllowed && !force) {
            return;
        }
        CharSequence label = pm.getApplicationLabel(info);
        Drawable icon = pm.getApplicationIcon(info);
        byPackage.put(info.packageName, new AppEntry(info.packageName, String.valueOf(label), icon, isAllowed));
    }

    private static final class AppEntry {
        final String packageName;
        final String label;
        final Drawable icon;
        boolean allowed;

        AppEntry(String packageName, String label, Drawable icon, boolean allowed) {
            this.packageName = packageName;
            this.label = label;
            this.icon = icon;
            this.allowed = allowed;
        }
    }

    private final class AppsAdapter extends BaseAdapter {
        private final List<AppEntry> items;

        AppsAdapter(List<AppEntry> items) {
            this.items = items;
        }

        @Override
        public int getCount() {
            return items.size();
        }

        @Override
        public AppEntry getItem(int position) {
            return items.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            View row = convertView;
            if (row == null) {
                row = LayoutInflater.from(parent.getContext())
                        .inflate(R.layout.item_alarm_api_app_access, parent, false);
            }
            AppEntry entry = getItem(position);
            ImageView icon = row.findViewById(R.id.app_icon);
            TextView title = row.findViewById(R.id.app_label);
            TextView pkg = row.findViewById(R.id.app_package);
            CheckBox check = row.findViewById(R.id.app_allowed);

            icon.setImageDrawable(entry.icon);
            title.setText(entry.label);
            pkg.setText(entry.packageName);
            check.setOnCheckedChangeListener(null);
            check.setChecked(entry.allowed);

            View.OnClickListener toggle = v -> {
                boolean newValue = !entry.allowed;
                entry.allowed = newValue;
                check.setChecked(newValue);
                AlarmApiAccessStore.setAllowed(AlarmApiAccessActivity.this, entry.packageName, newValue);
            };
            row.setOnClickListener(toggle);
            check.setOnClickListener(v -> {
                boolean newValue = check.isChecked();
                entry.allowed = newValue;
                AlarmApiAccessStore.setAllowed(AlarmApiAccessActivity.this, entry.packageName, newValue);
            });
            return row;
        }
    }
}
