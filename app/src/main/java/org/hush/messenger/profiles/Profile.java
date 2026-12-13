package org.hush.messenger.profiles;

public enum Profile {
    BALANCED("Balanced", "Everyday routing", 3, 3),
    PERFORMANCE("Performance", "Shorter tunnels; reduced anonymity", 2, 3),
    PRIVACY("Privacy", "Conservative routing; future metadata controls", 3, 3),
    DIRECT("Direct", "No third-party storage in this milestone", 3, 3),
    BATTERY("Battery saver", "Fewer tunnels; foreground only in this build", 3, 2),
    CUSTOM("Custom", "Set inbound and outbound routing independently", 3, 3);
    public final String title, description;
    public final int hops, quantity;
    Profile(String title, String description, int hops, int quantity) {
        this.title = title; this.description = description; this.hops = hops; this.quantity = quantity;
    }
    public Config config(int port) { return new Config(port, hops, hops, quantity, quantity); }
    public static Profile load(String value) {
        try { return valueOf(value); } catch (RuntimeException ex) { return BALANCED; }
    }
}
