package dev.chaos.enchant;

import com.destroystokyo.paper.event.player.PlayerLaunchProjectileEvent;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.Levelled;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityResurrectEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Infinity on food/throwables/blocks, Riptide on any item, Frost Walker, bow enchants from other items. */
public final class UtilityListener implements Listener {

    private final ChaosEnchantPlugin plugin;
    private final Map<UUID, Long> riptideCooldown = new HashMap<>();

    public UtilityListener(ChaosEnchantPlugin plugin) {
        this.plugin = plugin;
    }

    // ---------------------------------------------------------------- Infinity

    /** Eating / drinking an item with Infinity does not use it up. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onConsume(PlayerItemConsumeEvent event) {
        if (!plugin.settings().universalEnabled) return;
        ItemStack item = event.getItem();
        if (Universal.level(plugin, item, "infinity") <= 0) return;

        Player player = event.getPlayer();
        EquipmentSlot hand = event.getHand();
        ItemStack copy = item.clone();
        plugin.getServer().getScheduler().runTask(plugin, () -> player.getInventory().setItem(hand, copy));
    }

    /** Thrown items (snowballs, pearls, potions, ...) with Infinity are not used up. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onLaunch(PlayerLaunchProjectileEvent event) {
        if (!plugin.settings().universalEnabled) return;
        if (Universal.level(plugin, event.getItemStack(), "infinity") > 0) {
            event.setShouldConsume(false);
        }
    }

    /** Placed blocks with Infinity are not used up. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (!plugin.settings().universalEnabled) return;
        ItemStack inHand = event.getItemInHand();
        if (Universal.level(plugin, inHand, "infinity") <= 0) return;

        Player player = event.getPlayer();
        EquipmentSlot hand = event.getHand();
        ItemStack copy = inHand.clone();
        plugin.getServer().getScheduler().runTask(plugin, () -> player.getInventory().setItem(hand, copy));
    }

    /** A Totem of Undying with Infinity is not used up when it saves you. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onResurrect(EntityResurrectEvent event) {
        if (!plugin.settings().universalEnabled) return;
        if (!(event.getEntity() instanceof Player player)) return;

        PlayerInventory inv = player.getInventory();
        EquipmentSlot slot = event.getHand();
        if (slot == null) {
            for (EquipmentSlot candidate : new EquipmentSlot[]{EquipmentSlot.HAND, EquipmentSlot.OFF_HAND}) {
                ItemStack held = inv.getItem(candidate);
                if (held != null && held.getType() == Material.TOTEM_OF_UNDYING) {
                    slot = candidate;
                    break;
                }
            }
        }
        if (slot == null) return;

        ItemStack totem = inv.getItem(slot);
        if (Universal.empty(totem) || Universal.level(plugin, totem, "infinity") <= 0) return;

        ItemStack copy = totem.clone();
        EquipmentSlot target = slot;
        plugin.getServer().getScheduler().runTask(plugin, () -> inv.setItem(target, copy));
    }

    /** Anything with Infinity (armor, tools, ...) never loses durability. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onItemDamage(PlayerItemDamageEvent event) {
        if (!plugin.settings().universalEnabled) return;
        if (Universal.level(plugin, event.getItem(), "infinity") > 0) {
            event.setCancelled(true);
        }
    }

    // ---------------------------------------------------------------- Riptide

    /** Right click with Riptide on a non-trident item while in water or rain. */
    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (!plugin.settings().universalEnabled) return;
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;

        Player player = event.getPlayer();
        ItemStack item = player.getInventory().getItemInMainHand();
        if (item.getType() == Material.TRIDENT) return; // vanilla handles it

        int level = Universal.level(plugin, item, "riptide");
        if (level <= 0) return;

        boolean wet = player.isInWater()
                || (player.getWorld().hasStorm() && player.getLocation().getBlock().getLightFromSky() >= 15);
        if (!wet) return;

        long now = System.currentTimeMillis();
        Long last = riptideCooldown.get(player.getUniqueId());
        if (last != null && now - last < 1000) return;
        riptideCooldown.put(player.getUniqueId(), now);

        double speed = Math.min(3.9, 3.0 * (1.0 + level) / 4.0);
        player.setVelocity(player.getLocation().getDirection().multiply(speed));
        player.startRiptideAttack(20, 8.0f, item);

        World world = player.getWorld();
        world.playSound(player.getLocation(), "item.trident.riptide_3", org.bukkit.SoundCategory.PLAYERS, 1.0f, 1.0f);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        riptideCooldown.remove(event.getPlayer().getUniqueId());
    }

    // ---------------------------------------------------------------- Arrows

    /** Power / Punch / Flame / Piercing from other equipped items boost arrows too. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onShoot(EntityShootBowEvent event) {
        if (!plugin.settings().universalEnabled) return;
        if (!(event.getEntity() instanceof Player player)) return;
        if (!(event.getProjectile() instanceof AbstractArrow arrow)) return;

        ItemStack bow = event.getBow();

        int power = Universal.total(plugin, player, "power") - Universal.level(plugin, bow, "power");
        if (power > 0) arrow.setDamage(arrow.getDamage() + 0.5 * power + 0.5);

        int punch = Universal.total(plugin, player, "punch") - Universal.level(plugin, bow, "punch");
        if (punch > 0) arrow.setKnockbackStrength(arrow.getKnockbackStrength() + Math.min(punch, 100));

        int flame = Universal.total(plugin, player, "flame") - Universal.level(plugin, bow, "flame");
        if (flame > 0) arrow.setFireTicks(2000);

        int piercing = Universal.total(plugin, player, "piercing") - Universal.level(plugin, bow, "piercing");
        if (piercing > 0) arrow.setPierceLevel(Math.min(127, arrow.getPierceLevel() + piercing));
    }

    // ---------------------------------------------------------------- Frost Walker

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (!plugin.settings().universalEnabled) return;
        if (!event.hasChangedBlock()) return;

        Player player = event.getPlayer();
        int level = Universal.extra(plugin, player, "frost_walker");
        if (level <= 0) return;

        int r = Math.min(level, 16) + 2;
        Location to = event.getTo();
        World world = to.getWorld();
        int bx = to.getBlockX();
        int by = to.getBlockY() - 1;
        int bz = to.getBlockZ();

        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                if (dx * dx + dz * dz > r * r) continue;
                Block block = world.getBlockAt(bx + dx, by, bz + dz);
                if (block.getType() != Material.WATER) continue;
                if (!(block.getBlockData() instanceof Levelled water) || water.getLevel() != 0) continue;
                if (!world.getBlockAt(bx + dx, by + 1, bz + dz).getType().isAir()) continue;
                block.setType(Material.FROSTED_ICE);
            }
        }
    }
}
