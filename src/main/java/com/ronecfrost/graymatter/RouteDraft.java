package com.ronecfrost.graymatter;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import java.util.Objects;

/** Saved on the physical tablet, independently for each linked core. Slots are capability-relative. */
public record RouteDraft(BlockPos source,Direction sourceFace,BlockPos output,Direction outputFace,String filter,int batch,int target,int reserve,boolean tube,int speed,boolean request,int sourceSlot,int outputSlot,int editingId,String name,int folder){
    public static final RouteDraft EMPTY=new RouteDraft(null,Direction.UP,null,Direction.UP,"*",16,0,0,false,40,false,-1,-1,0,"",0);
    public RouteDraft toggle(boolean input,BlockPos pos,Direction face){
        if(input)return new RouteDraft(pos.equals(source)?null:pos,face,output,outputFace,filter,batch,target,reserve,tube,speed,request,-1,outputSlot,editingId,name,folder);
        return new RouteDraft(source,sourceFace,pos.equals(output)?null:pos,face,filter,batch,target,reserve,tube,speed,request,sourceSlot,-1,editingId,name,folder);
    }
    public RouteDraft slot(boolean input,Direction face,int slot){
        return input?new RouteDraft(source,face,output,outputFace,filter,batch,target,reserve,tube,speed,request,slot,outputSlot,editingId,name,folder):new RouteDraft(source,sourceFace,output,face,filter,batch,target,reserve,tube,speed,request,sourceSlot,slot,editingId,name,folder);
    }
    public RouteDraft filter(String item){return settings(item,batch,target,reserve,tube,speed,request);}
    public RouteDraft settings(String filter,int batch,int target,int reserve,boolean tube,int speed,boolean request){return new RouteDraft(request?null:source,sourceFace,output,outputFace,filter,batch,target,reserve,request?false:tube,speed,request,request?-1:sourceSlot,outputSlot,editingId,name,folder);}
    public RouteDraft settings(String filter,int batch,int target,int reserve,boolean tube,int speed){return settings(filter,batch,target,reserve,tube,speed,request);}
    public RouteDraft metadata(int editingId,String name,int folder){return new RouteDraft(source,sourceFace,output,outputFace,filter,batch,target,reserve,tube,speed,request,sourceSlot,outputSlot,editingId,name,folder);}
    public RouteDraft named(String name){return metadata(editingId,name,folder);}
    public RouteDraft inFolder(int folder){return metadata(editingId,name,folder);}
    public boolean hasWork(){return editingId>0||source!=null||output!=null||!filter.equals("*")||!name.isBlank();}
    CompoundTag save(){var t=new CompoundTag();if(source!=null){t.putLong("Source",source.asLong());t.putInt("SourceFace",sourceFace.get3DDataValue());}if(output!=null){t.putLong("Output",output.asLong());t.putInt("OutputFace",outputFace.get3DDataValue());}t.putInt("EditingId",editingId);t.putString("Name",name);t.putInt("Folder",folder);t.putInt("SourceSlot",sourceSlot);t.putInt("OutputSlot",outputSlot);t.putString("Filter",filter);t.putInt("Batch",batch);t.putInt("Target",target);t.putInt("Reserve",reserve);t.putBoolean("Tube",tube);t.putInt("Speed",speed);t.putBoolean("Request",request);return t;}
    static RouteDraft load(CompoundTag t){return new RouteDraft(t.contains("Source")?BlockPos.of(t.getLong("Source")):null,t.contains("SourceFace")?Direction.from3DDataValue(t.getInt("SourceFace")):Direction.UP,t.contains("Output")?BlockPos.of(t.getLong("Output")):null,t.contains("OutputFace")?Direction.from3DDataValue(t.getInt("OutputFace")):Direction.UP,t.contains("Filter")?t.getString("Filter"):"*",t.contains("Batch")?Math.clamp(t.getInt("Batch"),1,64):16,Math.clamp(t.getInt("Target"),0,1000000),Math.clamp(t.getInt("Reserve"),0,1000000),t.getBoolean("Tube"),t.contains("Speed")?Math.clamp(t.getInt("Speed"),0,100):40,t.getBoolean("Request"),t.contains("SourceSlot")?Math.clamp(t.getInt("SourceSlot"),-1,4095):-1,t.contains("OutputSlot")?Math.clamp(t.getInt("OutputSlot"),-1,4095):-1,Math.max(0,t.getInt("EditingId")),Objects.requireNonNullElse(ProgramFolders.clean(t.getString("Name"),40),""),Math.max(0,t.getInt("Folder")));}
}

