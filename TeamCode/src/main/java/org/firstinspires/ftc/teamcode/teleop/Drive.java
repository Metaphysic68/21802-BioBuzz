package org.firstinspires.ftc.teamcode.teleop;

import com.acmerobotics.dashboard.FtcDashboard;
import com.acmerobotics.dashboard.telemetry.MultipleTelemetry;


import com.pedropathing.drivetrain.DrivePowers;
import com.pedropathing.follower.ManualDrive;
import com.pedropathing.math.Pose;
import com.qualcomm.robotcore.eventloop.opmode.TeleOp;
import com.seattlesolvers.solverslib.command.CommandOpMode;
import com.seattlesolvers.solverslib.command.CommandScheduler;
import com.seattlesolvers.solverslib.gamepad.GamepadEx;

import org.firstinspires.ftc.robotcore.external.Telemetry;
import org.firstinspires.ftc.teamcode.Robot;
import org.firstinspires.ftc.teamcode.utils.PoseStorage;

@TeleOp(name = "Drive", group = "TeleOp")
public class Drive extends CommandOpMode {

    private Robot bot;
    private boolean hasStarted = false;

    @Override
    public void initialize() {
        CommandScheduler.getInstance().reset();


        Telemetry telem = telemetry;
        try {
            FtcDashboard dashboard = FtcDashboard.getInstance();
            if (dashboard != null) {
                telem = new MultipleTelemetry(telemetry, dashboard.getTelemetry());
            }
        } catch (LinkageError notOnTheRobot) {
            // keep plain telemetry
        }
        GamepadEx driver = new GamepadEx(gamepad1);
        GamepadEx operator = new GamepadEx(gamepad2);

        bot = new Robot(hardwareMap, telem, driver, operator);

        Pose startPose;
        if (PoseStorage.hasPose()) {
            startPose = PoseStorage.currentPose;
            telem.addData("Start pose", "FROM AUTO %s", startPose);
        } else {
            startPose = new Pose(52.6736,7.0458, Math.toRadians(90));
            telem.addData("Start pose", "DEFAULT %s", startPose);
        }
        bot.follower.setPose(startPose);
        telem.update();
    }

    @Override
    public void run() {
        if (!hasStarted) {
            hasStarted = true;
        }

        bot.run();

        PoseStorage.save(bot.follower.pose());

        double fwd;
        double lat;
        double rot;


        fwd = -gamepad1.left_stick_y;
        lat = -gamepad1.left_stick_x;
        rot = -gamepad1.right_stick_x;


        if (!Robot.isAutoAligned){
            DrivePowers powers = ManualDrive.fieldCentric(
                    fwd,
                    lat,
                    rot,
                    bot.follower.pose().heading()
            );
            bot.follower.manual(powers);
        }


    }
}