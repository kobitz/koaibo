package com.group_finity.mascot.config;

import java.nio.charset.StandardCharsets;
import java.util.*;

/** Persistent instance records, independent of location pins and runtime mascot IDs. */
public final class SavedMascotData {
    private SavedMascotData() { }
    private static final String DATA="SavedMascot.", PIN="PinnedMascot.", ENABLED="SaveData.imageset.";
    public static String newId() { return UUID.randomUUID().toString(); }
    public static String pinKey(String id) { return PIN+id; }
    public static String idForPin(String key) {
        if(key==null || !key.startsWith(PIN)) return null;
        String id=key.substring(PIN.length());
        return validId(id)?id:null;
    }
    private static boolean validId(String id) { return id!=null && id.matches("[A-Za-z0-9_-]{1,80}"); }
    /** The shared moves pack has no personal scale. Older builds saved temporary
     * substitute and burst sizes here, so ignore those values without deleting them. */
    public static boolean usesPersonalScale(String set, int ownerId) {
        return ownerId < 0 && !"moves".equals(set);
    }

    public static boolean enabled(Properties props,String set) {
        return Boolean.parseBoolean(props.getProperty(ENABLED+set,"false"));
    }
    public static void setEnabled(Properties props,String set,boolean on) {
        if(on) props.setProperty(ENABLED+set,"true");
        else {
            props.remove(ENABLED+set);
            for(Entry entry:readAll(props)) if(entry.imageSet().equals(set)) props.remove(DATA+entry.id());
        }
    }
    /** Sparse settings allow migration from older pinned-only preferences. */
    public record Entry(String id,String imageSet,Map<String,String> settings) {
        public Entry { settings=Map.copyOf(settings); }
        public String get(String key) { return settings.get(key); }
        public boolean belongsTo(Collection<String> sets) {
            String origin = get("transformOrigin");
            return sets.contains(imageSet) || (origin != null && sets.contains(origin));
        }
        public boolean flag(String key,boolean fallback) {
            String value=get(key);
            return "true".equals(value)?true:"false".equals(value)?false:fallback;
        }
        public double scale(double fallback) {
            try { double d=Double.parseDouble(get("scale")); return Double.isFinite(d)&&d>0?d:fallback; }
            catch(RuntimeException e) { return fallback; }
        }
    }
    private static String encode(String s) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(s.getBytes(StandardCharsets.UTF_8));
    }
    private static String decode(String s) {
        return new String(Base64.getUrlDecoder().decode(s),StandardCharsets.UTF_8);
    }
    public static void write(Properties props,Entry entry) {
        if(!validId(entry.id()) || entry.imageSet().isBlank()) return;
        StringBuilder value=new StringBuilder("1|").append(encode(entry.imageSet()));
        for(var pair:new TreeMap<>(entry.settings()).entrySet())
            value.append('|').append(encode(pair.getKey())).append('|').append(encode(pair.getValue()));
        props.setProperty(DATA+entry.id(),value.toString());
    }
    public static Entry read(Properties props,String id) {
        if(!validId(id)) return null;
        String raw=props.getProperty(DATA+id);
        if(raw==null || raw.length()>65536) return null;
        try {
            String[] parts=raw.split("\\|",-1);
            if(parts.length<2 || parts.length%2!=0 || !parts[0].equals("1")) return null;
            String set=decode(parts[1]);
            if(set.isBlank()) return null;
            Map<String,String> fields=new HashMap<>();
            for(int i=2;i<parts.length;i+=2) fields.put(decode(parts[i]),decode(parts[i+1]));
            return new Entry(id,set,fields);
        } catch(IllegalArgumentException e) { return null; }
    }
    public static List<Entry> readAll(Properties props) {
        List<Entry> result=new ArrayList<>();
        for(String key:props.stringPropertyNames()) if(key.startsWith(DATA)) {
            Entry e=read(props,key.substring(DATA.length()));
            if(e!=null) result.add(e);
        }
        result.sort(Comparator.comparing(Entry::id));
        return result;
    }
    /** Replace only active/loaded sets, preserving records for packs not currently loaded. */
    public static void checkpoint(Properties props,Collection<String> loaded,Collection<Entry> live) {
        Set<String> ids=new HashSet<>();
        for(Entry e:live) if(enabled(props,e.imageSet())) {
            write(props,e);ids.add(e.id());
        }
        for(Entry old:readAll(props)) if(loaded.contains(old.imageSet()) && !ids.contains(old.id()))
            props.remove(DATA+old.id());
    }
    /** Migrate legacy pinned sensor selections without tying new selections to pins. */
    public static void migratePins(Properties props) {
        for(String key:props.stringPropertyNames()) {
            String id=idForPin(key);
            if(id==null) continue;
            String oldKey="FaceColorSource."+key;
            String source=props.getProperty(oldKey);
            if(source==null || !source.matches("BLUE|CPU_TEMP|CPU_LOAD|GPU_LOAD|RAM_LOAD")) continue;
            String[] pin=props.getProperty(key,"").split("\\|",-1);
            if(pin.length<5 || pin[0].isBlank()) continue;
            if(read(props,id)==null) write(props,new Entry(id,pin[0],Map.of("tracking",source)));
            setEnabled(props,pin[0],true);
            props.remove(oldKey);
        }
    }
    /** A restored transformed form can satisfy the normal spawn of its selected
     * parent. Only transformation edges count: BornMascot creates a new instance.
     * An independently selected form satisfies itself, not another selected pack.
     * If multiple selected roots could own an older form, do not guess its owner. */
    public static Set<String> coveredSelectedSets(Collection<String> selected,
            Collection<String> restored, Map<String,? extends Collection<String>> transforms) {
        Set<String> roots=new LinkedHashSet<>(selected);
        Set<String> covered=new HashSet<>();
        Set<String> restoredForms=new HashSet<>(restored);
        for(String form:restoredForms) {
            if(roots.contains(form)) {
                covered.add(form);
                continue;
            }
            String owner=null;
            boolean ambiguous=false;
            for(String root:roots) {
                if(!canTransformTo(root,form,transforms)) continue;
                if(owner!=null) { ambiguous=true; break; }
                owner=root;
            }
            if(owner!=null && !ambiguous) covered.add(owner);
        }
        return covered;
    }
    private static boolean canTransformTo(String start,String target,
            Map<String,? extends Collection<String>> transforms) {
        Set<String> visited=new HashSet<>();
        Deque<String> pending=new ArrayDeque<>();
        pending.add(start);
        while(!pending.isEmpty()) {
            String current=pending.removeFirst();
            if(!visited.add(current)) continue;
            if(current.equals(target)) return true;
            Collection<String> next=transforms.get(current);
            if(next!=null) pending.addAll(next);
        }
        return false;
    }

    /** Index by stable ID so a pin, a saved build and a live clone count only once. */
    public static Map<String, Entry> respawnRecords(Properties props) {
        Map<String, Entry> records = new LinkedHashMap<>();
        for (Entry entry : readAll(props))
            if (enabled(props, entry.imageSet())) records.put(entry.id(), entry);
        for (String key : props.stringPropertyNames()) {
            String id = idForPin(key);
            if (id == null) continue;
            String[] pin = props.getProperty(key, "").split("\\|", -1);
            if (pin.length < 5 || pin[0].isBlank()) continue;
            try {
                Integer.parseInt(pin[2]);
                Integer.parseInt(pin[3]);
            } catch (NumberFormatException invalid) { continue; }
            var fields = pin.length >= 6 && !pin[5].isBlank() ? Map.of("transformOrigin", pin[5]) : Map.<String,String>of();
            records.putIfAbsent(id, new Entry(id, pin[0], fields));
        }
        records.values().removeIf(entry -> entry.imageSet().equals("moves"));
        return records;
    }

    /** Only merge a pin with data for the same stable instance and image set. */
    public static Entry forPin(Properties props,String pinKey,String set) {
        Entry e=read(props,idForPin(pinKey));
        return e!=null && e.imageSet().equals(set) && enabled(props,set)?e:null;
    }
    public static List<Entry> unpinned(Properties props,String set,Set<String> restoredPinIds) {
        if(!enabled(props,set)) return List.of();
        return readAll(props).stream().filter(e->e.imageSet().equals(set) && !restoredPinIds.contains(e.id())).toList();
    }
}
