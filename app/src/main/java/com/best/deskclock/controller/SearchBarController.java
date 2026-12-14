// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.controller;

import android.os.Bundle;
import android.view.MenuItem;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.SearchView;
import androidx.fragment.app.Fragment;

import com.best.deskclock.utils.Utils;

public final class SearchBarController {

    private static final String KEY_IS_SEARCH_MODE = "is_search_mode";
    private static final String KEY_IS_SEARCH_FOCUSED = "is_search_focused";
    private static final String KEY_SEARCH_QUERY = "search_query";

    private final Fragment mFragment;
    private final Callbacks mCallbacks;

    private boolean mIsActive;
    private boolean mIsFocused;
    private String mQuery = "";
    private SearchView mSearchView;

    public SearchBarController(@NonNull Fragment fragment, @NonNull Callbacks callbacks) {
        mFragment = fragment;
        mCallbacks = callbacks;
    }

    public boolean isActive() {
        return mIsActive;
    }

    @NonNull
    public String getQuery() {
        return mQuery;
    }

    public void restoreState(@Nullable Bundle savedInstanceState) {
        if (savedInstanceState == null) {
            return;
        }

        mIsActive = savedInstanceState.getBoolean(KEY_IS_SEARCH_MODE, false);
        mIsFocused = savedInstanceState.getBoolean(KEY_IS_SEARCH_FOCUSED, false);
        mQuery = savedInstanceState.getString(KEY_SEARCH_QUERY, "");
    }

    public void saveState(@NonNull Bundle outState) {
        outState.putBoolean(KEY_IS_SEARCH_MODE, mIsActive);
        outState.putBoolean(KEY_IS_SEARCH_FOCUSED, mIsFocused);
        outState.putString(KEY_SEARCH_QUERY, mQuery);
    }

    /**
     * Forgets the search without notifying the callbacks, for example when the screen is left.
     */
    public void reset() {
        mIsActive = false;
        mIsFocused = false;
        mQuery = "";
    }

    /**
     * Same as {@link #reset()}, and releases the SearchView. Call it from onDestroyView().
     */
    public void release() {
        reset();
        mSearchView = null;
    }

    /**
     * Drops the reference to the SearchView. Call it at the start of onCreateMenu(), as the menu is being rebuilt.
     */
    public void detach() {
        mSearchView = null;
    }

    /**
     * Installs the listeners on the search bar, and restores it if a search was active (after a rotation, for example).
     *
     * @param postHost a view of the fragment that is attached to the window, used to post the restoration
     */
    public void attach(@NonNull MenuItem searchItem, @NonNull SearchView searchView, @NonNull View postHost) {
        mSearchView = searchView;

        if (!mIsActive) {
            installListeners(searchItem, searchView);
            return;
        }

        // The listeners are installed after the restoration, so that it does not trigger the callbacks.
        postHost.post(() -> {
            if (!mFragment.isAdded()) {
                return;
            }

            searchItem.expandActionView();
            searchView.setQuery(mQuery, false);

            if (mIsFocused) {
                searchView.requestFocus();
                searchView.postDelayed(() -> {
                    if (mFragment.isAdded() && mFragment.getActivity() != null) {
                        Utils.showKeyboard(mFragment.requireActivity().getWindow(), searchView);
                    }
                }, Utils.UI_SETTLE_SHORT_DELAY_MS);
            } else {
                searchView.clearFocus();
            }

            installListeners(searchItem, searchView);
        });
    }

    private void installListeners(@NonNull MenuItem searchItem, @NonNull SearchView searchView) {
        searchItem.setOnActionExpandListener(new MenuItem.OnActionExpandListener() {
            @Override
            public boolean onMenuItemActionExpand(@NonNull MenuItem item) {
                mIsActive = true;

                mCallbacks.onSearchExpanded();

                return true;
            }

            @Override
            public boolean onMenuItemActionCollapse(@NonNull MenuItem item) {
                mIsActive = false;
                mQuery = "";

                mCallbacks.onSearchCollapsed();

                return true;
            }
        });

        searchView.setOnQueryTextListener(new SearchView.OnQueryTextListener() {
            @Override
            public boolean onQueryTextSubmit(@NonNull String query) {
                searchView.clearFocus();
                return true;
            }

            @Override
            public boolean onQueryTextChange(@NonNull String newText) {
                // Rebuilding the menu while another window or activity is displayed collapses the SearchView, which
                // clears its text: only the user can type while the fragment is resumed.
                if (!mFragment.isResumed()) {
                    return true;
                }

                mQuery = newText;

                mCallbacks.onQueryChanged(newText);

                return true;
            }
        });

        searchView.setOnQueryTextFocusChangeListener((view, hasFocus) -> {
            if (view == mSearchView && mFragment.isResumed()) {
                mIsFocused = hasFocus;
            }
        });
    }

    /**
     * What each screen does when the user uses the search bar.
     */
    public interface Callbacks {
        /**
         * The user opened the search bar. {@link SearchBarController#isActive()} is already true.
         */
        void onSearchExpanded();

        /**
         * The user closed the search bar. {@link SearchBarController#isActive()} is already false.
         */
        void onSearchCollapsed();

        /**
         * The user typed in the search bar.
         */
        void onQueryChanged(@NonNull String query);
    }

}
