package com.ronecfrost.graymatter.client;

import com.ronecfrost.graymatter.*;
import java.util.List;
import java.util.ArrayList;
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
import net.neoforged.neoforge.client.event.*;

@EventBusSubscriber(modid=GrayMatter.ID,value=Dist.CLIENT)
public final class ClientEvents {
    private static void hudText(GuiGraphics g,Minecraft mc,String label,int x,int y,int w,int color){
        g.drawString(mc.font,mc.font.plainSubstrByWidth(label,Math.max(1,w)),x,y,color,false);
    }
    @SubscribeEvent public static void hud(RenderGuiEvent.Post event){
        Minecraft mc=Minecraft.getInstance();
        if(mc.player==null||mc.options.hideGui||mc.screen!=null)return;
        GuiGraphics g=event.getGuiGraphics();
        OreLocatorClient.hud(g);
        if(SwarmConfig.SHOW_COUNT.get()){
            String count="Nanite grains: "+SwarmRenderer.count()+" / "+SwarmConfig.MAX_GRAINS.get();
            g.drawString(mc.font,count,g.guiWidth()-mc.font.width(count)-8,8,TechUi.ACCENT,true);
        }
        ItemStack ctl=ControllerClient.held(mc),held=mc.player.getMainHandItem();
        if(!(held.getItem() instanceof ReservoirItem))held=mc.player.getOffhandItem();
        boolean storage=held.getItem() instanceof ReservoirItem;
        int x=8,y=8,w=Math.min(242,Math.max(90,g.guiWidth()-16)),inner=w-16;
        String menuKey=ControllerClient.MENU.getTranslatedKeyMessage().getString(),
            moveKey=ControllerClient.MOVEMENT.getTranslatedKeyMessage().getString();
        if(ctl.isEmpty()&&!storage){
            if(ControllerClient.movementEnabled&&Supplies.hasController(mc.player)){
                TechUi.panel(g,x,y,w,38);
                hudText(g,mc,"NANOTUBE MOVEMENT",x+8,y+6,inner,TechUi.ACCENT);
                hudText(g,mc,moveKey+": disable | "+menuKey+": apps",x+8,y+19,inner,TechUi.TEXT);
            }
            return;
        }
        if(ctl.isEmpty()){
            TechUi.panel(g,x,y,w,45);
            hudText(g,mc,"NANITE RESERVOIR",x+8,y+5,inner,TechUi.ACCENT);
            hudText(g,mc,ReservoirItem.describe(held),x+8,y+17,inner,TechUi.TEXT);
            if(ReservoirItem.amount(held)!=Long.MAX_VALUE)TechUi.meter(g,x+8,y+32,inner,8,ReservoirItem.amount(held),ReservoirItem.CAPACITY,TechUi.ACCENT,false);
            return;
        }
        TechUi.panel(g,x,y,w,105);
        boolean creative=((ControllerItem)ctl.getItem()).unlocksAllPrograms();
        int charge=ControllerItem.energy(ctl);
        String power=creative?"UNLIMITED":fmt(charge)+" FE";
        hudText(g,mc,"TABLET",x+8,y+5,inner,TechUi.ACCENT);
        g.drawString(mc.font,power,x+w-8-mc.font.width(power),y+5,creative?TechUi.ACCENT:charge>0?TechUi.TEXT:TechUi.RED,false);
        TechUi.meter(g,x+8,y+17,inner,8,charge,ControllerItem.CAPACITY,charge>0?TechUi.BLUE:TechUi.RED,false);
        hudText(g,mc,"Nanites: "+Supplies.display(mc.player),x+8,y+32,inner,TechUi.TEXT);
        if(LogisticsScreen.selecting()||!ControllerClient.toolUnlocked()){
            hudText(g,mc,LogisticsScreen.selecting()?(LogisticsScreen.machineSelection()?"MACHINES / PLACEMENT":"LOGISTICS / SELECT ENDPOINT"):"No active fabrication program",x+8,y+50,inner,TechUi.ACCENT);
            hudText(g,mc,LogisticsScreen.selecting()?LogisticsScreen.selectionHelp():menuKey+": open tablet",x+8,y+68,inner,TechUi.TEXT);
            return;
        }
        BuildShape shape=ControllerClient.tool;
        String mode=ControllerClient.inventoryPlacement()?"PLACE  /  ":shape.placement()?"BUILD  /  ":shape.mining()?"MINE  /  ":"";
        String active=mode+(shape.hollowable()&&ControllerClient.hollowEnabled()?"Hollow ":"")+shape.label;
        TechUi.strip(g,x+7,y+44,w-14,15,true);
        hudText(g,mc,active,x+10,y+48,inner-5,TechUi.ACCENT);
        BlockPos a=ControllerClient.anchor,b=ControllerClient.target(mc);
        String detail,action;
        if(a!=null&&b!=null){
            List<BlockPos> blocks=ControllerClient.blocks(shape,a,b);int n=blocks.size();
            boolean valid=BuildShape.validBounds(a,b)&&n<=BuildShape.MAX_BLOCKS;
            detail=valid?(shape==BuildShape.MINE_PLANE&&n>0?AreaStore.dimensions(blocks.getFirst(),blocks.getLast()):AreaStore.dimensions(a,b))+" | "+n+" voxels":"Selection exceeds limits";
            action=ControllerClient.inventoryPlacement()?"Stock "+InventoryPlacement.count(mc.player,ControllerClient.inventoryItem)+" | Release to place":shape.mining()?"Release: mine | L-click: cancel":"Scroll: depth | Release: apply";
        }else{
            detail=ControllerClient.inventoryPlacement()?ControllerClient.inventoryLabel()+" | "+InventoryPlacement.count(mc.player,ControllerClient.inventoryItem)+" available":
                shape==BuildShape.MIMIC?ControllerClient.brushName+" / "+(ControllerClient.brushRotation*90)+"°":
                shape==BuildShape.ROTATE?(ControllerClient.debugStick?ControllerClient.debugLabel(mc):ControllerClient.stateBrushLabel()):
                shape==BuildShape.UNMIMIC?"Restore silver nanomaterial":
                shape==BuildShape.SELECT?"Ctrl+L: add | Ctrl+Shift+L: block":
                shape==BuildShape.AREA?"Drag to save an area":
                shape.mining()?"Auto gather: "+(ControllerClient.autoGather?"ON":"OFF"):
                shape==BuildShape.BLUEPRINT_CAPTURE?"Drag to save blueprint":
                shape==BuildShape.BLUEPRINT_PLACE&&BlueprintLibrary.active!=null?BlueprintLibrary.active.name()+" | "+BlueprintLibrary.turns*90+"°":
                ControllerClient.destructiveBuild()?"Replace ON: mine conflicting blocks":"Right-click / drag to use tool";
            action=ControllerClient.inventoryPlacement()||shape.placement()||shape.mining()?"Shift+scroll: switch shape":
                shape==BuildShape.BLUEPRINT_PLACE?"Shift+scroll: rotate | R-click: place":
                shape==BuildShape.ROTATE&&ControllerClient.debugStick?"L: property | R: value | Shift: reverse":
                ControllerClient.hasSelection()?AreaStore.summary():ControllerClient.SELECT_TOOL.getTranslatedKeyMessage().getString()+": select | Ctrl+Z: undo";
        }
        hudText(g,mc,detail,x+8,y+63,inner,TechUi.TEXT);
        hudText(g,mc,action,x+8,y+75,inner,TechUi.MUTED);
        g.fill(x+7,y+87,x+w-7,y+88,TechUi.EDGE);
        hudText(g,mc,menuKey+": apps | "+moveKey+": legs "+(ControllerClient.movementEnabled?"ON":"OFF"),x+8,y+92,inner,ControllerClient.movementEnabled?TechUi.ACCENT:TechUi.MUTED);
    }
    private static String fmt(int n){return String.format(java.util.Locale.ROOT,"%,d",n);}
    @SubscribeEvent public static void cancelHighlight(RenderHighlightEvent.Block event){
        if(!ControllerClient.held(Minecraft.getInstance()).isEmpty()&&ControllerClient.toolUnlocked()&&!LogisticsScreen.selecting())event.setCanceled(true);
    }
    private static AABB bounds(BlockPos a,BlockPos b){
        return new AABB(Math.min(a.getX(),b.getX()),Math.min(a.getY(),b.getY()),Math.min(a.getZ(),b.getZ()),
            Math.max(a.getX(),b.getX())+1,Math.max(a.getY(),b.getY())+1,Math.max(a.getZ(),b.getZ())+1);
    }
    @SubscribeEvent public static void preview(RenderLevelStageEvent event){
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS)return;
        LegRenderer.render(event);SwarmRenderer.render(event);TransportRenderer.render(event);
        Minecraft mc=Minecraft.getInstance();
        if(mc.level==null||mc.options.hideGui)return;
        OreLocatorClient.render(event);
        boolean holding=!ControllerClient.held(mc).isEmpty();
        if(BlueprintLibrary.staged!=null&&Supplies.hasController(mc.player)&&!(holding&&ControllerClient.tool==BuildShape.BLUEPRINT_PLACE&&BlueprintLibrary.repositioning)){
            var staged=BlueprintLibrary.staged;BlueprintRenderer.render(event,staged.origin(),staged.plan(),true);
        }
        if(holding&&ControllerItem.hasNetwork(mc.player,ControllerClient.held(mc))){
            var draft=LogisticsScreen.heldDraft(mc);var outlines=new ArrayList<SelectionXray.Outline>();
            for(var endpoint:draft.inputs())outlines.add(new SelectionXray.Outline(faceBox(endpoint.pos(),endpoint.face()),.15f,1f,.35f,.95f,false));
            for(var endpoint:draft.outputs())outlines.add(new SelectionXray.Outline(faceBox(endpoint.pos(),endpoint.face()),.15f,.65f,1f,.95f,false));
            if(!draft.waypoints().isEmpty()||LogisticsScreen.waypointSelection()){
                var points=new ArrayList<Vec3>();if(draft.source()!=null)points.add(Vec3.atCenterOf(draft.source().relative(draft.sourceFace())));
                for(var node:draft.waypoints()){points.add(Vec3.atCenterOf(node));outlines.add(new SelectionXray.Outline(new AABB(node).inflate(-.25),1f,.8f,.25f,.95f,false));}
                if(LogisticsScreen.waypointSelection()){
                    var target=LogisticsScreen.waypointTarget(mc);points.add(Vec3.atCenterOf(target));outlines.add(new SelectionXray.Outline(new AABB(target).inflate(-.12),1f,.95f,.5f,.95f,false));
                }
                if(draft.output()!=null)points.add(Vec3.atCenterOf(draft.output().relative(draft.outputFace())));
                SelectionXray.path(event.getPoseStack().last().pose(),event.getCamera().getPosition(),points);
            }
            SelectionXray.render(event.getPoseStack().last().pose(),event.getCamera().getPosition(),outlines);
        }
        if(holding&&!ConnectionSelectorScreen.highlights(mc).isEmpty()){
            var selected=new ArrayList<SelectionXray.Outline>();
            for(var pos:ConnectionSelectorScreen.highlights(mc))if(pos.distSqr(mc.player.blockPosition())<=128*128)selected.add(new SelectionXray.Outline(new AABB(pos).inflate(.015),.9f,.8f,.25f,.85f,false));
            SelectionXray.render(event.getPoseStack().last().pose(),event.getCamera().getPosition(),selected);
        }
        if(holding&&LogisticsScreen.machineSelection()){
            var target=LogisticsScreen.machineTarget(mc);
            if(target!=null){var state=mc.level.getBlockState(target);boolean valid=ConstructionSpace.open(state)||state.is(GrayMatter.PUMP.get())||state.is(GrayMatter.MATERIAL.get());
                SelectionXray.render(event.getPoseStack().last().pose(),event.getCamera().getPosition(),List.of(new SelectionXray.Outline(new AABB(target),valid?.15f:1f,valid?1f:.25f,.4f,.9f,false)));}
        }
        if(!holding||!ControllerClient.toolUnlocked()||LogisticsScreen.selecting())return;
        var buffer=mc.renderBuffers().bufferSource();
        var pose=event.getPoseStack();Vec3 cam=event.getCamera().getPosition();
        List<SelectionXray.Outline> xray=new ArrayList<>();
        for(AreaStore.Area area:AreaStore.areas){
            if(area.box().getCenter().distanceToSqr(cam)>128*128)continue;
            boolean selected=AreaStore.isSelected(area);
            if(selected)xray.add(new SelectionXray.Outline(area.box(),1f,.8f,.25f,.7f,true));
            AABB box=area.box().inflate(.006).move(-cam.x,-cam.y,-cam.z);
            LevelRenderer.renderLineBox(pose,buffer.getBuffer(RenderType.lines()),box,selected?1f:.65f,selected?.8f:.45f,selected?.25f:1f,selected?1f:.65f);
        }
        for(BlockPos selected:AreaStore.selectedBlocks){
            xray.add(new SelectionXray.Outline(new AABB(selected),1f,.8f,.25f,.7f,false));
            AABB box=new AABB(selected).inflate(.008).move(-cam.x,-cam.y,-cam.z);
            LevelRenderer.renderLineBox(pose,buffer.getBuffer(RenderType.lines()),box,1f,.8f,.25f,1f);
        }
        BlockPos b=ControllerClient.target(mc);
        if(b!=null&&ControllerClient.tool==BuildShape.BLUEPRINT_PLACE&&BlueprintLibrary.active!=null){
            if(BlueprintLibrary.staged==null||BlueprintLibrary.repositioning)BlueprintRenderer.render(event,b,BlueprintLibrary.aimed(),false);
        }else if(b!=null&&ControllerClient.tool!=BuildShape.SELECT&&!ControllerClient.sampling){
            BlockPos a=ControllerClient.anchor==null?b:ControllerClient.anchor;
            BuildShape shape=ControllerClient.tool;
            List<BlockPos> positions=ControllerClient.blocks(shape,a,b);
            boolean valid=BuildShape.validBounds(a,b)&&positions.size()<=BuildShape.MAX_BLOCKS&&
                (shape==BuildShape.AREA||shape==BuildShape.BLUEPRINT_CAPTURE||shape.appearanceTool()||shape.removing()||Supplies.total(mc.player)>0);
            if(ControllerClient.inventoryPlacement())valid&=InventoryPlacement.count(mc.player,ControllerClient.inventoryItem)>0;
            boolean removing=shape.removing()||ControllerClient.destructiveBuild();
            float red=valid?(removing?1f:.25f):1f,green=valid?(removing?.55f:.9f):.2f,blue=valid&&!removing?1f:.2f;
            if(ControllerClient.anchor!=null&&(shape.mining()||shape==BuildShape.AREA||shape==BuildShape.BLUEPRINT_CAPTURE||ControllerClient.inventoryPlacement())){
                // Use the actual generated shape, particularly the projected plane, rather than raw drag corners.
                AABB cage=bounds(a,b);
                if(valid&&!positions.isEmpty()){
                    int minX=Integer.MAX_VALUE,minY=Integer.MAX_VALUE,minZ=Integer.MAX_VALUE,maxX=Integer.MIN_VALUE,maxY=Integer.MIN_VALUE,maxZ=Integer.MIN_VALUE;
                    for(BlockPos p:positions){minX=Math.min(minX,p.getX());minY=Math.min(minY,p.getY());minZ=Math.min(minZ,p.getZ());maxX=Math.max(maxX,p.getX());maxY=Math.max(maxY,p.getY());maxZ=Math.max(maxZ,p.getZ());}
                    cage=new AABB(minX,minY,minZ,maxX+1,maxY+1,maxZ+1);
                }
                xray.add(new SelectionXray.Outline(cage,red,green,blue,.85f,valid));
            }
            if(positions.size()>512||!valid){
                AABB box=bounds(a,b).inflate(.004).move(-cam.x,-cam.y,-cam.z);
                LevelRenderer.renderLineBox(pose,buffer.getBuffer(RenderType.lines()),box,red,green,blue,.95f);
            }else for(BlockPos pos:positions){
                boolean ok=shape==BuildShape.AREA||shape==BuildShape.BLUEPRINT_CAPTURE||(shape==BuildShape.ROTATE||shape==BuildShape.UNMIMIC?mc.level.getBlockState(pos).is(GrayMatter.MIMIC.get()):shape.mining()?!mc.level.getBlockState(pos).isAir()&&!NaniteBlock.isMaterial(mc.level.getBlockState(pos)):shape==BuildShape.MIMIC||shape.removing()?NaniteBlock.isMaterial(mc.level.getBlockState(pos)):ControllerClient.destructiveBuild()||ConstructionSpace.open(mc.level.getBlockState(pos)));
                float rr=ok?red:1f,gg=ok?green:.18f,bb=ok?blue:.18f;
                AABB box=new AABB(pos).inflate(.002).move(-cam.x,-cam.y,-cam.z);
                if(positions.size()<=64)DebugRenderer.renderFilledBox(pose,buffer,box.minX,box.minY,box.minZ,box.maxX,box.maxY,box.maxZ,rr,gg,bb,.12f);
                LevelRenderer.renderLineBox(pose,buffer.getBuffer(RenderType.lines()),box,rr,gg,bb,.85f);
            }
        }
        buffer.endBatch();
        SelectionXray.render(pose.last().pose(),cam,xray);
    }
    @EventBusSubscriber(modid=GrayMatter.ID,value=Dist.CLIENT,bus=EventBusSubscriber.Bus.MOD)
    public static final class ModEvents {
        @SubscribeEvent public static void menus(RegisterMenuScreensEvent event){MachineMenu.MENUS.forEach((kind,type)->{if(kind==Industry.Kind.RESEARCH)event.register(type.get(),ResearchScreen::new);else event.register(type.get(),MachineScreen::new);});event.register(MachineMenu.RECOVERY.get(),MachineScreen::new);}
        @SubscribeEvent public static void renderers(EntityRenderersEvent.RegisterRenderers event){event.registerBlockEntityRenderer(GrayMatter.MIMIC_ENTITY.get(),MimicRenderer::new);}
        @SubscribeEvent public static void models(ModelEvent.ModifyBakingResult event){
            var id=net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(GrayMatter.ID,"mimic_nanomaterial");
            event.getModels().replaceAll((key,model)->key.id().equals(id)?new MimicBakedModel(model):model);
        }
        @SubscribeEvent public static void colors(RegisterColorHandlersEvent.Block event){
            var colors=event.getBlockColors();
            event.register((state,level,pos,tint)->{
                if(level!=null&&pos!=null&&level.getBlockEntity(pos) instanceof MimicEntity e&&!NaniteBlock.isMaterial(e.appearance()))
                    return colors.getColor(e.appearance(),level,pos,tint);
                return -1;
            },GrayMatter.MIMIC.get());
        }
        @SubscribeEvent public static void particles(RegisterParticleProvidersEvent event){event.registerSpriteSet(GrayMatter.SWARM.get(),NaniteParticle.Provider::new);event.registerSpriteSet(GrayMatter.FAST_SWARM.get(),NaniteParticle.Provider::new);event.registerSpriteSet(GrayMatter.TENDRIL.get(),NaniteParticle.Provider::new);}
    }
    private static AABB faceBox(net.minecraft.core.BlockPos p,net.minecraft.core.Direction d){
        double x=p.getX(),y=p.getY(),z=p.getZ(),t=.018;
        return switch(d){
            case DOWN->new AABB(x,y-t,z,x+1,y+t,z+1);
            case UP->new AABB(x,y+1-t,z,x+1,y+1+t,z+1);
            case NORTH->new AABB(x,y,z-t,x+1,y+1,z+t);
            case SOUTH->new AABB(x,y,z+1-t,x+1,y+1,z+1+t);
            case WEST->new AABB(x-t,y,z,x+t,y+1,z+1);
            case EAST->new AABB(x+1-t,y,z,x+1+t,y+1,z+1);
        };
    }
}




