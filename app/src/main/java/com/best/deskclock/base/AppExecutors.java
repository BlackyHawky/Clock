// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.base;

import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Global executors for the application to handle multi-threading.
 *
 * <p>This class provides a centralized way to execute background tasks and UI operations,
 * preventing memory leaks and excessive thread creation.</p>
 */
public class AppExecutors {

    /**
     * Single-thread executor for sequential database operations.
     * Guarantees execution order and prevents race conditions on SQLite reads/writes.
     */
    private static final ExecutorService diskIO = Executors.newSingleThreadExecutor();

    /**
     * Multi-thread pool for independent, heavy, or blocking background tasks
     * (e.g., image decoding, font loading, ringtone scanning, file I/O)
     * so they never block time-critical database operations.
     */
    private static final ExecutorService backgroundPool = Executors.newFixedThreadPool(3);

    /**
     * Handler attached to the application's main thread (UI Thread).
     * Safely sends tasks to the user interface from a background thread.
     */
    private static final Handler mainThread = new Handler(Looper.getMainLooper());

    /**
     * Returns the single-thread executor dedicated to serialized SQLite database and alarm operations.
     *
     * <p>Ideal for:
     * <ul>
     *   <li>Alarm and alarm-instance queries, updates, or deletions (e.g., via {@code Alarm}, {@code AlarmInstance}, or {@code AlarmUpdateHandler})</li>
     *   <li>Category queries or bulk alarm/preference state updates that must stay strictly ordered</li>
     *   <li>Database-backed operations that require FIFO execution to avoid race conditions</li>
     * </ul>
     *
     * @return {@link ExecutorService} configured on a single background thread.
     */
    public static ExecutorService getDiskIO() {
        return diskIO;
    }

    /**
     * Returns the executor dedicated to non-SQLite file I/O, heavy computations, and concurrent background work.
     *
     * <p>Ideal for:
     * <ul>
     *   <li>File operations, archive exports, log writing/clearing, and custom media/font cleanup</li>
     *   <li>Image decoding (e.g., {@code BitmapFactory.decodeFile}) and widget {@code RemoteViews} construction</li>
     *   <li>CPU-bound or parallelizable background tasks that should not block {@link #getDiskIO()}</li>
     * </ul>
     *
     * @return {@link ExecutorService} configured as a background thread pool.
     */
    public static ExecutorService getBackgroundPool() {
        return backgroundPool;
    }

    /**
     * Returns the global Handler for the Main Thread.
     * Replaces the repetitive creation of {@code new Handler(Looper.getMainLooper())} in the codebase.
     *
     * <p>Ideal for:
     * <ul>
     *   <li>Updating views or restarting Loaders (e.g., {@code restartLoader})</li>
     *   <li>Displaying Toasts or Snackbars</li>
     *   <li>Executing UI-related delayed tasks (animations, activity recreation)</li>
     * </ul>
     *
     * @return {@link Handler} attached to the Main Looper.
     */
    public static Handler getMainThread() {
        return mainThread;
    }
}
