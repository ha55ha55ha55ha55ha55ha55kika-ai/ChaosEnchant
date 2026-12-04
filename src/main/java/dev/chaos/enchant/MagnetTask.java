package dev.chaos.enchant;

import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

/** Lure: items and experience orbs around the holder fly towards them. */
public final class MagnetTask implements Runnable {

    private final ChaosEnchantPlugin plugin;

    public MagnetTask(ChaosEnchantPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public void run() {
        Settings s = plugin.settings();
        if (!s.universalEnabled) return;

        for (Player player : plugin.getServer().getOnlinePlayers()) {
            int lure = Universal.total(plugin, player, "lure");
            if (lure <= 0 || player.isDead()) continue;

            double radius = Math.min(s.lureMaxRadius, 3.0 + 1.5 * lure);
            double strength = Math.min(1.2, 0.25 + 0.02 * lure);
            Location target = player.getLocation().add(0, 0.8, 0);

            for (Entity entity : player.getNearbyEntities(radius, radius, radius)) {
                if (entity instanceof Item item) {
                    if (item.getPickupDelay() >= 32767) continue;
                    if (player.getUniqueId().equals(item.getThrower()) && item.getTicksLived() < 60) continue;
                } else if (!(entity instanceof ExperienceOrb)) {
                    continue;
                }

                Vector to = target.toVector().subtract(entity.getLocation().toVector());
                double distance = to.length();
                if (distance < 0.8 || distance > radius) continue;
                entity.setVelocity(to.multiply(strength / distance));
            }
        }
    }
}
