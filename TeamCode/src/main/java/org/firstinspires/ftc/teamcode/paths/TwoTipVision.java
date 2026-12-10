package org.firstinspires.ftc.teamcode.paths;


import com.pedropathing.api.Paths;
import com.pedropathing.api.PoseFactory;
import com.pedropathing.follower.Follower;

import com.pedropathing.math.Pose;
import com.pedropathing.paths.Path;
import com.seattlesolvers.solverslib.command.ConditionalCommand;
import com.seattlesolvers.solverslib.command.InstantCommand;
import com.seattlesolvers.solverslib.command.SequentialCommandGroup;
import com.seattlesolvers.solverslib.command.WaitCommand;
import com.seattlesolvers.solverslib.pedroCommand.FollowPathCommand;

import org.firstinspires.ftc.teamcode.commands.ShootCommand;
import org.firstinspires.ftc.teamcode.subsystems.Flower;
import org.firstinspires.ftc.teamcode.subsystems.Intake;
import org.firstinspires.ftc.teamcode.subsystems.Stopper;
import org.firstinspires.ftc.teamcode.utils.PoseStorage;
import org.firstinspires.ftc.teamcode.vision.Limelight;


public class TwoTipVision extends SequentialCommandGroup {
    private final PoseFactory poseFactory = PoseFactory.degrees();

    private final Pose start = poseFactory.of(55.4971, 8.8587, 90);
    private final Pose shoot1 = poseFactory.of(58.4301, 16.4521, 90);
    private final Pose intakeSide1Start = poseFactory.of(58.4301, 16.4521, 90);
    private final Pose intakeSide1 = poseFactory.of(9.6945, 21.6902, 270);
    private final Pose intakeSide2Start = poseFactory.of(9.6945, 21.6902, 270);
    private final Pose intakeSide2 = poseFactory.of(9.69, 7.8826, 270);
    private final Pose check1Start = poseFactory.of(9.69, 7.8826, 270);
    private final Pose check1 = poseFactory.of(34.4886, 23.1297, 90);
    private final Pose check1Control1 = poseFactory.of(21.94, 43.9848, 0);
    private final Pose shoot2Start = poseFactory.of(34.4886, 23.1297, 90);
    private final Pose shoot2 = poseFactory.of(46.6, 118.4512, 90);
    private final Pose shoot2Control1 = poseFactory.of(28.2752, 141.5, 0);
    private final Pose intakeFlower1Start = poseFactory.of(46.6, 118.4512, 90);
    private final Pose intakeFlower1 = poseFactory.of(46.6, 130.6383, 90);
    private final Pose shoot3Start = poseFactory.of(46.6, 130.6383, 90);
    private final Pose shoot3 = poseFactory.of(46.6, 118.45, 90);
    private final Pose intakeflower21Start = poseFactory.of(46.6, 118.45, -180);
    private final Pose intakeflower21 = poseFactory.of(27.72, 46, -180);
    private final Pose intakeflower21Control1 = poseFactory.of(30.8371, 138.3944, 0);
    private final Pose intakeflower22 = poseFactory.of(14, 46, -180);
    private final Pose shoot4Start = poseFactory.of(14, 46, -180);
    private final Pose shoot4 = poseFactory.of(58.5, 15.8837, 90);

    private final Pose shoot4ReassuranceStart = poseFactory.of(58.5, 15.8837, 90);
    private final Pose shoot4Reassurance = poseFactory.of(58.243, 126.199, 90);
    private final Pose parkStart = poseFactory.of(58.5, 15.8837, 90);
    private final Pose park = poseFactory.of(15.3523, 91.3381, 90);
    private final Pose parkControl1 = poseFactory.of(20.3093, 8.7857, 0);

    public Path shoot1() {
        return Paths.line(start, shoot1).linear(start, shoot1);
    }

    public Path intakeSide1() {
        return Paths.line(intakeSide1Start, intakeSide1).linear(intakeSide1Start, intakeSide1);
    }

    public Path intakeSide2() {
        return Paths.line(intakeSide2Start, intakeSide2).linear(intakeSide2Start, intakeSide2);
    }

    public Path check1() {
        return Paths.curve(check1Start, check1Control1, check1).linear(check1Start, check1);
    }

    public Path shoot2() {
        return Paths.curve(shoot2Start, shoot2Control1, shoot2).linear(shoot2Start, shoot2);
    }

    public Path intakeFlower1() {
        return Paths.line(intakeFlower1Start, intakeFlower1).linear(intakeFlower1Start, intakeFlower1);
    }

    public Path shoot3() {
        return Paths.line(shoot3Start, shoot3).linear(shoot3Start, shoot3);
    }

    public Path intakeflower21() {
        return Paths.curve(intakeflower21Start, intakeflower21Control1, intakeflower21).linear(intakeflower21Start, intakeflower21);
    }

    public Path intakeflower22() {
        return Paths.line(intakeflower21, intakeflower22).constant(intakeflower22);
    }

    public Path shoot4() {
        return Paths.line(shoot4Start, shoot4).linear(shoot4Start, shoot4);
    }
    public Path shoot4Reassurance() {
        return Paths.line(shoot4ReassuranceStart, shoot4Reassurance).linear(shoot4ReassuranceStart, shoot4Reassurance);
    }


    public Path park() {
        return Paths.curve(parkStart, parkControl1, park).linear(parkStart, park);
    }
    public TwoTipVision(Follower f, Intake i, Stopper s, Flower fl, Limelight limelight) {
        addCommands(
                new FollowPathCommand(f,shoot1()),
                new WaitCommand(1500),
                new ShootCommand(s,i),
                new InstantCommand(()->i.setPower(1)),

                new InstantCommand(()->i.setPower(1)),
                new FollowPathCommand(f,intakeSide1()),
                new FollowPathCommand(f,intakeSide2()),
                new WaitCommand(500),
                new FollowPathCommand(f,check1()),
                new WaitCommand(200),


                new ConditionalCommand(
                        new SequentialCommandGroup(
                                new ShootCommand(s,i),
                                new FollowPathCommand(f,shoot2())
                                ),
                        new FollowPathCommand(f,shoot2()),
                        limelight.tilted(f::pose)
                        ),

                new ShootCommand(s,i),
                new InstantCommand(()->i.setPower(1)),
                new InstantCommand(()->fl.setPos(0.5)),

                new FollowPathCommand(f, intakeFlower1()),
                new WaitCommand(700),

                new FollowPathCommand(f,shoot3()),
                new InstantCommand(()->fl.setPos(0)),


                new ShootCommand(s,i),
                new InstantCommand(()->i.setPower(1)),

                new FollowPathCommand(f, intakeflower21()),
                new InstantCommand(()->fl.setPos(0.5)),
                new WaitCommand(150),
                new FollowPathCommand(f, intakeflower22()),
                new WaitCommand(500),


                new FollowPathCommand(f, shoot4()),
                new WaitCommand(200),


                new ConditionalCommand(
                        new SequentialCommandGroup(
                                new ShootCommand(s,i),
                                new FollowPathCommand(f,park())
                        ),
                        new SequentialCommandGroup(
                                new FollowPathCommand(f,shoot4Reassurance()),
                                new ShootCommand(s,i),
                                new FollowPathCommand(f,park())
                        ),
                        limelight.tilted(f::pose)
                ),





                new InstantCommand(()-> PoseStorage.currentPose = f.pose())



        );
    }

}