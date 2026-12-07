package org.firstinspires.ftc.teamcode.sim;

import org.horizon36596.simloop.sim.live.GamepadState;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * The real controllers (gamepads) plugged into the laptop, as FTC gamepads. Windows reads them even when no
 * window has focus, so you can drive while watching AdvantageScope.
 *
 * <p>Under the hood it starts {@code BioBuzzControllers.cs} (in {@code src/test/resources/biobuzz/sim}) with
 * PowerShell, which reads XInput and winmm and sends the state of every controller about 60 times a second.
 * This class translates it to FTC names. Windows only; on another computer {@link #start()} returns null and
 * driveLive uses the keyboard.
 *
 * <h2>Which controllers</h2>
 * <ul>
 *   <li><b>Xbox</b>, or any controller in Xbox mode (Logitech F310 with the switch on X, PS4/PS5 with
 *       DS4Windows or Steam): through XInput. The names are FTC's as they are (A, B, X, Y, LB, RB...).</li>
 *   <li><b>PlayStation</b> (PS4, PS5, Etpark) wired or Bluetooth: through winmm, with the same layout the
 *       Driver Station uses: cross = a, circle = b, square = x, triangle = y, Share = back,
 *       Options = start.</li>
 *   <li><b>Logitech F310 in D mode</b>: through winmm, with its own layout.</li>
 * </ul>
 * If a button or an axis comes out swapped on your controller, run {@link TeleOpSimTest#checkControllersLive}:
 * it shows what each button reads, and the layout below is adjusted in {@link #fromWinmm}.
 */
final class Controllers implements AutoCloseable {

    /** Stick dead zone. Cheap controllers don't return exactly to 0. */
    static final float STICK_DEADZONE = 0.08f;

    /** One of the connected controllers, already translated to an FTC gamepad. */
    static final class Pad {
        /** Who it is, stable while it stays connected: "X0" (XInput slot 0), "J3" (winmm 3). */
        final String key;
        /** For display: "Xbox (XInput 0)", "PlayStation: Wireless Controller"... */
        final String description;
        final GamepadState state;

        Pad(String key, String description, GamepadState state) {
            this.key = key;
            this.description = description;
            this.state = state;
        }

        /** {@return true if back and start are pressed together (Share + Options on PlayStation)} */
        boolean backAndStart() {
            return state.isDown("back") && state.isDown("start");
        }
    }

    private final Process process;
    private volatile String latest = "P";
    private final StringBuilder errors = new StringBuilder();

    private Controllers(Process process) {
        this.process = process;
    }

    /**
     * Starts the controller reader and waits for its first reading.
     *
     * @return the reader, or null if it couldn't start (not Windows, or PowerShell failed: the reason is printed)
     */
    static Controllers start() {
        if (!System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows")) {
            return null;
        }
        try {
            Path cs = Files.createTempFile("BioBuzzControllers", ".cs");
            cs.toFile().deleteOnExit();
            try (InputStream source = Controllers.class.getResourceAsStream("/biobuzz/sim/BioBuzzControllers.cs")) {
                if (source == null) {
                    System.out.println("Controllers: couldn't find BioBuzzControllers.cs in src/test/resources.");
                    return null;
                }
                Files.copy(source, cs, StandardCopyOption.REPLACE_EXISTING);
            }
            String command = "Add-Type -Path '" + cs.toString().replace("'", "''") + "'; [BioBuzzControllers]::Run()";
            Process process = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-Command", command)
                    .start();
            Controllers controllers = new Controllers(process);
            CountDownLatch firstLine = new CountDownLatch(1);
            controllers.readInBackground(process.getInputStream(), firstLine);
            controllers.collectErrors(process.getErrorStream());
            if (!firstLine.await(15, TimeUnit.SECONDS)) {
                System.out.println("Controllers: the reader didn't respond. " + controllers.errors());
                controllers.close();
                return null;
            }
            return controllers;
        } catch (IOException e) {
            System.out.println("Controllers: couldn't start PowerShell (" + e.getMessage() + ").");
            return null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        }
    }

    /** {@return the controllers connected right now, Xbox first} */
    List<Pad> connected() {
        return parse(latest);
    }

    /** {@return the reader's last raw line, for checkControllersLive} */
    String rawLine() {
        return latest;
    }

    @Override
    public void close() {
        try {
            process.getOutputStream().close(); // the reader exits on its own when it sees this
        } catch (IOException ignored) {
            // already closed
        }
        process.destroy();
    }

    private void readInBackground(InputStream stream, CountDownLatch firstLine) {
        Thread reader = new Thread(() -> {
            try (BufferedReader in = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                String line;
                while ((line = in.readLine()) != null) {
                    if (line.startsWith("P")) {
                        latest = line;
                        firstLine.countDown();
                    }
                }
            } catch (IOException ignored) {
                // the process ended
            }
            latest = "P"; // no reader, no controllers: everything at rest
        }, "BioBuzz controllers");
        reader.setDaemon(true);
        reader.start();
    }

    private void collectErrors(InputStream stream) {
        Thread reader = new Thread(() -> {
            try (BufferedReader in = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                String line;
                while ((line = in.readLine()) != null) {
                    synchronized (errors) {
                        if (errors.length() < 2000) {
                            errors.append(line).append('\n');
                        }
                    }
                }
            } catch (IOException ignored) {
                // the process ended
            }
        }, "BioBuzz controllers errors");
        reader.setDaemon(true);
        reader.start();
    }

    private String errors() {
        synchronized (errors) {
            return errors.toString().trim();
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Translation to FTC. Static and Windows-free, so TeleOpSimTest can test it with sample lines.
    // ---------------------------------------------------------------------------------------------

    /** Turns a line from the reader into the controllers it carries, Xbox first. */
    static List<Pad> parse(String line) {
        List<Pad> xbox = new ArrayList<>();
        List<Pad> others = new ArrayList<>();
        for (String entry : line.split(";")) {
            String[] f = entry.split(",", -1);
            try {
                if (f[0].equals("X") && f.length >= 9) {
                    xbox.add(fromXInput(f));
                } else if (f[0].equals("J") && f.length >= 13) {
                    Pad pad = fromWinmm(f);
                    if (pad != null) {
                        others.add(pad);
                    }
                }
            } catch (RuntimeException badEntry) {
                // a partial or odd reading: this controller is skipped this tick
            }
        }
        xbox.addAll(others);
        return xbox;
    }

    // XInput: https://learn.microsoft.com/windows/win32/api/xinput/ns-xinput-xinput_gamepad
    private static final int XI_DPAD_UP = 0x0001;
    private static final int XI_DPAD_DOWN = 0x0002;
    private static final int XI_DPAD_LEFT = 0x0004;
    private static final int XI_DPAD_RIGHT = 0x0008;
    private static final int XI_START = 0x0010;
    private static final int XI_BACK = 0x0020;
    private static final int XI_LEFT_THUMB = 0x0040;
    private static final int XI_RIGHT_THUMB = 0x0080;
    private static final int XI_LEFT_SHOULDER = 0x0100;
    private static final int XI_RIGHT_SHOULDER = 0x0200;
    private static final int XI_A = 0x1000;
    private static final int XI_B = 0x2000;
    private static final int XI_X = 0x4000;
    private static final int XI_Y = 0x8000;

    /** {@code X,slot,buttons,leftTrigger,rightTrigger,lx,ly,rx,ry} with XInput's raw numbers. */
    private static Pad fromXInput(String[] f) {
        int slot = Integer.parseInt(f[1]);
        int b = Integer.parseInt(f[2]);
        Map<String, Float> axes = new HashMap<>();
        // In XInput up is positive; in FTC up is NEGATIVE, like on a real gamepad.
        sticks(axes, Short.parseShort(f[5]) / 32767f, -Short.parseShort(f[6]) / 32767f,
                Short.parseShort(f[7]) / 32767f, -Short.parseShort(f[8]) / 32767f);
        axes.put("left_trigger", Integer.parseInt(f[3]) / 255f);
        axes.put("right_trigger", Integer.parseInt(f[4]) / 255f);

        Set<String> buttons = new HashSet<>();
        button(buttons, b, XI_DPAD_UP, "dpad_up");
        button(buttons, b, XI_DPAD_DOWN, "dpad_down");
        button(buttons, b, XI_DPAD_LEFT, "dpad_left");
        button(buttons, b, XI_DPAD_RIGHT, "dpad_right");
        button(buttons, b, XI_START, "start");
        button(buttons, b, XI_BACK, "back");
        button(buttons, b, XI_LEFT_THUMB, "left_stick_button");
        button(buttons, b, XI_RIGHT_THUMB, "right_stick_button");
        button(buttons, b, XI_LEFT_SHOULDER, "left_bumper");
        button(buttons, b, XI_RIGHT_SHOULDER, "right_bumper");
        button(buttons, b, XI_A, "a");
        button(buttons, b, XI_B, "b");
        button(buttons, b, XI_X, "x");
        button(buttons, b, XI_Y, "y");
        return new Pad("X" + slot, "Xbox (XInput " + slot + ")", GamepadState.of(axes, buttons));
    }

    /**
     * {@code J,id,vid,pid,x,y,z,r,u,v,buttons,pov,name}: axes as a 0..1 fraction of their range, buttons as
     * bits (bit 0 = button 1), pov in hundredths of a degree (65535 = released).
     *
     * @return the controller, or null if it's an Xbox controller seen through winmm (that one already comes
     *         through XInput)
     */
    static Pad fromWinmm(String[] f) {
        String id = f[1];
        String vid = f[2].toUpperCase(Locale.ROOT);
        String name = f[12].trim();
        String lower = name.toLowerCase(Locale.ROOT);
        // XInput controllers also show up in winmm (as "Controller (Xbox One For Windows)"); without this the
        // same Xbox controller would count twice.
        if (vid.equals("045E") || lower.startsWith("controller (") || lower.contains("xbox")
                || lower.contains("xinput")) {
            return null;
        }
        double x = Double.parseDouble(f[4]);
        double y = Double.parseDouble(f[5]);
        double z = Double.parseDouble(f[6]);
        double r = Double.parseDouble(f[7]);
        double u = Double.parseDouble(f[8]);
        double v = Double.parseDouble(f[9]);
        long b = Long.parseLong(f[10]);
        int pov = Integer.parseInt(f[11]);

        Map<String, Float> axes = new HashMap<>();
        Set<String> buttons = new HashSet<>();
        String layout;
        // winmm: y grows downward, same as FTC, so it isn't inverted.
        sticks(axes, centered(x), centered(y), centered(z), centered(r));

        if (vid.equals("046D")) {
            // Logitech F310 in D mode: 1 X, 2 A, 3 B, 4 Y, 5 LB, 6 RB, 7 LT, 8 RT, 9 back, 10 start, 11/12 sticks.
            layout = "Logitech D mode";
            bit(buttons, b, 0, "x");
            bit(buttons, b, 1, "a");
            bit(buttons, b, 2, "b");
            bit(buttons, b, 3, "y");
            bit(buttons, b, 4, "left_bumper");
            bit(buttons, b, 5, "right_bumper");
            axes.put("left_trigger", (b & (1L << 6)) != 0 ? 1f : 0f);
            axes.put("right_trigger", (b & (1L << 7)) != 0 ? 1f : 0f);
            bit(buttons, b, 8, "back");
            bit(buttons, b, 9, "start");
            bit(buttons, b, 10, "left_stick_button");
            bit(buttons, b, 11, "right_stick_button");
        } else {
            // PlayStation (PS4, PS5, Etpark): X/Y axes left stick, Z/R right stick, V trigger L2, U trigger R2
            // (the opposite of what you'd expect; measured with a DualSense: L2 moves V together with button 7).
            // Buttons: 1 square, 2 cross, 3 circle, 4 triangle, 5 L1, 6 R1, 7 L2, 8 R2, 9 Share,
            // 10 Options, 11 L3, 12 R3, 13 PS, 14 touchpad. Same as the Driver Station.
            layout = playStationName(f[3]);
            axes.put("left_trigger", trigger(v));
            axes.put("right_trigger", trigger(u));
            bit(buttons, b, 0, "x");
            bit(buttons, b, 1, "a");
            bit(buttons, b, 2, "b");
            bit(buttons, b, 3, "y");
            bit(buttons, b, 4, "left_bumper");
            bit(buttons, b, 5, "right_bumper");
            bit(buttons, b, 8, "back");
            bit(buttons, b, 9, "start");
            bit(buttons, b, 10, "left_stick_button");
            bit(buttons, b, 11, "right_stick_button");
            bit(buttons, b, 12, "guide");
            bit(buttons, b, 13, "touchpad");
        }

        // D-pad: pov in hundredths of a degree, 0 = up, 9000 = right; diagonals count for both.
        if (pov >= 0 && pov < 36000) {
            if (pov >= 31500 || pov <= 4500) buttons.add("dpad_up");
            if (pov >= 4500 && pov <= 13500) buttons.add("dpad_right");
            if (pov >= 13500 && pov <= 22500) buttons.add("dpad_down");
            if (pov >= 22500 && pov <= 31500) buttons.add("dpad_left");
        }
        boolean genericName = name.isEmpty() || lower.contains("pc-joystick");
        return new Pad("J" + id, genericName ? layout + " (joystick " + id + ")" : layout + ": " + name,
                GamepadState.of(axes, buttons));
    }

    /** Sony controllers by their product id; winmm almost always calls them "Microsoft PC-joystick driver". */
    private static String playStationName(String pid) {
        switch (pid.toUpperCase(Locale.ROOT)) {
            case "0CE6": return "PlayStation DualSense (PS5)";
            case "0DF2": return "PlayStation DualSense Edge (PS5)";
            case "05C4":
            case "09CC": return "PlayStation DualShock 4 (PS4)";
            case "0BA0": return "PlayStation DualShock 4 (wireless adapter)";
            default: return "PlayStation";
        }
    }

    /**
     * A winmm trigger (0..1 fraction) as an FTC trigger (0..1). Exactly 0.5000 is the value Windows gives every
     * axis before the controller sends its first reading (a DualSense does this until you touch something):
     * that means "released", not "halfway". A real trigger never reads 0.5000 (its 256 steps land on 0.4980
     * and 0.5020), so this doesn't hide a pressed trigger.
     */
    private static float trigger(double fraction) {
        if (fraction < 0 || Math.abs(fraction - 0.5) < 0.0001) {
            return 0f;
        }
        return (float) Math.min(1, fraction);
    }

    private static void sticks(Map<String, Float> axes, float lx, float ly, float rx, float ry) {
        axes.put("left_stick_x", stick(lx));
        axes.put("left_stick_y", stick(ly));
        axes.put("right_stick_x", stick(rx));
        axes.put("right_stick_y", stick(ry));
    }

    /** A winmm axis (0..1 fraction, -1 if it doesn't exist) as an FTC stick (-1..1, centered at 0). */
    private static float centered(double fraction) {
        return fraction < 0 ? 0f : (float) (fraction * 2 - 1);
    }

    private static float stick(float value) {
        float clamped = Math.max(-1f, Math.min(1f, value));
        return Math.abs(clamped) < STICK_DEADZONE ? 0f : clamped;
    }

    private static void button(Set<String> buttons, int bits, int mask, String name) {
        if ((bits & mask) != 0) {
            buttons.add(name);
        }
    }

    private static void bit(Set<String> buttons, long bits, int index, String name) {
        if ((bits & (1L << index)) != 0) {
            buttons.add(name);
        }
    }

    /** {@return a short description of what a gamepad is doing, for checkControllersLive} */
    static String describe(GamepadState state) {
        StringBuilder text = new StringBuilder();
        for (Map.Entry<String, Float> axis : state.nonZeroAxes().entrySet()) {
            text.append(axis.getKey()).append('=').append(String.format(Locale.ROOT, "%.2f", axis.getValue())).append(' ');
        }
        List<String> down = new ArrayList<>(state.buttonsDown());
        Collections.sort(down);
        for (String button : down) {
            text.append('[').append(button).append("] ");
        }
        return text.length() == 0 ? "(at rest)" : text.toString().trim();
    }
}
