package com.gathin.tvhome;

/**
 * Finds the clickable item under the pointer in an accessibility tree, so a click can be sent to it directly.
 * Apps made for the remote often ignore touch taps but still answer a click action. Plain Java over a small
 * {@link Node} view of the tree, so it can be tested without a device.
 */
final class NodeHit {
    /** How deep to look; deeper trees are left to the tap gesture. */
    static final int MAX_DEPTH = 64;

    interface Node<T extends Node<T>> {
        boolean contains(int x, int y);
        boolean clickable();
        boolean visible();
        int childCount();
        /** May be null. */
        T child(int i);
    }

    private NodeHit() {}

    /** The deepest clickable node under x, y (later siblings drawn on top win), or null. */
    static <T extends Node<T>> T clickableAt(T root, int x, int y) {
        if (root == null || !root.contains(x, y)) return null;
        return search(root, x, y, 0);
    }

    private static <T extends Node<T>> T search(T node, int x, int y, int depth) {
        if (depth > MAX_DEPTH) return null;
        for (int i = node.childCount() - 1; i >= 0; i--) {
            T c = node.child(i);
            if (c == null || !c.visible() || !c.contains(x, y)) continue;
            T hit = search(c, x, y, depth + 1);
            if (hit != null) return hit;
        }
        return node.clickable() && node.visible() ? node : null;
    }
}
