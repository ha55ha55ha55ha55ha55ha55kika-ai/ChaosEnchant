package dev.chaos.enchant;

import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.List;

/** What the enchantments on a food item give to whoever eats it or is fed with it. */
final class Buffs {

    private record Buff(String enchant, PotionEffectType type) {
    }

    private static final List<Buff> TABLE = List.of(
            new Buff("protection", PotionEffectType.RESISTANCE),
            new Buff("fire_protection", PotionEffectType.FIRE_RESISTANCE),
            new Buff("feather_falling", PotionEffectType.SLOW_FALLING),
            new Buff("respiration", PotionEffectType.WATER_BREATHING),
            new Buff("aqua_affinity", PotionEffectType.CONDUIT_POWER),
            new Buff("depth_strider", PotionEffectType.DOLPHINS_GRACE),
            new Buff("soul_speed", PotionEffectType.SPEED),
            new Buff("wind_burst", PotionEffectType.JUMP_BOOST),
            new Buff("sharpness", PotionEffectType.STRENGTH),
            new Buff("efficiency", PotionEffectType.HASTE),
            new Buff("power", PotionEffectType.HEALTH_BOOST),
            new Buff("thorns", PotionEffectType.REGENERATION),
            new Buff("swift_sneak", PotionEffectType.NIGHT_VISION),
            new Buff("luck_of_the_sea", PotionEffectType.LUCK),
            new Buff("unbreaking", PotionEffectType.ABSORPTION),
            new Buff("vanishing_curse", PotionEffectType.INVISIBILITY)
    );

    private Buffs() {
    }

    /**
     * Applies healing, extra food and potion effects of the item's enchantments to the target.
     *
     * @return true if anything was applied
     */
    static boolean apply(ChaosEnchantPlugin plugin, LivingEntity target, ItemStack item) {
        Settings s = plugin.settings();
        World world = target.getWorld();
        boolean used = false;

        // Mending: heals 4 HP per level
        int mending = Universal.level(plugin, item, "mending");
        if (mending > 0) {
            AttributeInstance maxAttr = target.getAttribute(Attribute.MAX_HEALTH);
            double max = maxAttr == null ? target.getHealth() : maxAttr.getValue();
            if (target.getHealth() < max) {
                target.setHealth(Math.min(max, target.getHealth() + 4.0 * mending));
                world.spawnParticle(Particle.HEART, target.getEyeLocation(), 5, 0.4, 0.4, 0.4, 0);
                used = true;
            }
        }

        // Fortune: a bigger meal for players
        int fortune = Universal.level(plugin, item, "fortune");
        if (fortune > 0 && target instanceof Player player && player.getFoodLevel() < 20) {
            int food = Math.min(20, player.getFoodLevel() + 2 * fortune);
            player.setFoodLevel(food);
            player.setSaturation(Math.min(food, player.getSaturation() + 2.0f * fortune));
            used = true;
        }

        // Potion effects
        for (Buff buff : TABLE) {
            int level = Universal.level(plugin, item, buff.enchant());
            if (level <= 0) continue;
            int seconds = Math.min(s.feedMaxSeconds, 30 * level);
            int amplifier = Math.min(4, level - 1);
            target.addPotionEffect(new PotionEffect(buff.type(), seconds * 20, amplifier));
            world.spawnParticle(Particle.HAPPY_VILLAGER, target.getEyeLocation(), 4, 0.4, 0.4, 0.4, 0);
            used = true;
        }
        return used;
    }
}
