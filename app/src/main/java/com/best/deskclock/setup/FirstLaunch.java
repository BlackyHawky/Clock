// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.setup;

import static com.best.deskclock.settings.PreferencesKeys.KEY_IS_FIRST_LAUNCH;

import android.content.Intent;
import android.os.Bundle;
import android.text.Spanned;
import android.text.method.LinkMovementMethod;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.graphics.Insets;
import androidx.core.text.HtmlCompat;
import androidx.core.view.WindowInsetsCompat;

import com.best.deskclock.BuildConfig;
import com.best.deskclock.DeskClock;
import com.best.deskclock.R;
import com.best.deskclock.base.BaseActivity;
import com.best.deskclock.databinding.FirstLaunchActivityBinding;
import com.best.deskclock.settings.PermissionsManagementActivity;
import com.best.deskclock.settings.SettingsActivity;
import com.best.deskclock.uicomponents.CustomDialog;
import com.best.deskclock.utils.InsetsUtils;
import com.best.deskclock.utils.SdkUtils;
import com.best.deskclock.utils.Utils;

public class FirstLaunch extends BaseActivity {

    private static final String KEY_SHOW_DIALOG_TO_QUIT = "show_dialog_to_quit";

    private FirstLaunchActivityBinding mBinding;

    private AlertDialog mActiveDialog = null;

    private boolean mShowDialogToQuit = false;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (savedInstanceState != null) {
            mShowDialogToQuit = savedInstanceState.getBoolean(KEY_SHOW_DIALOG_TO_QUIT);
        }

        mBinding = FirstLaunchActivityBinding.inflate(getLayoutInflater());

        boolean isPreviewedFromSettings = getIntent().getBooleanExtra(SettingsActivity.EXTRA_PREVIEW_FROM_SETTINGS, false);

        setContentView(mBinding.getRoot());

        setupTitle();

        setupVersion();

        setupMainFeaturesText();

        setupImportantInfoMessage();

        mBinding.nowButton.setOnClickListener(v -> {
            if (isPreviewedFromSettings) {
                finish();
                return;
            }

            getPrefs().edit().putBoolean(KEY_IS_FIRST_LAUNCH, false).apply();
            startActivity(new Intent(this, DeskClock.class));
            startActivity(new Intent(this, PermissionsManagementActivity.class));
            finish();
        });

        mBinding.laterButton.setOnClickListener(v -> {
            if (isPreviewedFromSettings) {
                finish();
                return;
            }

            getPrefs().edit().putBoolean(KEY_IS_FIRST_LAUNCH, false).apply();
            startActivity(new Intent(this, DeskClock.class));
            finish();
        });

        applyWindowInsets();

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                showDialogToQuit();
            }
        });
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);

        outState.putBoolean(KEY_SHOW_DIALOG_TO_QUIT, mShowDialogToQuit);
    }

    @Override
    protected void onResume() {
        super.onResume();

        if (mShowDialogToQuit && (mActiveDialog == null || !mActiveDialog.isShowing())) {
            showDialogToQuit();
        }
    }

    @Override
    protected void onDestroy() {
        if (mActiveDialog != null && mActiveDialog.isShowing()) {
            mActiveDialog.dismiss();
            mActiveDialog = null;
        }

        mBinding = null;

        super.onDestroy();
    }

    /**
     * This method adjusts the space occupied by system elements (such as the status bar,
     * navigation bar or screen notch) and adjust the display of the application interface
     * accordingly.
     */
    private void applyWindowInsets() {
        InsetsUtils.doOnApplyWindowInsets(mBinding.firstLaunchRootView, (v, insets) -> {
            // Get the system bar and notch insets
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());

            v.setPadding(bars.left, bars.top, bars.right, 0);

            mBinding.firstLaunchButtons.setPadding(0, 0, 0, bars.bottom);
        });
    }

    /**
     * Automatically sets the application title according to whether it's the debug version or not.
     */
    private void setupTitle() {
        mBinding.firstLaunchAppTitle.setText(Utils.getStringResByBuildType(
            R.string.app_label, R.string.app_label_debug, R.string.app_label_nightly)
        );
    }

    /**
     * Automatically sets the application version according to whether it's the debug version or not.
     */
    private void setupVersion() {
        String versionNumber = BuildConfig.VERSION_NAME;
        mBinding.firstLaunchAppVersion.setText(getString(R.string.first_launch_version, versionNumber));
    }

    /**
     * Shows a dialog asking the user whether to quit the application.
     */
    private void showDialogToQuit() {
        mShowDialogToQuit = true;

        mActiveDialog = CustomDialog.create(
            this,
            null,
            AppCompatResources.getDrawable(this, R.drawable.ic_logout),
            getString(R.string.first_launch_dialog_title),
            getString(R.string.first_launch_dialog_message),
            null,
            getString(android.R.string.ok),
            (d, w) -> finish(),
            getString(android.R.string.cancel),
            null,
            null,
            null,
            (alertDialog -> {
                alertDialog.setCancelable(false);
                alertDialog.setOnDismissListener(d -> mShowDialogToQuit = false);
            }),
            CustomDialog.SoftInputMode.NONE
        );

        mActiveDialog.show();
    }

    /**
     * Points to the GitHub page where you can view all the application's features.
     */
    private void setupMainFeaturesText() {
        String link = ("<a href=\"https://github.com/BlackyHawky/Clock#features-\">"
            + getString(R.string.first_launch_main_feature_link) + "</a>");

        Spanned mainFeaturesMessage = HtmlCompat.fromHtml(getString(R.string.first_launch_main_feature_message, link),
            HtmlCompat.FROM_HTML_MODE_LEGACY);

        mBinding.firstLaunchMainFeaturesText.setText(mainFeaturesMessage);
        mBinding.firstLaunchMainFeaturesText.setMovementMethod(LinkMovementMethod.getInstance());
    }

    /**
     * Define an important message for the first launch.
     */
    private void setupImportantInfoMessage() {
        String android14message;
        if (SdkUtils.isAtLeastAndroid14()) {
            android14message = getString(R.string.first_launch_important_info_message_for_SDK34);
        } else {
            android14message = "";
        }

        Spanned importantInfoMessage = HtmlCompat.fromHtml(getString(R.string.first_launch_important_info_message, android14message),
            HtmlCompat.FROM_HTML_MODE_LEGACY);

        mBinding.firstLaunchImportantInfoText.setText(importantInfoMessage);
    }

}
