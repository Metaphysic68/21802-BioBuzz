package org.firstinspires.ftc.teamcode.vision;

import com.acmerobotics.dashboard.config.Config;
import com.pedropathing.math.Pose;
import com.qualcomm.hardware.limelightvision.LLResult;
import com.qualcomm.hardware.limelightvision.LLResultTypes;
import com.qualcomm.hardware.limelightvision.Limelight3A;
import com.qualcomm.robotcore.hardware.HardwareMap;

import org.firstinspires.ftc.teamcode.utils.PoseStorage;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

public class Limelight {
    private final Limelight3A limelight;


    public Limelight(HardwareMap hMap) {
        limelight = hMap.get(Limelight3A.class, "limelight");

        pipeline(0);
        initializeCamera();
    }

    public void initializeCamera() {
        limelight.setPollRateHz(100);
        limelight.start();
    }

    public void pipeline(int switchPipeline){
        limelight.pipelineSwitch(switchPipeline);
    }

    private boolean isRedHiveTag(int id, Pose robotPose) {
        if (robotPose.y() > 72) {
            return id >= 30 && id <= 33;
        } else {
            return id >= 34 && id <= 37;
        }
    }

    private boolean isBlueHiveTag(int id, Pose robotPose) {
        if (robotPose.y() > 72) {
            return id >= 42 && id <= 45;
        } else {
            return id >= 38 && id <= 41;
        }
    }
    private boolean isTargetHiveTag(int id, Pose robotPose) {
        return PoseStorage.isRedAlliance
                ? isRedHiveTag(id, robotPose)
                : isBlueHiveTag(id, robotPose);
    }



    public int getTargetHiveTags(Pose robotPose) {
        LLResult result = limelight.getLatestResult();
        if (result == null || !result.isValid()) {
            return 0;
        }
        List<LLResultTypes.FiducialResult> tags = result.getFiducialResults();
        if (tags == null) {
            return 0;
        }
        int count = 0;
        for (LLResultTypes.FiducialResult tag : tags) {
            if (isTargetHiveTag(tag.getFiducialId(), robotPose)) {
                count++;
            }
        }
        return count;
    }

    public BooleanSupplier tilted(Supplier<Pose> robotPose) {
        return () -> getTargetHiveTags(robotPose.get()) == 0;
    }
}
