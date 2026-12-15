/*
 * Copyright (C) 2016 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.best.deskclock.uicomponents;

import android.util.ArrayMap;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentFactory;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;
import androidx.lifecycle.Lifecycle;
import androidx.viewpager.widget.PagerAdapter;

import com.best.deskclock.DeskClock;
import com.best.deskclock.base.DeskClockFragment;
import com.best.deskclock.timer.TimerFragment;
import com.best.deskclock.uidata.UiDataModel;

import java.util.Map;

/**
 * This adapter produces the DeskClockFragments that are the content of the DeskClock tabs. The
 * adapter presents the tabs in LTR and RTL order depending on the text layout direction for the
 * current locale. To prevent issues when switching between LTR and RTL, fragments are registered
 * with the manager using position-independent tags, which is an important departure from
 * FragmentPagerAdapter.
 */
public final class FragmentTabPagerAdapter extends PagerAdapter {

    private final DeskClock mDeskClock;
    private final UiDataModel mUiDataModel;

    /**
     * The manager into which fragments are added.
     */
    private final FragmentManager mFragmentManager;

    /**
     * A fragment cache that can be accessed before {@link #instantiateItem} is called.
     */
    private final Map<UiDataModel.Tab, DeskClockFragment> mFragmentCache;

    /**
     * The active fragment transaction if one exists.
     */
    private FragmentTransaction mCurrentTransaction;

    /**
     * The current fragment displayed to the user.
     */
    private Fragment mCurrentPrimaryItem;

    public FragmentTabPagerAdapter(@NonNull DeskClock deskClock, @NonNull UiDataModel uiDataModel) {
        mDeskClock = deskClock;
        mUiDataModel = uiDataModel;
        mFragmentCache = new ArrayMap<>(getCount());
        mFragmentManager = deskClock.getSupportFragmentManager();
    }

    @Override
    public int getCount() {
        return mUiDataModel.getTabCount();
    }

    /**
     * @param position the left-to-right index of the fragment to be returned
     * @return the fragment displayed at the given {@code position}
     */
    @NonNull
    public DeskClockFragment getDeskClockFragment(int position) {
        // Fetch the tab the UiDataModel reports for the position.
        final UiDataModel.Tab tab = mUiDataModel.getTabAt(position);

        // First check the local cache for the fragment.
        DeskClockFragment fragment = mFragmentCache.get(tab);
        if (fragment != null) {
            return fragment;
        }

        // Next check the fragment manager; relevant when app is rebuilt after locale changes
        // because this adapter will be new and mFragmentCache will be empty, but the fragment
        // manager will retain the Fragments built on original application launch.
        fragment = (DeskClockFragment) mFragmentManager.findFragmentByTag(tab.name());
        if (fragment != null) {
            fragment.setFabContainer(mDeskClock);
            mFragmentCache.put(tab, fragment);
            return fragment;
        }

        // Otherwise, build the fragment from scratch.
        final String fragmentClassName = tab.getFragmentClassName();
        FragmentFactory fragmentFactory = mFragmentManager.getFragmentFactory();
        fragment = (DeskClockFragment) fragmentFactory.instantiate(mDeskClock.getClassLoader(), fragmentClassName);
        fragment.setFabContainer(mDeskClock);
        mFragmentCache.put(tab, fragment);
        return fragment;
    }

    @Override
    public void startUpdate(@NonNull ViewGroup container) {
        if (container.getId() == View.NO_ID) {
            throw new IllegalStateException("ViewPager with adapter " + this + " has no id");
        }
    }

    @NonNull
    @Override
    public Object instantiateItem(@NonNull ViewGroup container, int position) {
        if (mCurrentTransaction == null) {
            mCurrentTransaction = mFragmentManager.beginTransaction();
        }

        // Use the fragment located in the fragment manager if one exists.
        final UiDataModel.Tab tab = mUiDataModel.getTabAt(position);
        Fragment fragment = mFragmentManager.findFragmentByTag(tab.name());
        if (fragment != null) {
            mCurrentTransaction.attach(fragment);
        } else {
            fragment = getDeskClockFragment(position);
            mCurrentTransaction.add(container.getId(), fragment, tab.name());
        }

        if (fragment != mCurrentPrimaryItem) {
            fragment.setMenuVisibility(false);
            mCurrentTransaction.setMaxLifecycle(fragment, Lifecycle.State.STARTED);
        }

        return fragment;
    }

    @Override
    public void destroyItem(@NonNull ViewGroup container, int position, @NonNull Object object) {
        if (mCurrentTransaction == null) {
            mCurrentTransaction = mFragmentManager.beginTransaction();
        }
        final DeskClockFragment fragment = (DeskClockFragment) object;
        fragment.setFabContainer(null);
        mCurrentTransaction.detach(fragment);
    }

    @Override
    public void setPrimaryItem(@NonNull ViewGroup container, int position, @NonNull Object object) {
        final Fragment fragment = (Fragment) object;
        if (fragment != mCurrentPrimaryItem) {
            if (mCurrentPrimaryItem != null) {
                mCurrentPrimaryItem.setMenuVisibility(false);

                if (mCurrentTransaction == null) {
                    mCurrentTransaction = mFragmentManager.beginTransaction();
                }

                mCurrentTransaction.setMaxLifecycle(mCurrentPrimaryItem, Lifecycle.State.STARTED);
            }

            fragment.setMenuVisibility(true);

            if (mCurrentTransaction == null) {
                mCurrentTransaction = mFragmentManager.beginTransaction();
            }

            mCurrentTransaction.setMaxLifecycle(fragment, Lifecycle.State.RESUMED);

            mCurrentPrimaryItem = fragment;
        }
    }

    @Override
    public void finishUpdate(@NonNull ViewGroup container) {
        if (mCurrentTransaction != null) {
            mCurrentTransaction.commitAllowingStateLoss();
            mCurrentTransaction = null;
            mFragmentManager.executePendingTransactions();
        }
    }

    @Override
    public boolean isViewFromObject(@NonNull View view, @NonNull Object object) {
        return ((Fragment) object).getView() == view;
    }

    @Override
    public int getItemPosition(@NonNull Object object) {
        // Since we only call `notifyDataSetChanged()` when a major change occurs (such as adding or removing tabs),
        // we instruct the ViewPager to detach and re-evaluate all its active fragments.
        return POSITION_NONE;
    }

    public void clearCache() {
        mFragmentCache.clear();
    }

    /**
     * @return the timer fragment if it already exists, without creating it; {@code null} otherwise
     */
    @Nullable
    public TimerFragment getExistingTimerFragment() {
        final UiDataModel.Tab tab = UiDataModel.Tab.TIMERS;
        Fragment fragment = mFragmentCache.get(tab);

        if (fragment == null) {
            fragment = mFragmentManager.findFragmentByTag(tab.name());
        }

        return fragment instanceof TimerFragment timerFragment ? timerFragment : null;
    }

}
