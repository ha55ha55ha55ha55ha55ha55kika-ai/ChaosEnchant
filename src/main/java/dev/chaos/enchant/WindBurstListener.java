package dev.chaos.enchant;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Vanilla Wind Burst only fires for the mace smash attack. This makes it
 * work on every other melee weapon too, at any enchantment level.
 */
public final class WindBurstListener implements Listener {

    private final ChaosEnchantPlugin plugin;
    private final Map<UUID, Long> fallProtection = new HashMap<>();

    public WindBurstListener(ChaosEnchantPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onAttack(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player player)) return;
        if (event.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;

        Settings s = plugin.settings();
        Enchantment windBurst = plugin.windBurst();
        if (!s.windEnabled || windBurst == null) return;

        ItemStack item = player.getInventory().getItemInMainHand();
        if (item.getType() == Material.MACE) return; // vanilla handles the mace

        int level = item.getEnchantmentLevel(windBurst);
        if (level <= 0) return;

        if (s.negateFall) {
            fallProtection.put(player.getUniqueId(), System.currentTimeMillis() + s.fallProtectionMillis);
        }

        // one tick later so vanilla attack code can't overwrite the velocity
        plugin.getServer().getScheduler().runTask(plugin, () -> burst(player, level, s));
    }

    private void burst(Player player, int level, Settings s) {
        if (!player.isOnline()) return;

        double up = Math.min(s.windMax, s.windBase + s.windPerLevel * level);
        player.setVelocity(player.getVelocity().setY(up));

        Location center = player.getLocation();
        World world = center.getWorld();
        double push = Math.min(s.pushMax, s.pushBase + s.pushPerLevel * level);

        for (LivingEntity entity : world.getNearbyLivingEntities(center, s.pushRadius)) {
            if (entity.equals(player)) continue;
            Vector away = entity.getLocation().toVector().subtract(center.toVector()).setY(0);
            if (away.lengthSquared() > 1.0E-6) {
                away.normalize().multiply(push);
            } else {
                away = new Vector(0, 0, 0);
            }
            entity.setVelocity(entity.getVelocity().add(away.setY(Math.min(s.pushMax, 0.4 + push * 0.3))));
        }

        world.spawnParticle(Particle.GUST_EMITTER_LARGE, center, 1);
        world.playSound(center, "entity.wind_charge.wind_burst", SoundCategory.PLAYERS, 1.0f, 1.0f);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFall(EntityDamageEvent event) {
        if (event.getCause() != EntityDamageEvent.DamageCause.FALL) return;
        if (!(event.getEntity() instanceof Player player)) return;

        Long expiry = fallProtection.remove(player.getUniqueId());
        if (expiry != null && expiry > System.currentTimeMillis()) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        fallProtection.remove(event.getPlayer().getUniqueId());
    }
}
