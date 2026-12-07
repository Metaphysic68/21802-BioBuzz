package org.firstinspires.ftc.teamcode.sim;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.qualcomm.robotcore.hardware.Gamepad;

import org.firstinspires.ftc.robotcore.external.navigation.AngleUnit;
import org.horizon36596.simloop.desktop.KeyboardWindow;
import org.horizon36596.simloop.opmode.OpModePhase;
import org.horizon36596.simloop.opmode.OpModeRunResult;
import org.horizon36596.simloop.opmode.OpModeRunner;
import org.horizon36596.simloop.sim.live.GamepadInputTrack;
import org.horizon36596.simloop.sim.live.GamepadState;
import org.horizon36596.simloop.sim.live.KeyboardGamepadSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.io.IOException;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * Everything about the {@code Drive} TeleOp in the simulation, in a single class.
 *
 * <h2>What runs with all the tests</h2>
 * <ul>
 *   <li>{@link #stickDrivesTheRobot}: the real Drive, with a fake "driver" holding the stick forward for
 *       1 second. Checks that the robot moves and that Pedro knows where it ended up.</li>
 *   <li>{@code ...Controller...}: that each controller (Xbox, DualSense) reaches your code with the right FTC
 *       names. They use real readings copied from your controller, so they need neither Windows nor the
 *       controller.</li>
 * </ul>
 *
 * <h2>Driving: run this class</h2>
 * The green arrow next to {@code TeleOpSimTest} in Android Studio (or in a terminal
 * {@code .\gradlew :TeamCode:testDebugUnitTest --tests "*TeleOpSimTest"}) starts {@link #driveLive}:
 * you drive Drive with your controller (or the keyboard) and watch it in AdvantageScope. When you run all
 * the tests together, this is skipped (it lasts minutes).
 *
 * <h2>Checking a new controller</h2>
 * {@link #checkControllersLive} shows which FTC button or axis each controller reads. It only runs with the
 * arrow next to that method, or:
 * <pre>
 * .\gradlew :TeamCode:testDebugUnitTest --tests "*TeleOpSimTest.checkControllersLive"
 * </pre>
 */
class TeleOpSimTest {

    /** The full name of your TeleOp. If you move or rename it, change it here. */
    static final String DRIVE = "org.firstinspires.ftc.teamcode.teleop.Drive";

    private static final String LIVE_ONLY =
            "Runs when you run this class on its own, not with all the tests (see TeamCode/biobuzz-sim.gradle)";

    private static final double LOCALIZATION_TOLERANCE_IN = 1.0;

    // =============================================================================================
    // Drive without a window or controller (runs with all the tests)
    // =============================================================================================

    /** 1 s with the stick forward, then 1 s without touching anything so the robot stops. */
    private static final int HOLD_TICKS = 50;
    private static final int ACTIVE_TICKS = 100;

    /** At full power for 1 s, the robot has to move at least this far, inches. */
    private static final double MIN_DISTANCE_IN = 20.0;

    @Test
    void stickDrivesTheRobot() {
        BioBuzzSim sim = new BioBuzzSim();
        sim.placeAtStart();
        // W on SimLoop's keyboard = left stick all the way forward.
        GamepadState stickForward = KeyboardGamepadSource.stateFor(Collections.singleton("W"));

        OpModeRunResult result = OpModeRunner.forTeamClass(DRIVE, sim.hardwareMap)
                .teamPackages(BioBuzzSim.SIM_CLOCK_PACKAGES)
                .activeTicks(ACTIVE_TICKS)
                .gamepads((phase, tickInPhase, gamepad1, gamepad2) -> {
                    boolean pressing = phase == OpModePhase.ACTIVE && tickInPhase < HOLD_TICKS;
                    (pressing ? stickForward : GamepadState.AT_REST).applyTo(gamepad1);
                    GamepadState.AT_REST.applyTo(gamepad2);
                })
                .eachTick(sim::advancePhysics)
                .runLogged(BioBuzzSim.ROBOT_CONFIG, Paths.get("build", "sim", "drive-hold-w.rlog"));

        for (String warning : result.warnings()) {
            System.out.println("SimLoop warning: " + warning);
        }

        double moved = Math.hypot(sim.truePedroX() - BioBuzzSim.START_X, sim.truePedroY() - BioBuzzSim.START_Y);
        double localizationError = Math.hypot(sim.pinpointX() - sim.truePedroX(),
                sim.pinpointY() - sim.truePedroY());
        System.out.printf("Drive with the stick forward 1 s: moved %.1f in, to (%.1f, %.1f) %.0f°;"
                        + " Pedro thinks (%.1f, %.1f)%n",
                moved, sim.truePedroX(), sim.truePedroY(), Math.toDegrees(sim.drivePlant.getHeading()),
                sim.pinpointX(), sim.pinpointY());

        assertTrue(moved > MIN_DISTANCE_IN,
                "With the stick forward for 1 s the robot only moved " + String.format("%.1f", moved) + " in");
        assertTrue(localizationError < LOCALIZATION_TOLERANCE_IN,
                "Pedro thinks the robot is " + String.format("%.2f", localizationError)
                        + " in away from where it really is");
    }

    // =============================================================================================
    // Translating controllers to FTC gamepads (runs with all the tests, no Windows or controller needed).
    // If you change the layout in Controllers, this tells you whether you broke something.
    // =============================================================================================

    private static final float EPS = 1e-3f;

    // Real readings from the team's DualSense (PS5), copied from checkControllersLive.
    private static final String DUALSENSE = "P;J,0,054C,0CE6,";
    private static final String DUALSENSE_NAME = ",Microsoft PC-joystick driver";

    @Test
    void xboxController() {
        // A + LB pressed, right trigger all the way, left stick all the way up, right stick to the right.
        List<Controllers.Pad> pads = Controllers.parse("P;X,0," + (0x1000 | 0x0100) + ",0,255,0,32767,32767,0");
        assertEquals(1, pads.size());
        GamepadState s = pads.get(0).state;
        assertEquals(-1f, s.axis("left_stick_y"), EPS, "In FTC, stick up is -1");
        assertEquals(1f, s.axis("right_stick_x"), EPS);
        assertEquals(1f, s.axis("right_trigger"), EPS);
        assertEquals(0f, s.axis("left_trigger"), EPS);
        assertTrue(s.isDown("a"));
        assertTrue(s.isDown("left_bumper"));
        assertFalse(s.isDown("b"));

        // The same Xbox controller arrives through XInput and through winmm; only the XInput one should count.
        List<Controllers.Pad> twice = Controllers.parse(
                "P;X,0,0,0,0,0,0,0,0;J,0,045E,02FF,0.5,0.5,0.5,0.5,0.5,0.5,0,65535,Controller (Xbox One For Windows)");
        assertEquals(1, twice.size(), "An Xbox controller counted twice");
        assertEquals("X0", twice.get(0).key);
    }

    @Test
    void dualSenseController() {
        // Before its first reading it sends everything at 0.5000, the triggers too: that's at rest, not
        // "triggers halfway" (which would turn on the intake).
        Controllers.Pad first = Controllers.parse(DUALSENSE
                + "0.5000,0.5000,0.5000,0.5000,0.5000,0.5000,0,65535" + DUALSENSE_NAME).get(0);
        assertEquals(GamepadState.AT_REST, first.state, "The DualSense's first reading wasn't at rest");
        assertEquals("PlayStation DualSense (PS5) (joystick 0)", first.description);

        // L2 all the way moves the V axis (and lights button 7); R2 all the way moves the U axis (button 8). The
        // opposite of what you'd expect. In Robot, R2 > 0.5 = intake + stopper.
        GamepadState l2 = Controllers.parse(DUALSENSE
                + "0.5000,0.5000,0.5000,0.4961,0.0000,1.0000,64,65535" + DUALSENSE_NAME).get(0).state;
        assertEquals(1f, l2.axis("left_trigger"), EPS, "L2 didn't arrive as the left trigger");
        assertEquals(0f, l2.axis("right_trigger"), EPS);
        GamepadState r2 = Controllers.parse(DUALSENSE
                + "0.5000,0.4922,0.5000,0.4961,1.0000,0.0000,128,65535" + DUALSENSE_NAME).get(0).state;
        assertEquals(1f, r2.axis("right_trigger"), EPS, "R2 didn't arrive as the right trigger");
        assertEquals(0f, r2.axis("left_trigger"), EPS);

        // Left stick all the way up (y = 0): in FTC up is -1. Right stick all the way left (Z = 0).
        GamepadState up = Controllers.parse(DUALSENSE
                + "0.4492,0.0000,0.5000,0.4961,0.0000,0.0000,0,65535" + DUALSENSE_NAME).get(0).state;
        assertEquals(-1f, up.axis("left_stick_y"), EPS);
        assertEquals(-0.1016f, up.axis("left_stick_x"), EPS);
        GamepadState left = Controllers.parse(DUALSENSE
                + "0.5000,0.5000,0.0000,0.5198,0.0000,0.0000,0,65535" + DUALSENSE_NAME).get(0).state;
        assertEquals(-1f, left.axis("right_stick_x"), EPS);

        // Cross (bit 1) = a, square (bit 0) = x, L1 (bit 4) = left_bumper.
        assertTrue(dualSenseButtons(2, 65535).state.isDown("a"));
        assertTrue(dualSenseButtons(1, 65535).state.isDown("x"));
        assertTrue(dualSenseButtons(16, 65535).state.isDown("left_bumper"));

        // Share (bit 8) + Options (bit 9) end the session; the d-pad comes from the pov (9000 = right).
        Controllers.Pad shareOptions = dualSenseButtons((1L << 8) | (1L << 9), 9000);
        assertTrue(shareOptions.backAndStart());
        assertTrue(shareOptions.state.isDown("dpad_right"));
        assertFalse(shareOptions.state.isDown("dpad_up"));

        // Dead zone: 0.52 of its range = 0.04 in FTC, it doesn't move.
        assertEquals(GamepadState.AT_REST, Controllers.parse(DUALSENSE
                + "0.5200,0.4800,0.5000,0.4961,0,0,0,65535" + DUALSENSE_NAME).get(0).state,
                "Stick drift got past the dead zone");
    }

    @Test
    void controllerWithoutTriggersAndNoControllers() {
        // A controller without U/V axes (-1): the triggers must not end up halfway, which would turn on the intake.
        String noTriggers = "P;J,2,1234,0001,0.5000,0.5000,0.5000,0.5000,-1,-1,0,65535,Generic Gamepad";
        assertEquals(GamepadState.AT_REST, Controllers.parse(noTriggers).get(0).state);
        // Nothing connected.
        assertTrue(Controllers.parse("P").isEmpty());
    }

    private static Controllers.Pad dualSenseButtons(long buttons, int pov) {
        return Controllers.parse(DUALSENSE + "0.5,0.5,0.5,0.5,0,0," + buttons + "," + pov + DUALSENSE_NAME).get(0);
    }

    // =============================================================================================
    // Driving live (when you run this class on its own)
    // =============================================================================================

    /** How many ticks Back + Start have to be held to end: 1 second. */
    private static final int END_COMBO_TICKS = 50;

    /** What the keyboard window shows: the controls from Drive and Robot.configureButtons. */
    private static final List<String> KEYBOARD_HELP = Arrays.asList(
            "Click this window so it reads the keyboard.",
            "(With a controller plugged in before starting you don't need this window.)",
            "",
            "W / S            forward / back (field-centric)",
            "A / D            left / right",
            "J / L            turn",
            "SHIFT            everything at half speed",
            "C  (R trigger)   intake + stopper open (shoot)",
            "Z  (L trigger)   intake with stopper closed",
            "Down arrow       intake reversed",
            "Q  (L bumper)    flower",
            "Right arrow      resets Pedro's pose to (40.7, 60.5, 0°)",
            "TAB              send the keys to gamepad 2",
            "ESC              end");

    /**
     * Drive your real {@code Drive} TeleOp (the same file that goes on the robot) at real speed and watch it
     * live in AdvantageScope (how to connect: see {@link LiveSim}).
     *
     * <p><b>With a controller (gamepad):</b> plug it in (wired or Bluetooth) BEFORE starting. No window opens and
     * nothing needs focus: you can drive while watching AdvantageScope. The first controller is gamepad1
     * (driver) and a second controller is gamepad2 (operator). If one disconnects, its gamepad stays at rest
     * until it comes back. Xbox, PS4/PS5/Etpark and Logitech F310 work; see {@link Controllers}.
     *
     * <p><b>Without a controller:</b> the little keyboard window opens (you have to click it so it reads the
     * keys). With {@code -Pcontroller=keyboard} the keyboard is used even with a controller plugged in.
     *
     * <p><b>How it ends:</b> Back + Start together for 1 second (Share + Options on PlayStation), ESC in the
     * keyboard window, Android Studio's stop button (or Ctrl+C), or after 10 minutes
     * ({@code -PliveSeconds=300} to change it). It's saved to {@code TeamCode/build/sim/live-drive.rlog}.
     */
    @Test
    @EnabledIfSystemProperty(named = "biobuzz.live", matches = "true", disabledReason = LIVE_ONLY)
    void driveLive() throws IOException {
        BioBuzzSim sim = new BioBuzzSim();
        sim.placeAtStart();
        LiveSim live = new LiveSim(sim);

        double seconds = Double.parseDouble(System.getProperty("biobuzz.liveSeconds", "600"));
        int activeTicks = (int) Math.round(seconds / OpModeRunner.DEFAULT_TICK_SECONDS);

        Input input = chooseInput();
        boolean[] ended = {false};

        live.startLogging("Drive", Paths.get("build", "sim", "live-drive.rlog"));
        System.out.println(input.instructions());
        try {
            OpModeRunner.forTeamClass(DRIVE, sim.hardwareMap)
                    .teamPackages(BioBuzzSim.SIM_CLOCK_PACKAGES)
                    .timer(live.timer)
                    .activeTicks(activeTicks)
                    .gamepads((phase, tickInPhase, gamepad1, gamepad2) -> {
                        live.beginTick();
                        if (ended[0] || input.apply(gamepad1, gamepad2)) {
                            ended[0] = true;
                            GamepadState.AT_REST.applyTo(gamepad1);
                            GamepadState.AT_REST.applyTo(gamepad2);
                        }
                    })
                    .eachTick(deltaTime -> {
                        live.endTick(deltaTime);
                        input.afterTick(sim, live);
                        if (ended[0]) {
                            throw new LiveSim.SessionEnded();
                        }
                    })
                    .run();
        } catch (LiveSim.SessionEnded byTheDriver) {
            // Back + Start, ESC or the window was closed: that's the normal way to end.
        } finally {
            live.stopLogging();
            input.close();
        }

        System.out.printf("Drive ended at %.1f s. Robot at (%.1f, %.1f) %.0f°; Pedro thinks (%.1f, %.1f).%n",
                live.seconds(), sim.truePedroX(), sim.truePedroY(), Math.toDegrees(sim.drivePlant.getHeading()),
                sim.pinpointX(), sim.pinpointY());
    }

    /** A controller if one is plugged in (and the keyboard wasn't asked for); otherwise the keyboard window. */
    private static Input chooseInput() {
        if (!"keyboard".equals(System.getProperty("biobuzz.controller"))) {
            Controllers controllers = Controllers.start();
            if (controllers != null) {
                if (!controllers.connected().isEmpty()) {
                    return new ControllerInput(controllers);
                }
                controllers.close();
            }
            System.out.println("No controller found (plug it in before starting). Using the keyboard.");
        }
        return new KeyboardInput();
    }

    /** Where gamepad1 and gamepad2 come from each tick. */
    private interface Input {
        /** Writes this tick's gamepads. {@return true if the driver ended the session} */
        boolean apply(Gamepad gamepad1, Gamepad gamepad2);

        /** After each tick's physics. */
        default void afterTick(BioBuzzSim sim, LiveSim live) {
        }

        String instructions();

        void close();
    }

    /** Real controllers: no window or focus needed. */
    private static final class ControllerInput implements Input {
        private final Controllers controllers;
        /** Which controller (its {@link Controllers.Pad#key}) drives gamepad1 and gamepad2; null = none yet. */
        private final String[] assigned = new String[2];
        private final boolean[] present = new boolean[2];
        private int endComboTicks;

        ControllerInput(Controllers controllers) {
            this.controllers = controllers;
            assign(controllers.connected());
        }

        @Override
        public boolean apply(Gamepad gamepad1, Gamepad gamepad2) {
            List<Controllers.Pad> pads = controllers.connected();
            assign(pads);
            stateOf(pads, 0).applyTo(gamepad1);
            stateOf(pads, 1).applyTo(gamepad2);

            boolean combo = false;
            for (Controllers.Pad pad : pads) {
                combo |= pad.backAndStart();
            }
            endComboTicks = combo ? endComboTicks + 1 : 0;
            return endComboTicks >= END_COMBO_TICKS;
        }

        /** Gives gamepad1, and then gamepad2, to the first connected controller that doesn't have one. */
        private void assign(List<Controllers.Pad> pads) {
            for (Controllers.Pad pad : pads) {
                if (pad.key.equals(assigned[0]) || pad.key.equals(assigned[1])) {
                    continue;
                }
                for (int i = 0; i < 2; i++) {
                    if (assigned[i] == null) {
                        assigned[i] = pad.key;
                        System.out.println("gamepad" + (i + 1) + " = " + pad.description);
                        break;
                    }
                }
            }
        }

        private GamepadState stateOf(List<Controllers.Pad> pads, int gamepad) {
            for (Controllers.Pad pad : pads) {
                if (pad.key.equals(assigned[gamepad])) {
                    present[gamepad] = true;
                    return pad.state;
                }
            }
            if (present[gamepad]) {
                present[gamepad] = false;
                System.out.println("gamepad" + (gamepad + 1) + " disconnected: it stays at rest until it comes back.");
            }
            return GamepadState.AT_REST;
        }

        @Override
        public String instructions() {
            return "Drive with the controller (no window needed). Back + Start together for 1 s to end"
                    + " (Share + Options on PlayStation).";
        }

        @Override
        public void close() {
            controllers.close();
        }
    }

    /** SimLoop's keyboard window: it only reads keys while it has focus. */
    private static final class KeyboardInput implements Input {
        private final KeyboardWindow window = KeyboardWindow.open("BioBuzz - Drive", KEYBOARD_HELP);
        private final KeyboardGamepadSource keyboard = new KeyboardGamepadSource(new KeyboardGamepadSource.Keyboard() {
            @Override public Set<String> keysDown() { return window.keysDown(); }
            @Override public boolean isOpen() { return window.isOpen(); }
        }, Integer.MAX_VALUE);
        private int tick;

        @Override
        public boolean apply(Gamepad gamepad1, Gamepad gamepad2) {
            GamepadInputTrack.Frame frame = keyboard.next(tick++);
            if (frame == null) {
                return true;
            }
            frame.gamepad1.applyTo(gamepad1);
            frame.gamepad2.applyTo(gamepad2);
            return false;
        }

        @Override
        public void afterTick(BioBuzzSim sim, LiveSim live) {
            if (tick % 10 == 0) {
                window.showStatus(String.format("%.0f s  |  gamepad %d  |  Pedro (%.1f, %.1f) %.0f°  |  cone %.0f° off the hive",
                        live.seconds(), keyboard.drivenGamepad(), sim.pinpointX(), sim.pinpointY(),
                        sim.pinpoint.getHeading(AngleUnit.DEGREES), sim.turretAim.aimErrorDegrees()));
            }
        }

        @Override
        public String instructions() {
            return "Click the \"BioBuzz - Drive\" window and drive with the keyboard. ESC to end.";
        }

        @Override
        public void close() {
            window.close();
        }
    }

    // =============================================================================================
    // Checking a controller (only with the arrow next to this method)
    // =============================================================================================

    private static final long CONTROLLER_CHECK_MS = 60_000;

    /**
     * To check your controller before driving: for 60 seconds it prints which controllers the laptop sees and
     * which FTC button or axis each one is reading, every time something changes. Press every button and move
     * every stick: if one comes out swapped (for example, the trigger shows up as a stick), the layout is fixed
     * in {@link Controllers#fromWinmm}. Back + Start together (Share + Options) ends it early.
     */
    @Test
    @EnabledIfSystemProperty(named = "biobuzz.controllerCheck", matches = "true",
            disabledReason = "Only runs with the arrow next to this method (see TeamCode/biobuzz-sim.gradle)")
    void checkControllersLive() throws InterruptedException {
        Controllers controllers = Controllers.start();
        assertNotNull(controllers, "Couldn't read controllers on this computer (it only works on Windows).");
        try {
            System.out.println("Press buttons and move the sticks. 60 s, or Back + Start to end.");
            String last = null;
            long end = System.currentTimeMillis() + CONTROLLER_CHECK_MS;
            while (System.currentTimeMillis() < end) {
                List<Controllers.Pad> pads = controllers.connected();
                StringBuilder now = new StringBuilder();
                boolean quit = false;
                if (pads.isEmpty()) {
                    now.append("No controller connected.");
                }
                for (int i = 0; i < pads.size(); i++) {
                    Controllers.Pad pad = pads.get(i);
                    now.append(i < 2 ? "gamepad" + (i + 1) : "(extra)").append(" = ").append(pad.description)
                            .append(":  ").append(Controllers.describe(pad.state)).append('\n');
                    quit |= pad.backAndStart();
                }
                String text = now.toString().trim();
                if (!text.equals(last)) {
                    System.out.println(text);
                    System.out.println("   raw: " + controllers.rawLine());
                    last = text;
                }
                if (quit) {
                    break;
                }
                Thread.sleep(50);
            }
        } finally {
            controllers.close();
        }
    }
}
