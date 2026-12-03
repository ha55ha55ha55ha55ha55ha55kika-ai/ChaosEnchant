package dev.chaos.enchant;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;

/** Depth Strider, Aqua Affinity, Swift Sneak and Soul Speed from items outside their vanilla slot. */
public final class AttributeSync implements Runnable {

    private final ChaosEnchantPlugin plugin;

    public AttributeSync(ChaosEnchantPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public void run() {
        boolean enabled = plugin.settings().universalEnabled;
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            int depth = enabled ? Universal.extra(plugin, player, "depth_strider") : 0;
            apply(player, "depth_strider", Attribute.WATER_MOVEMENT_EFFICIENCY,
                    Math.min(1.0, depth / 3.0), AttributeModifier.Operation.ADD_NUMBER);

            int aqua = enabled ? Universal.extra(plugin, player, "aqua_affinity") : 0;
            apply(player, "aqua_affinity", Attribute.SUBMERGED_MINING_SPEED,
                    aqua > 0 ? 0.8 : 0.0, AttributeModifier.Operation.ADD_NUMBER);

            int sneak = enabled ? Universal.extra(plugin, player, "swift_sneak") : 0;
            apply(player, "swift_sneak", Attribute.SNEAKING_SPEED,
                    Math.min(0.7, 0.15 * sneak), AttributeModifier.Operation.ADD_NUMBER);

            int soul = enabled ? Universal.extra(plugin, player, "soul_speed") : 0;
            Material below = player.getLocation().subtract(0, 0.5, 0).getBlock().getType();
            boolean onSoul = below == Material.SOUL_SAND || below == Material.SOUL_SOIL;
            apply(player, "soul_speed", Attribute.MOVEMENT_SPEED,
                    soul > 0 && onSoul ? Math.min(3.0, 0.3 + 0.105 * soul) : 0.0,
                    AttributeModifier.Operation.ADD_SCALAR);
        }
    }

    private void apply(Player player, String name, Attribute attribute, double value,
                       AttributeModifier.Operation operation) {
        AttributeInstance instance = player.getAttribute(attribute);
        if (instance == null) return;

        NamespacedKey key = new NamespacedKey(plugin, name);
        AttributeModifier existing = null;
        for (AttributeModifier modifier : instance.getModifiers()) {
            if (modifier.getKey().equals(key)) {
                existing = modifier;
                break;
            }
        }
        if (existing != null) {
            if (Math.abs(existing.getAmount() - value) < 1.0E-9) return;
            instance.removeModifier(existing);
        }
        if (value > 0) {
            instance.addTransientModifier(new AttributeModifier(key, value, operation));
        }
    }
}
