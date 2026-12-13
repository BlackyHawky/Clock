// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.alarms;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import com.best.deskclock.R;
import com.best.deskclock.data.Weekdays;
import com.best.deskclock.databinding.AlarmItemBinding;
import com.best.deskclock.provider.Alarm;
import com.best.deskclock.uidata.UiConfig;
import com.best.deskclock.utils.ClockUtils;
import com.best.deskclock.utils.ThemeUtils;
import com.best.deskclock.utils.Utils;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TimeZone;

public class AlarmAdapter extends RecyclerView.Adapter<AlarmItemViewHolder> {

    private static final String PAYLOAD_UPDATE_BACKGROUND = "PAYLOAD_UPDATE_BACKGROUND";
    private static final String PAYLOAD_UPDATE_SETTINGS = "PAYLOAD_UPDATE_SETTINGS";
    private static final String PAYLOAD_UPDATE_SYNC_ICON = "PAYLOAD_UPDATE_SYNC_ICON";

    private UiConfig.Fonts mFonts;
    private final UiConfig.DateFormat mDateFormat;
    private final UiConfig.Screen mScreen;
    private final UiConfig.Haptics mHaptics;
    private List<AlarmItemHolder> mItems = new ArrayList<>();
    private List<AlarmItemHolder> mAllItems = new ArrayList<>();
    private String mCurrentQuery = "";
    private final Set<String> mSyncedLabels = new HashSet<>();
    private final AlarmStateProvider mStateProvider;
    private Weekdays.Order mWeekdayOrder;
    private Set<String> mStatusIconsToDisplay;
    private boolean mIs24HourMode;
    private CharSequence mFormat12;
    private CharSequence mFormat24;
    private final AlarmTimeQuery.TimeWords mTimeWords;
    private final SimpleDateFormat mDateFormatNoYear;
    private final SimpleDateFormat mDateFormatWithYear;
    private final boolean mUseExpressiveBackground;

    private final Drawable.ConstantState mBgSingle;
    private final Drawable.ConstantState mBgTop;
    private final Drawable.ConstantState mBgMiddle;
    private final Drawable.ConstantState mBgBottom;
    private final Drawable.ConstantState mBgStandard;

    public AlarmAdapter(@NonNull Context context, @NonNull UiConfig.Fonts fonts, @NonNull UiConfig.DateFormat dateConfig,
                        @NonNull UiConfig.Screen screen, @NonNull UiConfig.CardStyle cardStyle, @NonNull UiConfig.Haptics haptics,
                        @NonNull Weekdays.Order weekdayOrder, @NonNull Set<String> statusIconsToDisplay, boolean is24HourMode,
                        @NonNull AlarmStateProvider stateProvider) {

        setHasStableIds(true);

        mFonts = fonts;
        mDateFormat = dateConfig;
        mScreen = screen;
        mHaptics = haptics;
        mWeekdayOrder = weekdayOrder;
        mStatusIconsToDisplay = statusIconsToDisplay;
        mStateProvider = stateProvider;
        mIs24HourMode = is24HourMode;
        mDateFormatNoYear = new SimpleDateFormat(dateConfig.pattern(), dateConfig.locale());
        mDateFormatWithYear = new SimpleDateFormat(dateConfig.patternWithYear(), dateConfig.locale());
        mUseExpressiveBackground = !screen.isTablet() && !screen.isLandscape();

        if (mUseExpressiveBackground) {
            // Phone in portrait mode: generate the 4 expressive shapes with their ripple effect
            mBgSingle = ThemeUtils.rippleDrawable(context,
                ThemeUtils.expressiveCardBackground(context, screen.metrics(), cardStyle.isBackgroundDisplayed(),
                    cardStyle.isBorderDisplayed(), cardStyle.isAmoledDarkMode(), 0, 1)).getConstantState();
            mBgTop = ThemeUtils.rippleDrawable(context,
                ThemeUtils.expressiveCardBackground(context, screen.metrics(), cardStyle.isBackgroundDisplayed(),
                    cardStyle.isBorderDisplayed(), cardStyle.isAmoledDarkMode(), 0, 3)).getConstantState();
            mBgMiddle = ThemeUtils.rippleDrawable(context,
                ThemeUtils.expressiveCardBackground(context, screen.metrics(), cardStyle.isBackgroundDisplayed(),
                    cardStyle.isBorderDisplayed(), cardStyle.isAmoledDarkMode(), 1, 3)).getConstantState();
            mBgBottom = ThemeUtils.rippleDrawable(context,
                ThemeUtils.expressiveCardBackground(context, screen.metrics(), cardStyle.isBackgroundDisplayed(),
                    cardStyle.isBorderDisplayed(), cardStyle.isAmoledDarkMode(), 2, 3)).getConstantState();
            mBgStandard = null;
        } else {
            // Tablet / Landscape: all cards are standard
            mBgStandard = ThemeUtils.rippleDrawable(
                context, ThemeUtils.cardBackground(context, screen.metrics(), cardStyle.isBackgroundDisplayed(),
                    cardStyle.isBorderDisplayed(), cardStyle.isAmoledDarkMode())).getConstantState();
            mBgSingle = mBgTop = mBgMiddle = mBgBottom = null;
        }

        mTimeWords = AlarmTimeQuery.TimeWords.of(
            dateConfig.locale(),
            context.getString(R.string.hours_label)
        );

        generateTimeFormats();
    }

    public boolean is24HourFormat() { return mIs24HourMode; }
    public UiConfig.Fonts getFonts() { return mFonts; }
    public UiConfig.DateFormat getDateFormat() { return mDateFormat; }
    public UiConfig.Screen getScreen() { return mScreen; }
    public UiConfig.Haptics getHaptics() { return mHaptics; }
    public Weekdays.Order getWeekdayOrder() { return mWeekdayOrder; }
    public boolean isStatusIconDisplayed(@NonNull String iconKey) { return mStatusIconsToDisplay.contains(iconKey); }
    public AlarmStateProvider getStateProvider() { return mStateProvider; }
    public boolean isUseExpressiveBackground() { return mUseExpressiveBackground; }
    public Drawable.ConstantState getBgSingle() { return mBgSingle; }
    public Drawable.ConstantState getBgTop() { return mBgTop; }
    public Drawable.ConstantState getBgMiddle() { return mBgMiddle; }
    public Drawable.ConstantState getBgBottom() { return mBgBottom; }
    public Drawable.ConstantState getBgStandard() { return mBgStandard; }
    public CharSequence getFormat12() { return mFormat12; }
    public CharSequence getFormat24() { return mFormat24; }
    public SimpleDateFormat getDateFormat(@NonNull TimeZone timeZone, boolean withYear) {
        SimpleDateFormat sdf = withYear ? mDateFormatWithYear : mDateFormatNoYear;
        sdf.setTimeZone(timeZone);
        return sdf;
    }

    @NonNull
    @Override
    public AlarmItemViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        AlarmItemBinding binding = AlarmItemBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false);

        return new AlarmItemViewHolder(binding, this);
    }

    @Override
    public void onBindViewHolder(@NonNull AlarmItemViewHolder holder, int position, @NonNull List<Object> payloads) {
        if (!payloads.isEmpty()) {
            if (payloads.contains(PAYLOAD_UPDATE_SETTINGS)) {
                holder.applySettings();

                AlarmItemHolder itemHolder = mItems.get(position);
                holder.bind(itemHolder);
            } else if (payloads.contains(PAYLOAD_UPDATE_BACKGROUND)) {
                holder.updateBackground();
            } else if (payloads.contains(PAYLOAD_UPDATE_SYNC_ICON)) {
                holder.updateSyncIcon();
            }
        } else {
            super.onBindViewHolder(holder, position, payloads);
        }
    }

    @Override
    public void onBindViewHolder(@NonNull AlarmItemViewHolder holder, int position) {
        holder.applySettings();

        AlarmItemHolder itemHolder = mItems.get(position);
        holder.bind(itemHolder);
    }

    @Override
    public int getItemCount() {
        return mItems.size();
    }

    @Override
    public long getItemId(int position) {
        return mItems.get(position).itemId;
    }

    public void updateConfiguration(@NonNull UiConfig.Fonts fonts, boolean is24HourMode, @NonNull Weekdays.Order weekdayOrder,
                                    @NonNull Set<String> statusIconsToDisplay) {

        boolean hasChanged = (mIs24HourMode != is24HourMode)
            || (mWeekdayOrder != weekdayOrder)
            || !Objects.equals(mStatusIconsToDisplay, statusIconsToDisplay)
            || !Objects.equals(mFonts, fonts);

        mFonts = fonts;
        mIs24HourMode = is24HourMode;
        mWeekdayOrder = weekdayOrder;
        mStatusIconsToDisplay = new HashSet<>(statusIconsToDisplay);

        if (hasChanged) {
            generateTimeFormats();

            if (getItemCount() > 0) {
                notifyItemRangeChanged(0, getItemCount(), PAYLOAD_UPDATE_SETTINGS);
            }
        }
    }

    private void generateTimeFormats() {
        Typeface alarmFont = mFonts.alarmClockFont() != null ? mFonts.alarmClockFont() : mFonts.bold();
        mFormat12 = ClockUtils.get12ModeFormat(false, 0.5f, alarmFont, "sans-serif", Typeface.BOLD, false);
        mFormat24 = ClockUtils.get24ModeFormat(false, false);
    }

    @SuppressLint("NotifyDataSetChanged")
    public void setItems(@NonNull List<AlarmItemHolder> items) {
        Iterator<AlarmItemHolder> iterator = items.iterator();

        while (iterator.hasNext()) {
            AlarmItemHolder holder = iterator.next();

            if (holder.item != null && AlarmVisualCache.isDismissed(holder.item.id)) {
                if (holder.item.isDeleteAfterUse()) {
                    // Remove the alarm from the list immediately!
                    iterator.remove();
                } else if (!holder.item.daysOfWeek.isRepeating()) {
                    // Standard one-time alarm. Just force the switch to OFF visually.
                    holder.item.enabled = false;
                }
            }
        }

        mAllItems = new ArrayList<>(items);

        updateSyncedLabels();

        applyFilter(mCurrentQuery);
    }

    public void filter(@Nullable String query) {
        mCurrentQuery = query == null ? "" : query;

        applyFilter(mCurrentQuery);
    }

    @SuppressLint("NotifyDataSetChanged")
    private void applyFilter(@NonNull String query) {
        if (query.trim().isEmpty()) {
            mItems = new ArrayList<>(mAllItems);
        } else {
            mItems = new ArrayList<>();

            String cleanedQuery = Utils.removeSpecialCharacters(query).toLowerCase(mDateFormat.locale());
            final AlarmTimeQuery timeQuery = AlarmTimeQuery.parse(query, mTimeWords);

            for (AlarmItemHolder holder : mAllItems) {
                if (holder.cleanedLabel.contains(cleanedQuery)
                    || (timeQuery != null && timeQuery.matchesTime(holder.item.hour, holder.item.minutes, mIs24HourMode))) {
                    mItems.add(holder);
                }
            }
        }

        notifyDataSetChanged();
    }

    public void removeItem(@NonNull AlarmItemHolder itemHolder) {
        mAllItems.remove(itemHolder);

        int position = mItems.indexOf(itemHolder);

        if (position != -1) {
            mItems.remove(position);
            notifyItemRemoved(position);
        }

        String removedLabel = itemHolder.item != null ? itemHolder.item.label : null;
        boolean wasSynced = removedLabel != null && mSyncedLabels.contains(removedLabel);

        updateSyncedLabels();

        if (wasSynced && !mSyncedLabels.contains(removedLabel)) {
            for (int i = 0; i < mItems.size(); i++) {
                Alarm alarm = mItems.get(i).item;
                if (alarm != null && removedLabel.equals(alarm.label)) {
                    notifyItemChanged(i, PAYLOAD_UPDATE_SYNC_ICON);
                }
            }
        }
    }

    private void updateSyncedLabels() {
        mSyncedLabels.clear();

        Set<String> seenLabels = new HashSet<>();

        for (AlarmItemHolder holder : mAllItems) {
            Alarm alarm = holder.item;
            if (alarm != null && alarm.syncByLabel && alarm.label != null && !alarm.label.trim().isEmpty()) {
                // Mark the label as synced once it has been seen at least twice.
                if (!seenLabels.add(alarm.label)) {
                    mSyncedLabels.add(alarm.label);
                }
            }
        }
    }

    public boolean isAlarmSynced(@NonNull Alarm alarm) {
        return alarm.syncByLabel
            && alarm.label != null
            && mSyncedLabels.contains(alarm.label);
    }

    public void swapItems(int fromPosition, int toPosition) {
        if (fromPosition < toPosition) {
            for (int i = fromPosition; i < toPosition; i++) {
                Collections.swap(mItems, i, i + 1);
            }
        } else {
            for (int i = fromPosition; i > toPosition; i--) {
                Collections.swap(mItems, i, i - 1);
            }
        }

        if (mCurrentQuery.trim().isEmpty()) {
            mAllItems = new ArrayList<>(mItems);
        }

        notifyItemMoved(fromPosition, toPosition);
        notifyItemRangeChanged(0, mItems.size(), PAYLOAD_UPDATE_BACKGROUND);
    }

    public List<AlarmItemHolder> getItems() {
        return mItems;
    }

    public List<AlarmItemHolder> getAllItems() {
        return mAllItems;
    }

    public interface AlarmStateProvider {
        boolean isRepeatDayStyleEnabled(long alarmId);
        boolean canPreemptivelyDismiss(@NonNull Alarm alarm);
        boolean isDismissButtonDisplayed();
    }

}
