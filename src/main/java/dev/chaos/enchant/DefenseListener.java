package dev.chaos.enchant;

import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityAirChangeEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;

import java.util.EnumSet;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/** Protection family, Feather Falling, Thorns and Respiration on any item. */
public final class DefenseListener implements Listener {

    private static final Set<DamageCause> BYPASS = EnumSet.of(
            DamageCause.VOID, DamageCause.SUICIDE, DamageCause.KILL,
            DamageCause.STARVATION, DamageCause.WORLD_BORDER, DamageCause.CUSTOM);

    private final ChaosEnchantPlugin plugin;

    public DefenseListener(ChaosEnchantPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        Settings s = plugin.settings();
        if (!s.universalEnabled) return;
        if (!(event.getEntity() instanceof Player player)) return;

        DamageCause cause = event.getCause();
        if (BYPASS.contains(cause)) return;

        double epf = Universal.extra(plugin, player, "protection");
        switch (cause) {
            case FIRE, FIRE_TICK, LAVA, HOT_FLOOR, CAMPFIRE ->
                    epf += 2.0 * Universal.extra(plugin, player, "fire_protection");
            case ENTITY_EXPLOSION, BLOCK_EXPLOSION ->
                    epf += 2.0 * Universal.extra(plugin, player, "blast_protection");
            case PROJECTILE ->
                    epf += 2.0 * Universal.extra(plugin, player, "projectile_protection");
            case FALL ->
                    epf += 3.0 * Universal.extra(plugin, player, "feather_falling");
            default -> {
            }
        }
        if (epf <= 0) return;

        epf = Math.min(s.maxEpf, epf);
        double factor = Math.max(0.0, 1.0 - epf / 25.0);
        event.setDamage(event.getDamage() * factor);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onThorns(EntityDamageByEntityEvent event) {
        if (!plugin.settings().universalEnabled) return;
        if (event.getCause() != DamageCause.ENTITY_ATTACK) return;
        if (!(event.getEntity() instanceof Player victim)) return;
        if (!(event.getDamager() instanceof LivingEntity attacker) || attacker.equals(victim)) return;

        int level = Universal.extra(plugin, victim, "thorns");
        if (level <= 0) return;

        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        if (rnd.nextDouble() >= 0.15 * level) return;

        double damage = level > 10 ? level - 10 : 1 + rnd.nextInt(4);
        attacker.damage(damage);
    }

    @EventHandler(ignoreCancelled = true)
    public void onAir(EntityAirChangeEvent event) {
        if (!plugin.settings().universalEnabled) return;
        if (!(event.getEntity() instanceof Player player)) return;
        if (event.getAmount() >= player.getRemainingAir()) return; // only when air is being lost

        int level = Universal.extra(plugin, player, "respiration");
        if (level <= 0) return;

        if (ThreadLocalRandom.current().nextDouble() < level / (level + 1.0)) {
            event.setCancelled(true);
        }
    }
}
