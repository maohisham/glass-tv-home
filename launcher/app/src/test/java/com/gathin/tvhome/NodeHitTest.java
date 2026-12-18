package com.gathin.tvhome;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class NodeHitTest {
    static final class N implements NodeHit.Node<N> {
        final String name;
        final int l, t, r, b;
        final boolean clickable;
        boolean visible = true;
        final List<N> kids = new ArrayList<>();

        N(String name, int l, int t, int r, int b, boolean clickable, N... kids) {
            this.name = name;
            this.l = l; this.t = t; this.r = r; this.b = b;
            this.clickable = clickable;
            this.kids.addAll(Arrays.asList(kids));
        }
        @Override public boolean contains(int x, int y) { return x >= l && x < r && y >= t && y < b; }
        @Override public boolean clickable() { return clickable; }
        @Override public boolean visible() { return visible; }
        @Override public int childCount() { return kids.size(); }
        @Override public N child(int i) { return kids.get(i); }
    }

    @Test
    public void picksTheClickableItemUnderThePointer() {
        N card = new N("card", 100, 100, 300, 200, true, new N("title", 110, 150, 290, 190, false));
        N other = new N("other", 400, 100, 600, 200, true);
        N root = new N("root", 0, 0, 1920, 1080, false, new N("row", 0, 80, 1920, 220, false, card, other));
        assertSame(card, NodeHit.clickableAt(root, 150, 170));
        assertSame(other, NodeHit.clickableAt(root, 500, 150));
    }

    @Test
    public void nothingClickableMeansNull() {
        N root = new N("root", 0, 0, 1920, 1080, false, new N("text", 0, 0, 100, 100, false));
        assertNull(NodeHit.clickableAt(root, 50, 50));
        assertNull(NodeHit.clickableAt(root, 5000, 50));
    }

    @Test
    public void laterSiblingsAreOnTopAndHiddenOnesAreSkipped() {
        N under = new N("under", 0, 0, 500, 500, true);
        N over = new N("over", 0, 0, 500, 500, true);
        N root = new N("root", 0, 0, 1920, 1080, false, under, over);
        assertSame(over, NodeHit.clickableAt(root, 10, 10));
        over.visible = false;
        assertSame(under, NodeHit.clickableAt(root, 10, 10));
    }

    @Test
    public void stopsOnVeryDeepTrees() {
        N n = new N("leaf", 0, 0, 10, 10, true);
        for (int i = 0; i < 200; i++) n = new N("n" + i, 0, 0, 10, 10, false, n);
        assertNull(NodeHit.clickableAt(n, 5, 5)); // deeper than the limit: give up, the tap gesture is used
    }
}
