package org.firstinspires.ftc.teamcode.sim;

import org.horizon36596.simloop.sim.FakeTimer;
import org.horizon36596.simloop.sim.live.RealTimePacer;
import org.psilynx.psikit.core.LogDataReceiver;
import org.psilynx.psikit.core.LogTable;
import org.psilynx.psikit.core.Logger;
import org.psilynx.psikit.core.rlog.RLOGServer;
import org.psilynx.psikit.core.rlog.RLOGWriter;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * What the live sessions ({@link TeleOpSimTest#driveLive} and {@link AutoSimTest#watchTwoTipLive}) share: it
 * runs the simulation at real speed and sends each tick to AdvantageScope as it happens, while also saving it
 * to an .rlog.
 *
 * <h2>How to watch it in AdvantageScope</h2>
 * File → <b>Connect to Simulator → RLOG Server</b> (it connects to 127.0.0.1:5800). Don't use Ctrl+Shift+K
 * on its own: that shortcut uses the default source, which is FTC Dashboard. Nothing needs to change in
 * Preferences, and the real robot works the same as before. Then drag {@code RealOutputs/Sim/TruePose} or
 * {@code RealOutputs/Sim/PedroPose} into the "Poses" list of the 3D Field (onto an empty spot, not on top of
 * another pose) and right-click it to pick your 21802 robot.
 *
 * <h2>Why it doesn't use runLogged</h2>
 * {@code OpModeRunner.runLogged} writes the .rlog but doesn't let you add the live server or slow down to real
 * time. So this does by hand the same thing SimLoop does inside: one PsiKit cycle per tick, opened before your
 * code ({@link #beginTick}, from the gamepads script, which SimLoop calls at the start of each tick) and closed
 * after the physics ({@link #endTick}).
 */
final class LiveSim {

    /** The RLOG Server port. It's the one AdvantageScope uses by default. */
    static final int RLOG_PORT = 5800;

    /** How many ticks the simulation can get ahead of the log writer before waiting for it. */
    private static final int MAX_FRAMES_AHEAD_OF_WRITER = 300;

    /** Thrown to end a session early (ESC or closing the window). */
    static final class SessionEnded extends RuntimeException {
        SessionEnded() {
            super("the live session ended", null, false, false);
        }
    }

    /** {@return true if this Gradle run asked for a live session (see TeamCode/biobuzz-sim.gradle)} */
    static boolean requested() {
        return "true".equals(System.getProperty("biobuzz.live"));
    }

    final BioBuzzSim sim;
    final FakeTimer timer = new FakeTimer();
    /** 1 = real time, 2 = twice as fast. Change it with -Pspeed=2. */
    final double speed = Double.parseDouble(System.getProperty("biobuzz.speed", "1"));

    private final RealTimePacer pacer = new RealTimePacer();
    private final FrameCounter written = new FrameCounter();
    private int ticks;

    LiveSim(BioBuzzSim sim) {
        this.sim = sim;
    }

    /** Starts PsiKit: the .rlog at {@code rlogPath} and the live server on port 5800. */
    void startLogging(String name, Path rlogPath) throws IOException {
        Path file = rlogPath.toAbsolutePath();
        String fileName = file.getFileName().toString();
        Files.createDirectories(file.getParent());

        Logger.reset();
        Files.deleteIfExists(file);
        Logger.setTimeSource(timer::time);
        Logger.recordMetadata("OpMode", name);
        Logger.addDataReceiver(new RLOGWriter(file.getParent().toString(),
                fileName.substring(0, fileName.length() - ".rlog".length())));
        Logger.addDataReceiver(new RLOGServer(RLOG_PORT));
        Logger.addDataReceiver(written); // after the writer: counts a tick once it's been written
        Logger.start();

        System.out.println();
        System.out.println("=== " + name + " live ===");
        System.out.println("AdvantageScope: File > Connect to Simulator > RLOG Server (127.0.0.1:" + RLOG_PORT
                + ").");
        System.out.println("On the 3D field use RealOutputs/Sim/TruePose (the real robot) and"
                + " RealOutputs/Sim/PedroPose (what Pedro thinks).");
        System.out.println("Log: " + file);
        if (speed != 1.0) {
            System.out.println("Speed: x" + speed);
        }
    }

    /** Opens this tick's log cycle. Goes at the start of the gamepads script. */
    void beginTick() {
        Logger.periodicBeforeUser();
    }

    /** Moves the physics, closes this tick's log cycle and waits until the next one is due. */
    void endTick(double deltaTime) {
        sim.advancePhysics(deltaTime);
        Logger.periodicAfterUser(0, 0);
        ticks++;
        waitForWriter();
        pacer.afterTick(ticks, timer.time() / speed);
    }

    /** Closes the .rlog and the server. Goes in a finally. */
    void stopLogging() {
        Logger.reset();
        if (pacer.lagResets() > 0) {
            System.out.println("Note: the laptop fell behind real time " + pacer.lagResets()
                    + " times; those moments looked slower.");
        }
    }

    /** {@return simulation seconds since INIT} */
    double seconds() {
        return timer.time();
    }

    /**
     * If the simulation is too far ahead of the log writer, waits for it. Without this PsiKit silently drops
     * ticks when its queue fills up (it happens when finishing quickly after ESC).
     */
    private void waitForWriter() {
        while (ticks - written.count() > MAX_FRAMES_AHEAD_OF_WRITER) {
            try {
                Thread.sleep(1);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("interrupted while waiting for the log", interrupted);
            }
        }
    }

    /** Writes nothing: it only counts the ticks the writer has already finished. */
    private static final class FrameCounter implements LogDataReceiver {
        private final AtomicInteger count = new AtomicInteger();

        @Override
        public void putTable(LogTable table) {
            count.incrementAndGet();
        }

        int count() {
            return count.get();
        }
    }
}
