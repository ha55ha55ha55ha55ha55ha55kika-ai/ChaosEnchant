package dev.chaos.enchant;

import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.enchantments.Enchantment;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class Settings {

    public enum Target {
        VICTIM, ATTACKER, BOTH;

        boolean victim() {
            return this != ATTACKER;
        }

        boolean attacker() {
            return this != VICTIM;
        }
    }

    public enum Items {
        HAND, ALL
    }

    public final Target target;
    public final Items items;
    public final int amountPerHit;
    public final int minLevel;
    public final int maxLevel;
    public final boolean notify;
    public final List<Enchantment> pool;

    public final boolean universalEnabled;
    public final double maxEpf;

    public final boolean throwEnabled;
    public final double throwSpeed;
    public final double throwRange;
    public final double throwDamage;
    public final int throwMaxTicks;
    public final List<String> throwSuffixes;

    public final boolean windEnabled;
    public final double windBase;
    public final double windPerLevel;
    public final double windMax;
    public final double pushRadius;
    public final double pushBase;
    public final double pushPerLevel;
    public final double pushMax;
    public final boolean negateFall;
    public final long fallProtectionMillis;

    private Settings(FileConfiguration c) {
        this.target = parse(Target.class, c.getString("enchant.target"), Target.VICTIM);
        this.items = parse(Items.class, c.getString("enchant.items"), Items.HAND);
        this.amountPerHit = Math.max(1, c.getInt("enchant.amount-per-hit", 1));
        int min = Math.max(1, Math.min(255, c.getInt("enchant.min-level", 1)));
        int max = Math.max(1, Math.min(255, c.getInt("enchant.max-level", 255)));
        this.minLevel = Math.min(min, max);
        this.maxLevel = Math.max(min, max);
        this.notify = c.getBoolean("enchant.notify", true);

        boolean allowCurses = c.getBoolean("enchant.allow-curses", true);
        Set<String> blacklist = new HashSet<>();
        for (String s : c.getStringList("enchant.blacklist")) {
            String k = s.toLowerCase(Locale.ROOT);
            blacklist.add(k.contains(":") ? k : "minecraft:" + k);
        }
        List<Enchantment> list = new ArrayList<>();
        for (Enchantment e : RegistryAccess.registryAccess().getRegistry(RegistryKey.ENCHANTMENT)) {
            String full = e.getKey().asString();
            if (blacklist.contains(full)) continue;
            if (!allowCurses && e.getKey().getKey().endsWith("_curse")) continue;
            list.add(e);
        }
        this.pool = List.copyOf(list);

        this.universalEnabled = c.getBoolean("universal.enabled", true);
        this.maxEpf = Math.max(0, c.getDouble("universal.max-epf", 20));

        this.throwEnabled = c.getBoolean("loyalty-throw.enabled", true);
        this.throwSpeed = Math.max(0.2, c.getDouble("loyalty-throw.speed", 1.6));
        this.throwRange = Math.max(2.0, c.getDouble("loyalty-throw.range", 32.0));
        this.throwDamage = Math.max(0.0, c.getDouble("loyalty-throw.damage", 8.0));
        this.throwMaxTicks = Math.max(20, c.getInt("loyalty-throw.max-seconds", 20) * 20);
        List<String> suffixes = new ArrayList<>();
        for (String x : c.getStringList("loyalty-throw.item-suffixes")) suffixes.add(x.toUpperCase(Locale.ROOT));
        this.throwSuffixes = List.copyOf(suffixes);

        this.windEnabled = c.getBoolean("wind-burst.enabled", true);
        this.windBase = c.getDouble("wind-burst.base-velocity", 0.9);
        this.windPerLevel = c.getDouble("wind-burst.per-level", 0.35);
        this.windMax = c.getDouble("wind-burst.max-velocity", 3.9);
        this.pushRadius = c.getDouble("wind-burst.push-radius", 3.5);
        this.pushBase = c.getDouble("wind-burst.push-base", 0.6);
        this.pushPerLevel = c.getDouble("wind-burst.push-per-level", 0.1);
        this.pushMax = c.getDouble("wind-burst.push-max", 3.9);
        this.negateFall = c.getBoolean("wind-burst.negate-fall-damage", true);
        this.fallProtectionMillis = Math.max(1, c.getLong("wind-burst.fall-protection-seconds", 60)) * 1000L;
    }

    public static Settings load(FileConfiguration config) {
        return new Settings(config);
    }

    private static <E extends Enum<E>> E parse(Class<E> type, String raw, E fallback) {
        if (raw == null) return fallback;
        try {
            return Enum.valueOf(type, raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return fallback;
        }
    }
}
