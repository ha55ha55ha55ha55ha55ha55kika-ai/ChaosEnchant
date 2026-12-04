package dev.chaos.enchant;

import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

import java.util.Comparator;
import java.util.List;

/**
 * Melee enchantments coming from items that vanilla ignores (off-hand, armor),
 * arrow / mace enchantments on any melee weapon, and Channeling.
 */
public final class OffenseListener implements Listener {

    /** Guards the Multishot cleave against recursion. */
    private static boolean cleaving;

    private final ChaosEnchantPlugin plugin;

    public OffenseListener(ChaosEnchantPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onAttack(EntityDamageByEntityEvent event) {
        if (!plugin.settings().universalEnabled) return;
        if (event.getCause() != DamageCause.ENTITY_ATTACK) return;
        if (!(event.getDamager() instanceof Player attacker)) return;
        if (!(event.getEntity() instanceof LivingEntity victim) || victim.equals(attacker)) return;

        ItemStack main = attacker.getInventory().getItemInMainHand();
        boolean mace = main.getType() == Material.MACE;

        double bonus = 0;

        int sharpness = Universal.extra(plugin, attacker, "sharpness");
        if (sharpness > 0) bonus += 0.5 * sharpness + 0.5;

        int smite = Universal.extra(plugin, attacker, "smite");
        if (smite > 0 && Tag.ENTITY_TYPES_SENSITIVE_TO_SMITE.isTagged(victim.getType())) bonus += 2.5 * smite;

        int bane = Universal.extra(plugin, attacker, "bane_of_arthropods");
        if (bane > 0 && Tag.ENTITY_TYPES_SENSITIVE_TO_BANE_OF_ARTHROPODS.isTagged(victim.getType())) bonus += 2.5 * bane;

        int impaling = Universal.extra(plugin, attacker, "impaling");
        if (impaling > 0 && Tag.ENTITY_TYPES_SENSITIVE_TO_IMPALING.isTagged(victim.getType())) bonus += 2.5 * impaling;

        // Power: bow enchantment used as melee damage
        int power = Universal.total(plugin, attacker, "power");
        if (power > 0) bonus += 0.5 * power + 0.5;

        // Density: damage per block fallen (the mace handles itself)
        int density = Universal.total(plugin, attacker, "density") - (mace ? Universal.level(plugin, main, "density") : 0);
        float fall = attacker.getFallDistance();
        if (density > 0 && fall > 1.5f) bonus += 0.5 * density * Math.min(fall, 100f);

        if (bonus > 0) {
            event.setDamage(event.getDamage() + bonus);
        }

        // Breach: ignore part of the target's armor (the mace handles itself)
        int breach = Universal.total(plugin, attacker, "breach") - (mace ? Universal.level(plugin, main, "breach") : 0);
        if (breach > 0) {
            double ignored = Math.min(1.0, 0.15 * breach);
            AttributeInstance armorAttr = victim.getAttribute(Attribute.ARMOR);
            AttributeInstance toughAttr = victim.getAttribute(Attribute.ARMOR_TOUGHNESS);
            double armor = armorAttr == null ? 0 : armorAttr.getValue();
            double toughness = toughAttr == null ? 0 : toughAttr.getValue();
            double damage = event.getDamage();
            double reduction = Math.min(20.0, Math.max(armor / 5.0, armor - damage / (2.0 + toughness / 4.0))) / 25.0;
            if (reduction > 0 && reduction < 1) {
                event.setDamage(damage * (1.0 - reduction * (1.0 - ignored)) / (1.0 - reduction));
            }
        }

        // Fire Aspect (from other items) and Flame
        int fireAspect = Universal.extra(plugin, attacker, "fire_aspect");
        int flame = Universal.total(plugin, attacker, "flame");
        int fireTicks = Math.max(
                fireAspect > 0 ? (int) Math.min(80L * fireAspect, 20L * 600) : 0,
                flame > 0 ? 100 : 0);
        if (fireTicks > 0) {
            victim.setFireTicks(Math.max(victim.getFireTicks(), fireTicks));
        }

        // Frost Walker on a weapon: freezes the target
        int frost = Universal.extra(plugin, attacker, "frost_walker");
        if (frost > 0) {
            Universal.freeze(victim, frost);
        }

        // Knockback (from other items) and Punch
        int knockback = Universal.extra(plugin, attacker, "knockback");
        int punch = Universal.total(plugin, attacker, "punch");
        double push = Math.min(4.0, 0.5 * knockback + 0.6 * punch);
        if (push > 0) {
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (!victim.isValid()) return;
                Vector away = victim.getLocation().toVector().subtract(attacker.getLocation().toVector()).setY(0);
                if (away.lengthSquared() < 1.0E-6) return;
                away.normalize().multiply(push).setY(0.1);
                victim.setVelocity(victim.getVelocity().add(away));
            });
        }

        // Multishot: the hit also cleaves nearby enemies (2 extra targets per level)
        int multishot = Universal.total(plugin, attacker, "multishot");
        if (multishot > 0 && !cleaving) {
            int targets = (int) Math.min(2L * multishot, 20L);
            double cleave = event.getDamage() * 0.5;
            List<LivingEntity> nearby = victim.getWorld().getNearbyLivingEntities(victim.getLocation(), 3.5).stream()
                    .filter(e -> !e.equals(attacker) && !e.equals(victim) && !(e instanceof ArmorStand))
                    .sorted(Comparator.comparingDouble(e -> e.getLocation().distanceSquared(victim.getLocation())))
                    .limit(targets)
                    .toList();
            cleaving = true;
            try {
                for (LivingEntity other : nearby) {
                    other.damage(cleave, attacker);
                }
            } finally {
                cleaving = false;
            }
        }

        // Channeling: lightning on melee hits during a thunderstorm (any weapon)
        int channeling = Universal.level(plugin, main, "channeling") + Universal.extra(plugin, attacker, "channeling");
        if (channeling > 0
                && victim.getWorld().isThundering()
                && victim.getLocation().getBlock().getLightFromSky() >= 15) {
            victim.getWorld().strikeLightning(victim.getLocation());
        }
    }
}
