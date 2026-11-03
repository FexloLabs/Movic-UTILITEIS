package me.flashyreese.mods.sodiumextra.compat;

import java.util.*;

/** Validated, case-insensitive names; known UUIDs survive account name changes. */
public final class FriendBook {
    public record Friend(String name, UUID uuid) {}
    private final Map<String, Friend> entries = new TreeMap<>();

    public synchronized boolean add(String name, UUID uuid) {
        String trimmed = name == null ? "" : name.trim();
        if (!trimmed.matches("[A-Za-z0-9_]{1,16}")) throw new IllegalArgumentException("Ник: 1–16 латинских букв, цифр или _");
        if (entries.size() >= 512 && !entries.containsKey(trimmed.toLowerCase(Locale.ROOT))) throw new IllegalArgumentException("Список друзей заполнен");
        String key = trimmed.toLowerCase(Locale.ROOT);
        Friend previous = entries.get(key);
        return entries.put(key, new Friend(trimmed, uuid != null ? uuid : previous == null ? null : previous.uuid)) == null;
    }
    public synchronized boolean remove(String name) { return name != null && entries.remove(name.toLowerCase(Locale.ROOT)) != null; }
    public synchronized boolean contains(String name, UUID uuid) {
        if (uuid != null && entries.values().stream().anyMatch(friend -> uuid.equals(friend.uuid))) return true;
        Friend friend = name == null ? null : entries.get(name.toLowerCase(Locale.ROOT));
        return friend != null;
    }
    public synchronized void removeIdentity(String name, UUID uuid) {
        entries.entrySet().removeIf(entry -> entry.getValue().name.equalsIgnoreCase(name) || uuid != null && uuid.equals(entry.getValue().uuid));
    }
    public synchronized List<Friend> list() { return List.copyOf(entries.values()); }
    public synchronized void write(Properties properties) {
        properties.setProperty("friends.count", Integer.toString(entries.size()));
        int index = 0;
        for (Friend friend : entries.values()) {
            properties.setProperty("friends." + index + ".name", friend.name);
            if (friend.uuid != null) properties.setProperty("friends." + index + ".uuid", friend.uuid.toString());
            index++;
        }
    }
    public synchronized void read(Properties properties) {
        if (!properties.containsKey("friends.count")) return;
        int count;
        try { count = Integer.parseInt(properties.getProperty("friends.count")); }
        catch (NumberFormatException invalid) { return; }
        if (count < 0 || count > 512) return;
        Map<String, Friend> previous = new TreeMap<>(entries);
        entries.clear();
        try {
            for (int i = 0; i < count; i++) {
                String uuid = properties.getProperty("friends." + i + ".uuid");
                add(properties.getProperty("friends." + i + ".name"), uuid == null ? null : UUID.fromString(uuid));
            }
        } catch (IllegalArgumentException invalid) { entries.clear(); entries.putAll(previous); }
    }
}
