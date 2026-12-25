package io.github.mylesgit.parchmentatlas;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Background threads, so the game's main thread never waits on disk or on painting: one writes saves (in order), a few
 * paint map regions, one saves map images.
 * All are daemon threads; {@link #finishSaves()} is called when the game shuts down so no save is cut off.
 */
public final class BackgroundWork {
	private static volatile ExecutorService saver = newThread("Parchment Atlas saver");
	/** Paints map regions, several at once: they don't depend on each other. Leaves at least half the processor to the game. */
	public static final ExecutorService PAINTERS = newThreads("Parchment Atlas map painter",
		Math.clamp(Runtime.getRuntime().availableProcessors() / 2, 1, 4));
	/** Export Map's thread. It waits for {@link #PAINTERS}, so it can't be one of them. */
	public static final ExecutorService EXPORTER = newThread("Parchment Atlas map export");

	private BackgroundWork() {
	}

	private static ExecutorService newThread(String name) {
		return newThreads(name, 1);
	}

	private static ExecutorService newThreads(String name, int count) {
		return Executors.newFixedThreadPool(count, runnable -> {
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

	/** Waits (up to 10 seconds) for the saves queued so far, so that a file read next is the one last saved. Not for the saving thread itself. */
	public static void waitForSaves() {
		try {
			saver.submit(() -> { }).get(10, TimeUnit.SECONDS);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		} catch (ExecutionException | TimeoutException e) {
			ParchmentAtlas.LOGGER.warn("[Parchment Atlas] The last save is taking long; reading the files as they are", e);
		}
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
