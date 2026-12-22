package me.Fupery.ArtMap.IO.Database;

import java.util.HashMap;
import java.util.Map;

import org.bukkit.map.MapRenderer;
import org.bukkit.map.MapView;

/** Tracks the renderer installed by ArtMap and the server renderer it displaced. */
public final class MapRenderers {
    private record Renderers(MapRenderer artwork, MapRenderer vanilla) {}
    private final Map<MapView, Renderers> views = new HashMap<>();

    public synchronized void set(MapView view, MapRenderer renderer) {
        Renderers previous = views.remove(view);
        MapRenderer vanilla = null;
        if (previous != null) {
            view.removeRenderer(previous.artwork());
            vanilla = previous.vanilla();
        } else {
            for (MapRenderer existing : view.getRenderers()) {
                if (existing.getClass().getName().startsWith("org.bukkit.craftbukkit.")
                        && existing.getClass().getSimpleName().equals("CraftMapRenderer")) {
                    vanilla = existing;
                    view.removeRenderer(existing);
                    break;
                }
            }
        }
        if (renderer == null) {
            if (vanilla != null) view.addRenderer(vanilla);
        } else {
            views.put(view, new Renderers(renderer, vanilla));
            view.addRenderer(renderer);
        }
    }

    public synchronized void close() {
        RuntimeException failure = null;
        for (MapView view : new java.util.ArrayList<>(views.keySet())) {
            try {
                set(view, null);
            } catch (RuntimeException e) {
                if (failure == null) failure = e;
                else failure.addSuppressed(e);
            }
        }
        if (failure != null) throw failure;
    }
}
