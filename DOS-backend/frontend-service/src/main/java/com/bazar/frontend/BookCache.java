package com.bazar.frontend;

import java.io.IOException;
import java.net.http.HttpResponse;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Set;
import spark.Response;

/** Bounded LRU. Network I/O never holds the cache monitor. */
final class BookCache {
    private final boolean enabled = Boolean.parseBoolean(System.getenv().getOrDefault("CACHE_ENABLED", "false"));
    private final LinkedHashMap<String, String> entries = new LinkedHashMap<>(32, .75f, true);
    private final Set<String> writing = new HashSet<>();
    private long generation;

    synchronized void invalidate(String id, String phase) {
        String key = "book:" + id;
        if ("reset".equals(phase)) {
            entries.clear();
            writing.clear();
        } else {
            entries.remove(key);
        }
        generation++;
        if ("begin".equals(phase)) writing.add(key);
        if ("end".equals(phase)) writing.remove(key);
    }

    private synchronized void remember(String key, String body) {
        entries.put(key, body);
        if (entries.size() > 128) entries.pollFirstEntry();
    }

    String read(String value, boolean search, Response res) throws IOException, InterruptedException {
        // Search returns only IDs and titles. Stock and price writes cannot change those lists.
        String key = "topic:" + value;
        if (!search) {
            try {
                key = "book:" + Integer.parseInt(value);
            } catch (NumberFormatException ignored) {
                // Forward invalid IDs without consulting or populating either cache.
                var invalid = CatalogClient.info(value, true);
                res.status(invalid.statusCode());
                res.header("X-Cache", "BYPASS");
                return invalid.body();
            }
        }
        long started;
        boolean pending;
        synchronized (this) {
            started = generation;
            pending = writing.contains(key);
            String hit = enabled && !pending ? entries.get(key) : null;
            if (hit != null) {
                res.header("X-Cache", "HIT");
                res.header("X-Backend", "frontend-cache");
                return hit;
            }
        }
        HttpResponse<String> upstream = search ? CatalogClient.search(value) : CatalogClient.info(value, pending);
        res.header("X-Cache", !enabled ? "DISABLED" : pending ? "BYPASS" : "MISS");
        res.header("X-Backend", upstream.uri().getAuthority());
        res.status(upstream.statusCode());
        synchronized (this) {
            // An invalidation during the fetch must also discard the late response.
            if (enabled && !pending && started == generation && upstream.statusCode() == 200) {
                remember(key, upstream.body());
            }
        }
        return upstream.body();
    }
}
