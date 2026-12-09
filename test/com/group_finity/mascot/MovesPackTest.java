package com.group_finity.mascot;

import java.io.File;
import java.nio.file.Files;

import javax.xml.parsers.DocumentBuilderFactory;

import com.group_finity.mascot.config.Configuration;
import com.group_finity.mascot.config.Entry;

/** The shared move pack loads, validates and can build every move behavior it lists. Run from the repo root. */
public final class MovesPackTest
{
    public static void main(String[] args) throws Exception
    {
        assert Files.exists(new File("img/moves/conf/hidden.txt").toPath());
        var pack = load("moves");
        for (String move : new String[] { "Ember", "Fall", "Dragged", "Thrown" })
            assert pack.buildBehavior(move) != null : move;

        // The bundled caster must name an existing move behavior.
        var koaibo = load("koaibo");
        assert koaibo.buildBehavior("CastEmber") != null;
        var actions = Files.readString(new File("img/koaibo/conf/actions.xml").toPath());
        assert actions.contains("BornMascot=\"moves\"") && actions.contains("BornBehavior=\"Ember\"")
            && actions.contains("BornOwned=\"true\"");
        System.out.println("MovesPackTest OK");
    }

    private static Configuration load(String set) throws Exception
    {
        var config = new Configuration();
        for (String file : new String[] { "actions.xml", "behaviors.xml" })
        {
            var doc = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(new File("img/" + set + "/conf/" + file));
            config.load(new Entry(doc.getDocumentElement()), set);
        }
        config.validate();
        return config;
    }
}
