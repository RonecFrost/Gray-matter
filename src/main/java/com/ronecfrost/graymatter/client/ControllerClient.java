package com.ronecfrost.graymatter.client;

import com.ronecfrost.graymatter.*;
import java.util.*;
import net.minecraft.client.gui.screens.Screen;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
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
    @SubscribeEvent public static void tabletInit(ScreenEvent.Init.Post event){TabletSession.initialized(event.getScreen());}
    @SubscribeEvent public static void tabletRender(ScreenEvent.Render.Post event){if(event.getScreen() instanceof TabletScreen tablet)TabletSession.render(event.getGuiGraphics(),tablet);}
    public static final KeyMapping MENU=new KeyMapping("key.graymatter.menu",InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_R,"key.categories.graymatter");
    public static final KeyMapping DELETE=new KeyMapping("key.graymatter.delete",InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_DELETE,"key.categories.graymatter");
    public static final KeyMapping CLEAR=new KeyMapping("key.graymatter.clear",InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_BACKSPACE,"key.categories.graymatter");
    public static final KeyMapping SELECT_TOOL=new KeyMapping("key.graymatter.select_tool",InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_G,"key.categories.graymatter");
    public static final KeyMapping BLUEPRINT_ROTATE=new KeyMapping("key.graymatter.blueprint_rotate",InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_H,"key.categories.graymatter");
    static boolean unlocked(ResearchProject p){return ControllerItem.allows(Minecraft.getInstance().player,held(Minecraft.getInstance()),p);}
    static boolean canUse(BuildShape shape,boolean inventory){var mc=Minecraft.getInstance();return ResearchProject.canUse(ControllerItem.accessiblePrograms(mc.player,held(mc)),shape,inventory,false);}
    static boolean toolUnlocked(){return canUse(tool,inventoryPlacement());}
    static boolean hollowEnabled(){return hollow&&unlocked(ResearchProject.BUILD_HOLLOW);}
    static BuildShape[] unlockedShapes(boolean inventory){return Arrays.stream(BUILD_SHAPES).filter(s->canUse(s,inventory)).toArray(BuildShape[]::new);}
    static BuildShape tool=BuildShape.SINGLE;
    private static boolean miningHeld=false;
    private static int nextMineTick=0;
    static BuildShape placement=BuildShape.SINGLE;
    static BuildShape miningShape=BuildShape.MINE_SINGLE;
    static final BuildShape[] BUILD_SHAPES={BuildShape.SINGLE,BuildShape.LINE,BuildShape.PLANE,BuildShape.SOLID,BuildShape.CIRCLE,BuildShape.CYLINDER,BuildShape.SPHERE};
    static final BuildShape[] MINE_SHAPES={BuildShape.MINE_SINGLE,BuildShape.MINE_PLANE,BuildShape.MINE_BOX};
    private static BuildShape cycle(BuildShape current,BuildShape[] choices,int delta){
        if(choices.length==0)return current;
        int i=java.util.Arrays.asList(choices).indexOf(current);if(i<0)i=0;
        return choices[Math.floorMod(i+delta,choices.length)];
    }
    static BuildShape inventoryShape=BuildShape.SINGLE;
    static ResourceLocation inventoryItem;
    static boolean inventoryMode=false;
    static net.minecraft.core.Direction inventoryFace=net.minecraft.core.Direction.UP;
    static boolean inventoryPlacement(){return inventoryMode&&tool.placement();}
    static void selectInventoryTool(BuildShape shape){if(!canUse(shape,true))return;BuildShape previous=placement;selectTool(shape);placement=previous;inventoryShape=shape;inventoryMode=true;}
    static String inventoryLabel(){var i=InventoryPlacement.item(inventoryItem);return i==null?"Choose material":i.getDescription().getString();}
    static boolean hollow=false;
    static boolean destructive=false;
    static boolean destructiveBuild(){return destructive&&unlocked(ResearchProject.DESTRUCTIVE)&&!inventoryMode&&tool.placement();}
    static boolean autoGather=false;
    static void gather(boolean cancel){
        Minecraft mc=Minecraft.getInstance();if(mc.player==null||mc.getConnection()==null)return;
        if(!ControllerItem.hasProgram(mc.player,ResearchProject.GATHER)){notifyPlayer("Carry a tablet to gather items");return;}
        PacketDistributor.sendToServer(new ControlCommand(cancel?5:4));
    }
    static List<BlockPos> blocks(BuildShape shape,BlockPos a,BlockPos b){return shape.blocks(a,b,hollowEnabled()&&shape.hollowable());}
    static int speed=65;
    private static boolean movementSent=false;
    private static int lastInput=-1,lastInputTick=-100;
    static boolean movementEnabled=false;
    public static final KeyMapping MOVEMENT=new KeyMapping("key.graymatter.movement",InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_V,"key.categories.graymatter");
    static void toggleMovement(){if(!ControllerItem.hasProgram(Minecraft.getInstance().player,ResearchProject.MOVEMENT)){notifyPlayer("Research adaptive locomotion first");return;}movementEnabled=!movementEnabled;Minecraft mc=Minecraft.getInstance();if(mc.player!=null)movement(movementEnabled&&Supplies.hasController(mc.player)&&Supplies.total(mc.player)>0&&!mc.player.isSpectator());}
    private static void movement(boolean enabled){if(movementSent!=enabled){movementSent=enabled;lastInput=-1;PacketDistributor.sendToServer(new ControlCommand(enabled?1:0));}}
    static BlockPos anchor;
    static BlockPos mimicA,mimicB;
    static boolean sampling=false;
    static ResourceLocation brushMaterial=null;
    static int brushRotation=0;
    static String stateProperty="facing",stateValue="north";
    static int stateAction=8;
    static boolean debugStick=false;
    private static final Map<net.minecraft.world.level.block.Block,String> debugProperties=new HashMap<>();
    static String stateBrushLabel(){return debugStick?"Debug stick":stateAction==2?"Rotate +90°":stateAction==3?"Rotate -90°":stateProperty+" = "+stateValue;}
    static void chooseStateBrush(String property,String value,int action){debugStick=false;stateProperty=property;stateValue=value;stateAction=action;selectTool(BuildShape.ROTATE);}
    static void chooseDebugStick(){debugStick=true;selectTool(BuildShape.ROTATE);}
    private static List<String> debugNames(net.minecraft.world.level.block.state.BlockState state){
        return state.getProperties().stream().map(p->p.getName()).toList();
    }
    private static String debugProperty(net.minecraft.world.level.block.state.BlockState state){
        List<String> names=debugNames(state);
        if(names.isEmpty())return "";
        String selected=debugProperties.get(state.getBlock());
        if(!names.contains(selected))selected=names.getFirst();
        return selected;
    }
    private static <T extends Comparable<T>> String debugValue(net.minecraft.world.level.block.state.BlockState state,net.minecraft.world.level.block.state.properties.Property<T> p){
        return p.getName(state.getValue(p));
    }
    static String debugLabel(Minecraft mc){
        BlockPos pos=target(mc);
        if(pos==null||mc.level==null||!(mc.level.getBlockEntity(pos) instanceof MimicEntity e))return "Debug stick | Aim at a mimic";
        var state=e.appearance();String name=debugProperty(state);
        for(var p:state.getProperties())if(p.getName().equals(name))return name+" = "+debugValue(state,p);
        return "Debug stick | No properties";
    }
    private static void debugClick(Minecraft mc,BlockPos pos,boolean select,boolean reverse){
        if(pos==null||mc.level==null||!(mc.level.getBlockEntity(pos) instanceof MimicEntity e))return;
        var state=e.appearance();List<String> names=debugNames(state);
        if(names.isEmpty()){notifyPlayer("No editable properties");return;}
        String name=debugProperty(state);
        if(select){
            // Like the vanilla debug stick, select the next property, and remember it per block type.
            name=names.get(Math.floorMod(names.indexOf(name)+(reverse?-1:1),names.size()));
            debugProperties.put(state.getBlock(),name);
            for(var p:state.getProperties())if(p.getName().equals(name)){notifyPlayer("Selected "+name+" = "+debugValue(state,p));break;}
        }else{
            debugProperties.put(state.getBlock(),name);
            regions(List.of(new RegionCommand.Region(pos,pos)),reverse?5:4,MimicCommand.NONE,0,name);
        }
    }
    static void applyStateBrush(List<RegionCommand.Region> targets){regions(targets,stateAction,MimicCommand.NONE,0,stateProperty+"="+stateValue);}
    private static final ArrayDeque<Boolean> undoOrder=new ArrayDeque<>();
    static void noteAreaEdit(){undoOrder.addLast(true);while(undoOrder.size()>32)undoOrder.removeFirst();}
    private static void noteBuild(){undoOrder.addLast(false);while(undoOrder.size()>32)undoOrder.removeFirst();}
    static void regions(List<RegionCommand.Region> targets,int action,ResourceLocation material,int rotation,String property){
        if(targets.isEmpty()||held(Minecraft.getInstance()).isEmpty())return;
        PacketDistributor.sendToServer(new RegionCommand(List.copyOf(targets),action,material,rotation,property,speed,autoGather));
    }
    static String brushName="Choose a block";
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
        boolean existing=tool==BuildShape.AREA||tool==BuildShape.SELECT||tool.removing()||tool.appearanceTool()||tool==BuildShape.BLUEPRINT_CAPTURE||destructiveBuild();
        HitResult hit=mc.player.pick(24,1f,false);
        if(!freeAim&&hit instanceof BlockHitResult b&&hit.getType()==HitResult.Type.BLOCK)
            return existing?b.getBlockPos():b.getBlockPos().relative(b.getDirection());
        if(existing&&anchor==null&&tool!=BuildShape.AREA&&tool!=BuildShape.BLUEPRINT_CAPTURE&&!destructiveBuild())return null;
        Vec3 p=mc.player.getEyePosition().add(mc.player.getLookAngle().scale(depth));
        return BlockPos.containing(p);
    }
    static boolean hasSelection(){return AreaStore.hasSelection();}
    static void selectTool(BuildShape next){
        if(!canUse(next,false)){notifyPlayer("Research and install this program first");return;}
        LogisticsScreen.cancelSelection();
        anchor=null;freeAim=false;miningHeld=false;inventoryMode=false;
        sampling=false;
        if(next==BuildShape.DELETE){delete();return;}
        if(next!=BuildShape.MOVEMENT){if(next!=BuildShape.BLUEPRINT_PLACE)BlueprintLibrary.repositioning=false;tool=next;}
        if(next.placement())placement=next;
        if(next.mining())miningShape=next==BuildShape.MINE?BuildShape.MINE_SINGLE:next;
    }
    static void chooseBrush(ResourceLocation id,int rotation,String name){
        brushMaterial=id;brushRotation=rotation;brushName=name;selectTool(BuildShape.MIMIC);
    }
    static void useAppearanceTool(BlockPos pos,boolean reverse){
        if(tool==BuildShape.MIMIC){
            if(brushMaterial==null){Minecraft.getInstance().setScreen(new MimicPalette(null,null));return;}
            PacketDistributor.sendToServer(new MimicCommand(pos,pos,brushMaterial,brushMaterial.equals(MimicCommand.NONE)?1:0,brushRotation));
        }else if(tool==BuildShape.ROTATE){
            Minecraft mc=Minecraft.getInstance();
            if(debugStick){debugClick(mc,pos,false,reverse);return;}
            if(!(mc.level.getBlockEntity(pos) instanceof MimicEntity e))return;
            if(stateAction==8&&StateBrush.apply(e.appearance(),stateProperty+"="+stateValue).equals(e.appearance()))return;
            applyStateBrush(List.of(new RegionCommand.Region(pos,pos)));
        }
        else if(tool==BuildShape.UNMIMIC)PacketDistributor.sendToServer(new MimicCommand(pos,pos,MimicCommand.NONE,1,0));
    }
    static void notifyPlayer(String s){
        Minecraft mc=Minecraft.getInstance();
        if(mc.player!=null)mc.player.displayClientMessage(Component.literal(s),true);
    }
    static void delete(){
        if(tool!=BuildShape.SELECT){notifyPlayer("Use Select to remove an area marker");return;}
        var selected=List.copyOf(AreaStore.selectedAreas);
        if(selected.isEmpty()){notifyPlayer("Select an area marker first");return;}
        Minecraft mc=Minecraft.getInstance();
        mc.setScreen(new net.minecraft.client.gui.screens.ConfirmScreen(ok->{
            mc.setScreen(null);
            if(ok){AreaStore.removeSelected();notifyPlayer("Area markers removed");}
        },Component.literal("Delete "+selected.size()+" area marker(s)?"),Component.literal("No blocks or items will be changed.")));
    }
    static void areaAction(BuildShape action){
        if(!hasSelection()){notifyPlayer("Select an area or block first");return;}
        Minecraft mc=Minecraft.getInstance();
        if(held(mc).isEmpty()){notifyPlayer("Hold the tablet to perform this operation");return;}
        var targets=AreaStore.regions();
        mc.setScreen(new net.minecraft.client.gui.screens.ConfirmScreen(ok->{
            mc.setScreen(null);
            if(ok&&!held(mc).isEmpty())regions(targets,action==BuildShape.MINE?7:6,MimicCommand.NONE,0,"");
        },Component.literal(action==BuildShape.MINE?"Mine selected natural blocks?":"Reclaim selected nanomaterial?"),
            Component.literal(action==BuildShape.MINE?"Normal blocks will be mined with vanilla drops. Nanomaterial and containers are skipped.":"Only nanomaterial will be reclaimed. The area marker remains.")));
    }
    static void mimic(boolean reset){
        if(!hasSelection()){notifyPlayer("Select an area or block first");return;}
        Minecraft mc=Minecraft.getInstance();
        if(held(mc).isEmpty()){notifyPlayer("Hold the tablet to perform this operation");return;}
        var targets=AreaStore.regions();sampling=false;
        if(reset){
            regions(targets,1,MimicCommand.NONE,0,"");mc.setScreen(null);
        }else mc.setScreen(new MimicPalette(targets));
    }
    private static void clickSelect(Minecraft mc,boolean multi,boolean remove){
        Vec3 eye=mc.player.getEyePosition(),end=eye.add(mc.player.getLookAngle().scale(24));
        HitResult hit=mc.player.pick(24,1f,false);
        double limit=hit.getType()==HitResult.Type.BLOCK?eye.distanceTo(hit.getLocation()):24;
        if(unlocked(ResearchProject.BLUEPRINTS)&&!multi&&!Screen.hasShiftDown()&&BlueprintLibrary.hit(eye,end,limit)){
            if(remove){BlueprintLibrary.cancel();return;}
            mc.setScreen(new BlueprintAdjustScreen(ToolWheel.Page.ACTIONS));return;
        }
        // Sneak-select bypasses areas so individual blocks within an area can be selected.
        AreaStore.Area area=mc.player.isShiftKeyDown()?null:AreaStore.pick(eye,end,limit);
        if(remove){if(area!=null){AreaStore.remove(area);notifyPlayer(area.name()+" deleted | Ctrl+Z: undo");}return;}
        if(multi){
            if(area!=null)AreaStore.toggle(area);
            else if(hit instanceof BlockHitResult b&&hit.getType()==HitResult.Type.BLOCK)AreaStore.toggleBlock(b.getBlockPos());
            notifyPlayer(AreaStore.summary());return;
        }
        if(area!=null){if(!AreaStore.isSelected(area))AreaStore.select(area);}
        else if(hit instanceof BlockHitResult b&&hit.getType()==HitResult.Type.BLOCK){if(!AreaStore.selectedBlocks.contains(b.getBlockPos()))AreaStore.selectBlock(b.getBlockPos().immutable());}
        else{AreaStore.clear();notifyPlayer("No area or block selected");return;}
        mc.setScreen(new ToolWheel(ToolWheel.Page.ACTIONS));
    }
    private static void mineHeld(Minecraft mc){
        if(mc.player==null||mc.player.tickCount<nextMineTick)return;
        nextMineTick=mc.player.tickCount+10;
        BlockPos pos=target(mc);if(pos!=null&&!mc.level.getBlockState(pos).isAir())send(BuildShape.MINE_SINGLE,pos,pos);
    }
    private static void send(BuildShape shape,BlockPos a,BlockPos b){
        if(!BuildShape.validBounds(a,b)||blocks(shape,a,b).size()>BuildShape.MAX_BLOCKS){
            notifyPlayer("Area too large: 24 blocks per axis / 4,096 voxels");return;
        }
        if(inventoryPlacement()){
            Minecraft mc=Minecraft.getInstance();if(InventoryPlacement.count(mc.player,inventoryItem)<=0){notifyPlayer("Choose an available block in Placement");return;}
            PacketDistributor.sendToServer(new InventoryPlaceCommand(inventoryItem,shape.ordinal(),a,b,speed,hollowEnabled()&&shape.hollowable(),inventoryFace));return;
        }
        if(!shape.removing())noteBuild();PacketDistributor.sendToServer(new AreaCommand(shape.ordinal(),a,b,speed,hollowEnabled()&&shape.hollowable(),autoGather,destructiveBuild()));
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){
        Minecraft mc=Minecraft.getInstance();
        if(world!=mc.level){TabletSession.reset();LogisticsScreen.cancelSelection();world=mc.level;miningHeld=false;nextMineTick=0;BlueprintLibrary.reset();anchor=null;sampling=false;tool=BuildShape.SINGLE;placement=BuildShape.SINGLE;miningShape=BuildShape.MINE_SINGLE;inventoryMode=false;destructive=false;inventoryItem=null;inventoryShape=BuildShape.SINGLE;ToolWheel.resetPage();undoOrder.clear();debugProperties.clear();captured=false;freeAim=false;movementSent=false;movementEnabled=false;lastInput=-1;lastInputTick=-100;}
        AreaStore.sync(mc);BlueprintLibrary.tickUpload();
        boolean holding=!held(mc).isEmpty();
        boolean carrying=ControllerItem.hasProgram(mc.player,ResearchProject.MOVEMENT);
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
        if(!holding||mc.screen!=null){anchor=null;freeAim=false;miningHeld=false;}
        if(miningHeld&&tool==BuildShape.MINE_SINGLE&&mc.screen==null&&holding){
            if(GLFW.glfwGetMouseButton(mc.getWindow().getWindow(),GLFW.GLFW_MOUSE_BUTTON_RIGHT)==GLFW.GLFW_PRESS)mineHeld(mc);else miningHeld=false;
        }
        if(!holding)sampling=false;
        if(!unlocked(ResearchProject.GATHER))autoGather=false;
        if(!unlocked(ResearchProject.BUILD_HOLLOW))hollow=false;
        if(holding&&!toolUnlocked()&&canUse(BuildShape.SINGLE,false)){selectTool(BuildShape.SINGLE);captured=false;}
        if(holding&&!canUse(placement,false))placement=BuildShape.SINGLE;
        if(holding&&!canUse(inventoryShape,true))inventoryShape=BuildShape.SINGLE;
        LegRenderer.tick();SwarmRenderer.tick();TransportRenderer.tick();MimicVisuals.tick();OreLocatorClient.tick();
        while(BLUEPRINT_ROTATE.consumeClick())if(holding&&toolUnlocked()&&mc.screen==null&&tool==BuildShape.BLUEPRINT_PLACE)BlueprintLibrary.rotateAim(Screen.hasShiftDown()?-1:1);
        while(MOVEMENT.consumeClick())if(carrying&&mc.screen==null)toggleMovement();
        while(SELECT_TOOL.consumeClick())if(holding&&mc.screen==null){if(unlocked(ResearchProject.BUILD)){selectTool(BuildShape.SELECT);notifyPlayer("Select tool | Ctrl+left: multi-select");}else LogisticsScreen.beginConnectionSelection(mc);}
        while(MENU.consumeClick())if(holding&&mc.screen==null){boolean drafting=LogisticsScreen.selecting();if(drafting)mc.setScreen(LogisticsScreen.finishSelection(mc));else{LogisticsScreen.cancelSelection();TabletSession.reopen(mc);}}
        while(DELETE.consumeClick())if(holding&&mc.screen==null)delete();
        while(CLEAR.consumeClick())if(holding&&mc.screen==null){anchor=null;sampling=false;freeAim=false;AreaStore.clear();notifyPlayer("Selection cleared (areas retained)");}
    }
    @SubscribeEvent public static void undoKey(InputEvent.Key event){
        Minecraft mc=Minecraft.getInstance();
        if(event.getKey()==GLFW.GLFW_KEY_Z&&event.getAction()==GLFW.GLFW_PRESS&&(event.getModifiers()&GLFW.GLFW_MOD_CONTROL)!=0&&mc.screen==null&&!held(mc).isEmpty()&&toolUnlocked()){
            anchor=null;freeAim=false;
            if(!undoOrder.isEmpty()&&undoOrder.removeLast()){if(AreaStore.undo())notifyPlayer("Undid area selection/edit");}
            else PacketDistributor.sendToServer(new ControlCommand(2));
        }
    }
    @SubscribeEvent public static void mouse(InputEvent.MouseButton.Pre event){
        if(OreLocatorClient.mouse(event))return;
        Minecraft mc=Minecraft.getInstance();
        if(mc.screen==null&&!held(mc).isEmpty()&&LogisticsScreen.selecting()){
            if(LogisticsScreen.waypointSelection()){
                if(event.getButton()==GLFW.GLFW_MOUSE_BUTTON_RIGHT){event.setCanceled(true);if(event.getAction()==GLFW.GLFW_RELEASE)LogisticsScreen.capture(mc);}
                if(event.getButton()==GLFW.GLFW_MOUSE_BUTTON_LEFT){event.setCanceled(true);if(event.getAction()==GLFW.GLFW_PRESS)LogisticsScreen.undoWaypoint();}
                return;
            }
            if(event.getButton()==GLFW.GLFW_MOUSE_BUTTON_RIGHT&&Screen.hasShiftDown()){event.setCanceled(true);if(event.getAction()==GLFW.GLFW_PRESS)LogisticsScreen.capture(mc);}return;
        }
        if(!toolUnlocked())return;
        if(mc.screen==null&&!held(mc).isEmpty()&&tool==BuildShape.BLUEPRINT_PLACE&&event.getButton()==GLFW.GLFW_MOUSE_BUTTON_LEFT){
            event.setCanceled(true);if(event.getAction()==GLFW.GLFW_PRESS)BlueprintLibrary.cancelAim();return;
        }
        if(mc.screen==null&&!held(mc).isEmpty()&&inventoryPlacement()&&event.getButton()==GLFW.GLFW_MOUSE_BUTTON_LEFT){
            event.setCanceled(true);if(event.getAction()==GLFW.GLFW_PRESS){anchor=null;freeAim=false;PacketDistributor.sendToServer(new ControlCommand(6));notifyPlayer("Placement cancelled");}return;
        }
        if(mc.screen==null&&!held(mc).isEmpty()&&tool.mining()&&event.getButton()==GLFW.GLFW_MOUSE_BUTTON_LEFT){
            event.setCanceled(true);
            if(event.getAction()==GLFW.GLFW_PRESS){anchor=null;freeAim=false;miningHeld=false;PacketDistributor.sendToServer(new ControlCommand(3));notifyPlayer("Mining cancelled");}
            return;
        }
        if(mc.screen==null&&!held(mc).isEmpty()&&tool==BuildShape.ROTATE&&debugStick&&event.getButton()==GLFW.GLFW_MOUSE_BUTTON_LEFT){
            event.setCanceled(true);
            if(event.getAction()==GLFW.GLFW_PRESS&&!mc.player.isSpectator())debugClick(mc,target(mc),true,Screen.hasShiftDown());
            return;
        }
        if(mc.screen==null&&!held(mc).isEmpty()&&tool==BuildShape.SELECT&&event.getButton()==GLFW.GLFW_MOUSE_BUTTON_LEFT&&Screen.hasControlDown()){
            event.setCanceled(true);if(event.getAction()==GLFW.GLFW_PRESS)clickSelect(mc,true,false);return;
        }
        if(event.getButton()!=GLFW.GLFW_MOUSE_BUTTON_RIGHT)return;
        if(event.getAction()==GLFW.GLFW_RELEASE&&captured){
            captured=false;miningHeld=false;
            if(mc.screen==null)event.setCanceled(true);
            if(mc.screen==null&&!held(mc).isEmpty()&&anchor!=null){
                BlockPos end=target(mc);
                if(end!=null){
                    if(tool==BuildShape.BLUEPRINT_CAPTURE){BlueprintScreen.capture(anchor,end,ToolWheel.Page.BLUEPRINTS);}
                    else if(tool==BuildShape.AREA){
                        if(BuildShape.validBounds(anchor,end)&&BuildShape.SOLID.blocks(anchor,end).size()<=BuildShape.MAX_BLOCKS){
                            AreaStore.Area a=AreaStore.add(anchor,end);notifyPlayer(a==null?"Area limit reached (128)":a.name()+" saved: "+a.dimensions()+" blocks");
                        }else notifyPlayer("Area too large");
                    }else send(tool,anchor,end);
                }
            }
            anchor=null;freeAim=false;return;
        }
        if(mc.screen!=null||held(mc).isEmpty()||mc.player.isSpectator() )return;
        if(event.getAction()!=GLFW.GLFW_PRESS)return;
        if(mc.hitResult instanceof BlockHitResult hit&&mc.level!=null){var core=mc.level.getBlockState(hit.getBlockPos()).getBlock();if(core==Industry.coreBlock(false)||core==Industry.coreBlock(true)||core==Industry.researchBlock())return;}
        event.setCanceled(true);captured=true;
        if(tool==BuildShape.SELECT){clickSelect(mc,false,Screen.hasControlDown());return;}
        BlockPos pos=target(mc);if(pos==null)return;
        if(inventoryPlacement()){
            HitResult hit=mc.player.pick(24,1f,false);inventoryFace=hit instanceof BlockHitResult bh&&hit.getType()==HitResult.Type.BLOCK?bh.getDirection():net.minecraft.core.Direction.UP;
        }
        if(tool==BuildShape.MINE_SINGLE){miningHeld=true;nextMineTick=0;mineHeld(mc);return;}
        if(tool==BuildShape.BLUEPRINT_PLACE){BlueprintLibrary.place(pos);return;}
        if(tool.appearanceTool()){useAppearanceTool(pos,mc.player.isShiftKeyDown());return;}
        if(!tool.drag()){send(tool,pos,pos);return;}
        anchor=pos;
        depth=Math.clamp(mc.player.getEyePosition().distanceTo(Vec3.atCenterOf(pos)),2.,24.);
    }
    @SubscribeEvent public static void scroll(InputEvent.MouseScrollingEvent event){
        Minecraft mc=Minecraft.getInstance();
        if(mc.screen==null&&LogisticsScreen.waypointSelection()&&event.getScrollDeltaY()!=0){LogisticsScreen.scrollWaypoint(event.getScrollDeltaY());event.setCanceled(true);return;}
        if(mc.screen!=null||held(mc).isEmpty()||event.getScrollDeltaY()==0||!toolUnlocked()||LogisticsScreen.selecting())return;
        // An in-progress drag retains depth adjustment, even while sneaking.
        if(anchor!=null){depth=Math.clamp(depth+event.getScrollDeltaY(),2.,24.);freeAim=true;event.setCanceled(true);return;}
        if(!Screen.hasShiftDown()||miningHeld||captured)return;
        int delta=event.getScrollDeltaY()>0?-1:1;
        if(inventoryPlacement())selectInventoryTool(cycle(inventoryShape,unlockedShapes(true),delta));
        else if(tool.placement())selectTool(cycle(placement,unlockedShapes(false),delta));
        else if(tool.mining())selectTool(cycle(miningShape,MINE_SHAPES,delta));
        else if(tool==BuildShape.BLUEPRINT_PLACE){BlueprintLibrary.rotateAim(delta);event.setCanceled(true);return;}
        else return;
        event.setCanceled(true);
        notifyPlayer((inventoryPlacement()?"Place: ":"Tool: ")+(hollowEnabled()&&tool.hollowable()?"Hollow ":"")+tool.label);
    }
    @EventBusSubscriber(modid=GrayMatter.ID,value=Dist.CLIENT,bus=EventBusSubscriber.Bus.MOD)
    public static final class ModEvents {
        @SubscribeEvent public static void keys(RegisterKeyMappingsEvent event){event.register(MENU);event.register(DELETE);event.register(CLEAR);event.register(MOVEMENT);event.register(SELECT_TOOL);event.register(BLUEPRINT_ROTATE);}
    }
}



