package org.firstinspires.ftc.teamcode.sim;

import com.qualcomm.hardware.gobilda.GoBildaPinpointDriver;

import org.firstinspires.ftc.robotcore.external.navigation.AngleUnit;
import org.firstinspires.ftc.robotcore.external.navigation.DistanceUnit;
import org.firstinspires.ftc.teamcode.pedroPathing.Constants;
import org.horizon36596.simloop.config.DrivetrainSimConfig;
import org.horizon36596.simloop.config.SimRobotConfig;
import org.horizon36596.simloop.fakehardware.FakeDigitalChannel;
import org.horizon36596.simloop.fakehardware.FakeGoBildaPinpoint;
import org.horizon36596.simloop.fakehardware.FakeHardwareMap;
import org.horizon36596.simloop.fakehardware.FakeMotor;
import org.horizon36596.simloop.fakehardware.FakeServo;
import org.horizon36596.simloop.fakehardware.FakeVoltageSensor;
import org.horizon36596.simloop.plant.MecanumDrivePlant;
import org.psilynx.psikit.core.Logger;
import org.psilynx.psikit.core.wpi.math.Pose2d;
import org.psilynx.psikit.core.wpi.math.Pose3d;
import org.psilynx.psikit.core.wpi.math.Rotation2d;
import org.psilynx.psikit.core.wpi.math.Rotation3d;

/**
 * The simulated BioBuzz robot: fake hardware with the same names the robot code uses, and the chassis
 * physics behind the four drive motors and the Pinpoint.
 *
 * <p>It simulates two things: the chassis (Pedro + Pinpoint) and the turret, drawn as a cone pointing at the
 * hive (see {@link TurretAimSim}). The rest of the hardware Robot asks for (intake, stopper, flower, LEDs,
 * shooter, hood) only exists so your code starts: no shots or pollen are simulated.
 *
 * <h2>Coordinate frames</h2>
 * Pedro uses a field from 0 to 144 inches. The SimLoop plant puts the origin at the center of the field
 * (-72 to 72), with the same axes and the same turning direction. So the conversion is just subtracting 72.
 * The Pinpoint doesn't need that conversion: it only counts how far the chassis moved and adds it to the pose
 * Pedro wrote to it with {@code setPose}.
 *
 * <h2>Where the numbers come from</h2>
 * <ul>
 *   <li><b>Your Pedro tuning</b> ({@link Constants#foresightConfig}): max velocities, natural deceleration
 *       and the braking limit. These are real measurements of your robot.</li>
 *   <li><b>The Pinpoint</b> ({@link Constants#localizerConfig}): pod offsets and directions.</li>
 *   <li><b>ESTIMATES, they need measuring</b>: track width, wheel base, and how fast the motors respond.
 *       They're marked "MEASURE".</li>
 * </ul>
 */
public final class BioBuzzSim {

    static {
        // FTC Dashboard can't load on the laptop (it needs a native library from the Control Hub). Trying to
        // load it starts a "dash telemetry" thread and then fails. If that happens inside your OpMode, SimLoop
        // warns that the OpMode started a thread it doesn't control. So it's done here once, outside the
        // OpMode, and afterwards Robot and Drive just see that it doesn't load and carry on without it.
        try {
            Class.forName("com.acmerobotics.dashboard.FtcDashboard");
        } catch (Throwable expectedOnTheLaptop) {
            // expected
        }
    }

    /** Inches to millimeters. The fake Pinpoint works in millimeters. */
    private static final double MM_PER_INCH = 25.4;

    /**
     * Half of the field AdvantageScope's view uses, inches (Robot.logPoseToAdvantageScope uses
     * FIELD_SIZE = 141.5).
     */
    static final double ADVANTAGE_SCOPE_FIELD_HALF_IN = 141.5 / 2.0;

    /** Pedro uses 0..144; the plant uses -72..72. */
    public static final double PEDRO_TO_PLANT_OFFSET = 72.0;

    /**
     * The starting pose TwoTipAuto and Drive use (when it doesn't come from an auto), in Pedro inches.
     * The simulated chassis has to start here. If you change it in TwoTipAuto or Drive, change it here too:
     * the TwoTip test catches it because Pedro and the true position would no longer match.
     */
    public static final double START_X = 52.67364199577121;
    public static final double START_Y = 7.045788406232082;
    public static final double START_HEADING = Math.toRadians(90);

    /** The packages whose clock is switched to the simulation clock: your code, SolversLib and Pedro. */
    public static final String[] SIM_CLOCK_PACKAGES = {
            "org.firstinspires.ftc.teamcode.",
            "com.seattlesolvers.solverslib.",
            org.horizon36596.simloop.simclock.SimClockLoader.PEDRO_PATHING,
    };

    // ---------------------------------------------------------------------------------------------
    // Numbers from your Pedro tuning (Constants.foresightConfig)
    // ---------------------------------------------------------------------------------------------

    /** maxAchievableForwardVelocity, inches/second. */
    private static final double MAX_FORWARD_IN_PER_S = 87.66309115800163;
    /** maxAchievableStrafeVelocity, inches/second. */
    private static final double MAX_STRAFE_IN_PER_S = 68.98486282927365;
    /** naturalForwardDeceleration, inches/second². */
    private static final double COAST_FORWARD_IN_PER_S2 = 28.866821210049707;
    /** naturalStrafeDeceleration, inches/second². */
    private static final double COAST_STRAFE_IN_PER_S2 = 56.68011656145014;
    /**
     * Traction limit = 1 / (2 × quadratic braking term), as SimLoop says.
     * quadraticBrakeCoefficients = diag(0.0012831817287886987, 0.0014062526925230421).
     */
    private static final double TRACTION_FORWARD_IN_PER_S2 = 1.0 / (2.0 * 0.0012831817287886987);
    private static final double TRACTION_STRAFE_IN_PER_S2 = 1.0 / (2.0 * 0.0014062526925230421);

    // ---------------------------------------------------------------------------------------------
    // Estimates (MEASURE)
    // ---------------------------------------------------------------------------------------------

    /**
     * Motor encoder ticks per inch the wheel travels. ESTIMATED for a 435 rpm goBILDA (384.5 ticks/rev)
     * with 104 mm mecanum wheels. With the Pinpoint, Pedro doesn't read these encoders, so this number
     * doesn't change the result; it only puts the max velocity below in ticks.
     */
    private static final double DRIVE_TICKS_PER_INCH = 384.5 / (Math.PI * 104.0 / MM_PER_INCH);
    private static final double DRIVE_TICKS_PER_REV = 384.5;

    /** MEASURE: left-right distance between wheel centers, inches. */
    private static final double TRACK_WIDTH_IN = 13.0;
    /** MEASURE: front-back distance between wheel centers, inches. */
    private static final double WHEEL_BASE_IN = 12.0;
    /** Radius of a 104 mm mecanum wheel, inches. */
    private static final double WHEEL_RADIUS_IN = 104.0 / 2.0 / MM_PER_INCH;
    /**
     * MEASURE: how fast the motor velocity follows the power, in 1/s (5 = a 0.2 s time constant). SimLoop
     * says values between 1 and 6 are reasonable. If the simulated robot overshoots corners or falls short
     * differently from the real robot, suspect this number first.
     */
    private static final double DRIVE_RESPONSE_RATE = 5.0;

    private static final double MAX_FORWARD_TICKS_PER_S = MAX_FORWARD_IN_PER_S * DRIVE_TICKS_PER_INCH;
    private static final double MAX_STRAFE_TICKS_PER_S = MAX_STRAFE_IN_PER_S * DRIVE_TICKS_PER_INCH;

    /**
     * Intake and shooter: they only have to exist so your code starts. No shots or pollen are simulated,
     * so these numbers don't change anything you see.
     */
    private static final double OTHER_MOTOR_MAX_TICKS_PER_S = 2800.0;
    private static final double OTHER_MOTOR_RESPONSE_RATE = 5.0;
    private static final double BATTERY_VOLTS = 12.5;

    /** The hardware names, same as Constants.drivetrainConfig. */
    public static final String[] DRIVE_MOTOR_NAMES = {"FL", "FR", "BL", "BR"};

    public static final DrivetrainSimConfig DRIVETRAIN = new DrivetrainSimConfig() {
        @Override public double trackWidth() { return TRACK_WIDTH_IN; }
        @Override public double wheelBase() { return WHEEL_BASE_IN; }
        @Override public double wheelRadius() { return WHEEL_RADIUS_IN; }
        @Override public double ticksPerInch() { return DRIVE_TICKS_PER_INCH; }
        @Override public double maxVelocityTicksPerSecond() { return MAX_FORWARD_TICKS_PER_S; }
        @Override public double maxLateralVelocityTicksPerSecond() { return MAX_STRAFE_TICKS_PER_S; }
        @Override public double maxAccel() { return DRIVE_RESPONSE_RATE; }
        @Override public double naturalForwardDecelerationInchesPerSecondSquared() { return COAST_FORWARD_IN_PER_S2; }
        @Override public double naturalLateralDecelerationInchesPerSecondSquared() { return COAST_STRAFE_IN_PER_S2; }
        @Override public double maxForwardAccelerationInchesPerSecondSquared() { return TRACTION_FORWARD_IN_PER_S2; }
        @Override public double maxLateralAccelerationInchesPerSecondSquared() { return TRACTION_STRAFE_IN_PER_S2; }
        /**
         * How the motors are physically mounted [FL, FR, BL, BR]. Your code sets FR and BR to REVERSE, so
         * they're physically mounted backwards: -1. If this doesn't match, the simulated robot spins instead
         * of driving forward, just like the real one.
         */
        @Override public double[] wheelMountingSigns() { return new double[] {1.0, -1.0, 1.0, -1.0}; }
        @Override public double fieldHalfWidth() { return 72.0; }
        @Override public double fieldHalfHeight() { return 72.0; }
    };

    public static final SimRobotConfig ROBOT_CONFIG = new SimRobotConfig() {
        @Override public String[] driveMotorNames() { return DRIVE_MOTOR_NAMES; }
        @Override public String odometryName() { return "pinpoint"; }
        @Override public DrivetrainSimConfig drivetrain() { return DRIVETRAIN; }
    };

    public final FakeHardwareMap hardwareMap = new FakeHardwareMap();
    public final FakeMotor[] driveMotors = new FakeMotor[4];
    public final FakeGoBildaPinpoint pinpoint = new FakeGoBildaPinpoint();
    public final MecanumDrivePlant drivePlant;

    /** The turret ("turret2" gets the same commands, so the cone follows "turret"). */
    public final FakeServo turret = new FakeServo();
    public final FakeServo turret2 = new FakeServo();
    /** The cone that points at the hive. */
    public final TurretAimSim turretAim;

    // Everything else Robot asks for. It exists so your code starts, but it isn't simulated: no shots or pollen.
    public final FakeMotor intake1 = new FakeMotor(OTHER_MOTOR_MAX_TICKS_PER_S, OTHER_MOTOR_RESPONSE_RATE);
    public final FakeMotor intake2 = new FakeMotor(OTHER_MOTOR_MAX_TICKS_PER_S, OTHER_MOTOR_RESPONSE_RATE);
    public final FakeDigitalChannel laser = new FakeDigitalChannel();
    public final FakeServo stopper = new FakeServo();
    public final FakeServo flowerL = new FakeServo();
    public final FakeServo flowerR = new FakeServo();
    public final FakeServo led1 = new FakeServo();
    public final FakeServo led2 = new FakeServo();
    public final FakeMotor shooter = new FakeMotor(OTHER_MOTOR_MAX_TICKS_PER_S, OTHER_MOTOR_RESPONSE_RATE);
    public final FakeMotor shooter2 = new FakeMotor(OTHER_MOTOR_MAX_TICKS_PER_S, OTHER_MOTOR_RESPONSE_RATE);
    public final FakeServo hood = new FakeServo();
    public final FakeVoltageSensor battery = new FakeVoltageSensor(BATTERY_VOLTS);

    public BioBuzzSim() {
        for (int i = 0; i < driveMotors.length; i++) {
            driveMotors[i] = new FakeMotor(MAX_FORWARD_TICKS_PER_S, DRIVE_RESPONSE_RATE, DRIVE_TICKS_PER_REV);
            hardwareMap.register(DRIVE_MOTOR_NAMES[i], driveMotors[i]);
        }

        // Where the pods really are. Copied from Constants.localizerConfig so the simulated Pinpoint reads
        // correctly. If you change the offsets in Constants, change them here too; if they don't match, the
        // pose drifts when turning, just like on the real robot.
        pinpoint.setPhysicalPodMount(
                1.575 * MM_PER_INCH,
                -6.2174 * MM_PER_INCH,
                GoBildaPinpointDriver.EncoderDirection.FORWARD,
                GoBildaPinpointDriver.EncoderDirection.FORWARD,
                FakeGoBildaPinpoint.DEFAULT_TICKS_PER_MM);
        hardwareMap.register("pinpoint", pinpoint);

        hardwareMap.register("intake1", intake1);
        hardwareMap.register("intake2", intake2);
        hardwareMap.register("laser", laser);
        hardwareMap.register("stopper", stopper);
        hardwareMap.register("flowerL", flowerL);
        hardwareMap.register("flowerR", flowerR);
        hardwareMap.register("led1", led1);
        hardwareMap.register("led2", led2);
        hardwareMap.register("shooter", shooter);
        hardwareMap.register("shooter2", shooter2);
        hardwareMap.register("hood", hood);
        hardwareMap.register("turret", turret);
        hardwareMap.register("turret2", turret2);
        hardwareMap.register("battery", battery);

        drivePlant = new MecanumDrivePlant(driveMotors, DRIVETRAIN);
        turretAim = new TurretAimSim(turret);
    }

    /**
     * Puts the simulated chassis at a Pedro pose (inches 0..144, heading in radians), before starting. It
     * has to be the same starting pose the OpMode gives Pedro.
     */
    public void placeAtPedroPose(double x, double y, double heading) {
        drivePlant.setPose(x - PEDRO_TO_PLANT_OFFSET, y - PEDRO_TO_PLANT_OFFSET, heading);
        pinpoint.attachChassisAt(drivePlant.getX() * MM_PER_INCH, drivePlant.getY() * MM_PER_INCH,
                drivePlant.getHeading());
    }

    /**
     * Moves the world one tick: the chassis moves according to what the motors are doing, and the Pinpoint
     * counts that movement. OpModeRunner calls this after the OpMode code and the hardware update.
     */
    public void advancePhysics(double deltaTime) {
        // How far off the Pinpoint (what Pedro reads) is from the true position, before moving the chassis
        // this tick. If this grows, the simulated Pinpoint and the configuration don't match.
        double errX = pinpoint.getPosX(DistanceUnit.INCH) - truePedroX();
        double errY = pinpoint.getPosY(DistanceUnit.INCH) - truePedroY();
        Logger.recordOutput("Sim/LocalizationErrorIn", Math.hypot(errX, errY));

        drivePlant.update(deltaTime);
        pinpoint.moveChassisTo(drivePlant.getX() * MM_PER_INCH, drivePlant.getY() * MM_PER_INCH,
                drivePlant.getHeading());

        Logger.recordOutput("Sim/TruePose", toAdvantageScope(truePedroX(), truePedroY(), drivePlant.getHeading()));
        Logger.recordOutput("Sim/TruePedroX", truePedroX());
        Logger.recordOutput("Sim/TruePedroY", truePedroY());
        Logger.recordOutput("Sim/TrueHeadingDeg", Math.toDegrees(drivePlant.getHeading()));
        // What Pedro thinks (what the Pinpoint reads), to show next to TruePose on the field.
        Logger.recordOutput("Sim/PedroPose",
                toAdvantageScope(pinpointX(), pinpointY(), pinpoint.getHeading(AngleUnit.RADIANS)));

        // After the chassis: the cone starts from where the robot ended up this tick.
        turretAim.update(deltaTime, truePedroX(), truePedroY(), drivePlant.getHeading(), pinpointY());
    }

    /** Puts the chassis at the starting pose of TwoTipAuto and Drive. */
    public void placeAtStart() {
        placeAtPedroPose(START_X, START_Y, START_HEADING);
    }

    /** What Pedro thinks (what the Pinpoint reads), Pedro inches. */
    public double pinpointX() { return pinpoint.getPosX(DistanceUnit.INCH); }

    /** What Pedro thinks (what the Pinpoint reads), Pedro inches. */
    public double pinpointY() { return pinpoint.getPosY(DistanceUnit.INCH); }

    /** Where the robot really is, in Pedro inches. */
    public double truePedroX() { return drivePlant.getX() + PEDRO_TO_PLANT_OFFSET; }

    /** Where the robot really is, in Pedro inches. */
    public double truePedroY() { return drivePlant.getY() + PEDRO_TO_PLANT_OFFSET; }

    /**
     * Converts a Pedro pose (inches) to a Pose2d in meters for AdvantageScope's field view. Uses the same
     * rotation as {@code Robot.logPoseToAdvantageScope}.
     */
    public static Pose2d toAdvantageScope(double pedroX, double pedroY, double heading) {
        double px = pedroX - ADVANTAGE_SCOPE_FIELD_HALF_IN;
        double py = pedroY - ADVANTAGE_SCOPE_FIELD_HALF_IN;
        return new Pose2d(py * 0.0254, -px * 0.0254, new Rotation2d(heading - Math.PI / 2));
    }

    /** Like {@link #toAdvantageScope}, {@code heightIn} inches above the floor, for the 3D Field. */
    public static Pose3d toAdvantageScope3d(double pedroX, double pedroY, double heightIn, double heading) {
        double px = pedroX - ADVANTAGE_SCOPE_FIELD_HALF_IN;
        double py = pedroY - ADVANTAGE_SCOPE_FIELD_HALF_IN;
        return new Pose3d(py * 0.0254, -px * 0.0254, heightIn * 0.0254,
                new Rotation3d(0.0, 0.0, heading - Math.PI / 2));
    }
}
