package com.gathin.tvhome;

import static org.junit.Assert.*;

import org.junit.Test;

public class KeyboardSwitchTest {
    static final String GBOARD = "com.google.android.inputmethod.latin/.LatinIME";
    static final String GLASS = "com.gathin.tvhome/.GlassKeyboardService";

    static final class FakeIme implements KeyboardSwitch.Ime {
        String current;
        boolean refuse;
        FakeIme(String current) { this.current = current; }
        @Override public String current() { return current; }
        @Override public boolean select(String id) {
            if (refuse) return false;
            current = id;
            return true;
        }
    }

    static final String BRIDGE = "com.google.android.tv.remote.service/.ImeBridgeService";

    static final class FakeStore implements KeyboardSwitch.Store {
        String previous;
        String lastGood;
        @Override public String lastGood() { return lastGood; }
        @Override public void saveLastGood(String id) { lastGood = id; }
        @Override public String previous() { return previous; }
        @Override public void savePrevious(String id) { previous = id; }
    }

    private static KeyboardSwitch make(FakeIme ime, FakeStore store) {
        return new KeyboardSwitch(ime, store, GLASS, 60_000, "com.google.android.tv.remote.service/");
    }

    @Test
    public void engageSwitchesToGlassAndRemembersTheUsersKeyboard() {
        FakeIme ime = new FakeIme(GBOARD);
        FakeStore store = new FakeStore();
        KeyboardSwitch k = make(ime, store);
        assertTrue(k.engage(0));
        assertEquals(GLASS, ime.current);
        assertEquals(GBOARD, store.previous);
        assertTrue(k.engaged());
    }

    @Test
    public void engagingAgainJustKeepsItAlive() {
        FakeIme ime = new FakeIme(GBOARD);
        FakeStore store = new FakeStore();
        KeyboardSwitch k = make(ime, store);
        k.engage(0);
        assertFalse("already switched, nothing new to wait for", k.engage(30_000));
        assertEquals(GBOARD, store.previous); // not overwritten with the Glass TV keyboard
        assertFalse(k.idle(80_000)); // 50 s since the last use
        assertTrue(k.idle(95_000));
    }

    @Test
    public void releasePutsTheUsersKeyboardBack() {
        FakeIme ime = new FakeIme(GBOARD);
        FakeStore store = new FakeStore();
        KeyboardSwitch k = make(ime, store);
        k.engage(0);
        k.release();
        assertEquals(GBOARD, ime.current);
        assertNull(store.previous);
        assertFalse(k.engaged());
    }

    @Test
    public void releaseLeavesAKeyboardTheUserChoseThemselves() {
        FakeIme ime = new FakeIme(GBOARD);
        FakeStore store = new FakeStore();
        KeyboardSwitch k = make(ime, store);
        k.engage(0);
        ime.current = "some.other/.Keyboard"; // the user switched by hand meanwhile
        k.release();
        assertEquals("some.other/.Keyboard", ime.current);
        assertNull(store.previous);
    }

    @Test
    public void ifGlassWasAlreadyTheKeyboardNothingIsRestored() {
        FakeIme ime = new FakeIme(GLASS);
        FakeStore store = new FakeStore();
        KeyboardSwitch k = make(ime, store);
        assertFalse(k.engage(0));
        k.release();
        assertEquals(GLASS, ime.current);
        assertNull(store.previous);
        assertFalse(k.engaged());
    }

    @Test
    public void aRefusedSwitchChangesNothing() {
        FakeIme ime = new FakeIme(GBOARD);
        ime.refuse = true;
        FakeStore store = new FakeStore();
        KeyboardSwitch k = make(ime, store);
        assertFalse(k.engage(0));
        assertNull(store.previous);
        assertFalse(k.engaged());
    }

    @Test
    public void aSwitchLeftOverFromBeforeARestartIsStillReleased() {
        FakeIme ime = new FakeIme(GLASS);
        FakeStore store = new FakeStore();
        store.previous = GBOARD; // saved before the service restarted
        KeyboardSwitch k = make(ime, store);
        assertTrue(k.engaged());
        k.release();
        assertEquals(GBOARD, ime.current);
    }

    @Test
    public void engageRemembersTheUsersKeyboardAsTheOneToGoBackTo() {
        FakeIme ime = new FakeIme(GBOARD);
        FakeStore store = new FakeStore();
        make(ime, store).engage(0);
        assertEquals(GBOARD, store.lastGood);
    }

    @Test
    public void aSystemKeyboardThatTookOverIsNeverRestoredToInsteadOfTheUsers() {
        // Seen on the Shield: after Glass TV handed back, the TV's remote-service keyboard became current, and
        // the next round "remembered" it as the user's keyboard and restored it. It must go back to Gboard.
        FakeIme ime = new FakeIme(BRIDGE);
        FakeStore store = new FakeStore();
        store.lastGood = GBOARD;
        KeyboardSwitch k = make(ime, store);
        assertTrue(k.engage(0));
        assertEquals(GLASS, ime.current);
        assertEquals(GBOARD, store.previous);
        k.release();
        assertEquals(GBOARD, ime.current);
    }

    @Test
    public void withNoKnownUserKeyboardAndASystemOneCurrentNothingIsSwitched() {
        FakeIme ime = new FakeIme(BRIDGE);
        FakeStore store = new FakeStore();
        KeyboardSwitch k = make(ime, store);
        assertFalse(k.engage(0));
        assertEquals(BRIDGE, ime.current);
        assertNull(store.previous);
    }

    @Test
    public void aSavedPreviousThatIsASystemKeyboardIsReplacedByTheUsersOne() {
        FakeIme ime = new FakeIme(GLASS);
        FakeStore store = new FakeStore();
        store.previous = BRIDGE; // written by an older version
        store.lastGood = GBOARD;
        make(ime, store).release();
        assertEquals(GBOARD, ime.current);
        assertNull(store.previous);
    }
}
