/*
 * Copyright (C) 2023 The LineageOS Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.best.deskclock.timer;

import static androidx.core.util.TypedValueCompat.dpToPx;
import static com.best.deskclock.settings.PreferencesDefaultValues.DEFAULT_SORT_TIMER_MANUALLY;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.util.SparseBooleanArray;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.util.Consumer;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.RecyclerView;

import com.best.deskclock.R;
import com.best.deskclock.data.DataModel;
import com.best.deskclock.data.Timer;
import com.best.deskclock.data.TimerListener;
import com.best.deskclock.uicomponents.ItemTouchHelperContract;
import com.best.deskclock.uidata.UiConfig;
import com.best.deskclock.utils.ThemeUtils;
import com.best.deskclock.utils.Utils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * This adapter produces a {@link TimerViewHolder} for each timer.
 */
public class TimerAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> implements TimerListener, ItemTouchHelperContract {

    public static final int SINGLE_TIMER = 0;
    public static final int MULTIPLE_TIMERS = 1;
    public static final int MULTIPLE_TIMERS_COMPACT = 2;

    private static final String PAYLOAD_UPDATE_BACKGROUND = "PAYLOAD_UPDATE_BACKGROUND";
    private static final String PAYLOAD_UPDATE_STATE = "PAYLOAD_UPDATE_STATE";
    private static final String PAYLOAD_UPDATE_SETTINGS = "PAYLOAD_UPDATE_SETTINGS";

    private UiConfig.Fonts mFonts;
    private final UiConfig.Screen mScreen;
    private final UiConfig.Haptics mHaptics;
    private final DataModel mDataModel;
    private final Locale mLocale;
    private TimerSettings mSettings;
    private final SparseBooleanArray mAnimatedTimerIds = new SparseBooleanArray();
    private List<Timer> mCachedTimers = new ArrayList<>();
    private List<Timer> mAllCachedTimers = new ArrayList<>();
    private String mCurrentQuery = "";
    private boolean mIsSearchActive;
    private final Consumer<String> mTimerOrderSaver;
    private final TimerClickHandler mTimerClickHandler;
    private RecyclerView mRecyclerView;
    private long mCurrentCategoryId;
    private boolean mWasSortedByCategory;
    private boolean mWasCompactMode;
    private boolean mWasSingleMode;
    private boolean mIsLoaded = false;

    private final TimerDurationQuery.UnitWords mUnitWords;

    private final Drawable.ConstantState mBgStandard;
    private final Drawable.ConstantState mBgStart;  // Top (Portrait) or Left (Landscape)
    private final Drawable.ConstantState mBgMiddle; // Middle
    private final Drawable.ConstantState mBgEnd;    // Bottom (Portrait) or Right (Landscape)

    public TimerAdapter(@NonNull Context context, @NonNull DataModel dataModel, @NonNull TimerClickHandler timerClickHandler,
                        @NonNull UiConfig.Fonts fonts, @NonNull UiConfig.Screen screen, @NonNull UiConfig.CardStyle cardStyle,
                        @Nullable UiConfig.Haptics haptics, @NonNull Locale locale, @NonNull TimerSettings settings, long initialCategoryId,
                        @NonNull Consumer<String> timerOrderSaver) {

        mDataModel = dataModel;
        mTimerClickHandler = timerClickHandler;
        mFonts = fonts;
        mScreen = screen;
        mHaptics = haptics;
        mLocale = locale;
        mSettings = settings;
        mCurrentCategoryId = initialCategoryId;
        mTimerOrderSaver = timerOrderSaver;
        mWasCompactMode = settings.isCompactTimersDisplayed;
        mWasSingleMode = settings.isSingleTimerMode;
        mWasSortedByCategory = settings.areTimersSortedByCategory;

        mBgStandard = ThemeUtils.rippleDrawable(context, ThemeUtils.cardBackground(context, screen.metrics(),
            cardStyle.isBackgroundDisplayed(), cardStyle.isBorderDisplayed(), cardStyle.isAmoledDarkMode())).getConstantState();

        if (!screen.isTablet()) {
            if (screen.isLandscape()) {
                mBgStart = ThemeUtils.rippleDrawable(context,
                    ThemeUtils.expressiveCardBackgroundForLandscape(context, screen.metrics(), cardStyle.isBackgroundDisplayed(),
                        cardStyle.isBorderDisplayed(), cardStyle.isAmoledDarkMode(), 0, 3)).getConstantState();
                mBgMiddle = ThemeUtils.rippleDrawable(context,
                    ThemeUtils.expressiveCardBackgroundForLandscape(context, screen.metrics(), cardStyle.isBackgroundDisplayed(),
                        cardStyle.isBorderDisplayed(), cardStyle.isAmoledDarkMode(), 1, 3)).getConstantState();
                mBgEnd = ThemeUtils.rippleDrawable(context,
                    ThemeUtils.expressiveCardBackgroundForLandscape(context, screen.metrics(), cardStyle.isBackgroundDisplayed(),
                        cardStyle.isBorderDisplayed(), cardStyle.isAmoledDarkMode(), 2, 3)).getConstantState();
            } else {
                mBgStart = ThemeUtils.rippleDrawable(context,
                    ThemeUtils.expressiveCardBackground(context, screen.metrics(), cardStyle.isBackgroundDisplayed(),
                        cardStyle.isBorderDisplayed(), cardStyle.isAmoledDarkMode(), 0, 3)).getConstantState();
                mBgMiddle = ThemeUtils.rippleDrawable(context,
                    ThemeUtils.expressiveCardBackground(context, screen.metrics(), cardStyle.isBackgroundDisplayed(),
                        cardStyle.isBorderDisplayed(), cardStyle.isAmoledDarkMode(), 1, 3)).getConstantState();
                mBgEnd = ThemeUtils.rippleDrawable(context,
                    ThemeUtils.expressiveCardBackground(context, screen.metrics(), cardStyle.isBackgroundDisplayed(),
                        cardStyle.isBorderDisplayed(), cardStyle.isAmoledDarkMode(), 2, 3)).getConstantState();
            }
        } else {
            mBgStart = mBgMiddle = mBgEnd = null;
        }

        mUnitWords = TimerDurationQuery.UnitWords.of(
            locale,
            context.getString(R.string.label_hours), context.getString(R.string.hours_label),
            context.getString(R.string.label_minutes), context.getString(R.string.minutes_label),
            context.getString(R.string.label_seconds), context.getString(R.string.seconds_label)
        );

        refreshTimersCache();
    }

    public TimerClickHandler getTimerClickHandler() { return mTimerClickHandler; }
    public TimerSettings getSettings() { return mSettings; }
    public UiConfig.Fonts getFonts() { return mFonts; }
    public UiConfig.Screen getScreen() { return mScreen; }
    public Locale getLocale() { return mLocale; }
    public boolean isLoaded() { return mIsLoaded; }
    public UiConfig.Haptics getHaptics() { return mHaptics; }
    public Drawable.ConstantState getBgStandard() { return mBgStandard; }
    public Drawable.ConstantState getBgStart() { return mBgStart; }
    public Drawable.ConstantState getBgMiddle() { return mBgMiddle; }
    public Drawable.ConstantState getBgEnd() { return mBgEnd; }

    @Override
    public void onAttachedToRecyclerView(@NonNull RecyclerView recyclerView) {
        super.onAttachedToRecyclerView(recyclerView);
        mRecyclerView = recyclerView;
    }

    @Override
    public void onDetachedFromRecyclerView(@NonNull RecyclerView recyclerView) {
        super.onDetachedFromRecyclerView(recyclerView);
        mRecyclerView = null;
    }

    @Override
    public void onViewAttachedToWindow(@NonNull RecyclerView.ViewHolder itemViewHolder) {
        super.onViewAttachedToWindow(itemViewHolder);
        TimerViewHolder holder = (TimerViewHolder) itemViewHolder;
        Timer timer = holder.getTimer();

        if (timer != null && !timer.isReset()) {
            holder.startUpdating();
        }
    }

    @Override
    public void onViewDetachedFromWindow(@NonNull RecyclerView.ViewHolder itemViewHolder) {
        super.onViewDetachedFromWindow(itemViewHolder);
        TimerViewHolder holder = (TimerViewHolder) itemViewHolder;

        holder.stopUpdating();
    }

    @Override
    public int getItemCount() {
        return getTimers().size();
    }

    @Override
    public int getItemViewType(int position) {
        if (mAllCachedTimers.size() == 1) {
            return (mScreen.isTablet() || mScreen.isPortrait()) ? SINGLE_TIMER : MULTIPLE_TIMERS;
        } else {
            if (mScreen.isPortrait() && mSettings.isCompactTimersDisplayed) {
                return MULTIPLE_TIMERS_COMPACT;
            } else {
                return MULTIPLE_TIMERS;
            }
        }
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        Context context = parent.getContext();
        LayoutInflater inflater = LayoutInflater.from(context);
        View view;
        if (viewType == SINGLE_TIMER) {
            view = inflater.inflate(R.layout.timer_single_item, parent, false);
        } else if (viewType == MULTIPLE_TIMERS) {
            view = inflater.inflate(R.layout.timer_item, parent, false);
        } else {
            view = inflater.inflate(R.layout.timer_item_compact, parent, false);
        }

        return new TimerViewHolder(view, this, viewType);
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder itemViewHolder, int position) {
        TimerViewHolder holder = (TimerViewHolder) itemViewHolder;
        Timer timer = getTimer(position);

        holder.applySettings();

        boolean hasBeenAnimated = mAnimatedTimerIds.get(timer.getId(), false);
        boolean isFirstAppearance = !hasBeenAnimated;

        if (isFirstAppearance) {
            mAnimatedTimerIds.put(timer.getId(), true);
        }

        holder.onBind(timer.getId(), isFirstAppearance);
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder itemViewHolder, int position, @NonNull List<Object> payloads) {
        if (!payloads.isEmpty()) {
            TimerViewHolder holder = (TimerViewHolder) itemViewHolder;

            if (payloads.contains(PAYLOAD_UPDATE_SETTINGS)) {
                holder.applySettings();
                Timer timer = getTimer(position);
                holder.onBind(timer.getId(), false);
            } else {
                if (payloads.contains(PAYLOAD_UPDATE_BACKGROUND)) {
                    holder.updateBackground();
                }

                if (payloads.contains(PAYLOAD_UPDATE_STATE)) {
                    Timer timer = getTimer(position);
                    holder.onBind(timer.getId(), true);
                }
            }
        } else {
            super.onBindViewHolder(itemViewHolder, position, payloads);
        }
    }

    @SuppressLint("NotifyDataSetChanged")
    @Override
    public void timerAdded(@NonNull Timer timer) {
        refreshTimersCache();
        saveTimerList();

        int position = getTimers().indexOf(timer);

        if (mAllCachedTimers.size() == 2) {
            notifyDataSetChanged();
        } else if (position != RecyclerView.NO_POSITION) {
            notifyItemInserted(position);

            // Update the items before the new timer (if there is one)
            if (position > 0) {
                notifyItemRangeChanged(0, position, PAYLOAD_UPDATE_BACKGROUND);
            }

            // Update the items after the new timer (if there is one)
            if (position < getItemCount() - 1) {
                int itemsAfterCount = getItemCount() - position - 1;
                notifyItemRangeChanged(position + 1, itemsAfterCount, PAYLOAD_UPDATE_BACKGROUND);
            }
        }

        updateTime();
    }

    @SuppressLint("NotifyDataSetChanged")
    @Override
    public void timerRemoved(@NonNull Timer timer) {
        mAnimatedTimerIds.delete(timer.getId());

        int positionToRemove = getTimerPosition(timer.getId());

        refreshTimersCache();
        saveTimerList();

        if (positionToRemove != RecyclerView.NO_POSITION) {
            notifyItemRemoved(positionToRemove);
        }

        if (mAllCachedTimers.size() == 1) {
            // Use notifyDataSetChanged() to avoid flickering when switching from two timers to a single timer.
            notifyDataSetChanged();
        } else if (positionToRemove != RecyclerView.NO_POSITION) {
            notifyItemRangeChanged(0, getItemCount(), PAYLOAD_UPDATE_BACKGROUND);
        }
    }

    @SuppressLint("NotifyDataSetChanged")
    @Override
    public void timerUpdated(@NonNull Timer before, @NonNull Timer after) {
        int oldPosition = getTimerPosition(before.getId());

        refreshTimersCache();

        int newPosition = getTimerPosition(after.getId());

        if (oldPosition == RecyclerView.NO_POSITION && newPosition == RecyclerView.NO_POSITION) {
            return;
        }

        if (oldPosition != RecyclerView.NO_POSITION && newPosition != RecyclerView.NO_POSITION) {
            if (oldPosition != newPosition) {
                // Dynamic sorting: Use notifyItemMoved() to automatically animate the timer to its
                // new position when its state changes (unlike swapTimers which handles manual drag-and-drop).
                notifyItemMoved(oldPosition, newPosition);

                int startPosition = Math.min(oldPosition, newPosition);
                int itemCount = Math.abs(oldPosition - newPosition) + 1;

                // Update timer backgrounds.
                notifyItemRangeChanged(startPosition, itemCount, PAYLOAD_UPDATE_BACKGROUND);

                // Update the Play/Pause button icon.
                notifyItemChanged(newPosition, PAYLOAD_UPDATE_STATE);
            } else {
                notifyItemChanged(newPosition, null);
            }
        } else {
            // Fallback
            notifyDataSetChanged();
        }

        updateTime();
    }

    @Override
    public void onRowMoved(int fromPosition, int toPosition) {
        swapTimers(fromPosition, toPosition);
    }

    @Override
    public void onRowSelected(@NonNull RecyclerView.ViewHolder viewHolder) {
        // Draw a shadow under the timer card when it's dragging.
        viewHolder.itemView.setTranslationZ(dpToPx(6, mScreen.metrics()));
    }

    @Override
    public void onRowClear(@NonNull RecyclerView.ViewHolder viewHolder) {
        // Remove the shadow under the city card when the drag is complete.
        viewHolder.itemView.setTranslationZ(0f);
    }

    public void onRowSaved() {
        // Save the timer list once the user interaction is complete.
        saveTimerList();
    }

    public int getTimerPosition(int timerId) {
        for (int i = 0; i < mCachedTimers.size(); i++) {
            if (mCachedTimers.get(i).getId() == timerId) {
                return i;
            }
        }

        return RecyclerView.NO_POSITION;
    }

    @SuppressLint("NotifyDataSetChanged")
    public void updateConfiguration(@NonNull TimerSettings settings, @NonNull UiConfig.Fonts fonts) {
        boolean viewTypeChanged = (mWasCompactMode != settings.isCompactTimersDisplayed)
            || (mWasSingleMode != settings.isSingleTimerMode)
            || (mWasSortedByCategory != settings.areTimersSortedByCategory);

        int previousCount = mCachedTimers.size();

        mWasCompactMode = settings.isCompactTimersDisplayed;
        mWasSingleMode = settings.isSingleTimerMode;
        mWasSortedByCategory = settings.areTimersSortedByCategory;

        mSettings = settings;
        mFonts = fonts;
        refreshTimersCache();

        if (viewTypeChanged || previousCount != getItemCount()) {
            notifyDataSetChanged();
        } else if (getItemCount() > 0) {
            notifyItemRangeChanged(0, getItemCount(), PAYLOAD_UPDATE_SETTINGS);
        }
    }

    @SuppressLint("NotifyDataSetChanged")
    public void setCurrentCategoryId(long categoryId) {
        mCurrentCategoryId = categoryId;
        refreshTimersCache();
        notifyDataSetChanged();
    }

    /**
     * Iterates through all active {@link TimerViewHolder} instances and updates their state.
     * <p>
     * This method ensures that each timer view updates at the appropriate interval
     * based on its current state (e.g., paused or running).</p>
     */
    void updateTime() {
        if (mRecyclerView == null) {
            return;
        }

        for (int i = 0; i < mRecyclerView.getChildCount(); i++) {
            View child = mRecyclerView.getChildAt(i);
            TimerViewHolder holder = (TimerViewHolder) mRecyclerView.getChildViewHolder(child);

            Timer timer = holder.getTimer();
            if (timer != null && !timer.isReset()) {
                holder.startUpdating();
            } else {
                holder.stopUpdating();
            }
        }
    }

    /**
     * Stops the update cycle for all active {@link TimerViewHolder} instances.
     * <p>
     * It should be called when the timer list is no longer visible or when the fragment
     * is paused to prevent unnecessary background updates and potential memory leaks.
     */
    public void stopAllUpdating() {
        if (mRecyclerView == null) {
            return;
        }

        for (int i = 0; i < mRecyclerView.getChildCount(); i++) {
            View child = mRecyclerView.getChildAt(i);
            TimerViewHolder holder = (TimerViewHolder) mRecyclerView.getChildViewHolder(child);
            holder.stopUpdating();
        }
    }

    Timer getTimer(int index) {
        return getTimers().get(index);
    }

    public List<Timer> getTimers() {
        return mCachedTimers;
    }

    private boolean belongsToCategory(@NonNull Timer timer, long categoryId) {
        for (long id : timer.getCategoryIds()) {
            if (id == categoryId) {
                return true;
            }
        }
        return false;
    }

    private List<Timer> applyManualOrder(@NonNull List<Timer> sourceTimers, @Nullable String savedOrder) {
        if (TextUtils.isEmpty(savedOrder)) {
            return new ArrayList<>(sourceTimers);
        }

        String[] timerIds = savedOrder.split(",");
        List<Timer> orderedList = new ArrayList<>(sourceTimers.size());

        for (String id : timerIds) {
            try {
                int timerId = Integer.parseInt(id);
                for (Timer timer : sourceTimers) {
                    if (timer.getId() == timerId && !orderedList.contains(timer)) {
                        orderedList.add(timer);
                        break;
                    }
                }
            } catch (NumberFormatException ignored) {}
        }

        for (Timer timer : sourceTimers) {
            if (!orderedList.contains(timer)) {
                orderedList.add(0, timer);
            }
        }

        return orderedList;
    }

    private List<Timer> buildSortedTimerList(@NonNull List<Timer> sourceTimers, boolean sortByCategory, long categoryId) {
        List<Timer> filteredTimers;
        if (sortByCategory) {
            filteredTimers = new ArrayList<>();
            for (Timer timer : sourceTimers) {
                if (belongsToCategory(timer, categoryId)) {
                    filteredTimers.add(timer);
                }
            }
        } else {
            filteredTimers = sourceTimers;
        }

        if (!mSettings.timerSorting.equals(DEFAULT_SORT_TIMER_MANUALLY)) {
            Collections.sort(filteredTimers, Timer.createTimerStateComparator(mSettings.timerSorting));
            return filteredTimers;
        } else {
            return applyManualOrder(filteredTimers, mSettings.savedTimerOrder);
        }
    }

    public boolean hasMultipleTimers() {
        return mAllCachedTimers.size() > 1;
    }

    public void filter(@Nullable String query) {
        final String newQuery = query == null ? "" : query;

        if (newQuery.equals(mCurrentQuery)) {
            return;
        }

        mCurrentQuery = newQuery;

        refreshWithAnimation();
    }

    /**
     * While a search is active, the list spans every category and the query, if any, filters it.
     */
    public void setSearchActive(boolean searchActive) {
        if (mIsSearchActive == searchActive) {
            return;
        }

        mIsSearchActive = searchActive;

        if (!searchActive) {
            mCurrentQuery = "";
        }

        refreshWithAnimation();
    }

    /**
     * Rebuilds the cached lists and dispatches fine-grained updates, so the list animates instead of blinking.
     */
    @SuppressLint("NotifyDataSetChanged")
    private void refreshWithAnimation() {
        final List<Timer> oldTimers = mCachedTimers;
        final boolean wasSingle = mAllCachedTimers.size() == 1;

        refreshTimersCache();

        // The item view type changes for every item: a full rebind is needed.
        if (wasSingle != (mAllCachedTimers.size() == 1)) {
            notifyDataSetChanged();
            return;
        }

        final List<Timer> newTimers = mCachedTimers;

        DiffUtil.calculateDiff(new DiffUtil.Callback() {
            @Override
            public int getOldListSize() {
                return oldTimers.size();
            }

            @Override
            public int getNewListSize() {
                return newTimers.size();
            }

            @Override
            public boolean areItemsTheSame(int oldPosition, int newPosition) {
                return oldTimers.get(oldPosition).getId() == newTimers.get(newPosition).getId();
            }

            @Override
            public boolean areContentsTheSame(int oldPosition, int newPosition) {
                // Every data model change goes through refreshTimersCache(): only membership and order differ.
                return true;
            }
        }).dispatchUpdatesTo(this);

        // Card backgrounds depend on the position in the list.
        if (getItemCount() > 0) {
            notifyItemRangeChanged(0, getItemCount(), PAYLOAD_UPDATE_BACKGROUND);
        }
    }

    public void refreshTimersCache() {
        mIsLoaded = true;
        List<Timer> sourceTimers = new ArrayList<>(mDataModel.getTimers());
        mAllCachedTimers = buildSortedTimerList(sourceTimers, mSettings.areTimersSortedByCategory && !mIsSearchActive, mCurrentCategoryId);
        mCachedTimers = applySearchFilter(mAllCachedTimers, mIsSearchActive ? mCurrentQuery : "");
    }

    /**
     * Always returns a new list, so that mCachedTimers and mAllCachedTimers never share the same instance.
     */
    @NonNull
    private List<Timer> applySearchFilter(@NonNull List<Timer> timers, @NonNull String query) {
        if (query.trim().isEmpty()) {
            return new ArrayList<>(timers);
        }

        final String cleanedQuery = Utils.removeSpecialCharacters(query).toLowerCase(mLocale);
        final TimerDurationQuery durationQuery = TimerDurationQuery.parse(query, mUnitWords);
        final List<Timer> result = new ArrayList<>();

        for (Timer timer : timers) {
            final String label = timer.getLabel() != null ? timer.getLabel() : "";

            if (Utils.removeSpecialCharacters(label).toLowerCase(mLocale).contains(cleanedQuery)
                || (durationQuery != null && durationQuery.matches(timer.getLength()))) {
                result.add(timer);
            }
        }

        return result;
    }

    public void saveTimerList() {
        // While searching, mAllCachedTimers spans every category and may follow an automatic sort order,
        // so it must not overwrite the saved manual order.
        if (mIsSearchActive && !DEFAULT_SORT_TIMER_MANUALLY.equals(mSettings.timerSorting)) {
            return;
        }

        List<Timer> allTimers = new ArrayList<>(mDataModel.getTimers());
        if (allTimers.isEmpty()) {
            mTimerOrderSaver.accept(null);
            return;
        }

        List<Timer> listToSave;
        if (!mSettings.areTimersSortedByCategory) {
            listToSave = mAllCachedTimers;
        } else {
            List<Timer> fullOrderedList = applyManualOrder(allTimers, mSettings.savedTimerOrder);

            Set<Integer> visibleIds = new HashSet<>(mAllCachedTimers.size());
            for (Timer timer : mAllCachedTimers) {
                visibleIds.add(timer.getId());
            }

            listToSave = new ArrayList<>(fullOrderedList.size());
            int visibleIndex = 0;
            for (Timer timer : fullOrderedList) {
                if (visibleIds.contains(timer.getId())) {
                    listToSave.add(mAllCachedTimers.get(visibleIndex++));
                } else {
                    listToSave.add(timer);
                }
            }
        }

        // Convert list of IDs to string
        StringBuilder sb = new StringBuilder();
        for (Timer timer : listToSave) {
            sb.append(timer.getId()).append(",");
        }

        // Delete the last comma
        if (!TextUtils.isEmpty(sb)) {
            sb.setLength(sb.length() - 1);
        }

        mTimerOrderSaver.accept(sb.toString());
    }

    public void swapTimers(int fromPosition, int toPosition) {
        List<Timer> dataModelTimers = mDataModel.getTimers();

        if (fromPosition < toPosition) {
            for (int i = fromPosition; i < toPosition; i++) {
                Timer first = mCachedTimers.get(i);
                Timer second = mCachedTimers.get(i + 1);
                Collections.swap(mCachedTimers, i, i + 1);
                swapInList(mAllCachedTimers, first, second);
                swapInList(dataModelTimers, first, second);
            }
        } else {
            for (int i = fromPosition; i > toPosition; i--) {
                Timer first = mCachedTimers.get(i);
                Timer second = mCachedTimers.get(i - 1);
                Collections.swap(mCachedTimers, i, i - 1);
                swapInList(mAllCachedTimers, first, second);
                swapInList(dataModelTimers, first, second);
            }
        }

        notifyItemMoved(fromPosition, toPosition);
        notifyItemRangeChanged(0, mCachedTimers.size(), PAYLOAD_UPDATE_BACKGROUND);
    }

    private void swapInList(@NonNull List<Timer> list, @NonNull Timer first, @NonNull Timer second) {
        int firstIndex = list.indexOf(first);
        int secondIndex = list.indexOf(second);

        if (firstIndex != -1 && secondIndex != -1) {
            Collections.swap(list, firstIndex, secondIndex);
        }
    }

}
