package com.group_finity.mascot.config;

import java.nio.charset.StandardCharsets;
import java.util.*;

/** Persistent instance records, independent of location pins and runtime mascot IDs. */
public final class SavedMascotData {
    private SavedMascotData() { }
    private static final String DATA="SavedMascot.", PIN="PinnedMascot.", ENABLED="SaveData.imageset.";
    public static final String CAPSULE_CONTENTS = "capsuleContents";
    public static final String RELEASED_FROM_CAPSULE = "releasedFromCapsule";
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
            props.setProperty(ENABLED+set,"false");
            var captured = captured(props);
            for (Entry entry : readAll(props))
                if (entry.imageSet().equals(set) && !shouldRestore(props, entry, captured)) props.remove(DATA + entry.id());
        }
    }
    public static void enableByDefault(Properties props, String set) {
        props.putIfAbsent(ENABLED + set, "true");
    }

    /** Sparse settings allow migration from older pinned-only preferences. */
    public record Entry(String id,String imageSet,Map<String,String> settings) {
        public Entry { settings=Map.copyOf(settings); }
        public String get(String key) { return settings.get(key); }
        public boolean hasCapsuleContents() {
            String contents = get(CAPSULE_CONTENTS);
            return contents != null && !contents.isBlank();
        }
        public boolean retainedByCapsule() { return hasCapsuleContents() || flag(RELEASED_FROM_CAPSULE, false); }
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
        props.setProperty(DATA + entry.id(), format(entry));
    }
    private static String format(Entry entry) {
        StringBuilder value=new StringBuilder("1|").append(encode(entry.imageSet()));
        for(var pair:new TreeMap<>(entry.settings()).entrySet())
            value.append('|').append(encode(pair.getKey())).append('|').append(encode(pair.getValue()));
        return value.toString();
    }
    public static Entry read(Properties props,String id) {
        return parse(id, props.getProperty(DATA+id));
    }
    private static Entry parse(String id, String raw) {
        if(!validId(id) || raw==null || raw.length()>65536) return null;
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
    public static String pack(List<Entry> entries) {
        var result = new StringJoiner("\n");
        for (Entry entry : entries) result.add(entry.id() + "\t" + format(entry));
        return result.toString();
    }

    public static List<Entry> unpack(String raw) {
        if (raw == null || raw.isBlank() || raw.length() > 65536) return List.of();
        var entries = new LinkedHashMap<String, Entry>();
        for (String line : raw.split("\n")) {
            int divider = line.indexOf('\t');
            if (divider < 0) continue;
            Entry entry = parse(line.substring(0, divider), line.substring(divider + 1));
            if (entry != null) entries.putIfAbsent(entry.id(), entry);
        }
        return List.copyOf(entries.values());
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
    public record Captured(Set<String> ids, Set<String> imageSets) {
        public boolean covers(String set) { return set != null && imageSets.contains(set); }

        boolean covers(Entry entry) {
            return covers(entry.imageSet()) || covers(entry.get("transformOrigin"));
        }
    }

    /** The ball is the only saved owner of each of these instance IDs. */
    public static Captured captured(Properties props) {
        Set<String> ids = new HashSet<>();
        Set<String> sets = new HashSet<>();
        for (Entry ball : readAll(props)) {
            if (!ball.hasCapsuleContents()) continue;
            for (Entry entry : unpack(ball.get(CAPSULE_CONTENTS))) {
                ids.add(entry.id());
                sets.add(entry.imageSet());
                String origin = entry.get("transformOrigin");
                if (origin != null) sets.add(origin);
            }
        }
        return new Captured(Set.copyOf(ids), Set.copyOf(sets));
    }

    private static boolean shouldRestore(Properties props, Entry entry, Captured captured) {
        return entry.retainedByCapsule() || enabled(props, entry.imageSet()) || captured.covers(entry);
    }

    /** Keep a filled ball's record even when it is off the desktop. A live ball's inventory wins. */
    public static Captured checkpoint(Properties props, Collection<String> loaded, Collection<Entry> live) {
        // Refresh live ball records first, including a ball that just released its last capture.
        for (Entry entry : live) {
            if (entry.get(CAPSULE_CONTENTS) == null) continue;
            if (entry.hasCapsuleContents() || enabled(props, entry.imageSet())) write(props, entry);
            else props.remove(DATA + entry.id());
        }
        Captured captured = captured(props);
        Set<String> liveIds = new HashSet<>();
        for (Entry entry : live) {
            liveIds.add(entry.id());
            if (!captured.ids().contains(entry.id()) && shouldRestore(props, entry, captured)) write(props, entry);
            else props.remove(DATA + entry.id());
        }
        for (Entry old : readAll(props))
            if (loaded.contains(old.imageSet()) && !liveIds.contains(old.id()) && !old.hasCapsuleContents())
                props.remove(DATA + old.id());

        for (String id : captured.ids()) {
            props.remove(DATA + id);
            props.remove(pinKey(id));
        }
        return captured;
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
    /** Find an active set that owns this form, including permanent multi-step evolutions. */
    public static String activeSource(Entry entry, Collection<String> selected,
                                      Map<String, ? extends Collection<String>> transforms) {
        if (selected.contains(entry.imageSet())) return entry.imageSet();
        String origin = entry.get("transformOrigin");
        if (origin != null && selected.contains(origin)) return origin;
        for (String root : selected) {
            if (canTransformTo(root, entry.imageSet(), transforms)) return root;
            if (origin != null && canTransformTo(root, origin, transforms)) return root;
        }
        return null;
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
        var captured = captured(props);
        for (Entry entry : readAll(props))
            if (!captured.ids().contains(entry.id()) && shouldRestore(props, entry, captured)) records.put(entry.id(), entry);
        for (String key : props.stringPropertyNames()) {
            String id = idForPin(key);
            if (id == null || captured.ids().contains(id)) continue;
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
        var captured = captured(props);
        return e != null && e.imageSet().equals(set) && !captured.ids().contains(e.id()) && shouldRestore(props, e, captured) ? e : null;
    }
    public static List<Entry> unpinned(Properties props,String set,Set<String> restoredPinIds) {
        var captured = captured(props);
        return readAll(props).stream()
            .filter(e -> e.imageSet().equals(set) && !restoredPinIds.contains(e.id())
                && !captured.ids().contains(e.id()) && shouldRestore(props, e, captured)).toList();
    }
}
