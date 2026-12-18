/*
 * Copyright (C) 2016 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.best.deskclock.ringtone;

import android.graphics.drawable.Animatable;
import android.graphics.drawable.Drawable;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.recyclerview.widget.RecyclerView;

import com.best.deskclock.R;
import com.best.deskclock.databinding.RingtoneItemSoundBinding;
import com.best.deskclock.uidata.UiConfig;

public class RingtoneViewHolder extends RecyclerView.ViewHolder {

    private final RingtoneItemSoundBinding mBinding;

    private final RingtoneAdapter mAdapter;

    private Drawable mRingtoneIcon;
    private final Drawable mErrorIcon;
    private final Drawable mSilentIcon;
    private final Drawable mRandomIcon;
    private final Drawable mPlayIcon;
    private final Drawable mStopIcon;

    public RingtoneViewHolder(@NonNull View itemView, @NonNull RingtoneAdapter adapter, @NonNull UiConfig.Fonts fonts) {
        super(itemView);

        mBinding = RingtoneItemSoundBinding.bind(itemView);
        mAdapter = adapter;

        mRandomIcon = adapter.getRandomIcon();
        mErrorIcon = adapter.getErrorIcon();
        mSilentIcon = adapter.getSilentIcon();
        mPlayIcon = adapter.getPlayIcon();
        mStopIcon = adapter.getStopIcon();

        mBinding.ringtoneName.setTypeface(fonts.general());
        // Allow text scrolling (all other attributes are indicated in the "ringtone_item_sound.xml" file)
        mBinding.ringtoneName.setSelected(true);
    }

    public void bind(@NonNull RingtoneHolder itemHolder, @NonNull RingtoneAdapter.OnRingtoneClickListener listener) {
        mBinding.ringtoneName.setText(itemHolder.getName());

        final boolean isSelected = itemHolder.isSelected();
        float alpha = isSelected ? 1f : 0.6f;
        mBinding.ringtoneName.setAlpha(alpha);
        mBinding.ringtoneImage.setAlpha(alpha);
        mBinding.ringtoneImage.clearColorFilter();

        setupIcon(itemHolder);

        if (getItemViewType() == RingtoneAdapter.VIEW_TYPE_CUSTOM_SOUND) {
            mBinding.deleteRingtoneButton.setVisibility(View.VISIBLE);
            mBinding.deleteRingtoneButton.setOnClickListener(v -> listener.onRemoveRingtoneClick(itemHolder));
        } else {
            mBinding.deleteRingtoneButton.setVisibility(View.GONE);
        }

        if (!itemHolder.isSilent() && isSelected && !mAdapter.isAutoPlayEnabled()) {
            mBinding.playRingtoneButton.setImageDrawable(itemHolder.isPlaying() ? mStopIcon : mPlayIcon);
            mBinding.playRingtoneButton.setAlpha(alpha);
            mBinding.playRingtoneButton.setVisibility(View.VISIBLE);
            mBinding.playRingtoneButton.setOnClickListener(v -> listener.onPlayRingtoneClick(itemHolder));
        } else {
            mBinding.playRingtoneButton.setVisibility(View.GONE);
            mBinding.playRingtoneButton.setOnClickListener(null);
        }

        mBinding.soundImageSelected.setVisibility(isSelected ? View.VISIBLE : View.GONE);

        Drawable.ConstantState bgState = isSelected ? mAdapter.getBgSelectedState() : mAdapter.getBgUnselectedState();
        if (bgState != null) {
            itemView.setBackground(bgState.newDrawable());
        }

        // Animate the icon if playing
        if (mBinding.ringtoneImage.getDrawable() instanceof Animatable animatable) {
            if (isSelected && itemHolder.isPlaying()) {
                animatable.start();
            } else {
                animatable.stop();
            }
        }

        itemView.setOnClickListener(v -> listener.onRingtoneClick(itemHolder));
    }

    private void setupIcon(@NonNull RingtoneHolder itemHolder) {
        if (getItemViewType() == RingtoneAdapter.VIEW_TYPE_CUSTOM_SOUND) {
            CustomRingtoneHolder customHolder = (CustomRingtoneHolder) itemHolder;
            if (customHolder.isReadable()) {
                mBinding.ringtoneImage.setImageDrawable(getRingtoneIcon());
            } else {
                mBinding.ringtoneImage.setImageDrawable(mErrorIcon);
            }
        } else if (itemHolder.isSilent()) {
            mBinding.ringtoneImage.setImageDrawable(mSilentIcon);
        } else if (itemHolder.isRandom()) {
            mBinding.ringtoneImage.setImageDrawable(mRandomIcon);
        } else {
            mBinding.ringtoneImage.setImageDrawable(getRingtoneIcon());
        }
    }

    @NonNull
    private Drawable getRingtoneIcon() {
        // Do not move the animated icon into the adapter, because each row needs its own instance to animate without affecting the others.
        if (mRingtoneIcon == null) {
            mRingtoneIcon = AppCompatResources.getDrawable(mBinding.getRoot().getContext(), R.drawable.ic_ringtone_active_animated);

            if (mRingtoneIcon == null) {
                throw new IllegalStateException("Ringtone drawable not found");
            }
        }

        return mRingtoneIcon;
    }

}
