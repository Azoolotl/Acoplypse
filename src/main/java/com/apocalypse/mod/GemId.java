package com.apocalypse.mod;

public enum GemId {
    VOIDHEART("voidheart", "Voidheart", 50),
    PYROCLASM("pyroclasm", "Pyroclasm", 60),
    TEMPEST("tempest", "Tempest", 45),
    TERRAFORM("terraform", "Terraform", 55),
    FROSTBANE("frostbane", "Frostbane", 50),
    SOLARIS("solaris", "Solaris", 60);

    private final String id;
    private final String displayName;
    private final int cooldownSeconds;

    GemId(String id, String displayName, int cooldownSeconds) {
        this.id = id;
        this.displayName = displayName;
        this.cooldownSeconds = cooldownSeconds;
    }
    public String id() { return id; }
    public String displayName() { return displayName; }
    public int cooldownTicks() { return cooldownSeconds * 20; }

    public static GemId fromId(String id) {
        for (GemId gem : values()) if (gem.id.equalsIgnoreCase(id)) return gem;
        return null;
    }
}
