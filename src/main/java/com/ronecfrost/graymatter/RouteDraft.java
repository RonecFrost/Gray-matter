package com.ronecfrost.graymatter;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import java.util.*;

/** One saved program has independent lists of endpoint faces and capability-relative slots. */
public record RouteDraft(List<Port> inputs,List<Port> outputs,String filter,int batch,int target,int reserve,boolean tube,int speed,boolean request,int editingId,String name,int folder,boolean isolated,List<BlockPos> waypoints){
    public static final int MAX_PORTS=512,ITEM_INPUT_LIMIT=8,MAX_WAYPOINTS=16;
    public RouteDraft(List<Port> inputs,List<Port> outputs,String filter,int batch,int target,int reserve,boolean tube,int speed,boolean request,int editingId,String name,int folder,boolean isolated){this(inputs,outputs,filter,batch,target,reserve,tube,speed,request,editingId,name,folder,isolated,List.of());}
    public record Face(BlockPos pos,Direction face){}
    public record Port(BlockPos pos,Direction face,int slot,boolean pump){public Port(BlockPos pos,Direction face,int slot){this(pos,face,slot,false);}}
    public static final RouteDraft EMPTY=new RouteDraft(List.of(),List.of(),"*",16,0,0,false,40,false,0,"",0,false);
    public RouteDraft{
        inputs=request?List.of():List.copyOf(inputs);
        outputs=List.copyOf(outputs);waypoints=waypoints.stream().distinct().limit(MAX_WAYPOINTS).map(BlockPos::immutable).toList();
    }
    public RouteDraft(BlockPos source,Direction sourceFace,BlockPos output,Direction outputFace,String filter,int batch,int target,int reserve,boolean tube,int speed,boolean request,int sourceSlot,int outputSlot,int editingId,String name,int folder){
        this(source==null?List.of():List.of(new Port(source,sourceFace,sourceSlot)),output==null?List.of():List.of(new Port(output,outputFace,outputSlot)),filter,batch,target,reserve,tube,speed,request,editingId,name,folder,false);
    }
    public List<Port> ports(boolean input){return input?inputs:outputs;}
    public boolean connectionNetwork(){var t=ConduitType.of(filter);return tube&&(t==ConduitType.POWER||t==ConduitType.DATA);}
    public List<Port> connectionPoints(){var p=new ArrayList<Port>(inputs);p.addAll(outputs);return List.copyOf(p);}
    public int endpointLimit(boolean input){return !tube&&!input?1:tube&&input&&ConduitType.of(filter)==ConduitType.ITEMS?ITEM_INPUT_LIMIT:MAX_PORTS;}
    public RouteDraft toggleConnection(BlockPos pos,Direction face){
        var p=new ArrayList<>(connectionPoints());
        if(!p.removeIf(v->v.pos().equals(pos)&&v.face()==face)&&p.size()<MAX_PORTS)p.add(new Port(pos,face,-1));
        return new RouteDraft(p.isEmpty()?List.of():List.of(p.getFirst()),p.size()<2?List.of():p.subList(1,p.size()),filter,batch,target,reserve,tube,speed,request,editingId,name,folder,isolated,waypoints);
    }
    public RouteDraft removeConnection(BlockPos pos,Direction face){return connectionPoints().stream().anyMatch(v->v.pos().equals(pos)&&v.face()==face)?toggleConnection(pos,face):this;}
    public boolean validEndpointCounts(){return connectionNetwork()?connectionPoints().size()>=2&&connectionPoints().size()<=MAX_PORTS:inputs.size()<=endpointLimit(true)&&outputs.size()<=endpointLimit(false);}

    public BlockPos source(){return inputs.isEmpty()?null:inputs.getFirst().pos();}
    public BlockPos output(){return outputs.isEmpty()?null:outputs.getFirst().pos();}
    public Direction sourceFace(){return inputs.isEmpty()?Direction.UP:inputs.getFirst().face();}
    public Direction outputFace(){return outputs.isEmpty()?Direction.UP:outputs.getFirst().face();}
    public int sourceSlot(){return inputs.isEmpty()?-1:inputs.getFirst().slot();}
    public int outputSlot(){return outputs.isEmpty()?-1:outputs.getFirst().slot();}
    public boolean contains(boolean input,BlockPos pos,Direction face){return ports(input).stream().anyMatch(v->v.pos().equals(pos)&&v.face()==face); }
    private RouteDraft withPorts(boolean input,List<Port> values){return new RouteDraft(input?values:inputs,input?outputs:values,filter,batch,target,reserve,tube,speed,request,editingId,name,folder,isolated,waypoints);}
    public RouteDraft toggle(boolean input,BlockPos pos,Direction face){return toggle(input,pos,face,false);}
    public RouteDraft toggle(boolean input,BlockPos pos,Direction face,boolean pump){
        var list=new ArrayList<>(ports(input));if(!list.removeIf(p->p.pos().equals(pos)&&p.face()==face)&&list.size()<MAX_PORTS)list.add(new Port(pos,face,-1,input&&pump));
        return withPorts(input,list);
    }
    /** Deleting an endpoint never adds it back, and requires no block at its saved location. */
    public RouteDraft remove(boolean input,BlockPos pos,Direction face){
        var list=new ArrayList<>(ports(input));
        return list.removeIf(port->port.pos().equals(pos)&&port.face()==face)?withPorts(input,list):this;
    }
    public RouteDraft focusPosition(boolean input,BlockPos pos,Direction face){
        var list=new ArrayList<>(ports(input));
        for(int i=0;i<list.size();i++)if(list.get(i).pos().equals(pos)&&list.get(i).face()==face){Collections.rotate(list,-i);return withPorts(input,list);}
        return this;
    }
    public RouteDraft slot(boolean input,Direction face,int slot){
        var list=new ArrayList<>(ports(input));if(list.isEmpty()||list.getFirst().face()!=face)return this;
        list.set(0,new Port(list.getFirst().pos(),face,slot,list.getFirst().pump()));return withPorts(input,list);
    }
    public RouteDraft focus(boolean input,int step){
        var list=new ArrayList<>(ports(input));if(list.size()>1)Collections.rotate(list,-step);return withPorts(input,list);
    }
    public RouteDraft filter(String item){return settings(item,batch,target,reserve,tube,speed,request);}
    public RouteDraft settings(String filter,int batch,int target,int reserve,boolean tube,int speed,boolean request){return new RouteDraft(inputs,outputs,filter,batch,target,reserve,request?false:tube,speed,request,editingId,name,folder,isolated,waypoints);}
    public RouteDraft settings(String filter,int batch,int target,int reserve,boolean tube,int speed){return settings(filter,batch,target,reserve,tube,speed,request);}
    public RouteDraft metadata(int editingId,String name,int folder){return new RouteDraft(inputs,outputs,filter,batch,target,reserve,tube,speed,request,editingId,name,folder,isolated,waypoints);}
    public RouteDraft named(String name){return metadata(editingId,name,folder);}
    public RouteDraft inFolder(int folder){return metadata(editingId,name,folder);}
    public RouteDraft isolation(boolean isolated){return new RouteDraft(inputs,outputs,filter,batch,target,reserve,tube,speed,request,editingId,name,folder,isolated,waypoints);}
    public RouteDraft withWaypoints(List<BlockPos> nodes){return new RouteDraft(inputs,outputs,filter,batch,target,reserve,tube,speed,request,editingId,name,folder,isolated,nodes);}
    public RouteDraft addWaypoint(BlockPos p){var nodes=new ArrayList<>(waypoints);if(nodes.size()<MAX_WAYPOINTS&&!nodes.contains(p))nodes.add(p);return withWaypoints(nodes);}
    public RouteDraft removeWaypoint(int index){var nodes=new ArrayList<>(waypoints);if(index<0)index=nodes.size()-1;if(index>=0&&index<nodes.size())nodes.remove(index);return withWaypoints(nodes);}
    static List<BlockPos> loadWaypoints(CompoundTag t){return Arrays.stream(t.getLongArray("Waypoints")).limit(MAX_WAYPOINTS).mapToObj(BlockPos::of).distinct().toList();}
    public boolean hasWork(){return tube||!waypoints.isEmpty()||editingId>0||!inputs.isEmpty()||!outputs.isEmpty()||!filter.equals("*")||!name.isBlank();}
    static ListTag savePorts(List<Port> ports){var list=new ListTag();for(var p:ports){var t=new CompoundTag();t.putLong("Pos",p.pos().asLong());t.putInt("Face",p.face().get3DDataValue());t.putInt("Slot",p.slot());t.putBoolean("Pump",p.pump());list.add(t);}return list;}
    static List<Port> loadPorts(CompoundTag t,String key){
        List<Port> result=new ArrayList<>();Set<Face> seen=new HashSet<>();var list=t.getList(key,Tag.TAG_COMPOUND);
        for(int i=0;i<Math.min(MAX_PORTS,list.size());i++){var n=list.getCompound(i);if(!n.contains("Pos"))continue;var pos=BlockPos.of(n.getLong("Pos"));var face=Direction.from3DDataValue(n.getInt("Face"));if(seen.add(new Face(pos,face)))result.add(new Port(pos,face,Math.clamp(n.getInt("Slot"),-1,4095),n.getBoolean("Pump")));}
        return List.copyOf(result);
    }
    private static List<Port> oldPorts(CompoundTag t,String prefix){return t.contains(prefix)?List.of(new Port(BlockPos.of(t.getLong(prefix)),t.contains(prefix+"Face")?Direction.from3DDataValue(t.getInt(prefix+"Face")):Direction.UP,t.contains(prefix+"Slot")?Math.clamp(t.getInt(prefix+"Slot"),-1,4095):-1)):List.of();}
    CompoundTag save(){var t=new CompoundTag();t.put("Inputs",savePorts(inputs));t.put("Outputs",savePorts(outputs));
        t.putLongArray("Waypoints",waypoints.stream().mapToLong(BlockPos::asLong).toArray());t.putBoolean("Isolated",isolated);t.putInt("EditingId",editingId);t.putString("Name",name);t.putInt("Folder",folder);t.putString("Filter",filter);t.putInt("Batch",batch);t.putInt("Target",target);t.putInt("Reserve",reserve);t.putBoolean("Tube",tube);t.putInt("Speed",speed);t.putBoolean("Request",request);return t;}
    static RouteDraft load(CompoundTag t){return new RouteDraft(t.contains("Inputs")?loadPorts(t,"Inputs"):oldPorts(t,"Source"),t.contains("Outputs")?loadPorts(t,"Outputs"):oldPorts(t,"Output"),t.contains("Filter")?t.getString("Filter"):"*",t.contains("Batch")?Math.clamp(t.getInt("Batch"),1,CourierMaterial.maxBatch(t.getString("Filter"))):16,Math.clamp(t.getInt("Target"),0,1000000),Math.clamp(t.getInt("Reserve"),0,1000000),t.getBoolean("Tube"),t.contains("Speed")?Math.clamp(t.getInt("Speed"),0,100):40,t.getBoolean("Request"),Math.max(0,t.getInt("EditingId")),Objects.requireNonNullElse(ProgramFolders.clean(t.getString("Name"),40),""),Math.max(0,t.getInt("Folder")),t.getBoolean("Isolated"),loadWaypoints(t));}
}
