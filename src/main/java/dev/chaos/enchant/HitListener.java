package dev.chaos.enchant;

import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

public final class HitListener implements Listener {

    private static final EquipmentSlot[] ALL_SLOTS = {
            EquipmentSlot.HAND, EquipmentSlot.OFF_HAND,
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };

    private final ChaosEnchantPlugin plugin;

    public HitListener(ChaosEnchantPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        Settings s = plugin.settings();
        if (s.pool.isEmpty()) return;

        if (event.getEntity() instanceof Player victim && s.target.victim()) {
            enchant(victim, s);
        }
        if (event.getDamager() instanceof Player attacker && s.target.attacker()
                && event.getEntity() != attacker) {
            enchant(attacker, s);
        }
    }

    private void enchant(Player player, Settings s) {
        PlayerInventory inv = player.getInventory();
        ThreadLocalRandom rnd = ThreadLocalRandom.current();

        EquipmentSlot slot;
        if (s.items == Settings.Items.HAND) {
            slot = EquipmentSlot.HAND;
        } else {
            List<EquipmentSlot> filled = new ArrayList<>();
            for (EquipmentSlot es : ALL_SLOTS) {
                if (!isEmpty(inv.getItem(es))) filled.add(es);
            }
            if (filled.isEmpty()) return;
            slot = filled.get(rnd.nextInt(filled.size()));
        }

        ItemStack item = inv.getItem(slot);
        if (isEmpty(item)) return;
        item = item.clone();

        Enchantment last = null;
        int lastLevel = 0;
        for (int i = 0; i < s.amountPerHit; i++) {
            Enchantment e = s.pool.get(rnd.nextInt(s.pool.size()));
            int level = rnd.nextInt(s.minLevel, s.maxLevel + 1);
            item.addUnsafeEnchantment(e, level);
            last = e;
            lastLevel = level;
        }
        inv.setItem(slot, item);

        if (s.notify && last != null) {
            player.sendActionBar(last.displayName(lastLevel));
        }
    }

    private static boolean isEmpty(ItemStack item) {
        return item == null || item.getType() == Material.AIR || item.getType().isAir();
    }
}
