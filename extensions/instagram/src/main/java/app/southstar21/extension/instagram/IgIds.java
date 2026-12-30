package app.southstar21.extension.instagram;

import android.content.Context;

import java.util.concurrent.ConcurrentHashMap;

/** Looks up Instagram's view ids by name. */
public final class IgIds {
    /** Instagram's own package, which its resources keep even in a clone. */
    public static final String PACKAGE = "com.instagram.android";

    private IgIds() {
    }

    /**
     * Ids found, by name. Android compares the name with every one Instagram has each time it's asked, which
     * takes a millisecond or more, and an id never changes while the app runs.
     */
    private static final ConcurrentHashMap<String, Integer> FOUND = new ConcurrentHashMap<>();

    /** The id named {@code name}, or 0. Falls back to the app's own package for a cloned or renamed app. */
    public static int find(Context context, String name) {
        Integer known = FOUND.get(name);
        if (known != null) return known;
        android.content.res.Resources res = context.getResources();
        int id = res.getIdentifier(name, "id", PACKAGE);
        if (id == 0) id = res.getIdentifier(name, "id", context.getPackageName());
        // One not found is asked for again: it may be in a part of the app that isn't loaded yet.
        if (id != 0) FOUND.put(name, id);
        return id;
    }
}
