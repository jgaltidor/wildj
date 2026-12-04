package io.github.jgaltidor.wildj.api;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

class DeclarationFilterTest {

    @Test
    void allIncludesEverything() {
        assertTrue(DeclarationFilter.ALL.includes("a.B.m"));
    }

    @Test
    void onlySelectsADeclarationAndWhatItDeclares() {
        DeclarationFilter filter = new DeclarationFilter(List.of("com.example.Box"), List.of());
        assertTrue(filter.includes("com.example.Box"));
        assertTrue(filter.includes("com.example.Box.get"));
        assertTrue(filter.includes("com.example.Box.Inner.set"));
        assertFalse(filter.includes("com.example.BoxFactory"));
        assertFalse(filter.includes("com.example"));
    }

    @Test
    void excludeWins() {
        DeclarationFilter filter = new DeclarationFilter(List.of("com.example"), List.of("com.example.Box.get"));
        assertTrue(filter.includes("com.example.Box.set"));
        assertFalse(filter.includes("com.example.Box.get"));
    }
}
