package com.ronecfrost.graymatter.client;

import com.ronecfrost.graymatter.*;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

@EventBusSubscriber(modid=GrayMatter.ID,value=Dist.CLIENT)
public final class ControllerClient {
    public static final KeyMapping MENU=new KeyMapping("key.graymatter.menu",InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_R,"key.categories.graymatter");
    public static final KeyMapping DELETE=new KeyMapping("key.graymatter.delete",InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_DELETE,"key.categories.graymatter");
    public static final KeyMapping CLEAR=new KeyMapping("key.graymatter.clear",InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_BACKSPACE,"key.categories.graymatter");
    static BuildShape tool=BuildShape.SINGLE;
    static int speed=65;
    private static boolean movementSent=false;
    private static int lastInput=-1,lastInputTick=-100;
    static boolean movementEnabled=false;
    public static final KeyMapping MOVEMENT=new KeyMapping("key.graymatter.movement",InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_V,"key.categories.graymatter");
    static void toggleMovement(){movementEnabled=!movementEnabled;Minecraft mc=Minecraft.getInstance();if(mc.player!=null)movement(movementEnabled&&Supplies.hasController(mc.player)&&Supplies.total(mc.player)>0&&!mc.player.isSpectator());}
    private static void movement(boolean enabled){if(movementSent!=enabled){movementSent=enabled;lastInput=-1;PacketDistributor.sendToServer(new ControlCommand(enabled?1:0));}}
    static BlockPos anchor,selectionA,selectionB;
    private static Object world;
    private static boolean freeAim=false, captured=false;
    private static double depth=6;
    static ItemStack held(Minecraft mc){
        if(mc.player==null)return ItemStack.EMPTY;
        if(mc.player.getMainHandItem().getItem() instanceof ControllerItem)return mc.player.getMainHandItem();
        if(mc.player.getOffhandItem().getItem() instanceof ControllerItem)return mc.player.getOffhandItem();
        return ItemStack.EMPTY;
    }
    static BlockPos target(Minecraft mc){
        if(mc.player==null)return null;
        boolean existing=tool==BuildShape.SELECT||tool.removing();
        HitResult hit=mc.player.pick(24,1f,false);
        if(!freeAim&&hit instanceof BlockHitResult b&&hit.getType()==HitResult.Type.BLOCK)
            return existing?b.getBlockPos():b.getBlockPos().relative(b.getDirection());
        if(existing&&anchor==null)return null;
        Vec3 p=mc.player.getEyePosition().add(mc.player.getLookAngle().scale(depth));
        return BlockPos.containing(p);
    }
    static boolean hasSelection(){return selectionA!=null&&selectionB!=null;}
    static void selectTool(BuildShape next){
        anchor=null;freeAim=false;
        if(next==BuildShape.DELETE){delete();return;}
        if(next!=BuildShape.MOVEMENT)tool=next;
    }
    private static void notifyPlayer(String s){
        Minecraft mc=Minecraft.getInstance();
        if(mc.player!=null)mc.player.displayClientMessage(Component.literal(s),true);
    }
    static void delete(){
        if(!hasSelection()){notifyPlayer("Select an area first");return;}
        Minecraft mc=Minecraft.getInstance();
        if(held(mc).isEmpty())return;
        mc.setScreen(new net.minecraft.client.gui.screens.ConfirmScreen(ok->{
            mc.setScreen(null);
            if(ok&&hasSelection()&&!held(mc).isEmpty())send(BuildShape.DELETE,selectionA,selectionB);
        },Component.literal("Reclaim selected nanomaterial?"),Component.literal("Natural blocks and other materials will be left untouched.")));
    }
    private static void send(BuildShape shape,BlockPos a,BlockPos b){
        if(!BuildShape.validBounds(a,b)||shape.blocks(a,b).size()>BuildShape.MAX_BLOCKS){
            notifyPlayer("Area too large: 24 blocks per axis / 4,096 voxels");return;
        }
        PacketDistributor.sendToServer(new AreaCommand(shape.ordinal(),a,b,speed));
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){
        Minecraft mc=Minecraft.getInstance();
        if(world!=mc.level){world=mc.level;anchor=selectionA=selectionB=null;tool=BuildShape.SINGLE;captured=false;freeAim=false;movementSent=false;movementEnabled=false;lastInput=-1;lastInputTick=-100;}
        boolean holding=!held(mc).isEmpty();
        boolean carrying=Supplies.hasController(mc.player);
        if(mc.player!=null&&mc.getConnection()!=null){
            if(!carrying||!mc.player.isAlive()||mc.player.isSpectator())movementEnabled=false;
            movement(carrying&&movementEnabled&&Supplies.total(mc.player)>0&&mc.player.isAlive()&&!mc.player.isSpectator());
            if(movementSent){
                int mask=0;
                if(mc.screen==null){
                    if(mc.options.keyUp.isDown())mask|=1;
                    if(mc.options.keyDown.isDown())mask|=2;
                    if(mc.options.keyLeft.isDown())mask|=4;
                    if(mc.options.keyRight.isDown())mask|=8;
                    if(mc.options.keyJump.isDown())mask|=16;
                    if(mc.options.keyShift.isDown())mask|=32;
                }
                if(mask!=lastInput||mc.player.tickCount-lastInputTick>=10){
                    PacketDistributor.sendToServer(new ControlCommand(16+mask));lastInput=mask;lastInputTick=mc.player.tickCount;
                }
            }
        }
        if(!holding||mc.screen!=null){anchor=null;freeAim=false;}
        LegRenderer.tick();
        while(MOVEMENT.consumeClick())if(carrying&&mc.screen==null)toggleMovement();
        while(MENU.consumeClick())if(carrying&&mc.screen==null)mc.setScreen(new ToolWheel());
        while(DELETE.consumeClick())if(holding&&mc.screen==null)delete();
        while(CLEAR.consumeClick())if(holding&&mc.screen==null){anchor=selectionA=selectionB=null;freeAim=false;notifyPlayer("Selection cleared");}
    }
    @SubscribeEvent public static void undoKey(InputEvent.Key event){
        Minecraft mc=Minecraft.getInstance();
        if(event.getKey()==GLFW.GLFW_KEY_Z&&event.getAction()==GLFW.GLFW_PRESS&&(event.getModifiers()&GLFW.GLFW_MOD_CONTROL)!=0&&mc.screen==null&&!held(mc).isEmpty()){
            anchor=null;freeAim=false;PacketDistributor.sendToServer(new ControlCommand(2));
        }
    }
    @SubscribeEvent public static void mouse(InputEvent.MouseButton.Pre event){
        Minecraft mc=Minecraft.getInstance();
        if(event.getButton()!=GLFW.GLFW_MOUSE_BUTTON_RIGHT)return;
        if(event.getAction()==GLFW.GLFW_RELEASE&&captured){
            captured=false;
            if(mc.screen==null)event.setCanceled(true);
            if(mc.screen==null&&!held(mc).isEmpty()&&anchor!=null){
                BlockPos end=target(mc);
                if(end!=null){
                    if(tool==BuildShape.SELECT){
                        if(BuildShape.validBounds(anchor,end)&&BuildShape.SOLID.blocks(anchor,end).size()<=BuildShape.MAX_BLOCKS){
                            selectionA=anchor;selectionB=end;notifyPlayer("Area selected");
                        }else notifyPlayer("Selection too large");
                    }else send(tool,anchor,end);
                }
            }
            anchor=null;freeAim=false;return;
        }
        if(mc.screen!=null||held(mc).isEmpty()||mc.player.isSpectator() )return;
        if(event.getAction()!=GLFW.GLFW_PRESS)return;
        event.setCanceled(true);captured=true;
        BlockPos pos=target(mc);if(pos==null)return;
        if(!tool.drag()){send(tool,pos,pos);return;}
        anchor=pos;
        depth=Math.clamp(mc.player.getEyePosition().distanceTo(Vec3.atCenterOf(pos)),2.,24.);
    }
    @SubscribeEvent public static void scroll(InputEvent.MouseScrollingEvent event){
        if(anchor==null||Minecraft.getInstance().screen!=null)return;
        depth=Math.clamp(depth+event.getScrollDeltaY(),2.,24.);freeAim=true;event.setCanceled(true);
    }
    @EventBusSubscriber(modid=GrayMatter.ID,value=Dist.CLIENT,bus=EventBusSubscriber.Bus.MOD)
    public static final class ModEvents {
        @SubscribeEvent public static void keys(RegisterKeyMappingsEvent event){event.register(MENU);event.register(DELETE);event.register(CLEAR);event.register(MOVEMENT);}
    }
}
