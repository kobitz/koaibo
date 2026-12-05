package com.group_finity.mascot.config;

import java.util.*;

/** Startup fallback must not duplicate a restored transformed instance. */
public final class TransformRestoreTest {
    private static int checks;
    private static void check(Collection<String> roots, Collection<String> forms,
            Map<String,? extends Collection<String>> graph, Set<String> expected) {
        Set<String> actual=SavedMascotData.coveredSelectedSets(roots,forms,graph);
        if(!actual.equals(expected)) throw new AssertionError("Expected "+expected+", got "+actual);
        checks++;
    }
    public static void main(String[] args) {
        // Same topology as the three-form fireplace; no production names required.
        var graph=Map.of("Base",List.of("Lit"), "Lit",List.of("Base","Blue"),
            "Blue",List.of("Lit","Base"));
        check(List.of("Base"),List.of("Base"),graph,Set.of("Base"));
        check(List.of("Base"),List.of("Lit"),graph,Set.of("Base"));
        check(List.of("Base"),List.of("Blue"),graph,Set.of("Base"));
        check(List.of("Base"),List.of("Lit","Blue"),graph,Set.of("Base"));
        check(List.of("Base"),List.of(),graph,Set.of());
        check(List.of("Base","Other"),List.of("Blue"),graph,Set.of("Base"));
        check(List.of("Base","Other"),List.of("Blue","Other"),graph,Set.of("Base","Other"));
        check(List.of("Base","Lit"),List.of("Lit"),graph,Set.of("Lit"));
        check(List.of("Base","Lit"),List.of("Blue"),graph,Set.of());
        check(List.of("Base"),List.of("Offspring"),graph,Set.of());
        check(List.of("Base"),List.of("Unknown"),graph,Set.of());
        check(List.of("Base"),List.of("Lit"),Map.of(),Set.of());
        check(List.of("Base"),List.of("Lit"),Map.of("Lit",List.of("Base")),Set.of());
        check(List.of("Base","Other"),List.of("Base","Other"),Map.of(),Set.of("Base","Other"));
        check(List.of(),List.of("Blue"),graph,Set.of());
        System.out.println("TransformRestoreTest: "+checks+" checks passed");
    }
}
