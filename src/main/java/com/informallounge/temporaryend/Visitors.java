package com.informallounge.temporaryend;

import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

/** Who is (or logged off) in the temporary End, and in which epoch. Saved to visitors.yml on every change. */
final class Visitors {
    private final File file;
    private final Logger log;
    private final Map<UUID, Integer> map = new ConcurrentHashMap<>();

    Visitors(File file, Logger log) {
        this.file = file;
        this.log = log;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        for (String k : y.getKeys(false)) {
            try {
                map.put(UUID.fromString(k), y.getInt(k));
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    Integer epoch(UUID id) { return map.get(id); }
    boolean has(UUID id) { return map.containsKey(id); }
    int size() { return map.size(); }

    void enter(UUID id, int epoch) {
        Integer old = map.put(id, epoch);
        if (old == null || old != epoch) save();
    }

    void leave(UUID id) {
        if (map.remove(id) != null) save();
    }

    private synchronized void save() {
        YamlConfiguration y = new YamlConfiguration();
        map.forEach((k, v) -> y.set(k.toString(), v));
        try {
            file.getParentFile().mkdirs();
            y.save(file);
        } catch (IOException e) {
            log.severe("Could not save " + file + ": " + e);
        }
    }
}
