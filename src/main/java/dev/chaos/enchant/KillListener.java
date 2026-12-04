package dev.chaos.enchant;

import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/** Killing a mob rolls random enchantments onto the killer's item. */
public final class KillListener implements Listener {

    private final ChaosEnchantPlugin plugin;

    public KillListener(ChaosEnchantPlugin plugin) {
        this.plugin = plugin;
    }

    private record Rolled(Enchantment enchantment, int level) {
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(EntityDeathEvent event) {
        Settings s = plugin.settings();
        if (s.pool.isEmpty()) return;

        LivingEntity dead = event.getEntity();
        if (dead instanceof ArmorStand) return;
        if (dead instanceof Player && !s.killPlayers) return;

        Player killer = dead.getKiller();
        if (killer == null || killer.equals(dead)) return;

        // A kill made by a thrown (Loyalty) item enchants that item, not the one in the hand
        ItemStack thrown = plugin.throwListener().activeItem();
        if (thrown != null) {
            Rolled rolled = roll(thrown, s);
            notifyPlayer(killer, rolled, s);
            return;
        }

        PlayerInventory inv = killer.getInventory();
        EquipmentSlot slot;
        if (s.items == Settings.Items.HAND) {
            slot = EquipmentSlot.HAND;
        } else {
            List<EquipmentSlot> filled = new ArrayList<>();
            for (EquipmentSlot es : Universal.SLOTS) {
                if (!Universal.empty(inv.getItem(es))) filled.add(es);
            }
            if (filled.isEmpty()) return;
            slot = filled.get(ThreadLocalRandom.current().nextInt(filled.size()));
        }

        ItemStack item = inv.getItem(slot);
        if (Universal.empty(item)) return;
        item = item.clone();
        Rolled rolled = roll(item, s);
        inv.setItem(slot, item);
        notifyPlayer(killer, rolled, s);
    }

    private Rolled roll(ItemStack item, Settings s) {
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        Rolled last = null;
        for (int i = 0; i < s.amountPerKill; i++) {
            Enchantment e = s.pool.get(rnd.nextInt(s.pool.size()));
            int level = rnd.nextInt(s.minLevel, s.maxLevel + 1);
            item.addUnsafeEnchantment(e, level);
            last = new Rolled(e, level);
        }
        return last;
    }

    private void notifyPlayer(Player player, Rolled rolled, Settings s) {
        if (s.notify && rolled != null) {
            player.sendActionBar(rolled.enchantment().displayName(rolled.level()));
        }
    }
}
