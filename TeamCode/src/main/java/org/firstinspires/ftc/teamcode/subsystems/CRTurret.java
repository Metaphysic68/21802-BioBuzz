package org.firstinspires.ftc.teamcode.subsystems;

import static com.seattlesolvers.solverslib.util.MathUtils.clamp;

import com.acmerobotics.dashboard.config.Config;
import com.pedropathing.math.Pose;
import com.pedropathing.math.Velocity;
import com.qualcomm.robotcore.hardware.CRServo;
import com.qualcomm.robotcore.hardware.DcMotorEx;
import com.qualcomm.robotcore.hardware.HardwareMap;
import com.seattlesolvers.solverslib.command.SubsystemBase;
import com.seattlesolvers.solverslib.controller.PIDFController;

import org.firstinspires.ftc.teamcode.utils.LookUpTable;
import org.firstinspires.ftc.teamcode.utils.RobotConstants;
import org.firstinspires.ftc.teamcode.utils.SOTM;

public class CRTurret extends SubsystemBase {

    private final CRServo turret;
    private final CRServo turret2;
    private final DcMotorEx encoder;
    private final PIDFController pidfController;
    private final LookUpTable storage;
    public double targetAngle;
    public int targetPositionTicks;
    public double TICKS_PER_DEGREE = (8192.0 * 3.0) / 360.00;

    @Config
    public static class TurretPIDF{
        public static double kp = 0.0075;
        public static double ki = 0;
        public static double kd = 0;
        public static double kf = 0;
    }

    public CRTurret(HardwareMap hardwareMap, LookUpTable storage) {
        turret = hardwareMap.get(CRServo.class, "turret");
        turret2 = hardwareMap.get(CRServo.class, "turret2");

        encoder = hardwareMap.get(DcMotorEx.class,"intake2");

        targetPositionTicks=0;


        pidfController = new PIDFController(TurretPIDF.kp,
                TurretPIDF.ki,
                TurretPIDF.kd,
                TurretPIDF.kf);


        this.storage = storage;
    }
    public void setTargetAngle(Pose robotPose, Velocity robotVelocity){
        if (robotPose.y() > 72){
            setAngle(RobotConstants.RED_GOAL_LEFT, robotPose, robotVelocity);
        } else {
            setAngle(RobotConstants.RED_GOAL_RIGHT, robotPose, robotVelocity);
        }
    }


    private void setAngle(Pose goal, Pose robotPose, Velocity robotVelocity){
        Pose virtualPose = SOTM.calculateVirtualRobot(robotPose, robotVelocity,storage.getTime(goal.distance(robotPose)));

        pidfController.setPIDF(TurretPIDF.kp,
                TurretPIDF.ki,
                TurretPIDF.kd,
                TurretPIDF.kf);

        Pose turretPose = getTurretPose(robotPose);


        double fieldRadians = Math.atan2(goal.y() - turretPose.y(), goal.x() - turretPose.x());
        double angleDegrees = Math.toDegrees(fieldRadians - robotPose.heading());

        while (angleDegrees > 180) angleDegrees -= 360;
        while (angleDegrees <= -180) angleDegrees += 360;

        double TURRET_MIN_ANGLE_DEGREES = -135.0;
        // Can turn 135 deg right
        double TURRET_MAX_ANGLE_DEGREES = 135.0;
        double MaxAngleDegrees = Math.max(TURRET_MIN_ANGLE_DEGREES,
                Math.min(TURRET_MAX_ANGLE_DEGREES, angleDegrees));

        targetAngle = MaxAngleDegrees;

        targetPositionTicks = (int) (MaxAngleDegrees * TICKS_PER_DEGREE);


        double pidOutput = clamp(pidfController.calculate(encoder.getCurrentPosition(), targetPositionTicks), -1, 1);
        turret.setPower(pidOutput);
        turret2.setPower(pidOutput);


    }

    private Pose getTurretPose(Pose robotPose) {
        double h = robotPose.heading();
        double cos = Math.cos(h);
        double sin = Math.sin(h);
        double x = robotPose.x() + 5 * cos;
        double y = robotPose.y() + 5 * sin;
        return new Pose(x, y, h);
    }


    public double getTargetAngle(){
        return targetAngle;
    }

    public double getPosition(){
        return encoder.getCurrentPosition();
    }


}
