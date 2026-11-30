package com.apocalypse.mod;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.UUID;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Fair, server-authoritative terrain work queue.
 *
 * Only a bounded number of block positions are inspected per server tick.
 * Large spheres therefore take several ticks instead of monopolizing one tick.
 */
public final class ApocalypseDestructionQueue {
    private static final int MAX_PENDING_TASKS = 32;
    private static final int CANDIDATES_PER_SERVER_TICK = 2_048;
    private static final Deque<DestructionTask> TASKS = new ArrayDeque<>();

    private ApocalypseDestructionQueue() {}

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(ApocalypseDestructionQueue::tick);
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> TASKS.clear());
    }

    /**
     * Queues permanent destruction in a sphere. Radius is capped at 30 blocks.
     * Returns false when the request is invalid or the queue is full.
     */
    public static boolean queueSphere(ServerLevel level, Vec3 center, double radius,
                                      ServerPlayer source, boolean dropLoot) {
        if (level == null || center == null || !center.isFinite() || !Double.isFinite(radius) || radius <= 0 || radius > 30 || TASKS.size() >= MAX_PENDING_TASKS) {
            return false;
        }

        int r = (int) Math.ceil(radius) + 1;
        BlockPos origin = BlockPos.containing(center);
        Bounds bounds = new Bounds(origin.getX() - r, origin.getY() - r, origin.getZ() - r,
                origin.getX() + r, origin.getY() + r, origin.getZ() + r);
        TASKS.addLast(DestructionTask.sphere(level, center, radius, bounds,
                source == null ? null : source.getUUID(), dropLoot));
        startEffect(level, center, radius);
        return true;
    }

    /**
     * Queues a cylindrical shockwave travelling from start along direction.
     * Width is the full diameter of the destructive corridor.
     */
    public static boolean queueShockwave(ServerLevel level, Vec3 start, Vec3 direction,
                                         double length, double width, ServerPlayer source,
                                         boolean dropLoot) {
        if (level == null || start == null || direction == null || !start.isFinite()
                || !Double.isFinite(length) || !Double.isFinite(width)
                || length <= 0 || length > 64 || width <= 0 || width > 24
                || !direction.isFinite() || direction.lengthSqr() < 1.0E-6 || TASKS.size() >= MAX_PENDING_TASKS) {
            return false;
        }

        Vec3 unitDirection = direction.normalize();
        Vec3 end = start.add(unitDirection.scale(length));
        double halfWidth = width / 2.0;
        Bounds bounds = new Bounds(
                floor(Math.min(start.x, end.x) - halfWidth - 1),
                floor(Math.min(start.y, end.y) - halfWidth - 1),
                floor(Math.min(start.z, end.z) - halfWidth - 1),
                ceil(Math.max(start.x, end.x) + halfWidth + 1),
                ceil(Math.max(start.y, end.y) + halfWidth + 1),
                ceil(Math.max(start.z, end.z) + halfWidth + 1));

        TASKS.addLast(DestructionTask.shockwave(level, start, unitDirection, length,
                halfWidth, bounds, source == null ? null : source.getUUID(), dropLoot));
        startEffect(level, start.add(unitDirection.scale(length * 0.35)), width);
        return true;
    }

    public static int pendingTasks() {
        return TASKS.size();
    }

    private static void tick(MinecraftServer server) {
        int remainingBudget = CANDIDATES_PER_SERVER_TICK;
        int tasksToVisit = TASKS.size();

        while (remainingBudget > 0 && tasksToVisit > 0 && !TASKS.isEmpty()) {
            // Divide the remaining tick budget among the jobs still awaiting a turn.
            // A single job may use the full budget; many jobs share it evenly.
            int allowance = Math.max(1, remainingBudget / tasksToVisit);
            tasksToVisit--;
            DestructionTask task = TASKS.removeFirst();
            int inspected = task.process(server, allowance);
            remainingBudget -= inspected;

            if (task.isFinished()) {
                finishEffect(task.level(), task.effectPosition());
            } else {
                TASKS.addLast(task);
            }
        }
    }

    private static void startEffect(ServerLevel level, Vec3 position, double scale) {
        level.sendParticles(ParticleTypes.PORTAL, position.x, position.y + 0.5, position.z,
                55, scale * 0.25, scale * 0.18, scale * 0.25, 0.12);
        level.playSound(null, BlockPos.containing(position), SoundEvents.GENERIC_EXPLODE.value(),
                SoundSource.PLAYERS, 1.8F, 0.55F + level.random.nextFloat() * 0.15F);
    }

    private static void finishEffect(ServerLevel level, Vec3 position) {
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER,
                position.x, position.y, position.z, 1, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.LARGE_SMOKE,
                position.x, position.y, position.z, 55, 3.5, 2.0, 3.5, 0.035);
        level.playSound(null, BlockPos.containing(position), SoundEvents.GENERIC_EXPLODE.value(),
                SoundSource.PLAYERS, 4.0F, 0.65F + level.random.nextFloat() * 0.2F);
    }

    private static int floor(double value) {
        return (int) Math.floor(value);
    }

    private static int ceil(double value) {
        return (int) Math.ceil(value);
    }

    private record Bounds(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {}

    private static final class DestructionTask {
        private final ServerLevel level;
        private final UUID sourceId;
        private final boolean dropLoot;
        private final Bounds bounds;
        private final Shape shape;
        private final Vec3 effectPosition;
        private int cursorX;
        private int cursorY;
        private int cursorZ;
        private int removed;
        private boolean finished;

        private DestructionTask(ServerLevel level, UUID sourceId, boolean dropLoot,
                                Bounds bounds, Shape shape, Vec3 effectPosition) {
            this.level = level;
            this.sourceId = sourceId;
            this.dropLoot = dropLoot;
            this.bounds = bounds;
            this.shape = shape;
            this.effectPosition = effectPosition;
            this.cursorX = bounds.minX();
            this.cursorY = bounds.minY();
            this.cursorZ = bounds.minZ();
        }

        static DestructionTask sphere(ServerLevel level, Vec3 center, double radius,
                                      Bounds bounds, UUID sourceId, boolean dropLoot) {
            return new DestructionTask(level, sourceId, dropLoot, bounds,
                    new SphereShape(center, radius), center);
        }

        static DestructionTask shockwave(ServerLevel level, Vec3 start, Vec3 direction,
                                         double length, double halfWidth, Bounds bounds,
                                         UUID sourceId, boolean dropLoot) {
            Vec3 end = start.add(direction.scale(length));
            return new DestructionTask(level, sourceId, dropLoot, bounds,
                    new CylinderShape(start, direction, length, halfWidth), end);
        }

        int process(MinecraftServer server, int budget) {
            int inspected = 0;
            ServerPlayer source = sourceId == null ? null : server.getPlayerList().getPlayer(sourceId);
            if (source != null && source.level() != level) source = null;

            while (!finished && inspected < budget
                    && removed < ApocalypseDestruction.MAX_BLOCKS_PER_ACTIVATION) {
                int x = cursorX;
                int y = cursorY;
                int z = cursorZ;
                advanceCursor();
                inspected++;

                Vec3 blockCenter = new Vec3(x + 0.5, y + 0.5, z + 0.5);
                if (!shape.contains(blockCenter)) continue;

                BlockPos pos = new BlockPos(x, y, z);
                if (!level.isInWorldBounds(pos) || !level.hasChunkAt(pos)) continue;
                BlockState state = level.getBlockState(pos);
                if (!ApocalypseDestruction.canDestroy(level, pos, state)) continue;

                if (level.destroyBlock(pos, dropLoot, source)) removed++;
            }

            if (removed >= ApocalypseDestruction.MAX_BLOCKS_PER_ACTIVATION) {
                finished = true;
            }
            return inspected;
        }

        private void advanceCursor() {
            if (cursorX < bounds.maxX()) {
                cursorX++;
            } else {
                cursorX = bounds.minX();
                if (cursorY < bounds.maxY()) {
                    cursorY++;
                } else {
                    cursorY = bounds.minY();
                    if (cursorZ < bounds.maxZ()) {
                        cursorZ++;
                    } else {
                        finished = true;
                    }
                }
            }
        }

        boolean isFinished() { return finished; }
        ServerLevel level() { return level; }
        Vec3 effectPosition() { return effectPosition; }
    }

    private interface Shape {
        boolean contains(Vec3 point);
    }

    private record SphereShape(Vec3 center, double radius) implements Shape {
        @Override
        public boolean contains(Vec3 point) {
            return point.distanceToSqr(center) <= radius * radius;
        }
    }

    private record CylinderShape(Vec3 start, Vec3 direction, double length,
                                 double halfWidth) implements Shape {
        @Override
        public boolean contains(Vec3 point) {
            Vec3 relative = point.subtract(start);
            double along = relative.dot(direction);
            if (along < 0 || along > length) return false;
            Vec3 perpendicular = relative.subtract(direction.scale(along));
            return perpendicular.lengthSqr() <= halfWidth * halfWidth;
        }
    }
}
