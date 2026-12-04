package io.github.mylesgit.parchmentatlas;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Two background threads, so the game's main thread never waits on disk or on painting:
 * one writes saves (in order), one paints map regions.
 * Both are daemon threads; {@link #finishSaves()} is called when the game shuts down so no save is cut off.
 */
public final class BackgroundWork {
	private static volatile ExecutorService saver = newThread("Parchment Atlas saver");
	public static final ExecutorService PAINTER = newThread("Parchment Atlas map painter");

	private BackgroundWork() {
	}

	private static ExecutorService newThread(String name) {
		return Executors.newSingleThreadExecutor(runnable -> {
			Thread thread = new Thread(runnable, name);
			thread.setDaemon(true);
			thread.setPriority(Thread.NORM_PRIORITY - 1);
			return thread;
		});
	}

	public static void save(Runnable task) {
		saver.execute(() -> {
			try {
				task.run();
			} catch (Throwable t) {
				ParchmentAtlas.LOGGER.error("[Parchment Atlas] Background save failed", t);
			}
		});
	}

	/** Waits (up to 10 seconds) for queued saves to be written. Used at game shutdown. */
	public static void finishSaves() {
		ExecutorService old = saver;
		saver = newThread("Parchment Atlas saver");
		old.shutdown();
		try {
			if (!old.awaitTermination(10, TimeUnit.SECONDS)) {
				ParchmentAtlas.LOGGER.warn("[Parchment Atlas] Saving the atlas took over 10 seconds; some exploration may not be saved");
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}
}
