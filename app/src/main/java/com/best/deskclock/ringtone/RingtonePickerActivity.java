/*
 * Copyright (C) 2016 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.best.deskclock.ringtone;

import static android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION;
import static android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION;
import static android.media.RingtoneManager.TYPE_ALARM;
import static android.provider.OpenableColumns.DISPLAY_NAME;
import static androidx.core.util.TypedValueCompat.dpToPx;
import static com.best.deskclock.settings.PreferencesDefaultValues.AMOLED_DARK_MODE;

import android.annotation.SuppressLint;
import android.app.Dialog;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.media.AudioManager;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.Menu;
import android.view.MenuItem;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.coordinatorlayout.widget.CoordinatorLayout;
import androidx.core.content.IntentCompat;
import androidx.core.graphics.Insets;
import androidx.core.os.BundleCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.documentfile.provider.DocumentFile;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.FragmentManager;
import androidx.loader.app.LoaderManager;
import androidx.loader.content.Loader;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.SimpleItemAnimator;

import com.best.deskclock.R;
import com.best.deskclock.alarms.AlarmUpdateHandler;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.data.CustomRingtone;
import com.best.deskclock.data.DataModel;
import com.best.deskclock.data.SettingsDAO;
import com.best.deskclock.databinding.DialogProgressBinding;
import com.best.deskclock.databinding.RingtoneAddButtonBinding;
import com.best.deskclock.databinding.RingtonePickerBinding;
import com.best.deskclock.provider.Alarm;
import com.best.deskclock.uicomponents.CollapsingToolbarBaseActivity;
import com.best.deskclock.uicomponents.CustomDialog;
import com.best.deskclock.utils.InsetsUtils;
import com.best.deskclock.utils.LogUtils;
import com.best.deskclock.utils.RingtoneUtils;
import com.best.deskclock.utils.ThemeUtils;
import com.best.deskclock.utils.Utils;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * This activity presents a set of ringtones from which the user may select one. The set includes:
 * <ul>
 *     <li>system ringtones from the Android framework</li>
 *     <li>a ringtone representing pure silence</li>
 *     <li>a ringtone representing a default ringtone</li>
 *     <li>user-selected audio files available as ringtones</li>
 * </ul>
 */
public class RingtonePickerActivity extends CollapsingToolbarBaseActivity
    implements LoaderManager.LoaderCallbacks<List<RingtoneAdapter.RingtoneItem>> {

    /**
     * Key to an extra that defines resource id to the title of this activity.
     */
    private static final String EXTRA_TITLE = "extra_title";

    /**
     * Key to an extra that identifies the selected ringtone.
     */
    private static final String EXTRA_RINGTONE_URI = "extra_ringtone_uri";

    /**
     * Key to an extra that defines the uri representing the default ringtone.
     */
    private static final String EXTRA_DEFAULT_RINGTONE_URI = "extra_default_ringtone_uri";

    /**
     * Key to an extra that defines the name of the default ringtone.
     */
    private static final String EXTRA_DEFAULT_RINGTONE_NAME = "extra_default_ringtone_name";

    /**
     * Extra key used to indicate that the ringtone picker should only return the selected URI
     * as an activity result, rather than automatically saving it to the data model.
     */
    public static final String EXTRA_RETURN_RESULT_ONLY = "extra_return_result_only";

    /**
     * Key to an instance state value indicating if the selected ringtone is currently playing.
     */
    private static final String STATE_KEY_PLAYING = "extra_is_playing";

    /**
     * Stores the set of ItemHolders that wrap the selectable ringtones.
     */
    private RingtoneAdapter mRingtoneAdapter;

    /**
     * The title of the default ringtone.
     */
    private String mDefaultRingtoneTitle;

    /**
     * The uri of the default ringtone.
     */
    private Uri mDefaultRingtoneUri;

    /**
     * The uri of the ringtone to select after data is loaded.
     */
    private Uri mSelectedRingtoneUri;

    /**
     * {@code true} indicates the {@link #mSelectedRingtoneUri} must be played after data load.
     */
    private boolean mIsPlaying;

    /**
     * Identifies the title of the ringtone picker activity that appears in the action bar.
     */
    private int mTitleResourceId;

    private boolean mIsAutoPlayEnabled;
    private boolean mIsVibrationsEnabled;
    private boolean mIsAdvancedAudioPlaybackEnabled;
    private boolean mReturnResultOnly;

    private RingtonePickerBinding mRingtonePickerBinding;
    private RingtoneAddButtonBinding mAddButtonBinding;
    private DialogProgressBinding mDialogProgressBinding;

    private DataModel mDataModel;
    private FragmentManager mFragmentManager;
    private AlertDialog mProgressDialog;

    /**
     * Callback for getting the result from Activity
     */
    private final ActivityResultLauncher<Intent> getActivityOnClick = registerForActivityResult(
        new ActivityResultContracts.StartActivityForResult(), (result) -> {
            if (result.getResultCode() != RESULT_OK) {
                return;
            }

            Intent intent = result.getData();
            final Uri uri = intent == null ? null : intent.getData();
            if (uri == null) {
                return;
            }

            // Bail if the permission to read (playback) the audio at the uri was not granted.
            final int flags = intent.getFlags() & FLAG_GRANT_READ_URI_PERMISSION;
            if (flags != FLAG_GRANT_READ_URI_PERMISSION) {
                return;
            }

            // Start a task to fetch the display name of the audio content and add the custom ringtone.
            addCustomRingtoneAsync(uri);
        });

    /**
     * Callback for getting the result from Activity
     */
    private final ActivityResultLauncher<Intent> getActivityOnLongClick = registerForActivityResult(
        new ActivityResultContracts.StartActivityForResult(), (result) -> {
            if (result.getResultCode() != RESULT_OK) {
                return;
            }

            Intent intent = result.getData();
            final Uri treeUri = intent == null ? null : intent.getData();
            if (treeUri == null) {
                return;
            }

            // Take persistent permission
            getContentResolver().takePersistableUriPermission(
                treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION
            );

            // Start a task to fetch the display name of the audio content and add the custom ringtone.
            addCustomRingtonesFromFolderAsync(treeUri);
        });

    /**
     * @return an intent that launches the ringtone picker to edit the ringtone of the given
     * {@code alarm}
     */
    @NonNull
    public static Intent createAlarmRingtonePickerIntent(@NonNull Context context, @NonNull Alarm alarm) {
        return new Intent(context, RingtonePickerActivity.class)
            .putExtra(EXTRA_TITLE, R.string.alarm_sound)
            .putExtra(EXTRA_RINGTONE_URI, alarm.alert)
            .putExtra(EXTRA_DEFAULT_RINGTONE_URI, RingtoneManager.getDefaultUri(TYPE_ALARM))
            .putExtra(EXTRA_DEFAULT_RINGTONE_NAME, R.string.default_alarm_ringtone_title)
            .putExtra(EXTRA_RETURN_RESULT_ONLY, true);
    }

    /**
     * @return an intent that launches the ringtone picker to edit the ringtone of a specific timer
     */
    @NonNull
    public static Intent createPerTimerRingtonePickerIntent(@NonNull Context context, @NonNull Uri currentTimerUri) {
        return new Intent(context, RingtonePickerActivity.class)
            .putExtra(EXTRA_TITLE, R.string.timer_sound)
            .putExtra(EXTRA_RINGTONE_URI, currentTimerUri)
            .putExtra(EXTRA_DEFAULT_RINGTONE_URI, DataModel.getDataModel().getDefaultTimerRingtoneUri())
            .putExtra(EXTRA_DEFAULT_RINGTONE_NAME, R.string.default_timer_ringtone_title)
            .putExtra(EXTRA_RETURN_RESULT_ONLY, true);
    }

    /**
     * @return an intent that launches the ringtone picker to edit the ringtone of all timers in the settings
     */
    @NonNull
    public static Intent createTimerRingtonePickerIntentForSettings(@NonNull Context context) {
        final DataModel dataModel = DataModel.getDataModel();
        return new Intent(context, RingtonePickerActivity.class)
            .putExtra(EXTRA_TITLE, R.string.timer_sound)
            .putExtra(EXTRA_RINGTONE_URI, dataModel.getTimerRingtoneUri())
            .putExtra(EXTRA_DEFAULT_RINGTONE_URI, dataModel.getDefaultTimerRingtoneUri())
            .putExtra(EXTRA_DEFAULT_RINGTONE_NAME, R.string.default_timer_ringtone_title);
    }

    /**
     * @return an intent that launches the ringtone picker to edit the ringtone of all alarms in the settings
     */
    @NonNull
    public static Intent createAlarmRingtonePickerIntentForSettings(@NonNull Context context) {
        final DataModel dataModel = DataModel.getDataModel();
        return new Intent(context, RingtonePickerActivity.class)
            .putExtra(EXTRA_TITLE, R.string.default_alarm_ringtone_title)
            .putExtra(EXTRA_RINGTONE_URI, dataModel.getAlarmRingtoneUriFromSettings())
            .putExtra(EXTRA_DEFAULT_RINGTONE_URI, dataModel.getDefaultAlarmRingtoneUriFromSettings())
            .putExtra(EXTRA_DEFAULT_RINGTONE_NAME, R.string.default_alarm_ringtone_title);
    }

    @Override
    protected String getActivityTitle() {
        return getString(R.string.alarm_sound);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        mDataModel = DataModel.getDataModel();
        mRingtonePickerBinding = RingtonePickerBinding.inflate(getLayoutInflater(), mBaseBinding.contentFrame);
        mIsVibrationsEnabled = SettingsDAO.isVibrationsEnabled(getPrefs());
        mIsAdvancedAudioPlaybackEnabled = SettingsDAO.isAdvancedAudioPlaybackEnabled(getPrefs());
        mIsAutoPlayEnabled = SettingsDAO.isAutoPlayEnabled(getPrefs());
        mFragmentManager = getSupportFragmentManager();

        setVolumeControlStream(AudioManager.STREAM_ALARM);

        final Context context = getApplicationContext();
        final Intent intent = getIntent();

        if (savedInstanceState != null) {
            mIsPlaying = savedInstanceState.getBoolean(STATE_KEY_PLAYING);
            mSelectedRingtoneUri = BundleCompat.getParcelable(savedInstanceState, EXTRA_RINGTONE_URI, Uri.class);
        }

        if (mSelectedRingtoneUri == null) {
            mSelectedRingtoneUri = IntentCompat.getParcelableExtra(intent, EXTRA_RINGTONE_URI, Uri.class);
        }

        mReturnResultOnly = intent.getBooleanExtra(EXTRA_RETURN_RESULT_ONLY, false);

        mDefaultRingtoneUri = IntentCompat.getParcelableExtra(intent, EXTRA_DEFAULT_RINGTONE_URI, Uri.class);
        final int defaultRingtoneTitleId = intent.getIntExtra(EXTRA_DEFAULT_RINGTONE_NAME, 0);
        mDefaultRingtoneTitle = getString(defaultRingtoneTitleId);

        mTitleResourceId = intent.getIntExtra(EXTRA_TITLE, 0);
        setTitle(getString(mTitleResourceId));

        mRingtonePickerBinding.ringtoneContent.setLayoutManager(new LinearLayoutManager(context));

        mAddButtonBinding = RingtoneAddButtonBinding.inflate(getLayoutInflater(), mBaseBinding.coordinatorLayout, true);

        mAddButtonBinding.addRingtoneButton.setOnClickListener(v -> {
            stopPlayingRingtone(getSelectedRingtoneHolder(), false);

            final Intent selectRingtoneIntent = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addFlags(FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("audio/*");

            getActivityOnClick.launch(
                selectRingtoneIntent, ThemeUtils.getFadeActivityOptions(this, isFadeTransitionEnabled())
            );
        });

        mAddButtonBinding.addRingtoneButton.setOnLongClickListener(v -> {
            stopPlayingRingtone(getSelectedRingtoneHolder(), false);

            final Intent selectRingtoneIntent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                .addFlags(FLAG_GRANT_READ_URI_PERMISSION | FLAG_GRANT_PERSISTABLE_URI_PERMISSION);

            getActivityOnLongClick.launch(
                selectRingtoneIntent, ThemeUtils.getFadeActivityOptions(this, isFadeTransitionEnabled())
            );

            return true;
        });

        mDialogProgressBinding = DialogProgressBinding.inflate(getLayoutInflater());
        mDialogProgressBinding.dialogProgressText.setTypeface(getGeneralTypeface());

        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(this)
            .setView(mDialogProgressBinding.getRoot())
            .setCancelable(false);

        mProgressDialog = builder.create();

        applyWindowInsets();

        boolean isAmoledDarkMode = AMOLED_DARK_MODE.equals(SettingsDAO.getDarkMode(getPrefs()));

        mDialogProgressBinding.dialogProgressText.setTypeface(getGeneralTypeface());

        mRingtoneAdapter = new RingtoneAdapter(this, getFontsConfig(), getScreenConfig(), isAmoledDarkMode, mIsAutoPlayEnabled,
            new RingtoneAdapter.OnRingtoneClickListener() {

            @SuppressLint("NotifyDataSetChanged")
            @Override
            public void onRingtoneClick(@NonNull RingtoneHolder newSelection) {
                final RingtoneHolder oldSelection = getSelectedRingtoneHolder();

                if (oldSelection == newSelection) {
                    if (newSelection.isPlaying()) {
                        stopPlayingRingtone(newSelection, false);
                    } else {
                        startPlayingRingtone(newSelection);
                    }
                } else {
                    stopPlayingRingtone(oldSelection, true);

                    if (mIsAutoPlayEnabled) {
                        startPlayingRingtone(newSelection);
                    } else {
                        newSelection.setSelected(true);
                        mSelectedRingtoneUri = newSelection.getUri();

                        int position = findPositionByHolder(newSelection);
                        if (position != -1) {
                            mRingtoneAdapter.notifyItemChanged(position);
                        }
                    }
                }
            }

            @Override
            public void onPlayRingtoneClick(@NonNull RingtoneHolder newSelection) {
                if (newSelection.isPlaying()) {
                    stopPlayingRingtone(newSelection, false);
                } else {
                    final RingtoneHolder oldSelection = getSelectedRingtoneHolder();

                    if (oldSelection != newSelection) {
                        stopPlayingRingtone(oldSelection, true);
                    }

                    startPlayingRingtone(newSelection);
                }
            }

            @Override
            public void onRemoveRingtoneClick(@NonNull RingtoneHolder toRemove) {
                ConfirmRemoveCustomRingtoneDialogFragment.show(mFragmentManager, toRemove.getUri());
            }

            @Override
            public void onAutoPlayToggled(boolean isEnabled) {
                mIsAutoPlayEnabled = isEnabled;

                SettingsDAO.setAutoPlayEnabled(getPrefs(), isEnabled);

                mRingtoneAdapter.setAutoPlayEnabled(isEnabled);

                if (!isEnabled && mIsPlaying) {
                    stopPlayingRingtone(getSelectedRingtoneHolder(), false);
                }
            }
        });

        mRingtonePickerBinding.ringtoneContent.setAdapter(mRingtoneAdapter);

        RecyclerView.ItemAnimator animator = mRingtonePickerBinding.ringtoneContent.getItemAnimator();
        if (animator instanceof SimpleItemAnimator) {
            // Disable flash/blinking during updates (notifyItemChanged)
            ((SimpleItemAnimator) animator).setSupportsChangeAnimations(false);
        }

        LoaderManager.getInstance(this).initLoader(0, null, this);
    }

    @Override
    protected void onPause() {
        if (mSelectedRingtoneUri != null) {
            if (RingtoneUtils.isRandomRingtone(mSelectedRingtoneUri)) {
                RingtoneUtils.copyAllSystemRingtonesToSafeStorage(getApplicationContext());
            } else if (!RingtoneUtils.RINGTONE_SILENT.equals(mSelectedRingtoneUri) &&
                !RingtoneUtils.isRandomCustomRingtone(mSelectedRingtoneUri) &&
                !RingtoneUtils.isCopiedSystemRingtone(getApplicationContext(), mSelectedRingtoneUri)) {

                RingtoneUtils.copySystemRingtoneToSafeStorage(getApplicationContext(), mSelectedRingtoneUri);
            }

            if (!mReturnResultOnly) {
                if (mTitleResourceId == R.string.default_alarm_ringtone_title) {
                    mDataModel.setAlarmRingtoneUriFromSettings(mSelectedRingtoneUri);
                } else {
                    mDataModel.setTimerRingtoneUri(mSelectedRingtoneUri);
                }
            }
        }

        super.onPause();
    }

    @Override
    protected void onStop() {
        if (!isChangingConfigurations()) {
            stopPlayingRingtone(getSelectedRingtoneHolder(), false);
        }

        super.onStop();
    }

    @Override
    public void finish() {
        if (mReturnResultOnly && mSelectedRingtoneUri != null) {
            Intent resultIntent = new Intent();
            resultIntent.putExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, mSelectedRingtoneUri);
            setResult(RESULT_OK, resultIntent);
        }
        super.finish();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);

        outState.putBoolean(STATE_KEY_PLAYING, mIsPlaying);
        outState.putParcelable(EXTRA_RINGTONE_URI, mSelectedRingtoneUri);
    }

    @NonNull
    @Override
    public Loader<List<RingtoneAdapter.RingtoneItem>> onCreateLoader(int id, @Nullable Bundle args) {
        return new RingtoneLoader(getApplicationContext(), mDataModel, mDefaultRingtoneUri, mDefaultRingtoneTitle, mIsAutoPlayEnabled);
    }

    @Override
    public void onLoadFinished(@NonNull Loader<List<RingtoneAdapter.RingtoneItem>> loader,
                               @NonNull List<RingtoneAdapter.RingtoneItem> itemHolders) {

        // Update the adapter with fresh data.
        mRingtoneAdapter.setItems(itemHolders);

        // Attempt to select the requested ringtone.
        final RingtoneHolder toSelect = getRingtoneHolder(mSelectedRingtoneUri);
        if (toSelect != null) {
            toSelect.setSelected(true);
            mSelectedRingtoneUri = toSelect.getUri();
            mRingtoneAdapter.notifyItemChanged(findPositionByHolder(toSelect));

            // Start playing the ringtone if indicated.
            if (mIsPlaying) {
                startPlayingRingtone(toSelect);
            }
        } else {
            // Clear the selection since it does not exist in the data.
            RingtonePreviewKlaxon.stop(mIsAdvancedAudioPlaybackEnabled);
            mSelectedRingtoneUri = null;
            mIsPlaying = false;
        }
    }

    @Override
    public void onLoaderReset(@NonNull Loader<List<RingtoneAdapter.RingtoneItem>> loader) {
    }

    @SuppressLint("AlwaysShowAction")
    @Override
    public boolean onCreateOptionsMenu(@NonNull Menu menu) {
        if (!mDataModel.getCustomRingtones().isEmpty()) {
            menu.add(0, Menu.NONE, 0, R.string.remove_sound)
                .setIcon(AppCompatResources.getDrawable(this, R.drawable.ic_playlist_remove))
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);

            mBaseBinding.actionBar.post(() ->
                ThemeUtils.applyToolbarTooltips(mBaseBinding.actionBar, getGeneralTypeface(), getDisplayMetrics()));

            return true;
        }

        return false;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == 0) {
            RemoveAllCustomRingtonesDialogFragment.show(mFragmentManager);
            return true;
        }

        return super.onOptionsItemSelected(item);
    }

    /**
     * This method adjusts the space occupied by system elements (such as the status bar,
     * navigation bar or screen notch) and adjust the display of the application interface
     * accordingly.
     */
    private void applyWindowInsets() {
        InsetsUtils.doOnApplyWindowInsets(mBaseBinding.coordinatorLayout, (v, insets) -> {
            // Get the system bar and notch insets
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());

            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);

            mAddButtonBinding.addRingtoneButton.post(() -> {
                int buttonHeight = mAddButtonBinding.addRingtoneButton.getHeight();
                int bottomButtonMargin =
                    ((CoordinatorLayout.LayoutParams) mAddButtonBinding.addRingtoneButton.getLayoutParams()).bottomMargin;
                int safetyPadding = (int) dpToPx(10, getDisplayMetrics());

                mRingtonePickerBinding.ringtoneContent.setPadding(0, 0, 0, buttonHeight + bottomButtonMargin + safetyPadding);
            });
        });
    }

    private int findPositionByHolder(@NonNull RingtoneAdapter.RingtoneItem holder) {
        return mRingtoneAdapter.getItems().indexOf(holder);
    }

    private RingtoneHolder getRingtoneHolder(@Nullable Uri uri) {
        if (uri == null) {
            return null;
        }

        for (RingtoneAdapter.RingtoneItem item : mRingtoneAdapter.getItems()) {
            if (item instanceof RingtoneHolder ringtoneHolder) {
                if (uri.equals(ringtoneHolder.getUri())) {
                    return ringtoneHolder;
                }
            }
        }
        return null;
    }

    @VisibleForTesting()
    RingtoneHolder getSelectedRingtoneHolder() {
        return getRingtoneHolder(mSelectedRingtoneUri);
    }

    /**
     * The given {@code ringtone} will be selected as a side effect of playing the ringtone.
     *
     * @param ringtone the ringtone to be played
     */
    private void startPlayingRingtone(@NonNull RingtoneHolder ringtone) {
        Uri ringtoneUri = ringtone.getUri();
        if (RingtoneUtils.isRandomRingtone(ringtoneUri)) {
            ringtoneUri = RingtoneUtils.getRandomRingtoneUri();
        } else if (RingtoneUtils.isRandomCustomRingtone(ringtoneUri)) {
            ringtoneUri = RingtoneUtils.getRandomCustomRingtoneUri();
        }

        if (!ringtone.isPlaying() && !ringtone.isSilent()) {
            if (RingtoneUtils.isRingtoneUriReadable(this, ringtoneUri)) {
                RingtonePlayer.Config playerConfig = new RingtonePlayer.Config(
                    SettingsDAO.isAutoRoutingToExternalAudioDevice(getPrefs()),
                    SettingsDAO.shouldUseCustomMediaVolume(getPrefs()),
                    SettingsDAO.getExternalAudioDeviceVolumeValue(getPrefs())
                );

                RingtonePreviewKlaxon.Config klaxonConfig = new RingtonePreviewKlaxon.Config(
                    mIsAdvancedAudioPlaybackEnabled,
                    playerConfig
                );

                RingtonePreviewKlaxon.start(ringtoneUri, klaxonConfig);
                ringtone.setPlaying(true);
                mIsPlaying = true;
            } else {
                ConfirmRemoveCustomRingtoneDialogFragment.show(mFragmentManager, ringtoneUri);
            }
        }

        if (!ringtone.isSelected()) {
            ringtone.setSelected(true);
            mSelectedRingtoneUri = ringtone.getUri();
        }

        int position = findPositionByHolder(ringtone);
        if (position != -1) {
            mRingtoneAdapter.notifyItemChanged(position);
        }
    }

    /**
     * @param ringtone the ringtone to stop playing
     * @param deselect {@code true} indicates the ringtone should also be deselected;
     *                 {@code false} indicates its selection state should remain unchanged
     */
    private void stopPlayingRingtone(@Nullable RingtoneHolder ringtone, boolean deselect) {
        if (ringtone == null) {
            return;
        }

        if (ringtone.isPlaying()) {
            RingtonePreviewKlaxon.stop(mIsAdvancedAudioPlaybackEnabled);
            RingtonePreviewKlaxon.releaseResources();
            ringtone.setPlaying(false);
            mIsPlaying = false;
        }

        if (deselect && ringtone.isSelected()) {
            ringtone.setSelected(false);
            mSelectedRingtoneUri = null;
        }

        int position = findPositionByHolder(ringtone);
        if (position != -1) {
            mRingtoneAdapter.notifyItemChanged(position);
        }
    }

    /**
     * This task locates a displayable string in the background that is fit for use as the title of
     * the audio content. It adds a custom ringtone using the uri and title on the main thread.
     */
    private void addCustomRingtoneAsync(@NonNull Uri uri) {
        final Context appContext = getApplicationContext();
        final ContentResolver contentResolver = appContext.getContentResolver();

        AppExecutors.getBackgroundPool().execute(() -> {
            String name = null;

            // Take the long-term permission to read (playback) the audio at the uri.
            contentResolver.takePersistableUriPermission(uri, FLAG_GRANT_READ_URI_PERMISSION);

            try (Cursor cursor = contentResolver.query(uri, null, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    // If the file was a media file, return its title.
                    final int titleIndex = cursor.getColumnIndex(MediaStore.Audio.Media.TITLE);
                    if (titleIndex != -1) {
                        name = cursor.getString(titleIndex);
                    } else {
                        // If the file was a simple openable, return its display name.
                        final int displayNameIndex = cursor.getColumnIndex(DISPLAY_NAME);
                        if (displayNameIndex != -1) {
                            String displayName = cursor.getString(displayNameIndex);
                            final int dotIndex = displayName.lastIndexOf(".");
                            if (dotIndex > 0) {
                                displayName = displayName.substring(0, dotIndex);
                            }
                            name = displayName;
                        }
                    }
                } else {
                    LogUtils.e("No ringtone for uri: %s", uri);
                }
            } catch (Exception e) {
                LogUtils.e("Unable to locate title for custom ringtone: " + uri, e);
            }

            if (name == null) {
                name = appContext.getString(R.string.unknown_ringtone_title);
            }

            final String title = name;
            AppExecutors.getMainThread().post(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }

                // When the loader completes, it must play the new ringtone.
                mSelectedRingtoneUri = mDataModel.customRingtoneToAdd(uri, title);

                mIsPlaying = mIsAutoPlayEnabled;

                // Reload the data to reflect the change in the UI.
                LoaderManager.getInstance(this).restartLoader(0, null, RingtonePickerActivity.this);

                // Force a menu refresh to display the "Reset" icon
                invalidateOptionsMenu();
            });
        });
    }

    /**
     * This task locates a displayable string in the background that is fit for use as the title of
     * the audio content. It adds a custom ringtone using the uri and title on the main thread.
     */
    private void addCustomRingtonesFromFolderAsync(@NonNull Uri treeUri) {
        final Context appContext = getApplicationContext();

        AppExecutors.getBackgroundPool().execute(() -> {
            // Convert the treeUri to a DocumentFile to browse the folder
            DocumentFile directory = DocumentFile.fromTreeUri(appContext, treeUri);
            if (directory == null || !directory.isDirectory()) {
                LogUtils.e("Invalid directory selected: %s", treeUri);
                AppExecutors.getMainThread().post(() -> {
                    if (!isFinishing() && !isDestroyed()) {
                        mProgressDialog.dismiss();
                    }
                });
                return;
            }

            // Recover all audio files
            List<DocumentFile> audioFiles = new ArrayList<>();
            for (DocumentFile file : directory.listFiles()) {
                if (file.isFile() && file.getType() != null && file.getType().startsWith("audio/")) {
                    audioFiles.add(file);
                }
            }

            final int totalFiles = audioFiles.size();

            // Case where no file is found
            if (totalFiles == 0) {
                AppExecutors.getMainThread().post(() -> {
                    if (!isFinishing() && !isDestroyed()) {
                        mProgressDialog.dismiss();
                    }
                });

                return;
            }

            AppExecutors.getMainThread().post(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }

                mProgressDialog.show();
                mDialogProgressBinding.dialogProgressIndicator.setMax(totalFiles);
                mDialogProgressBinding.dialogProgressIndicator.setProgress(0);
                mDialogProgressBinding.dialogProgressText.setText(getString(R.string.progress_ringtones, 0, totalFiles));
            });

            int processed = 0;

            for (DocumentFile file : audioFiles) {
                Uri fileUri = file.getUri();

                String name = file.getName();
                if (name == null || name.trim().isEmpty()) {
                    name = appContext.getString(R.string.unknown_ringtone_title) + "_" + Utils.currentTimeMillis();
                } else if (name.contains(".")) {
                    name = name.substring(0, name.lastIndexOf("."));
                }

                long size = file.length();

                if (mDataModel.isCustomRingtoneAlreadyAdded(name, size)) {
                    continue;
                }

                String finalName = name;

                AppExecutors.getMainThread().post(() -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    // Add the new custom ringtone to the data model.
                    mDataModel.customRingtoneToAdd(fileUri, finalName);

                    // Reload the data to reflect the change in the UI.
                    LoaderManager.getInstance(this).restartLoader(0, null, RingtonePickerActivity.this);
                });

                processed++;
                int finalProcessed = processed;
                AppExecutors.getMainThread().post(() -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    mDialogProgressBinding.dialogProgressIndicator.setProgress(finalProcessed);
                    mDialogProgressBinding.dialogProgressText.setText(getString(R.string.progress_ringtones, finalProcessed, totalFiles));
                });
            }

            AppExecutors.getMainThread().post(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }

                mProgressDialog.dismiss();

                // Force a menu refresh to display the "Reset" icon
                invalidateOptionsMenu();
            });
        });
    }

    /**
     * Removes a custom ringtone with the given uri. Taking this action has side effects because
     * all alarms that use the custom ringtone are reassigned to the Android system default alarm
     * ringtone. If the application's default alarm ringtone is being removed, it is reset to the
     * Android system default alarm ringtone. If the application's timer ringtone is being removed,
     * it is reset to the application's default timer ringtone.
     */
    private void removeCustomRingtoneAsync(@NonNull Uri removeUri) {
        final Context appContext = getApplicationContext();
        final ContentResolver cr = appContext.getContentResolver();

        AppExecutors.getDiskIO().execute(() -> {
            final Uri systemDefaultRingtoneUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
            AlarmUpdateHandler alarmUpdateHandler = null;

            // Update all alarms that use the custom ringtone to use the system default.
            final List<Alarm> alarms = Alarm.getAlarms(cr, null);

            for (Alarm alarm : alarms) {
                if (removeUri.equals(alarm.alert)) {
                    alarm.alert = systemDefaultRingtoneUri;
                    // Start a second background task to persist the updated alarm.
                    if (alarmUpdateHandler == null) {
                        alarmUpdateHandler = new AlarmUpdateHandler(
                            appContext, getPrefs(), getGeneralTypeface(), null, null, mIsVibrationsEnabled);
                    }

                    alarmUpdateHandler.asyncUpdateAlarm(alarm, false, true);
                }
            }

            try {
                // Release the permission to read (playback) the audio at the uri.
                cr.releasePersistableUriPermission(removeUri, FLAG_GRANT_READ_URI_PERMISSION);
            } catch (SecurityException ignore) {
                // If the file was already deleted from the file system, a SecurityException is
                // thrown indicating this app did not hold the read permission being released.
                LogUtils.w("SecurityException while releasing read permission for " + removeUri);
            }

            AppExecutors.getMainThread().post(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }

                // Reset the default alarm ringtone if it was just removed.
                if (removeUri.equals(mDataModel.getAlarmRingtoneUriFromSettings())) {
                    mDataModel.setAlarmRingtoneUriFromSettings(systemDefaultRingtoneUri);
                }

                // Reset the timer ringtone if it was just removed.
                if (removeUri.equals(mDataModel.getTimerRingtoneUri())) {
                    final Uri timerRingtoneUri = mDataModel.getDefaultTimerRingtoneUri();
                    mDataModel.setTimerRingtoneUri(timerRingtoneUri);
                }

                // Remove the corresponding custom ringtone.
                mDataModel.removeCustomRingtone(removeUri);

                // Find the ringtone to be removed from the adapter.
                final RingtoneHolder toRemove = getRingtoneHolder(removeUri);
                if (toRemove == null) {
                    return;
                }

                final List<CustomRingtone> customRingtones = mDataModel.getCustomRingtones();
                int remainingCount = customRingtones.size();

                // If "Random Ringtone" is selected and there is only one ringtone left,
                // select that ringtone.
                // Otherwise, if the ringtone to remove is also the selected ringtone,
                // select the default system ringtone.
                if (RingtoneUtils.isRandomCustomRingtone(mSelectedRingtoneUri) && remainingCount == 1) {
                    Uri remainingUri = null;

                    for (CustomRingtone ringtone : customRingtones) {
                        if (!ringtone.getUri().equals(removeUri)) {
                            remainingUri = ringtone.getUri();
                            break;
                        }
                    }

                    if (remainingUri != null) {
                        mSelectedRingtoneUri = remainingUri;

                        RingtoneHolder remainingHolder = getRingtoneHolder(remainingUri);
                        if (remainingHolder != null) {
                            stopPlayingRingtone(toRemove, false);
                            remainingHolder.setSelected(true);
                            int position = findPositionByHolder(remainingHolder);
                            if (position != -1) {
                                mRingtoneAdapter.notifyItemChanged(position);
                            }
                        }
                    }
                } else if (toRemove.isSelected()) {
                    stopPlayingRingtone(toRemove, false);
                    final RingtoneHolder defaultRingtone = getRingtoneHolder(mDefaultRingtoneUri);
                    if (defaultRingtone != null) {
                        defaultRingtone.setSelected(true);
                        mSelectedRingtoneUri = defaultRingtone.getUri();
                        int position = findPositionByHolder(defaultRingtone);
                        if (position != -1) {
                            mRingtoneAdapter.notifyItemChanged(position);
                        }
                    }
                }

                // Remove the ringtone from the adapter.
                int positionToRemove = findPositionByHolder(toRemove);
                if (positionToRemove != -1) {
                    mRingtoneAdapter.getItems().remove(positionToRemove);
                    mRingtoneAdapter.notifyItemRemoved(positionToRemove);
                }

                // Reload the data to reflect the change in the UI.
                LoaderManager.getInstance(this).restartLoader(0, null, RingtonePickerActivity.this);
            });
        });
    }

    /**
     * Removes all custom ringtones.
     *
     * <p>Taking this action has side effects because all alarms that use any custom ringtone are reassigned
     * to the Android system default alarm ringtone. Defaults for alarms and timers are also reset
     * if they relied on custom ringtones.</p>
     */
    private void removeAllCustomRingtonesAsync() {
        final List<CustomRingtone> customRingtones = mDataModel.getCustomRingtones();

        if (customRingtones.isEmpty()) {
            return;
        }

        final Context appContext = getApplicationContext();
        final ContentResolver cr = appContext.getContentResolver();

        AppExecutors.getDiskIO().execute(() -> {
            final Set<Uri> customUris = new HashSet<>();

            for (CustomRingtone ringtone : customRingtones) {
                customUris.add(ringtone.getUri());
            }

            final Uri systemDefaultRingtoneUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
            AlarmUpdateHandler alarmUpdateHandler = null;

            // Update all alarms that use one of these ringtones
            final List<Alarm> alarms = Alarm.getAlarms(cr, null);

            for (Alarm alarm : alarms) {
                if (customUris.contains(alarm.alert)) {
                    alarm.alert = systemDefaultRingtoneUri;

                    if (alarmUpdateHandler == null) {
                        alarmUpdateHandler = new AlarmUpdateHandler(
                            appContext, getPrefs(), getGeneralTypeface(), null, null, mIsVibrationsEnabled);
                    }

                    alarmUpdateHandler.asyncUpdateAlarm(alarm, false, true);
                }
            }

            // Revoke permissions
            for (Uri uri : customUris) {
                try {
                    cr.releasePersistableUriPermission(uri, FLAG_GRANT_READ_URI_PERMISSION);
                } catch (SecurityException ignore) {
                    LogUtils.w("SecurityException while releasing read permission for " + uri);
                }
            }

            AppExecutors.getMainThread().post(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }

                // Delete all custom ringtones
                for (Uri uri : customUris) {
                    mDataModel.removeCustomRingtone(uri);
                }

                // Reset the default alarm ringtone if necessary
                if (customUris.contains(mDataModel.getAlarmRingtoneUriFromSettings())) {
                    mDataModel.setAlarmRingtoneUriFromSettings(systemDefaultRingtoneUri);
                }

                // Reset the default timer ringtone if necessary
                if (customUris.contains(mDataModel.getTimerRingtoneUri())) {
                    final Uri timerRingtoneUri = mDataModel.getDefaultTimerRingtoneUri();
                    mDataModel.setTimerRingtoneUri(timerRingtoneUri);
                }

                // Update the interface selection
                if (customUris.contains(mSelectedRingtoneUri) || RingtoneUtils.isRandomCustomRingtone(mSelectedRingtoneUri)) {
                    final RingtoneHolder currentlyPlaying = getRingtoneHolder(mSelectedRingtoneUri);
                    if (currentlyPlaying != null) {
                        stopPlayingRingtone(currentlyPlaying, false);
                    }

                    final RingtoneHolder defaultRingtone = getRingtoneHolder(mDefaultRingtoneUri);
                    if (defaultRingtone != null) {
                        defaultRingtone.setSelected(true);
                        mSelectedRingtoneUri = defaultRingtone.getUri();
                    } else {
                        mSelectedRingtoneUri = mDefaultRingtoneUri;
                    }
                }

                // Reload the list and force a menu update
                LoaderManager.getInstance(this).restartLoader(0, null, RingtonePickerActivity.this);
                invalidateOptionsMenu();
            });
        });
    }

    /**
     * This DialogFragment informs the user of the side effects of removing a custom ringtone while
     * it is in use by alarms and/or timers and prompts them to confirm the removal.
     */
    public static class ConfirmRemoveCustomRingtoneDialogFragment extends DialogFragment {

        private static final String ARG_RINGTONE_URI_TO_REMOVE = "arg_ringtone_uri_to_remove";

        static void show(@NonNull FragmentManager manager, @NonNull Uri toRemove) {
            if (manager.isDestroyed()) {
                return;
            }

            final Bundle args = new Bundle();
            args.putParcelable(ARG_RINGTONE_URI_TO_REMOVE, toRemove);

            final DialogFragment fragment = new ConfirmRemoveCustomRingtoneDialogFragment();
            fragment.setArguments(args);
            fragment.show(manager, "confirm_ringtone_remove");
        }

        @NonNull
        @Override
        public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
            final Bundle arguments = requireArguments();
            final Uri toRemove = BundleCompat.getParcelable(arguments, ARG_RINGTONE_URI_TO_REMOVE, Uri.class);

            if (toRemove == null) {
                dismiss();
                return super.onCreateDialog(savedInstanceState);
            }

            final int message = RingtoneUtils.isRingtoneUriReadable(requireContext(), toRemove)
                ? R.string.confirm_remove_custom_ringtone
                : R.string.custom_ringtone_lost_permissions;

            return CustomDialog.create(
                requireContext(),
                null,
                AppCompatResources.getDrawable(requireContext(), R.drawable.ic_error),
                getString(R.string.warning),
                getString(message),
                null,
                getString(R.string.remove_sound),
                (d, w) -> ((RingtonePickerActivity) requireActivity()).removeCustomRingtoneAsync(toRemove),
                getString(android.R.string.cancel),
                null,
                null,
                null,
                null,
                CustomDialog.SoftInputMode.NONE
            );
        }
    }

    /**
     * This DialogFragment informs the user of the side effects of removing all custom ringtones while
     * it is in use by alarms and/or timers and prompts them to confirm the removal.
     */
    public static class RemoveAllCustomRingtonesDialogFragment extends DialogFragment {

        static void show(@NonNull FragmentManager manager) {
            if (manager.isDestroyed()) {
                return;
            }

            final DialogFragment fragment = new RemoveAllCustomRingtonesDialogFragment();
            fragment.show(manager, "remove_all_custom_ringtones");
        }

        @NonNull
        @Override
        public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
            return CustomDialog.create(
                requireContext(),
                null,
                AppCompatResources.getDrawable(requireContext(), R.drawable.ic_error),
                getString(R.string.warning),
                getString(R.string.confirm_remove_all_custom_ringtones),
                null,
                getString(android.R.string.ok),
                (d, w) -> ((RingtonePickerActivity) requireActivity()).removeAllCustomRingtonesAsync(),
                getString(android.R.string.cancel),
                null,
                null,
                null,
                null,
                CustomDialog.SoftInputMode.NONE
            );
        }
    }

}
