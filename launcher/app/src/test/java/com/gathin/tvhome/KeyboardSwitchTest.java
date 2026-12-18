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

    static final String NVIDIA = "com.nvidia.shield.remote.server/com.nvidia.beyonder.services.inputmethodmonitor.BeyonderIME";

    private static KeyboardSwitch makeAvoiding(FakeIme ime, FakeStore store) {
        return new KeyboardSwitch(ime, store, GLASS, 60_000, "com.google.android.tv.remote.service/",
                "com.nvidia.shield.remote.server/");
    }

    @Test
    public void theNvidiaRemoteKeyboardIsNotRememberedAsTheUsersKeyboard() {
        // Seen on the Shield: Glass TV took the NVIDIA remote's keyboard for the user's own.
        FakeIme ime = new FakeIme(NVIDIA);
        FakeStore store = new FakeStore();
        store.lastGood = GBOARD;
        KeyboardSwitch k = makeAvoiding(ime, store);
        k.engage(0);
        assertEquals(GBOARD, store.previous);
        assertEquals(GBOARD, store.lastGood);
    }

    @Test
    public void aLastGoodThatIsASystemKeyboardIsTreatedAsUnknown() {
        FakeIme ime = new FakeIme(BRIDGE);
        FakeStore store = new FakeStore();
        store.lastGood = NVIDIA; // saved by an older version
        assertFalse(makeAvoiding(ime, store).engage(0));
        assertEquals(BRIDGE, ime.current);
    }

    @Test
    public void recoverPutsTheUsersKeyboardBackWhenAGlassOrSystemKeyboardIsLeftOver() {
        FakeStore store = new FakeStore();
        store.lastGood = GBOARD;
        for (String left : new String[] {GLASS, BRIDGE, NVIDIA}) {
            FakeIme ime = new FakeIme(left);
            assertTrue(makeAvoiding(ime, store).recover());
            assertEquals(GBOARD, ime.current);
        }
    }

    @Test
    public void recoverLeavesAKeyboardTheUserChoseAndDoesNothingWithoutAKnownOne() {
        FakeStore store = new FakeStore();
        store.lastGood = GBOARD;
        FakeIme chosen = new FakeIme("some.other/.Keyboard");
        assertFalse(makeAvoiding(chosen, store).recover());
        assertEquals("some.other/.Keyboard", chosen.current);
        FakeIme leftOver = new FakeIme(GLASS);
        assertFalse(makeAvoiding(leftOver, new FakeStore()).recover());
        assertEquals(GLASS, leftOver.current);
    }

    @Test
    public void recoverDoesNotTouchASwitchThatIsInForce() {
        FakeIme ime = new FakeIme(GBOARD);
        FakeStore store = new FakeStore();
        KeyboardSwitch k = makeAvoiding(ime, store);
        k.engage(0); // Glass TV keyboard is current on purpose; release will undo it
        assertFalse(k.recover());
        assertEquals(GLASS, ime.current);
    }

    @Test
    public void recoverFixesASwitchWhoseGlassKeyboardWasReplacedByAnUpdate() {
        // Seen on the Shield: the app was updated while the Glass TV keyboard was current, Android fell back to
        // the system default, and the saved "previous" was left behind.
        FakeIme ime = new FakeIme(BRIDGE);
        FakeStore store = new FakeStore();
        store.previous = GBOARD;
        store.lastGood = GBOARD;
        assertTrue(makeAvoiding(ime, store).recover());
        assertEquals(GBOARD, ime.current);
        assertNull(store.previous);
    }

    @Test
    public void recoverForgetsAStaleSavedKeyboardWhenTheUserHasChosenAnother() {
        FakeIme ime = new FakeIme("some.other/.Keyboard");
        FakeStore store = new FakeStore();
        store.previous = GBOARD;
        assertFalse(makeAvoiding(ime, store).recover());
        assertEquals("some.other/.Keyboard", ime.current);
        assertNull(store.previous);
    }

    @Test
    public void recoverStillLeavesASwitchWhoseGlassKeyboardIsCurrent() {
        FakeIme ime = new FakeIme(GLASS);
        FakeStore store = new FakeStore();
        store.previous = GBOARD;
        assertFalse(makeAvoiding(ime, store).recover());
        assertEquals(GBOARD, store.previous);
    }
}
