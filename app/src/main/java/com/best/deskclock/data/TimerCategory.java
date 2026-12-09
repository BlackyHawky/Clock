// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.data;

import androidx.annotation.NonNull;

/**
 * Represents a timer category with a unique ID and display name.
 */
public record TimerCategory(long id, @NonNull String name) {
}
