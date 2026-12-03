package com.ehren.createcircuitboard.compat.simulated;

import com.ehren.createcircuitboard.circuit.CircuitNodeKind;
import com.ehren.createcircuitboard.compat.SimulatedCompat;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;

public final class SimulatedIntegration implements SimulatedCompat.Bridge {
    @Override
    public int readSensor(Level level, BlockPos boardPos, CircuitNodeKind kind, int port,
                          int config, int low, int high, int directionIndex) {
        SubLevel subLevel = Sable.HELPER.getContaining(level, boardPos);
        return switch (kind) {
            case SIMULATED_VELOCITY_SENSOR -> velocitySignal(subLevel, boardPos, port, config, directionIndex);
            case SIMULATED_ANGULAR_VELOCITY_SENSOR ->
                    angularVelocitySignal(subLevel, port, config, directionIndex);
            case SIMULATED_GIMBAL_SENSOR -> gimbalSignal(subLevel, port, config);
            case SIMULATED_ALTITUDE_SENSOR -> altitudeSignal(level, boardPos, low, high);
            default -> 0;
        };
    }

    @Override
    public Vec3 worldSoundPosition(Level level, BlockPos pos) {
        try {
            Vector3d world = Sable.HELPER.projectOutOfSubLevel(level,
                    new Vector3d(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5), new Vector3d());
            if (world == null) {
                return Vec3.atCenterOf(pos);
            }
            return new Vec3(world.x, world.y, world.z);
        } catch (RuntimeException exception) {
            return Vec3.atCenterOf(pos);
        }
    }

    private static int velocitySignal(SubLevel subLevel, BlockPos pos, int port, int maxSpeed, int directionIndex) {
        if (subLevel == null) {
            return 0;
        }
        // This is Simulated's exact velocity-sensor calculation. The board is
        // treated as a sensor at its center; pose displacement is global, while
        // the fixed sensor axis is rotated into global space by the current pose.
        Vector3d center = new Vector3d(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5);
        Vector3d globalVelocity = subLevel.logicalPose().transformPosition(center, new Vector3d())
                .sub(subLevel.lastPose().transformPosition(center, new Vector3d()))
                .mul(20.0);
        Vector3d sensorAxis = subLevel.logicalPose().transformNormal(
                directionVector(directionIndex), new Vector3d());
        double signedVelocity = globalVelocity.dot(sensorAxis);
        double value = switch (port) {
            case 0 -> Math.max(0, -signedVelocity);
            case 1 -> Math.max(0, signedVelocity);
            default -> Math.abs(signedVelocity);
        };
        return value <= .05 ? 0 : clamp((int) (value / Math.max(1, maxSpeed) * 15));
    }

    private static Vector3d directionVector(int index) {
        return switch (Math.max(0, Math.min(2, index))) {
            case 0 -> new Vector3d(1, 0, 0);
            case 1 -> new Vector3d(0, 0, 1);
            default -> new Vector3d(0, 1, 0);
        };
    }

    private static int angularVelocitySignal(SubLevel subLevel, int port, int maxRpm, int axisIndex) {
        if (subLevel == null) {
            return 0;
        }
        Quaterniondc qLast = subLevel.lastPose().orientation();
        Quaterniondc qCurrent = subLevel.logicalPose().orientation();
        Quaterniond qDelta = new Quaterniond(qCurrent).mul(new Quaterniond(qLast).conjugate());
        if (qDelta.lengthSquared() > 1e-12) {
            qDelta.normalize();
        }
        double angle = 2.0 * Math.acos(Math.min(1.0, Math.abs(qDelta.w)));
        if (angle < 1e-6) {
            return 0;
        }
        Vector3d axis = new Vector3d(qDelta.x, qDelta.y, qDelta.z);
        if (axis.lengthSquared() < 1e-12) {
            return 0;
        }
        axis.normalize();
        Vector3d angularVelocity = axis.mul(angle * 20.0);
        Vector3d sensorAxis = subLevel.logicalPose().transformNormal(
                directionVector(axisIndex), new Vector3d());
        double signedRate = angularVelocity.dot(sensorAxis);
        double component = switch (port) {
            case 0 -> Math.max(0, -signedRate);
            case 1 -> Math.max(0, signedRate);
            default -> Math.abs(signedRate);
        };
        double rpm = component * 60.0 / (2.0 * Math.PI);
        if (rpm <= 0.5) {
            return 0;
        }
        return clamp((int) (rpm / Math.max(1, maxRpm) * 15));
    }

    private static int gimbalSignal(SubLevel subLevel, int port, int maxDegrees) {
        if (subLevel == null) {
            return 0;
        }
        Vector3d down = new Vector3d(0, -1, 0);
        // Fixed default board orientation: the sub-level orientation is the
        // transform from the board's local sensor frame into world space.
        subLevel.logicalPose().orientation().transformInverse(down);
        double x = Math.atan2(down.z(), -down.y());
        double z = Math.atan2(down.x(), -down.y());
        double angle = switch (port) {
            // Match Simulated's setPower(angle, direction) calls exactly.
            case 0 -> Math.max(0, z);   // EAST
            case 1 -> Math.max(0, -z);  // WEST
            case 2 -> Math.max(0, x);   // SOUTH
            case 3 -> Math.max(0, -x);  // NORTH
            default -> 0;
        };
        if (maxDegrees <= 0) {
            return 0;
        }
        return clamp((int) (14.5 * angle / Math.toRadians(maxDegrees) + 0.5));
    }

    private static int altitudeSignal(Level level, BlockPos pos, int low, int high) {
        Vector3d world = Sable.HELPER.projectOutOfSubLevel(level,
                new Vector3d(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5), new Vector3d());
        if (high <= low) {
            return 0;
        }
        double value = (world.y - low) / (double) (high - low);
        return clamp((int) Math.round(Math.max(0, Math.min(1, value)) * 15));
    }

    private static int clamp(int value) {
        return Math.max(0, Math.min(15, value));
    }
}
