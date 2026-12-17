package com.ronecfrost.graymatter.client;

import java.util.*;
import com.ronecfrost.graymatter.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.minecraft.client.gui.GuiGraphics;
import org.lwjgl.glfw.GLFW;

/** Incremental palette-filtered scan of already received client chunks; never requests new chunks. */
final class OreLocatorClient {
    static final int RADIUS=64, MAX_BOXES=8192;
    private static final String[] LABELS={"All Gray Matter ores","Tin","Silver","Molybdenum"};
    private static final int[] COLORS={0xffffff,0x66f2e4,0xe9edf9,0xc692ff};
    private record Section(int x,int y,int z){}
    private record Hit(BlockPos pos,int type){}
    private static ClientLevel world;
    private static boolean enabled, captured, scanning;
    private static int filter,delay;
    private static BlockPos origin;
    private static final ArrayDeque<Section> pending=new ArrayDeque<>();
    private static final ArrayList<Hit> gathering=new ArrayList<>();
    private static List<Hit> snapshot=List.of();
    private static final int[] workingCounts=new int[4];
    private static int[] counts=new int[4];

    private static boolean carrying(Minecraft mc){
        if(mc.player==null)return false;
        var inv=mc.player.getInventory();
        for(int i=0;i<inv.getContainerSize();i++)if(inv.getItem(i).is(GrayMatter.ORE_LOCATOR.get()))return true;
        return false;
    }
    private static boolean allowed(Minecraft mc){return mc.level!=null&&mc.player!=null&&mc.player.isCreative()&&mc.player.isAlive()&&carrying(mc);}
    private static void clear(){
        enabled=false;scanning=false;pending.clear();gathering.clear();snapshot=List.of();
        counts=new int[4];Arrays.fill(workingCounts,0);origin=null;delay=0;
    }
    static boolean mouse(InputEvent.MouseButton.Pre event){
        if(event.getButton()!=GLFW.GLFW_MOUSE_BUTTON_RIGHT)return false;
        if(event.getAction()==GLFW.GLFW_RELEASE&&captured){captured=false;event.setCanceled(true);return true;}
        Minecraft mc=Minecraft.getInstance();
        if(mc.screen!=null||mc.player==null||event.getAction()!=GLFW.GLFW_PRESS)return false;
        if(!mc.player.getMainHandItem().is(GrayMatter.ORE_LOCATOR.get())&&
            !(mc.player.getMainHandItem().isEmpty()&&mc.player.getOffhandItem().is(GrayMatter.ORE_LOCATOR.get())))return false;
        captured=true;event.setCanceled(true);
        if(!mc.player.isCreative()){
            clear();mc.player.displayClientMessage(Component.literal("Ore Locator requires Creative mode"),true);return true;
        }
        if(world!=mc.level){clear();world=mc.level;}
        if(mc.player.isShiftKeyDown()){
            filter=(filter+1)%LABELS.length;
            mc.player.displayClientMessage(Component.literal("Ore filter: "+LABELS[filter]),true);
        }else{
            if(enabled){clear();mc.player.displayClientMessage(Component.literal("Ore Locator OFF"),true);}
            else{enabled=true;begin(mc);mc.player.displayClientMessage(Component.literal("Ore Locator ON — "+LABELS[filter]),true);}
        }
        return true;
    }
    private static double distanceSection(Section s,BlockPos p){
        double dx=s.x*16+7.5-p.getX(),dy=s.y*16+7.5-p.getY(),dz=s.z*16+7.5-p.getZ();
        return dx*dx+dy*dy+dz*dz;
    }
    private static void begin(Minecraft mc){
        origin=mc.player.blockPosition().immutable();
        gathering.clear();Arrays.fill(workingCounts,0);pending.clear();scanning=true;
        int minY=Math.max(mc.level.getMinBuildHeight(),origin.getY()-RADIUS);
        int maxY=Math.min(mc.level.getMaxBuildHeight()-1,origin.getY()+RADIUS);
        List<Section> jobs=new ArrayList<>();
        for(int x=(origin.getX()-RADIUS)>>4;x<=(origin.getX()+RADIUS)>>4;x++)
            for(int z=(origin.getZ()-RADIUS)>>4;z<=(origin.getZ()+RADIUS)>>4;z++)
                for(int y=minY>>4;y<=maxY>>4;y++)jobs.add(new Section(x,y,z));
        jobs.sort(Comparator.comparingDouble(s->distanceSection(s,origin)));
        pending.addAll(jobs);
    }
    static void tick(){
        Minecraft mc=Minecraft.getInstance();
        if(world!=mc.level){clear();captured=false;world=mc.level;}
        if(!enabled)return;
        if(!allowed(mc)){clear();return;}
        if(!scanning){
            if(--delay<=0||origin.distSqr(mc.player.blockPosition())>=64)begin(mc);
            else return;
        }
        // A bounded number of palette checks and full 4096-block scans each client tick.
        int checked=0,full=0;
        while(!pending.isEmpty()&&checked<48&&full<4){
            Section job=pending.removeFirst();checked++;
            LevelChunk chunk=mc.level.getChunkSource().getChunk(job.x,job.z,ChunkStatus.FULL,false);
            if(chunk==null)continue;
            int index=job.y-(mc.level.getMinBuildHeight()>>4);
            LevelChunkSection[] sections=chunk.getSections();
            if(index<0||index>=sections.length)continue;
            LevelChunkSection section=sections[index];
            if(section.hasOnlyAir()||!section.maybeHas(state->Industry.locatorOreType(state)!=0))continue;
            full++;
            int bx=job.x*16,by=job.y*16,bz=job.z*16;
            for(int y=0;y<16;y++)for(int z=0;z<16;z++)for(int x=0;x<16;x++){
                int dx=bx+x-origin.getX(),dy=by+y-origin.getY(),dz=bz+z-origin.getZ();
                if(dx*dx+dy*dy+dz*dz>RADIUS*RADIUS)continue;
                int type=Industry.locatorOreType(section.getBlockState(x,y,z));
                if(type==0)continue;
                workingCounts[type]++;workingCounts[0]++;
                if(gathering.size()<MAX_BOXES)gathering.add(new Hit(new BlockPos(bx+x,by+y,bz+z),type));
            }
        }
        if(pending.isEmpty()){
            snapshot=List.copyOf(gathering);counts=workingCounts.clone();
            scanning=false;delay=20;
        }
    }
    static void render(RenderLevelStageEvent event){
        Minecraft mc=Minecraft.getInstance();
        if(!enabled||!allowed(mc)||mc.options.hideGui)return;
        BlockPos here=mc.player.blockPosition();
        List<SelectionXray.Outline> outlines=new ArrayList<>();
        // Keep the previous complete snapshot visible during refresh; validate against the live
        // loaded chunk so broken blocks and unloaded chunks never leave phantom highlights.
        for(Hit h:snapshot){
            if(filter!=0&&filter!=h.type||h.pos.distSqr(here)>RADIUS*RADIUS)continue;
            if(!mc.level.hasChunkAt(h.pos)||Industry.locatorOreType(mc.level.getBlockState(h.pos))!=h.type)continue;
            int color=COLORS[h.type];
            outlines.add(new SelectionXray.Outline(new AABB(h.pos).inflate(.008),
                ((color>>16)&255)/255f,((color>>8)&255)/255f,(color&255)/255f,.94f,false));
        }
        SelectionXray.render(event.getPoseStack().last().pose(),event.getCamera().getPosition(),outlines);
    }
    static void hud(GuiGraphics g){
        Minecraft mc=Minecraft.getInstance();
        if(!enabled||!allowed(mc)||mc.options.hideGui)return;
        int x=8,y=g.guiHeight()-67;
        int width=184;
        g.fill(x,y,x+width,y+57,0xc018222a);g.fill(x,y,x+2,y+57,0xff66f2e4);
        g.drawString(mc.font,"ORE LOCATOR | 64 blocks",x+8,y+5,0x9be5e9,false);
        g.drawString(mc.font,LABELS[filter]+(scanning?" (scanning)":""),
            x+8,y+17,0xc5d0d7,false);
        g.drawString(mc.font,"Tin: "+counts[1],x+8,y+29,COLORS[1],false);
        g.drawString(mc.font,"Silver: "+counts[2],x+90,y+29,COLORS[2],false);
        g.drawString(mc.font,"Molybdenum: "+counts[3],x+8,y+41,COLORS[3],false);
        if(counts[0]>MAX_BOXES)g.drawString(mc.font,"Box limit: "+MAX_BOXES,x+8,y-10,0xffc875,true);
    }
}
