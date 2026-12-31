package com.ronecfrost.graymatter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import java.util.*;

/** Connected drives own the files; a research table is only the controller and scheduler. */
final class ResearchState {
    record Drive(MachineEntity rack,int slot,String id,ItemStack stack){
        String name(){return ResearchDriveItem.name(stack);}
        int capacity(){return ResearchDriveItem.capacity(stack);}
        boolean unlimited(){return ResearchDriveItem.unlimited(stack);}
        CompoundTag files(){return ResearchDriveItem.files(stack);}
        void write(CompoundTag files){ResearchDriveItem.files(stack,files);rack.inventory.setChanged();}
        boolean fits(ResearchProject p){var files=files();return unlimited()||files.contains(p.name())||ResearchDriveItem.used(files)+p.memory<=capacity();}
    }
    long completed,active,blocked,corrupted;
    final int[] progress=new int[ResearchProject.values().length];
    int cpu,capacity,racks,cursor,computeRemainder;
    boolean instant,unlimited,scheduler;
    int installedCpu,pausedCpu,unpoweredCpu,brokenCpu,lastWork;
    net.minecraft.core.BlockPos owner=net.minecraft.core.BlockPos.ZERO;
    List<MachineEntity> connectedRacks=List.of();
    List<Drive> drives=List.of();
    private CompoundTag legacy=new CompoundTag();
    int used(){long sum=0;for(var d:drives)sum+=ResearchDriveItem.used(d.files());return (int)Math.min(Integer.MAX_VALUE,sum);}
    static String defaultName(Set<String> names){
        String letters="CDEFGHIJKLMNOPQRSTUVWXYZAB";for(int i=0;i<letters.length();i++){String n=letters.charAt(i)+":";if(!names.contains(n.toLowerCase(Locale.ROOT)))return n;}
        for(int i=1;;i++){String n="Drive "+i;if(!names.contains(n.toLowerCase(Locale.ROOT)))return n;}
    }
    void attach(List<MachineEntity> racks){
        Set<String> names=new HashSet<>(),ids=new HashSet<>();List<Drive> found=new ArrayList<>();
        racks=new ArrayList<>(racks);racks.sort(Comparator.comparing(MachineEntity::getBlockPos));
        for(var rack:racks)for(int i=0;i<4;i++){var stack=rack.inventory.getItem(i);if(ResearchDriveItem.isDrive(stack)&&!ResearchDriveItem.name(stack).isBlank())names.add(ResearchDriveItem.name(stack).toLowerCase(Locale.ROOT));}
        for(var rack:racks)for(int i=0;i<4;i++){
            ItemStack stack=rack.inventory.getItem(i);if(!ResearchDriveItem.isDrive(stack))continue;
            String name=ResearchDriveItem.name(stack),id=ResearchDriveItem.id(stack);
            if(name.isBlank()||id.isBlank()||ids.contains(id)){
                ResearchDriveItem.identify(stack,name.isBlank()?defaultName(names):name,id.isBlank()||ids.contains(id));
                rack.inventory.setChanged();name=ResearchDriveItem.name(stack);id=ResearchDriveItem.id(stack);
            }
            names.add(name.toLowerCase(Locale.ROOT));ids.add(id);found.add(new Drive(rack,i,id,stack));
        }
        drives=List.copyOf(found);recount();
    }
    private void recount(){
        completed=active=blocked=corrupted=0;capacity=0;unlimited=false;Arrays.fill(progress,0);
        for(var d:drives){
            capacity=(int)Math.min(Integer.MAX_VALUE,(long)capacity+d.capacity());unlimited|=d.unlimited();
            var files=d.files();
            for(var p:ResearchProject.values())if(p.available()&&files.contains(p.name())){
                var file=files.getCompound(p.name());if(file.getBoolean("Corrupted")){corrupted|=p.bit();continue;}int n=Math.clamp(file.getInt("Progress"),0,p.cost);
                if(file.getBoolean("Done")){completed|=p.bit();n=p.cost;}
                else if(file.getBoolean("Running"))active|=p.bit();
                progress[p.ordinal()]=Math.max(progress[p.ordinal()],n);
            }
        }
        active&=~completed;corrupted&=~completed;
        for(var p:ResearchProject.values())if((active&p.bit())!=0&&!p.canResearch(completed)){blocked|=p.bit();active&=~p.bit();}
    }
    Drive drive(String id){if(id==null||id.isBlank())return null;for(var d:drives)if(d.id().equals(id))return d;return null;}
    private Drive choose(ResearchProject p,String id){
        if(id!=null&&!id.isBlank()){var d=drive(id);return d!=null&&d.fits(p)?d:null;}
        for(var d:drives)if(d.files().contains(p.name())&&!d.files().getCompound(p.name()).getBoolean("Corrupted"))return d;
        for(var d:drives)if(d.files().contains(p.name()))return d;
        for(var d:drives)if(d.fits(p))return d;return null;
    }
    private static CompoundTag file(boolean done,boolean running,int progress){var t=new CompoundTag();t.putBoolean("Done",done);t.putBoolean("Running",running);t.putInt("Progress",progress);return t;}
    private String missingPrerequisite(ResearchProject p){
        for(var d:p.dependencies())if((completed&d.bit())==0)return d.label;
        for(var d:p.dependencies())if(!d.continuous(completed)){var missing=missingPrerequisite(d);if(!missing.isEmpty())return missing;}
        return "";
    }
    String startFailure(ResearchProject p,String id){
        if(!p.available())return "Technology unavailable";
        if((completed&p.bit())!=0)return "Already researched";
        if(!p.canResearch(completed))return "Missing prerequisite: "+missingPrerequisite(p);
        if(Long.bitCount(active)>=8&&(active&p.bit())==0)return "Eight active projects already scheduled";
        if(drives.isEmpty())return "No memory drives connected";
        Drive d=choose(p,id);
        if(d==null)return id.isBlank()?"No drive has enough free space":"Selected drive missing or full; choose Auto";
        for(var other:drives)if(other!=d&&other.files().contains(p.name())&&!d.files().contains(p.name()))return "Project is on "+other.name()+"; choose Auto";
        return "";
    }
    boolean start(ResearchProject p){return start(p,"");}
    boolean start(ResearchProject p,String id){
        if(!startFailure(p,id).isEmpty())return false;
        Drive d=choose(p,id);if(d==null)return false;
        var files=d.files();var old=files.getCompound(p.name());files.put(p.name(),file(instant,!instant,instant?p.cost:old.getBoolean("Corrupted")?0:Math.clamp(old.getInt("Progress"),0,p.cost)));
        d.write(files);recount();return true;
    }
    void pause(ResearchProject p){
        for(var d:drives){var files=d.files();if(!files.contains(p.name()))continue;var old=files.getCompound(p.name());if(!old.getBoolean("Running"))continue;old.putBoolean("Running",false);files.put(p.name(),old);d.write(files);}
        recount();
    }
    boolean advance(){return advanceWork(cpu*20);}
    boolean advanceWork(int poweredCpuTicks){
        if(active==0){computeRemainder=0;return false;}
        if(poweredCpuTicks<=0&&!instant)return false;
        // Credit actual powered processor ticks, not a once-a-second sample of an intermittent power supply.
        long scaled=(long)poweredCpuTicks*ResearchProject.efficiency(completed)+computeRemainder;
        int effective=(int)Math.min(Integer.MAX_VALUE,scaled/120000);computeRemainder=(int)(scaled%120000);
        if(effective==0&&!instant)return false;
        List<ResearchProject> jobs=new ArrayList<>();for(var p:ResearchProject.values())if((active&p.bit())!=0)jobs.add(p);
        int count=jobs.size(),base=effective/count,extra=effective%count;boolean changed=false;
        for(int i=0;i<count;i++){
            var p=jobs.get((cursor+i)%count);int budget=base+(i<extra?1:0);if(!instant&&budget==0)continue;
            for(var d:drives){
                var files=d.files();var old=files.getCompound(p.name());if(!old.getBoolean("Running")||old.getBoolean("Done")||old.getBoolean("Corrupted"))continue;
                int n=instant?p.cost:(int)Math.min(p.cost,(long)old.getInt("Progress")+budget);files.put(p.name(),file(n>=p.cost,n<p.cost,n));d.write(files);changed=true;break;
            }
        }
        cursor=(cursor+Math.max(1,extra))%count;
        if(changed)recount();return changed;
    }
    int uploadMaterials(ItemStack tablet,String id){
        var source=MaterialScans.entries(tablet);if(source.isEmpty())return 0;
        Drive target=id.isBlank()?(drives.isEmpty()?null:drives.getFirst()):drive(id);
        if(target==null)return 0;
        int added=MaterialScans.merge(target.stack(),source);if(added>0)target.rack().inventory.setChanged();return added;
    }
    List<String> materials(){
        var ids=new TreeSet<String>();for(var d:drives){ids.addAll(MaterialScans.entries(d.stack()));if(ids.size()>=1024)break;}
        return ids.stream().limit(1024).toList();
    }
    boolean importProgram(ResearchProject p,String id){
        if(!p.available())return false;var d=choose(p,id);if(d==null)return false;
        var files=d.files();files.put(p.name(),file(true,false,p.cost));d.write(files);recount();return true;
    }
    boolean copyFile(ResearchProject p,String source,String target,boolean move){
        var from=drive(source);var to=drive(target);
        if(from==null||to==null||from==to||!p.available()||!to.fits(p))return false;
        var sourceFiles=from.files();var destFiles=to.files();
        if(!sourceFiles.getCompound(p.name()).getBoolean("Done"))return false;
        destFiles.put(p.name(),file(true,false,p.cost));to.write(destFiles);
        if(move){sourceFiles.remove(p.name());from.write(sourceFiles);}
        recount();return true;
    }
    boolean completedOn(ResearchProject p,String id){
        if(id==null||id.isBlank())return (completed&p.bit())!=0;
        var d=drive(id);return d!=null&&d.files().getCompound(p.name()).getBoolean("Done");
    }
    boolean rename(String id,String name){
        var d=drive(id);name=name.trim();if(d==null||name.isEmpty()||name.length()>24||name.chars().anyMatch(c->c<32||c>=127))return false;
        for(var other:drives)if(other!=d&&other.name().equalsIgnoreCase(name))return false;
        ResearchDriveItem.rename(d.stack(),name);d.rack().inventory.setChanged();return true;
    }
    boolean delete(ResearchProject p,String id){
        var d=drive(id);if(d==null||!p.available())return false;var files=d.files();if(!files.contains(p.name()))return false;
        files.remove(p.name());d.write(files);recount();return true;
    }
    List<ResearchSnapshot.DriveInfo> snapshot(){
        List<ResearchSnapshot.DriveInfo> rows=new ArrayList<>();
        for(var d:drives){var files=d.files();long done=0,running=0;for(var p:ResearchProject.values())if(p.available()&&files.contains(p.name())){var n=files.getCompound(p.name());if(n.getBoolean("Done"))done|=p.bit();else if(n.getBoolean("Running"))running|=p.bit();}
            rows.add(new ResearchSnapshot.DriveInfo(d.id(),d.name(),d.capacity(),ResearchDriveItem.used(files),d.unlimited(),ResearchDriveItem.mask(files),done,running,d.rack().getBlockPos(),d.slot(),ResearchDriveItem.corruptMask(files)));}
        return rows;
    }
    void loadLegacy(CompoundTag tag){legacy=tag.copy();}
    CompoundTag saveLegacy(){return legacy.copy();}
    boolean migrateLegacy(){
        boolean changed=false;
        for(var p:ResearchProject.values())if(p.available()&&legacy.contains(p.name())){
            var old=legacy.getCompound(p.name());int n=Math.clamp(old.getInt("Progress"),0,p.cost);
            if(!old.getBoolean("Done")&&!old.getBoolean("Running")&&n==0){legacy.remove(p.name());changed=true;continue;}
            var d=choose(p,"");if(d==null)continue;var files=d.files();var current=files.getCompound(p.name());
            boolean done=old.getBoolean("Done")||current.getBoolean("Done")&&!current.getBoolean("Corrupted")||n>=p.cost;
            int progress=done?p.cost:Math.max(n,current.getBoolean("Corrupted")?0:current.getInt("Progress"));
            files.put(p.name(),file(done,!done&&(old.getBoolean("Running")||current.getBoolean("Running")),progress));d.write(files);
            legacy.remove(p.name());changed=true;
        }
        if(changed)recount();return changed;
    }
}

