package dev.chaos.enchant;

import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.EnumSet;
import java.util.Set;

/** Level lookup across all equipped items, ignoring the slot restrictions of vanilla. */
final class Universal {

    static final EquipmentSlot[] SLOTS = {
            EquipmentSlot.HAND, EquipmentSlot.OFF_HAND,
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };

    private static final Set<EquipmentSlot> ARMOR =
            EnumSet.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET);
    private static final Set<EquipmentSlot> FEET = EnumSet.of(EquipmentSlot.FEET);
    private static final Set<EquipmentSlot> HEAD = EnumSet.of(EquipmentSlot.HEAD);
    private static final Set<EquipmentSlot> LEGS = EnumSet.of(EquipmentSlot.LEGS);
    private static final Set<EquipmentSlot> MAIN = EnumSet.of(EquipmentSlot.HAND);

    private Universal() {
    }

    /** Slots in which vanilla already applies this enchantment. */
    private static Set<EquipmentSlot> vanillaSlots(String key) {
        return switch (key) {
            case "protection", "fire_protection", "blast_protection", "projectile_protection", "thorns" -> ARMOR;
            case "feather_falling", "depth_strider", "frost_walker", "soul_speed" -> FEET;
            case "respiration", "aqua_affinity" -> HEAD;
            case "swift_sneak" -> LEGS;
            default -> MAIN;
        };
    }

    static boolean empty(ItemStack item) {
        return item == null || item.getType() == Material.AIR || item.getType().isAir();
    }

    /** Sum of levels on all equipped items that vanilla would NOT count for this enchantment. */
    static int extra(ChaosEnchantPlugin plugin, Player player, String key) {
        if (!plugin.settings().universalEnabled) return 0;
        Enchantment e = plugin.ench(key);
        if (e == null) return 0;
        Set<EquipmentSlot> vanilla = vanillaSlots(key);
        PlayerInventory inv = player.getInventory();
        long sum = 0;
        for (EquipmentSlot slot : SLOTS) {
            if (vanilla.contains(slot)) continue;
            ItemStack item = inv.getItem(slot);
            if (empty(item)) continue;
            sum += item.getEnchantmentLevel(e);
        }
        return (int) Math.min(sum, 100_000);
    }

    /** Sum of levels on all equipped items. */
    static int total(ChaosEnchantPlugin plugin, Player player, String key) {
        if (!plugin.settings().universalEnabled) return 0;
        Enchantment e = plugin.ench(key);
        if (e == null) return 0;
        PlayerInventory inv = player.getInventory();
        long sum = 0;
        for (EquipmentSlot slot : SLOTS) {
            ItemStack item = inv.getItem(slot);
            if (empty(item)) continue;
            sum += item.getEnchantmentLevel(e);
        }
        return (int) Math.min(sum, 100_000);
    }

    static int level(ChaosEnchantPlugin plugin, ItemStack item, String key) {
        if (empty(item)) return 0;
        Enchantment e = plugin.ench(key);
        return e == null ? 0 : item.getEnchantmentLevel(e);
    }

    /** Frost Walker on a weapon: freezes and slows the target. */
    static void freeze(LivingEntity victim, int level) {
        int ticks = Math.min(600, 140 + 40 * level);
        victim.setFreezeTicks(Math.max(victim.getFreezeTicks(), ticks));
        int duration = 20 * (2 + Math.min(level, 20));
        victim.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, duration, Math.min(level, 4), true, true, true));
        victim.getWorld().spawnParticle(Particle.SNOWFLAKE, victim.getLocation().add(0, 1, 0), 20, 0.3, 0.5, 0.3, 0.02);
    }
}
