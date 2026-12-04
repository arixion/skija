package dev.skui.widgets;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** A node of a {@link Tree}. Children can be supplied lazily the first time the node expands. */
public class TreeNode<T> {
    private final T value;
    private TreeNode<T> parent;
    private List<TreeNode<T>> children;
    private Function<T, List<T>> loader;
    private boolean leaf;
    boolean expanded;

    public TreeNode(T value) { this.value = value; this.children = new ArrayList<>(); }

    /** A node whose children come from {@code loader} on first expansion (e.g. directories). */
    public static <T> TreeNode<T> lazy(T value, Function<T, List<T>> loader) { return lazy(value, loader, v -> false); }

    /** Lazy node; {@code isLeaf} marks values that never have children (e.g. regular files). */
    public static <T> TreeNode<T> lazy(T value, Function<T, List<T>> loader, java.util.function.Predicate<T> isLeaf) {
        TreeNode<T> n = new TreeNode<>(value);
        n.children = null;
        n.loader = loader;
        n.leafTest = isLeaf;
        n.leaf = isLeaf.test(value);
        return n;
    }

    private java.util.function.Predicate<T> leafTest = v -> false;

    public T value() { return value; }

    public TreeNode<T> parent() { return parent; }

    @SafeVarargs
    public final TreeNode<T> add(TreeNode<T>... nodes) {
        ensureLoaded();
        for (TreeNode<T> n : nodes) { n.parent = this; children.add(n); }
        return this;
    }

    public TreeNode<T> add(T value) {
        TreeNode<T> n = new TreeNode<>(value);
        add(n);
        return n;
    }

    public void remove(TreeNode<T> n) { ensureLoaded(); if (children.remove(n)) n.parent = null; }

    public List<TreeNode<T>> children() { ensureLoaded(); return children; }

    /** Marks a childless node as a leaf (no disclosure arrow). Nodes with a loader are never leaves until loaded. */
    public TreeNode<T> leaf(boolean b) { leaf = b; return this; }

    public boolean isLeaf() {
        if (leaf) return true;
        if (children == null) return false;
        return children.isEmpty();
    }

    public boolean isExpanded() { return expanded; }

    public int depth() { int d = 0; for (TreeNode<T> p = parent; p != null; p = p.parent) d++; return d; }

    private void ensureLoaded() {
        if (children != null) return;
        children = new ArrayList<>();
        if (loader != null) {
            List<T> vs;
            try { vs = loader.apply(value); } catch (RuntimeException e) { vs = List.of(); }
            Function<T, List<T>> l = loader;
            for (T v : vs) { TreeNode<T> c = lazy(v, l, leafTest); c.parent = this; children.add(c); }
        }
    }

    /** Forces the lazy loader to run again on next access. */
    public void reload() { if (loader != null) children = null; }

    @Override public String toString() { return String.valueOf(value); }
}
