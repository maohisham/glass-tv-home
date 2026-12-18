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
        @Override public boolean deleteBack(int n) { calls.add("del:" + n); return accept; }
        @Override public boolean commit(String text) { calls.add("add:" + text); return accept; }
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

    @Test
    public void afterTheFirstSendOnlyTheDifferenceIsTyped() {
        // Home Assistant sends the whole text on every keystroke. Apps that draw their own screen turn typing
        // into key presses and ignore select-all, so re-sending the whole text each time would double it.
        Fake f = new Fake();
        ImeTyper.attach(f);
        assertTrue(ImeTyper.setText("h"));
        assertTrue(ImeTyper.setText("he"));
        assertTrue(ImeTyper.setText("hel"));
        assertTrue(ImeTyper.setText("he"));
        assertTrue(ImeTyper.setText("hex"));
        assertEquals(java.util.Arrays.asList("set:h", "add:e", "add:l", "del:1", "add:x"), f.calls);
    }

    @Test
    public void sameTextAgainTypesNothing() {
        Fake f = new Fake();
        ImeTyper.attach(f);
        ImeTyper.setText("ab");
        ImeTyper.setText("ab");
        assertEquals(java.util.Arrays.asList("set:ab"), f.calls);
    }

    @Test
    public void aNewFieldStartsOverWithAFullReplace() {
        Fake f = new Fake();
        ImeTyper.attach(f);
        ImeTyper.setText("abc");
        ImeTyper.attach(f); // the app opened another field (or the same one again)
        ImeTyper.setText("abcd");
        assertEquals(java.util.Arrays.asList("set:abc", "set:abcd"), f.calls);
    }

    @Test
    public void clearingTheTextDeletesEverything() {
        Fake f = new Fake();
        ImeTyper.attach(f);
        ImeTyper.setText("abc");
        ImeTyper.setText("");
        assertEquals(java.util.Arrays.asList("set:abc", "del:3"), f.calls);
    }

    @Test
    public void aRefusedDifferenceStartsOverNextTime() {
        Fake f = new Fake();
        ImeTyper.attach(f);
        ImeTyper.setText("a");
        f.accept = false;
        assertFalse(ImeTyper.setText("ab"));
        f.accept = true;
        assertTrue(ImeTyper.setText("abc"));
        assertEquals("set:abc", f.calls.get(f.calls.size() - 1));
    }
}
