package dev.chaos.enchant;

import org.bukkit.Tag;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.util.Vector;

/**
 * Melee enchantments coming from items that vanilla ignores (off-hand, armor),
 * plus Channeling on any melee weapon.
 */
public final class OffenseListener implements Listener {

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

        double bonus = 0;

        int sharpness = Universal.extra(plugin, attacker, "sharpness");
        if (sharpness > 0) bonus += 0.5 * sharpness + 0.5;

        int smite = Universal.extra(plugin, attacker, "smite");
        if (smite > 0 && Tag.ENTITY_TYPES_SENSITIVE_TO_SMITE.isTagged(victim.getType())) bonus += 2.5 * smite;

        int bane = Universal.extra(plugin, attacker, "bane_of_arthropods");
        if (bane > 0 && Tag.ENTITY_TYPES_SENSITIVE_TO_BANE_OF_ARTHROPODS.isTagged(victim.getType())) bonus += 2.5 * bane;

        int impaling = Universal.extra(plugin, attacker, "impaling");
        if (impaling > 0 && Tag.ENTITY_TYPES_SENSITIVE_TO_IMPALING.isTagged(victim.getType())) bonus += 2.5 * impaling;

        if (bonus > 0) {
            event.setDamage(event.getDamage() + bonus);
        }

        int fire = Universal.extra(plugin, attacker, "fire_aspect");
        if (fire > 0) {
            int ticks = (int) Math.min(80L * fire, 20L * 600);
            victim.setFireTicks(Math.max(victim.getFireTicks(), ticks));
        }

        int knockback = Universal.extra(plugin, attacker, "knockback");
        if (knockback > 0) {
            double power = Math.min(4.0, 0.5 * knockback);
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (!victim.isValid()) return;
                Vector away = victim.getLocation().toVector().subtract(attacker.getLocation().toVector()).setY(0);
                if (away.lengthSquared() < 1.0E-6) return;
                away.normalize().multiply(power).setY(0.1);
                victim.setVelocity(victim.getVelocity().add(away));
            });
        }

        // Channeling: lightning on melee hits during a thunderstorm (any weapon)
        int channeling = Universal.level(plugin, attacker.getInventory().getItemInMainHand(), "channeling")
                + Universal.extra(plugin, attacker, "channeling");
        if (channeling > 0
                && victim.getWorld().isThundering()
                && victim.getLocation().getBlock().getLightFromSky() >= 15) {
            victim.getWorld().strikeLightning(victim.getLocation());
        }
    }
}
