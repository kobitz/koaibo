package com.group_finity.mascot.image;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Supplier;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;

/** Independent, persistent LED reactions; never alters saved face preferences
 * or the mascot's normal behavior/action schedule. Frequencies are events/min. */
public final class FaceReactionEngine {
    public record Sensors(double cpuTemp,double cpuUsage,double gpuUsage,double ramUsage) { }
    public record Rule(String expression,double frequency,String sensor,double above,
                       double boost) {
        public boolean triggered(Sensors sensors) {
            double actual=switch(sensor) {
                case "CPU_TEMP" -> sensors.cpuTemp;
                case "CPU_USAGE" -> sensors.cpuUsage;
                case "GPU_USAGE" -> sensors.gpuUsage;
                case "RAM_USAGE" -> sensors.ramUsage;
                default -> -1;
            };
            return "CALM".equals(sensor) ? calm(sensors)
                : actual>=0 && Double.isFinite(actual) && actual>above;
        }
        public double weight(Sensors sensors) {
            return frequency+(triggered(sensors)?boost:0);
        }
    }
    public record Config(long checkMs,long cooldownMs,long minDurationMs,
                         long maxDurationMs,List<Rule> rules) { }

    private final Config config;
    private final Random random;
    private static volatile Sensors sharedSnapshot;
    private static volatile long sharedSampleAt=Long.MIN_VALUE;
    private long nextCheck=Long.MIN_VALUE;
    private String activeExpression;
    private String activeSensor;
    private Rule activeRule;
    private long nextSensorCheck=Long.MIN_VALUE;

    /** Sensor responsible for this temporary expression, or null for a
     * baseline/calm reaction. Never changes the saved sensor preference. */
    public String activeSensor() { return activeSensor; }

    public FaceReactionEngine(Config config,Random random) {
        this.config=config;
        this.random=random;
    }

    /** A large crowd shares one system-metric snapshot per second. */
    public static Sensors sharedSensors(long now,Supplier<Sensors> reader) {
        Sensors cached=sharedSnapshot;
        if(cached!=null && now>=sharedSampleAt && now-sharedSampleAt<1000) return cached;
        synchronized(FaceReactionEngine.class) {
            if(sharedSnapshot==null || now<sharedSampleAt || now-sharedSampleAt>=1000) {
                sharedSnapshot=reader.get();
                sharedSampleAt=now;
            }
            return sharedSnapshot;
        }
    }

    public static Config load(Path file) throws Exception {
        if(!Files.isRegularFile(file) || Files.size(file)>64*1024)
            throw new IOException("missing or oversized face reaction config: "+file);
        var factory=DocumentBuilderFactory.newInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING,true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl",true);
        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD,"");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA,"");
        var root=factory.newDocumentBuilder().parse(file.toFile()).getDocumentElement();
        if(!"FaceReactions".equals(root.getTagName()))
            throw new IllegalArgumentException("expected FaceReactions root");
        long checkMs=boundedLong(root,"CheckMs",1000,250,60_000);
        long cooldownMs=boundedLong(root,"CooldownMs",8000,0,300_000);
        // Legacy duration attributes remain readable for third-party packs,
        // but no longer control expression expiry.
        long minDuration=boundedLong(root,"MinDurationMs",1500,250,60_000);
        long maxDuration=boundedLong(root,"MaxDurationMs",3000,minDuration,60_000);
        List<Rule> rules=new ArrayList<>();
        var elements=root.getElementsByTagName("Reaction");
        for(int i=0;i<elements.getLength() && rules.size()<64;i++) {
            Element element=(Element)elements.item(i);
            String name=DynamicFace.normalizeExpressionId(element.getAttribute("Expression"));
            if(name==null || "ORIGINAL".equals(name)) continue;
            String sensor=element.getAttribute("Sensor").trim().toUpperCase(java.util.Locale.ROOT);
            if(!List.of("","CPU_TEMP","CPU_USAGE","GPU_USAGE","RAM_USAGE","CALM").contains(sensor))
                continue;
            double base=boundedDouble(element,"Frequency",0,0,120);
            double boost=boundedDouble(element,"Boost",0,0,120);
            double threshold=boundedDouble(element,"Above",0,0,1000);
            if(base+boost>0) rules.add(new Rule(name,base,sensor,threshold,boost));
        }
        return new Config(checkMs,cooldownMs,minDuration,maxDuration,List.copyOf(rules));
    }

    private static long boundedLong(Element node,String key,long fallback,long min,long max) {
        try { return Math.max(min,Math.min(max,Long.parseLong(node.getAttribute(key)))); }
        catch(NumberFormatException ignored) {return fallback;}
    }

    private static double boundedDouble(Element node,String key,double fallback,double min,double max) {
        try {
            double value=Double.parseDouble(node.getAttribute(key));
            return Double.isFinite(value)?Math.max(min,Math.min(max,value)):fallback;
        } catch(NumberFormatException ignored) {return fallback;}
    }

    private static boolean calm(Sensors s) {
        // Unknown sensors neither imply calm nor block it; at least one reading
        // must be available, and every available reading must be below its limit.
        double[] data={s.cpuTemp,s.cpuUsage,s.gpuUsage,s.ramUsage};
        double[] limits={75,60,50,80};
        int known=0;
        for(int i=0;i<data.length;i++) if(data[i]>=0 && Double.isFinite(data[i])) {
            known++;
            if(data[i]>limits[i]) return false;
        }
        return known>0;
    }

    /** Sensor-triggered moods last while their condition is true. Baseline moods
     * last until another reaction wins; cooldown limits how often they switch. */
    public String tick(long now,Supplier<Sensors> sensors) {
        Sensors snapshot=null;
        if(activeSensor!=null && now>=nextSensorCheck) {
            snapshot=sensors.get();
            nextSensorCheck=now+config.checkMs;
            if(!activeRule.triggered(snapshot)) {
                activeExpression=null;
                activeSensor=null;
                activeRule=null;
                nextCheck=now+config.cooldownMs;
            }
        }
        if(nextCheck==Long.MIN_VALUE) nextCheck=now+(long)(random.nextDouble()*config.checkMs);
        if(now<nextCheck || config.rules.isEmpty()) return activeExpression;
        nextCheck=now+config.checkMs;
        if(snapshot==null) snapshot=sensors.get();
        double total=0;
        for(Rule rule:config.rules) total+=rule.weight(snapshot);
        if(total<=0 || random.nextDouble()>=1-Math.exp(-total*config.checkMs/60000.0))
            return activeExpression;
        double pick=random.nextDouble()*total;
        for(Rule rule:config.rules) {
            pick-=rule.weight(snapshot);
            if(pick<0) {
                activeExpression=rule.expression;
                activeSensor=rule.boost>0 && rule.triggered(snapshot) && !"CALM".equals(rule.sensor)
                    ? rule.sensor : null;
                activeRule=rule;
                nextSensorCheck=now+config.checkMs;
                nextCheck=now+config.cooldownMs;
                return activeExpression;
            }
        }
        return activeExpression;
    }
}
