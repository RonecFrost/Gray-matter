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
    @SubscribeEvent public static void hud(RenderGuiEvent.Post event){
        Minecraft mc=Minecraft.getInstance();
        if(mc.player==null||mc.options.hideGui)return;
        OreLocatorClient.hud(event.getGuiGraphics());
        if(SwarmConfig.SHOW_COUNT.get()){
            String count="Nanite grains: "+SwarmRenderer.count()+" / "+SwarmConfig.MAX_GRAINS.get();
            var g=event.getGuiGraphics();g.drawString(mc.font,count,g.guiWidth()-mc.font.width(count)-8,8,0x9be5e9,true);
        }
        ItemStack ctl=ControllerClient.held(mc),held=mc.player.getMainHandItem();
        if(!(held.getItem() instanceof ReservoirItem))held=mc.player.getOffhandItem();
        boolean storage=held.getItem() instanceof ReservoirItem;
        if(ctl.isEmpty()&&!storage){
            if(ControllerClient.movementEnabled&&Supplies.hasController(mc.player)){
                GuiGraphics g=event.getGuiGraphics();
                g.fill(8,8,188,36,0xd018222a);g.fill(8,8,10,36,0xff78d4dc);
                g.drawString(mc.font,"Nanite movement active",16,12,0x9be5e9,false);
                g.drawString(mc.font,ControllerClient.MOVEMENT.getTranslatedKeyMessage().getString()+": toggle | "+ControllerClient.MENU.getTranslatedKeyMessage().getString()+": menu",16,24,0xbfcbd0,false);
            }
            return;
        }
        GuiGraphics g=event.getGuiGraphics();int x=8,y=8,w=242,h=ctl.isEmpty()?45:100;
        String amount=storage?ReservoirItem.describe(held):Supplies.display(mc.player);
        g.fill(x,y,x+w,y+h,0xd018222a);g.fill(x,y,x+2,y+h,0xff78d4dc);
        g.drawString(mc.font,ctl.isEmpty()?"GRAY MATTER // RESERVES":"TABLET | "+(((ControllerItem)ctl.getItem()).unlocksAllPrograms()?"Unlimited FE":ControllerItem.energy(ctl)+" FE"),x+8,y+7,0x9be5e9,false);
        g.drawString(mc.font,"Nanites: "+amount,x+8,y+20,0xffffff,false);
        if(storage&&ReservoirItem.amount(held)!=Long.MAX_VALUE){
            int filled=(int)(226*(double)ReservoirItem.amount(held)/ReservoirItem.CAPACITY);
            g.fill(x+8,y+34,x+234,y+38,0xff354650);g.fill(x+8,y+34,x+8+filled,y+38,0xff78d4dc);
        }
        if(!ctl.isEmpty()){
            BuildShape shape=ControllerClient.tool;
            g.drawString(mc.font,(ControllerClient.inventoryPlacement()?"Place: ":"Tool: ")+(shape.hollowable()&&ControllerClient.hollow?"Hollow ":"")+shape.label+"  |  "+ControllerClient.MENU.getTranslatedKeyMessage().getString()+": menu",x+8,y+42,0x9be5e9,false);
            g.drawString(mc.font,"Movement: "+(ControllerClient.movementEnabled?"ON":"OFF")+"  |  "+ControllerClient.MOVEMENT.getTranslatedKeyMessage().getString()+": toggle",x+8,y+82,ControllerClient.movementEnabled?0x9be5e9:0xbfcbd0,false);
            BlockPos a=ControllerClient.anchor,b=ControllerClient.target(mc);
            if(a!=null&&b!=null){
                int n=ControllerClient.blocks(shape,a,b).size();
                boolean valid=BuildShape.validBounds(a,b)&&n<=BuildShape.MAX_BLOCKS;
                g.drawString(mc.font,valid?(shape==BuildShape.MINE_PLANE&&n>0?AreaStore.dimensions(ControllerClient.blocks(shape,a,b).getFirst(),ControllerClient.blocks(shape,a,b).getLast()):AreaStore.dimensions(a,b))+" | "+n+" voxels":"Selection exceeds limits",x+8,y+54,valid?0xffffff:0xff7777,false);
                int stock=InventoryPlacement.count(mc.player,ControllerClient.inventoryItem);
                g.drawString(mc.font,ControllerClient.inventoryPlacement()?"Available: "+stock+" | "+(stock<n?"May run out":"Release: place"):shape.mining()?"Release: mine | Left-click: cancel":"Scroll: adjust depth | Release: apply",x+8,y+66,0xbfcbd0,false);
            }else{
                g.drawString(mc.font,ControllerClient.inventoryPlacement()?mc.font.plainSubstrByWidth(ControllerClient.inventoryLabel()+" | "+InventoryPlacement.count(mc.player,ControllerClient.inventoryItem)+" available",226):shape==BuildShape.MIMIC?"Mimic: "+mc.font.plainSubstrByWidth(ControllerClient.brushName+" / "+(ControllerClient.brushRotation*90)+"°",184):shape==BuildShape.ROTATE?(ControllerClient.debugStick?mc.font.plainSubstrByWidth(ControllerClient.debugLabel(mc),226):"Brush: "+mc.font.plainSubstrByWidth(ControllerClient.stateBrushLabel(),188)):shape==BuildShape.UNMIMIC?"Click to restore silver nanomaterial":shape==BuildShape.SELECT?"Ctrl+L: add | Ctrl+Shift+L: block":shape==BuildShape.AREA?"Drag to save an area":shape==BuildShape.MINE_SINGLE?"Hold to mine | Auto Gather: "+(ControllerClient.autoGather?"ON":"OFF"):shape.mining()?"Drag region | Auto Gather: "+(ControllerClient.autoGather?"ON":"OFF"):shape==BuildShape.BLUEPRINT_CAPTURE?"Drag region to save blueprint":shape==BuildShape.BLUEPRINT_PLACE&&BlueprintLibrary.active!=null?mc.font.plainSubstrByWidth(BlueprintLibrary.active.name()+" | "+BlueprintLibrary.turns*90+"°",226):ControllerClient.destructiveBuild()?"Replace ON: mine conflicting blocks":"Right-click / drag to use tool",x+8,y+54,0xbfcbd0,false);
                g.drawString(mc.font,ControllerClient.inventoryPlacement()?"Right-click / drag | L: cancel":shape==BuildShape.BLUEPRINT_PLACE?ControllerClient.BLUEPRINT_ROTATE.getTranslatedKeyMessage().getString()+": rotate | R-click: position | L: cancel":shape==BuildShape.SELECT&&BlueprintLibrary.staged!=null?"Click hologram to adjust / fabricate":shape==BuildShape.ROTATE&&ControllerClient.debugStick?"L: property | R: value | Shift: reverse":ControllerClient.hasSelection()?AreaStore.summary():ControllerClient.SELECT_TOOL.getTranslatedKeyMessage().getString()+": select | Ctrl+Z: undo",x+8,y+66,0xbfcbd0,false);
            }
        }
    }
    @SubscribeEvent public static void cancelHighlight(RenderHighlightEvent.Block event){
        if(!ControllerClient.held(Minecraft.getInstance()).isEmpty())event.setCanceled(true);
    }
    private static AABB bounds(BlockPos a,BlockPos b){
        return new AABB(Math.min(a.getX(),b.getX()),Math.min(a.getY(),b.getY()),Math.min(a.getZ(),b.getZ()),
            Math.max(a.getX(),b.getX())+1,Math.max(a.getY(),b.getY())+1,Math.max(a.getZ(),b.getZ())+1);
    }
    @SubscribeEvent public static void preview(RenderLevelStageEvent event){
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS)return;
        LegRenderer.render(event);SwarmRenderer.render(event);
        Minecraft mc=Minecraft.getInstance();
        if(mc.level==null||mc.options.hideGui)return;
        OreLocatorClient.render(event);
        boolean holding=!ControllerClient.held(mc).isEmpty();
        if(BlueprintLibrary.staged!=null&&Supplies.hasController(mc.player)&&!(holding&&ControllerClient.tool==BuildShape.BLUEPRINT_PLACE&&BlueprintLibrary.repositioning)){
            var staged=BlueprintLibrary.staged;BlueprintRenderer.render(event,staged.origin(),staged.plan(),true);
        }
        if(!holding)return;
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
                boolean ok=shape==BuildShape.AREA||shape==BuildShape.BLUEPRINT_CAPTURE||(shape==BuildShape.ROTATE||shape==BuildShape.UNMIMIC?mc.level.getBlockState(pos).is(GrayMatter.MIMIC.get()):shape.mining()?!mc.level.getBlockState(pos).isAir()&&!NaniteBlock.isMaterial(mc.level.getBlockState(pos)):shape==BuildShape.MIMIC||shape.removing()?NaniteBlock.isMaterial(mc.level.getBlockState(pos)):ControllerClient.destructiveBuild()||mc.level.getBlockState(pos).isAir());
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
        @SubscribeEvent public static void menus(RegisterMenuScreensEvent event){MachineMenu.MENUS.values().forEach(type->event.register(type.get(),MachineScreen::new));event.register(MachineMenu.RECOVERY.get(),MachineScreen::new);}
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
}

