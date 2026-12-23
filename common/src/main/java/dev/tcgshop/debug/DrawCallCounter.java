package dev.tcgshop.debug;

/**
 * 1.5.0 (Phase 1 test gate): immediate-mode draw calls per frame, counted by the client mixins
 * (BufferUploaderMixin on BufferUploader.drawWithShader, RenderSystemFrameMixin on RenderSystem.flipFrame). Count only,
 * no behaviour change. Plain Java with no client classes, so the server-side /tcgshop debug drawcalls can read it
 * on the integrated server (same JVM as the client).
 */
public final class DrawCallCounter {
    private DrawCallCounter() {}

    /** Frames averaged by {@link #average()} (about 2 s at 60 fps). */
    private static final int WINDOW = 120;

    // render thread only
    private static int current;
    private static final int[] history = new int[WINDOW];
    private static int historyIndex, historySize;

    // published for other threads (the server thread running the command)
    private static volatile int lastFrame = -1;
    private static volatile double average = -1;
    private static volatile int peak = -1;
    private static volatile long frames;

    /** BufferUploader.drawWithShader was called (render thread). */
    public static void onDraw() {
        current++;
    }

    /** End of a frame (RenderSystem.flipFrame, render thread): publish the frame's count and the rolling average. */
    public static void onFrame() {
        int n = current;
        current = 0;
        history[historyIndex] = n;
        historyIndex = (historyIndex + 1) % WINDOW;
        if (historySize < WINDOW) historySize++;
        long sum = 0;
        int max = 0;
        for (int i = 0; i < historySize; i++) { sum += history[i]; max = Math.max(max, history[i]); }
        lastFrame = n;
        average = (double) sum / historySize;
        peak = max;
        frames++;
        long due = snapshotDue;
        if (due != 0 && System.nanoTime() - due >= 0) { // 1.5.0: delayed sample, taken on the render thread
            snapLast = n;
            snapAverage = average;
            snapPeak = max;
            snapshotDue = 0;
            snapshotReady = true;
        }
    }

    // 1.5.0: delayed sample by wall clock, so it is taken even while a pause screen stops the integrated server
    private static volatile long snapshotDue;
    private static volatile boolean snapshotReady;
    private static volatile int snapLast = -1, snapPeak = -1;
    private static volatile double snapAverage = -1;

    /** Takes a sample at the first frame after this many nanoseconds (replaces a pending one). */
    public static void scheduleSnapshot(long delayNanos) {
        snapshotReady = false;
        snapshotDue = System.nanoTime() + delayNanos;
    }

    public static boolean snapshotReady() { return snapshotReady; }

    public static void clearSnapshot() { snapshotReady = false; snapshotDue = 0; }

    public static int snapshotLast() { return snapLast; }

    public static double snapshotAverage() { return snapAverage; }

    public static int snapshotPeak() { return snapPeak; }

    /** Draw calls of the last finished frame, or -1 if no frame was counted (dedicated server, mixin not applied). */
    public static int lastFrame() { return lastFrame; }

    /** Average of the last {@link #WINDOW} frames, or -1. */
    public static double average() { return average; }

    /** Highest frame of the last {@link #WINDOW} frames, or -1. */
    public static int peak() { return peak; }

    public static long frames() { return frames; }

    public static int window() { return WINDOW; }
}
