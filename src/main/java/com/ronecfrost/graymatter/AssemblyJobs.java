package com.ronecfrost.graymatter;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

public final class AssemblyJobs {
    private static final int DURATION = 20;
    private static final int MAX_JOBS = 128;
    private static final List<Job> JOBS = new ArrayList<>();
    private static final class Job {
        final UUID owner; final ServerLevel level; final BlockPos pos; final Direction face; final InteractionHand hand;
        int age;
        Job(ServerPlayer player, BlockPos pos, Direction face, InteractionHand hand) {
            this.owner = player.getUUID(); this.level = player.serverLevel(); this.pos = pos.immutable();
            this.face = face; this.hand = hand;
        }
    }
    private static void message(ServerPlayer player, String text) {
        player.displayClientMessage(Component.literal(text), true);
    }
    private static boolean allowed(ServerPlayer player, BlockPos pos) {
        ServerLevel level = player.serverLevel();
        return !player.isSpectator() && player.isAlive() && level.hasChunkAt(pos)
            && !level.isOutsideBuildHeight(pos) && level.getWorldBorder().isWithinBounds(pos)
            && level.mayInteract(player, pos) && player.getAbilities().mayBuild
            && player.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos)) <= 64.0;
    }
    public static boolean empty(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos).isAir() && level.getEntities(null, new AABB(pos)).isEmpty();
    }
    public static void queue(ServerPlayer player, BlockPos pos, Direction face, InteractionHand hand) {
        ServerLevel level = player.serverLevel();
        if (!allowed(player, pos) || !player.mayUseItemAt(pos, face, player.getItemInHand(hand)) || !empty(level, pos)) {
            message(player, "Cannot assemble here"); return;
        }
        if (Supplies.find(player, false).isEmpty()) { message(player, "No available nanites"); return; }
        if (JOBS.size() >= MAX_JOBS || JOBS.stream().filter(j -> j.owner.equals(player.getUUID())).count() >= 4) {
            message(player, "Assembly queue busy"); return;
        }
        if (JOBS.stream().anyMatch(j -> j.level == level && j.pos.equals(pos))) return;
        JOBS.add(new Job(player, pos, face, hand));
    }
    public static void tick(ServerTickEvent.Post event) {
        Iterator<Job> it = JOBS.iterator();
        while (it.hasNext()) {
            Job job = it.next();
            ServerPlayer player = event.getServer().getPlayerList().getPlayer(job.owner);
            if (player == null || player.serverLevel() != job.level || !allowed(player, job.pos)
                || !job.level.getBlockState(job.pos).isAir()
                || !(player.getItemInHand(job.hand).getItem() instanceof ControllerItem)
                || ControllerItem.reclaim(player.getItemInHand(job.hand))) { it.remove(); continue; }
            if (job.age <= 10 && job.age % 2 == 0) emitWave(job, player);
            if (++job.age >= DURATION) {
                finish(job, player);
                it.remove();
            }
        }
    }
    private static void finish(Job j, ServerPlayer player) {
        ItemStack supply = Supplies.find(player, false);
        if (supply.isEmpty() || !empty(j.level, j.pos) || !player.mayUseItemAt(j.pos, j.face, player.getItemInHand(j.hand))) {
            message(player, "Assembly cancelled • no nanites spent"); return;
        }
        boolean paid = ReservoirItem.amount(supply) != Long.MAX_VALUE;
        BlockSnapshot snapshot = BlockSnapshot.create(j.level.dimension(), j.level, j.pos, Block.UPDATE_ALL);
        BlockState state = GrayMatter.MATERIAL.get().defaultBlockState().setValue(NaniteBlock.PAID, paid);
        if (!j.level.setBlock(j.pos, state, Block.UPDATE_ALL)) return;
        if (EventHooks.onBlockPlace(player, snapshot, j.face)) {
            j.level.setBlock(j.pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            message(player, "Placement denied"); return;
        }
        if (paid) ReservoirItem.set(supply, ReservoirItem.amount(supply) - 1);
        player.getInventory().setChanged();
    }
    private static Vec3 handPosition(ServerPlayer player, InteractionHand hand) {
        Vec3 look = player.getLookAngle();
        double sign = (hand == InteractionHand.MAIN_HAND) == (player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT) ? 1 : -1;
        Vec3 right = new Vec3(-look.z, 0, look.x).normalize().scale(sign * 0.28);
        return player.getEyePosition().add(look.scale(.5)).add(right).add(0, -.28, 0);
    }
    private static void emitWave(Job j, ServerPlayer player) {
        Vec3 from = handPosition(player, j.hand);
        // Six waves cover 72 positions on a 4x4x4 lattice, not just one center point.
        for (int i = 0; i < 12; i++) {
            int n = (j.age / 2 * 12 + i) % 64;
            Vec3 to = new Vec3(j.pos.getX() + .12 + (n % 4) * .25,
                j.pos.getY() + .12 + ((n / 4) % 4) * .25,
                j.pos.getZ() + .12 + (n / 16) * .25);
            send(j.level, from, to);
        }
    }
    private static void send(ServerLevel level, Vec3 from, Vec3 to) {
        Vec3 velocity = to.subtract(from).scale(1.0 / 8.0);
        // count=0 is vanilla's directed-particle packet mode. The provider receives this vector.
        level.sendParticles(GrayMatter.SWARM.get(), from.x, from.y, from.z,
            0, velocity.x, velocity.y, velocity.z, 1.0);
    }
    public static void reclaim(ServerPlayer player, BlockPos pos, InteractionHand hand) {
        ServerLevel level = player.serverLevel();
        if (!allowed(player, pos)) return;
        BlockState state = level.getBlockState(pos);
        if (!state.is(GrayMatter.MATERIAL.get())) { message(player, "Target is not nanomaterial"); return; }
        boolean paid = state.getValue(NaniteBlock.PAID);
        ItemStack supply = paid ? Supplies.find(player, true) : Supplies.find(player, false);
        if (supply.isEmpty()) { message(player, "No compatible reservoir with space"); return; }
        if (!player.gameMode.destroyBlock(pos)) return;
        if (paid && ReservoirItem.amount(supply) != Long.MAX_VALUE) ReservoirItem.set(supply, ReservoirItem.amount(supply) + 1);
        player.getInventory().setChanged();
        Vec3 to = handPosition(player, hand);
        for (int n = 0; n < 64; n++) {
            Vec3 from = new Vec3(pos.getX() + .12 + n % 4 * .25, pos.getY() + .12 + (n / 4) % 4 * .25, pos.getZ() + .12 + n / 16 * .25);
            send(level, from, to);
        }
    }
    public static void stop(ServerStoppedEvent event) { JOBS.clear(); }
}
