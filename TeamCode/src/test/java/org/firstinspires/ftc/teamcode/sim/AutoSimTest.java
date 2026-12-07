package org.firstinspires.ftc.teamcode.sim;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.horizon36596.simloop.opmode.OpModePhase;
import org.horizon36596.simloop.opmode.OpModeRunResult;
import org.horizon36596.simloop.opmode.OpModeRunner;
import org.horizon36596.simloop.sim.FakeTimer;
import org.horizon36596.simloop.sim.RlogDecodedCompare;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;


class AutoSimTest {

    static final String TWO_TIP_AUTO = "org.firstinspires.ftc.teamcode.auto.TwoTipAuto";
    static final int AUTO_TICKS = 1500;
    static final double PUSH_END_X = 14.8164;
    static final double PUSH_END_Y = 93.2475;
    static final double ARRIVED_IN = 2.0;
    private static final double END_TOLERANCE_IN = 3.0;
    private static final double LOCALIZATION_TOLERANCE_IN = 1.0;
    private static final double MAX_AIM_ERROR_DEG = 3.0;
    // "Still": under 1 in/s and 5°/s. "Turret in place": within 1° of what your code asks for.
    private static final double STILL_IN_PER_S = 1.0;
    private static final double STILL_DEG_PER_S = 5.0;
    private static final double SETTLED_DEG = 1.0;

    @Test
    void twoTip() throws IOException {
        Path log = Paths.get("build", "sim", "two-tip.rlog");
        TwoTipRun run = runTwoTip(log, false);
        run.print();
        BioBuzzSim sim = run.sim;

        // It arrived and stayed in place.
        assertTrue(run.arrivedSeconds >= 0,
                "TwoTip didn't reach the end of push within the 30 s autonomous. When it stopped, the robot was at ("
                        + fmt(sim.truePedroX()) + ", " + fmt(sim.truePedroY()) + ")");
        double endError = Math.hypot(sim.truePedroX() - PUSH_END_X, sim.truePedroY() - PUSH_END_Y);
        assertTrue(endError < END_TOLERANCE_IN,
                "The robot ended " + fmt(endError) + " in from the end of the push path: it's at ("
                        + fmt(sim.truePedroX()) + ", " + fmt(sim.truePedroY()) + ")");

        // Pedro knows where it is.
        double localizationError = Math.hypot(sim.pinpointX() - sim.truePedroX(), sim.pinpointY() - sim.truePedroY());
        assertTrue(localizationError < LOCALIZATION_TOLERANCE_IN,
                "Pedro thinks the robot is " + fmt(localizationError)
                        + " in away from where it really is. Check that the Pinpoint offsets in BioBuzzSim"
                        + " match Constants.localizerConfig, and that BioBuzzSim.START_X/Y/HEADING"
                        + " are TwoTipAuto's starting pose");

        // With the robot still, the hive within reach and the turret already in place, the cone points at the hive.
        assertTrue(run.stillTicksChecked > 0,
                "The robot never stayed still with the hive within the turret's reach, so the cone couldn't be checked");
        assertTrue(run.maxStillAimErrorDeg < MAX_AIM_ERROR_DEG, String.format(
                "With the robot still, the cone pointed %.2f° off the hive at %.2f s", run.maxStillAimErrorDeg,
                run.maxStillAimErrorAtSeconds));

        // Same result every time. The values are compared, not the file's bytes, because PsiKit writes the
        // bytes in a different order each time even when the data is the same.
        Path again = Paths.get("build", "sim", "two-tip-again.rlog");
        runTwoTip(again, false);
        List<RlogDecodedCompare.Mismatch> mismatches = RlogDecodedCompare.compare(log, again);
        assertTrue(mismatches.isEmpty(), "Two identical TwoTip runs gave different logs, so something reads the"
                + " laptop's real clock or something random:\n" + RlogDecodedCompare.summarise(mismatches));
    }

    @Test
    @EnabledIfSystemProperty(named = "biobuzz.live", matches = "true",
            disabledReason = "Runs when you run this class on its own, not with all the tests (see TeamCode/biobuzz-sim.gradle)")
    void watchTwoTipLive() throws IOException {
        runTwoTip(Paths.get("build", "sim", "live-two-tip.rlog"), true).print();
    }

    // ---------------------------------------------------------------------------------------------
    // One TwoTip run
    // ---------------------------------------------------------------------------------------------

    /** What a run left behind: the simulated robot, when it reached the end of push and where the cone pointed. */
    private static final class TwoTipRun {
        final BioBuzzSim sim;
        final boolean live;
        double arrivedSeconds = -1;
        int ticks;
        int onHiveTicks;
        int outOfReachTicks;
        int stillTicksChecked;
        double maxStillAimErrorDeg;
        double maxStillAimErrorAtSeconds;
        double maxTurretLagDeg;
        double maxTurretLagAtSeconds;
        private double lastX = Double.NaN;
        private double lastY;
        private double lastHeading;

        TwoTipRun(BioBuzzSim sim, boolean live) {
            this.sim = sim;
            this.live = live;
        }

        /** After the physics of each tick in the active period. */
        void afterTick(double seconds) {
            if (arrivedSeconds < 0 && arrivedAtPushEnd(sim)) {
                arrivedSeconds = seconds;
                if (live) {
                    System.out.printf("Reached the end of push at %.2f s%n", seconds);
                }
            }

            double dt = OpModeRunner.DEFAULT_TICK_SECONDS;
            double x = sim.truePedroX();
            double y = sim.truePedroY();
            double heading = sim.drivePlant.getHeading();
            boolean still = !Double.isNaN(lastX)
                    && Math.hypot(x - lastX, y - lastY) / dt < STILL_IN_PER_S
                    && Math.abs(Math.toDegrees(Math.IEEEremainder(heading - lastHeading, 2 * Math.PI))) / dt
                    < STILL_DEG_PER_S;
            lastX = x;
            lastY = y;
            lastHeading = heading;

            TurretAimSim aim = sim.turretAim;
            double error = Math.abs(aim.aimErrorDegrees());
            double lag = Math.abs(aim.turretCommandedDegrees() - aim.turretDegrees());
            boolean reachable = Math.abs(aim.neededDegrees()) <= TurretAimSim.TURRET_CODE_LIMIT_DEG;

            ticks++;
            if (error < MAX_AIM_ERROR_DEG) {
                onHiveTicks++;
            }
            if (!reachable) {
                outOfReachTicks++;
            }
            if (lag > maxTurretLagDeg) {
                maxTurretLagDeg = lag;
                maxTurretLagAtSeconds = seconds;
            }
            if (still && reachable && lag < SETTLED_DEG) {
                stillTicksChecked++;
                if (error > maxStillAimErrorDeg) {
                    maxStillAimErrorDeg = error;
                    maxStillAimErrorAtSeconds = seconds;
                }
            }
        }

        void print() {
            double dt = OpModeRunner.DEFAULT_TICK_SECONDS;
            System.out.printf("TwoTip: %s%n", arrivedSeconds >= 0
                    ? String.format("reached the end of push at %.2f s", arrivedSeconds)
                    : "did NOT reach the end of push in 30 s");
            System.out.printf("  Robot at (%.2f, %.2f) %.1f°; Pedro thinks (%.2f, %.2f)%n", sim.truePedroX(),
                    sim.truePedroY(), Math.toDegrees(sim.drivePlant.getHeading()), sim.pinpointX(), sim.pinpointY());
            System.out.println("  Cone (estimated turret speed, see MEASURE in TurretAimSim):");
            System.out.printf("    on the hive (±%.0f°): %.0f%% of the time%n", MAX_AIM_ERROR_DEG,
                    100.0 * onHiveTicks / Math.max(1, ticks));
            System.out.printf("    with the robot still: max error %.2f° (at %.2f s), over %.1f s checked%n",
                    maxStillAimErrorDeg, maxStillAimErrorAtSeconds, stillTicksChecked * dt);
            System.out.printf("    hive out of the turret's reach (±%.0f°): %.1f s%n",
                    TurretAimSim.TURRET_CODE_LIMIT_DEG, outOfReachTicks * dt);
            System.out.printf("    largest turret lag: %.1f° at %.2f s%n", maxTurretLagDeg,
                    maxTurretLagAtSeconds);
        }
    }

    /**
     * Builds the simulated robot, puts it at the starting pose and runs TwoTipAuto for 30 s. Without
     * {@code live}, as fast as possible; with {@code live}, at real speed and sent to AdvantageScope.
     */
    private static TwoTipRun runTwoTip(Path rlogPath, boolean live) throws IOException {
        BioBuzzSim sim = new BioBuzzSim();
        sim.placeAtStart();
        TwoTipRun run = new TwoTipRun(sim, live);
        LiveSim liveSim = live ? new LiveSim(sim) : null;
        FakeTimer timer = live ? liveSim.timer : new FakeTimer();
        double[] startSeconds = {Double.NaN};

        OpModeRunner runner = OpModeRunner.forTeamClass(TWO_TIP_AUTO, sim.hardwareMap)
                .teamPackages(BioBuzzSim.SIM_CLOCK_PACKAGES)
                .timer(timer)
                .activeTicks(AUTO_TICKS)
                .gamepads((phase, tickInPhase, gamepad1, gamepad2) -> {
                    if (live) {
                        liveSim.beginTick();
                    }
                    if (phase == OpModePhase.ACTIVE && tickInPhase == 0) {
                        startSeconds[0] = timer.time();
                    }
                })
                .eachTick(deltaTime -> {
                    if (live) {
                        liveSim.endTick(deltaTime); // physics + log + wait for real time
                    } else {
                        sim.advancePhysics(deltaTime);
                    }
                    if (!Double.isNaN(startSeconds[0])) {
                        run.afterTick(timer.time() - startSeconds[0]);
                    }
                });

        OpModeRunResult result;
        if (live) {
            liveSim.startLogging("TwoTipAuto", rlogPath);
            try {
                result = runner.run();
            } finally {
                liveSim.stopLogging();
            }
        } else {
            result = runner.runLogged(BioBuzzSim.ROBOT_CONFIG, rlogPath);
        }

        for (String warning : result.warnings()) {
            System.out.println("SimLoop warning: " + warning);
        }
        return run;
    }

    /** {@return true if Pedro thinks the robot is at the end of push} */
    private static boolean arrivedAtPushEnd(BioBuzzSim sim) {
        return Math.hypot(sim.pinpointX() - PUSH_END_X, sim.pinpointY() - PUSH_END_Y) < ARRIVED_IN;
    }

    private static String fmt(double value) {
        return String.format("%.2f", value);
    }
}
