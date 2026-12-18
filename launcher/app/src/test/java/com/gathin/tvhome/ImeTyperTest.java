package com.gathin.tvhome;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.After;
import org.junit.Test;

public class ImeTyperTest {
    static final class Fake implements ImeTyper.Field {
        final List<String> calls = new ArrayList<>();
        boolean accept = true;
        @Override public boolean replaceAll(String text) { calls.add("set:" + text); return accept; }
        @Override public boolean enter() { calls.add("enter"); return accept; }
        @Override public boolean back() { calls.add("back"); return accept; }
    }

    @After
    public void tearDown() {
        ImeTyper.detach(null);
    }

    @Test
    public void nothingHappensWithoutAnActiveField() {
        assertFalse(ImeTyper.isActive());
        assertFalse(ImeTyper.setText("a"));
        assertFalse(ImeTyper.enter());
        assertFalse(ImeTyper.back());
    }

    @Test
    public void commandsGoToTheActiveField() {
        Fake f = new Fake();
        ImeTyper.attach(f);
        assertTrue(ImeTyper.isActive());
        assertTrue(ImeTyper.setText("hello"));
        assertTrue(ImeTyper.enter());
        assertTrue(ImeTyper.back());
        assertEquals(java.util.Arrays.asList("set:hello", "enter", "back"), f.calls);
    }

    @Test
    public void aFieldThatRefusesReportsFalseSoTheCallerCanTryAnotherWay() {
        Fake f = new Fake();
        f.accept = false;
        ImeTyper.attach(f);
        assertFalse(ImeTyper.setText("x"));
    }

    @Test
    public void detachingAnOldFieldKeepsTheNewOne() {
        Fake a = new Fake();
        Fake b = new Fake();
        ImeTyper.attach(a);
        ImeTyper.attach(b);
        ImeTyper.detach(a); // the keyboard finishes the old field after starting the new one
        assertTrue(ImeTyper.isActive());
        ImeTyper.setText("y");
        assertEquals(1, b.calls.size());
        ImeTyper.detach(b);
        assertFalse(ImeTyper.isActive());
    }
}
