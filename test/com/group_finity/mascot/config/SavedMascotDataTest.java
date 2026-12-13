package com.group_finity.mascot.config;

import java.util.*;
import java.io.*;

public final class SavedMascotDataTest {
    private static int checks;
    private static void check(boolean b,String message) {
        if(!b) throw new AssertionError(message);
        checks++;
    }
    public static void main(String[] args) throws Exception {
        check(!SavedMascotData.usesPersonalScale("moves", -1), "ignore stale scale before owner assignment");
        check(!SavedMascotData.usesPersonalScale("Needle", 42), "owned effects never persist temporary sizes");
        check(SavedMascotData.usesPersonalScale("A", -1), "personal scales still persist");
        Properties props=new Properties();
        String a=SavedMascotData.newId(),b=SavedMascotData.newId(),c=SavedMascotData.newId();
        check(!a.equals(b)&&!b.equals(c),"distinct clone identities");
        var one=new SavedMascotData.Entry(a,"A",Map.of("tracking","CPU_TEMP","scale","0.8","disabled",""));
        var two=new SavedMascotData.Entry(b,"A",Map.of("tracking","GPU_LOAD","scale","1.2","disabled","Walk/跳ぶ","manual","true"));
        var three=new SavedMascotData.Entry(c,"B",Map.of("tracking","RAM_LOAD"));
        SavedMascotData.setEnabled(props,"A",true);
        SavedMascotData.setEnabled(props,"B",true);
        SavedMascotData.checkpoint(props,List.of("A","B"),List.of(one,two,three));
        check(SavedMascotData.readAll(props).size()==3,"save full populations");
        Properties reload = (Properties) props.clone();
        reload.setProperty(SavedMascotData.pinKey(a), "A|Walk|1|2|false");
        reload.setProperty(SavedMascotData.pinKey("form"), "Alt|Walk|-90|10|true|A");
        reload.setProperty(SavedMascotData.pinKey("bad"), "A|Walk|invalid|2|false");
        var records = SavedMascotData.respawnRecords(reload);
        records.values().removeIf(entry -> !entry.belongsTo(List.of("A")));
        check(records.keySet().equals(Set.of(a,b,"form")), "respawn includes clones and forms only once");
        check(records.get(a).equals(one), "pin preserves instance settings");
        check(records.get("form").belongsTo(List.of("Alt")), "current form can also be selected");
        check(SavedMascotData.read(props,a).scale(1)==0.8,"scale one");
        check(SavedMascotData.read(props,b).scale(1)==1.2,"scale two");
        check(SavedMascotData.read(props,b).flag("manual",false),"manual override");
        check(SavedMascotData.read(props,b).get("disabled").equals("Walk/跳ぶ"),"unicode and separator round trip");
        check(SavedMascotData.read(props,a).get("disabled").isEmpty(),"explicit enabled behaviors");
        String pin=SavedMascotData.pinKey(a);
        props.setProperty(pin,"A|Stand|-120|50|true");
        check(SavedMascotData.forPin(props,pin,"A").equals(one),"merge pin by ID");
        check(SavedMascotData.forPin(props,pin,"B")==null,"don't merge wrong set");
        check(SavedMascotData.unpinned(props,"A",Set.of(a)).equals(List.of(two)),"no duplicate pinned copy");
        props.remove(pin);
        check(SavedMascotData.unpinned(props,"A",Set.of()).size()==2,"unpin keeps data");
        props.setProperty(pin,"A|Stand|-120|50|true");
        SavedMascotData.checkpoint(props,List.of("A"),List.of(one));
        check(SavedMascotData.read(props,b)==null,"dismiss removes data");
        check(SavedMascotData.read(props,c).equals(three),"unloaded set retained");
        SavedMascotData.setEnabled(props,"A",false);
        check(SavedMascotData.read(props,a)==null&&props.containsKey(pin),"disable data retains location");
        check(SavedMascotData.forPin(props,pin,"A")==null,"pin alone gets defaults");
        check(SavedMascotData.unpinned(props,"A",Set.of()).isEmpty(),"disabled data no restores");
        props.setProperty("PinnedMascot.42","A|Stand|3|4|false");
        props.setProperty("FaceColorSource.PinnedMascot.42","GPU_LOAD");
        SavedMascotData.migratePins(props);
        check(SavedMascotData.enabled(props,"A"),"legacy tracking enables data");
        check(SavedMascotData.read(props,"42").get("tracking").equals("GPU_LOAD"),"legacy tracking preserved");
        check(!props.containsKey("FaceColorSource.PinnedMascot.42"),"legacy key retired");
        check(props.containsKey("PinnedMascot.42"),"legacy pin untouched");
        SavedMascotData.migratePins(props);
        check(SavedMascotData.read(props,"42")!=null,"migration idempotent");
        var transformed=new SavedMascotData.Entry("42","B",Map.of("tracking","GPU_LOAD"));
        SavedMascotData.checkpoint(props,List.of("A","B"),List.of(transformed,three));
        check(SavedMascotData.read(props,"42").equals(transformed),"transform preserves ID");
        check(SavedMascotData.unpinned(props,"A",Set.of()).isEmpty(),"no old-form ghost");
        props.setProperty("SavedMascot.bad","broken");
        check(SavedMascotData.read(props,"bad")==null,"corrupt record ignored");
        check(new SavedMascotData.Entry("x","B",Map.of("scale","NaN")).scale(1)==1,"bad scale defaults");
        ByteArrayOutputStream out=new ByteArrayOutputStream();props.store(out,null);
        Properties restarted=new Properties();restarted.load(new ByteArrayInputStream(out.toByteArray()));
        check(SavedMascotData.read(restarted,"42").equals(transformed),"disk format round trip");
        System.out.println("SavedMascotDataTest: "+checks+" checks passed");
    }
}
