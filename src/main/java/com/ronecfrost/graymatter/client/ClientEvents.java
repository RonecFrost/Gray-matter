package com.ronecfrost.graymatter.client;

import com.ronecfrost.graymatter.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.debug.DebugRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;

@EventBusSubscriber(modid = GrayMatter.ID, value = Dist.CLIENT)
public final class ClientEvents {
    private static ItemStack controller(Minecraft mc) {
        if (mc.player == null) return ItemStack.EMPTY;
        if (mc.player.getMainHandItem().getItem() instanceof ControllerItem) return mc.player.getMainHandItem();
        if (mc.player.getOffhandItem().getItem() instanceof ControllerItem) return mc.player.getOffhandItem();
        return ItemStack.EMPTY;
    }
    @SubscribeEvent public static void hud(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui) return;
        ItemStack ctl = controller(mc);
        ItemStack held = mc.player.getMainHandItem();
        if (!(held.getItem() instanceof ReservoirItem)) held = mc.player.getOffhandItem();
        boolean storage = held.getItem() instanceof ReservoirItem;
        if (ctl.isEmpty() && !storage) return;
        GuiGraphics g = event.getGuiGraphics();
        int x = 8, y = 8, w = 188;
        String amount = storage ? ReservoirItem.describe(held) : Supplies.display(mc.player);
        g.fill(x, y, x + w, y + (ctl.isEmpty() ? 45 : 65), 0xd018222a);
        g.fill(x, y, x + 2, y + (ctl.isEmpty() ? 45 : 65), 0xff78d4dc);
        g.drawString(mc.font, "GRAY MATTER // RESERVES", x + 8, y + 7, 0x9be5e9, false);
        g.drawString(mc.font, "Nanites: " + amount, x + 8, y + 20, 0xffffff, false);
        if (storage && ReservoirItem.amount(held) != Long.MAX_VALUE) {
            int filled = (int)(172 * (double)ReservoirItem.amount(held) / ReservoirItem.CAPACITY);
            g.fill(x + 8, y + 34, x + 180, y + 38, 0xff354650);
            g.fill(x + 8, y + 34, x + 8 + filled, y + 38, 0xff78d4dc);
        }
        if (!ctl.isEmpty()) {
            g.drawString(mc.font, "Mode: " + (ControllerItem.reclaim(ctl) ? "RECLAIM" : "BUILD"), x + 8, y + 43, 0x9be5e9, false);
            g.drawString(mc.font, "Sneak + RMB: switch", x + 8, y + 54, 0xbfcbd0, false);
        }
    }
    @SubscribeEvent public static void preview(RenderHighlightEvent.Block event) {
        Minecraft mc = Minecraft.getInstance();
        ItemStack ctl = controller(mc);
        if (ctl.isEmpty() || mc.level == null) return;
        boolean reclaim = ControllerItem.reclaim(ctl);
        BlockPos pos = ControllerItem.target(event.getTarget(), reclaim);
        boolean valid = reclaim ? mc.level.getBlockState(pos).is(GrayMatter.MATERIAL.get())
            : mc.level.getBlockState(pos).isAir() && Supplies.total(mc.player) > 0
                && mc.level.getEntities(null, new AABB(pos)).isEmpty();
        Vec3 camera = event.getCamera().getPosition();
        AABB box = new AABB(pos).inflate(.003).move(-camera.x, -camera.y, -camera.z);
        float r = valid ? (reclaim ? .95f : .25f) : 1f;
        float g = valid ? (reclaim ? .65f : .9f) : .22f;
        float b = valid ? (reclaim ? .18f : 1f) : .22f;
        DebugRenderer.renderFilledBox(event.getPoseStack(), event.getMultiBufferSource(),
            box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ, r, g, b, .16f);
        LevelRenderer.renderLineBox(event.getPoseStack(), event.getMultiBufferSource().getBuffer(RenderType.lines()), box, r, g, b, .95f);
        event.setCanceled(true);
    }
    @EventBusSubscriber(modid = GrayMatter.ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class ModEvents {
        @SubscribeEvent public static void particles(RegisterParticleProvidersEvent event) {
            event.registerSpriteSet(GrayMatter.SWARM.get(), NaniteParticle.Provider::new);
        }
    }
}
