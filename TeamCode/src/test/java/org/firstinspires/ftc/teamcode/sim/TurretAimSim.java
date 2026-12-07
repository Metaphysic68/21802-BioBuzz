package org.firstinspires.ftc.teamcode.sim;

import org.firstinspires.ftc.teamcode.subsystems.Turret;
import org.firstinspires.ftc.teamcode.utils.RobotConstants;
import org.horizon36596.simloop.config.PositionalServoSimConfig;
import org.horizon36596.simloop.fakehardware.FakeServo;
import org.horizon36596.simloop.plant.PositionalServoPlant;
import org.psilynx.psikit.core.Logger;

/**
 * The simulated turret, drawn as a cone pointing wherever the turret points. It follows what your code sends
 * to the "turret" servo, with the lag of a real servo.
 *
 * <p>Logs:
 * <ul>
 *   <li>{@code Sim/Turret/Cone} (Pose3d): in the 3D Field, set it as a <b>Cone</b> with position <b>Back</b>.</li>
 *   <li>{@code Sim/Hive/Target} (Pose2d): the hive your code aims at. Drag it on top of the robot so it becomes
 *       a <b>Vision Target</b> (a line from the robot to the hive).</li>
 *   <li>{@code Sim/Turret/AimErrorDeg}: how many degrees the cone is off from the hive.</li>
 * </ul>
 */
public final class TurretAimSim {

    /** MEASURE: degrees per second. Film the turret going from servo 0.5 to 1 (160°) in slow motion and divide. */
    static final double TURRET_MAX_DEG_PER_S = 300.0;
    /** MEASURE: seconds to cover ~63% of the remaining distance. 0.05 s is typical with a light load. */
    static final double TURRET_TIME_CONSTANT_S = 0.05;
    /**
     * Where the turret really turns: the center of its bearing ("Balero" in the 21802 CAD), 0.62 in ahead of the
     * model's origin and centered left-right. Turret.getTurretPose aims as if it were 5 in ahead.
     */
    static final double TURRET_FORWARD_IN = 0.62;
    /** Your code sends the turret up to ±135° (Turret.setAngle). */
    static final double TURRET_CODE_LIMIT_DEG = 135.0;
    /** Halfway up the shooter in the CAD (9.5 to 14.8 in), inches. It only changes where the cone is drawn. */
    private static final double TURRET_HEIGHT_IN = 12.0;

    private final PositionalServoPlant turret;
    private double aimErrorDeg;
    private double neededDeg;

    TurretAimSim(FakeServo turretServo) {
        // Same as Turret.setAngle: pos = 0.5 + (degrees + centerOffset) / servoRange.
        double range = Turret.TurretConstants.servoRange;
        double offset = Turret.TurretConstants.centerOffsetDegrees;
        double atZero = Math.toRadians(-range / 2.0 - offset);
        double atOne = Math.toRadians(range / 2.0 - offset);
        turret = new PositionalServoPlant(turretServo, new PositionalServoSimConfig() {
            @Override public double timeConstant() { return TURRET_TIME_CONSTANT_S; }
            @Override public double maxSpeed() { return Math.toRadians(TURRET_MAX_DEG_PER_S); }
            @Override public double minPosition() { return Math.min(atZero, atOne); }
            @Override public double maxPosition() { return Math.max(atZero, atOne); }
            @Override public double positionAtCommandZero() { return atZero; }
            @Override public double positionAtCommandOne() { return atOne; }
        });
        // At power-on, straight ahead (servo 0.5, as Turret leaves it on init).
        turret.setPosition(Math.toRadians(-offset));
    }

    /**
     * Moves the turret one tick and logs the cone. Goes after the OpMode ran this tick.
     * {@code trueX/trueY/trueHeading} is where the robot really is (Pedro inches, radians);
     * {@code pedroY} is the Y Pedro thinks: your code picks the hive with it, and this picks it the same way.
     */
    void update(double deltaTime, double trueX, double trueY, double trueHeading, double pedroY) {
        turret.update(deltaTime);

        // The same hive Turret.setTargetAngle picks.
        boolean leftHive = pedroY > 72;
        double hiveX = leftHive ? RobotConstants.RED_GOAL_LEFT.x() : RobotConstants.RED_GOAL_RIGHT.x();
        double hiveY = leftHive ? RobotConstants.RED_GOAL_LEFT.y() : RobotConstants.RED_GOAL_RIGHT.y();

        double pivotX = trueX + TURRET_FORWARD_IN * Math.cos(trueHeading);
        double pivotY = trueY + TURRET_FORWARD_IN * Math.sin(trueHeading);
        double coneHeading = trueHeading + turret.getPosition();
        double towardHive = Math.atan2(hiveY - pivotY, hiveX - pivotX);
        aimErrorDeg = Math.toDegrees(wrap(coneHeading - towardHive));
        neededDeg = Math.toDegrees(wrap(towardHive - trueHeading));

        Logger.recordOutput("Sim/Turret/Cone",
                BioBuzzSim.toAdvantageScope3d(pivotX, pivotY, TURRET_HEIGHT_IN, coneHeading));
        Logger.recordOutput("Sim/Hive/Target", BioBuzzSim.toAdvantageScope(hiveX, hiveY, 0.0));
        Logger.recordOutput("Sim/Turret/AimErrorDeg", aimErrorDeg);
    }

    /** {@return where the turret is, degrees from the robot's front (positive to the left)} */
    double turretDegrees() { return Math.toDegrees(turret.getPosition()); }

    /** {@return the angle your code asks the turret for, degrees} */
    double turretCommandedDegrees() { return Math.toDegrees(turret.getCommandedPosition()); }

    /** {@return the angle needed to aim at the hive, degrees from the robot's front} */
    double neededDegrees() { return neededDeg; }

    /** {@return how many degrees the cone is off from the hive (positive = to the left of the hive)} */
    double aimErrorDegrees() { return aimErrorDeg; }

    /** An angle wrapped to [-π, π]. */
    private static double wrap(double radians) {
        return Math.IEEEremainder(radians, 2.0 * Math.PI);
    }
}
