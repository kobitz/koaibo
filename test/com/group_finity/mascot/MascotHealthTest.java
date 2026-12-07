package com.group_finity.mascot;

import java.io.StringReader;
import java.util.Map;
import java.util.Properties;

import javax.xml.parsers.DocumentBuilderFactory;

import org.xml.sax.InputSource;

import com.group_finity.mascot.config.Configuration;
import com.group_finity.mascot.config.Entry;
import com.group_finity.mascot.config.SavedMascotData;

public final class MascotHealthTest
{
    public static void main(String[] args) throws Exception
    {
        var pack = new Configuration();
        load(pack, "<Mascot/>");
        assert pack.getHitPoints() == 1;
        load(pack, "<Mascot HP=' 4 '/>");
        load(pack, "<Mascot><Information/></Mascot>");
        assert pack.getHitPoints() == 4;
        load(pack, "<Mascot HP='0'/>");
        load(pack, "<Mascot HP='bad'/>");
        assert pack.getHitPoints() == 4;
        load(pack, "<Mascot HP='3'/>");
        assert pack.getHitPoints() == 3;

        var legacy = new MascotHealth(1, null);
        assert legacy.hit();
        assert legacy.snapshot().equals(new MascotHealth.Snapshot(1, 1));

        var first = new MascotHealth(3, null);
        var second = new MascotHealth(3, null);
        assert !first.hit();
        assert first.snapshot().remaining() == 2;
        assert second.snapshot().remaining() == 3;
        assert !first.hit();
        assert first.hit();
        assert first.snapshot().remaining() == 0;
        assert first.hit();
        assert first.snapshot().damage() == 3;

        var props = new Properties();
        var entry = new SavedMascotData.Entry("copyA", "koaibo", Map.of("damage", "2"));
        SavedMascotData.write(props, entry);
        var restored = new MascotHealth(3, SavedMascotData.read(props, "copyA").get("damage"));
        assert restored.snapshot().remaining() == 1;
        assert !restored.setMaximum(4);
        assert restored.snapshot().damage() == 2;
        assert restored.snapshot().remaining() == 2;
        assert restored.setMaximum(2);
        assert new MascotHealth(3, "bad").snapshot().remaining() == 3;
        assert new MascotHealth(2, "4").snapshot().remaining() == 1;
    }

    private static void load(Configuration configuration, String xml) throws Exception
    {
        var tree = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(new InputSource(new StringReader(xml)));
        configuration.load(new Entry(tree.getDocumentElement()), "test");
    }
}
