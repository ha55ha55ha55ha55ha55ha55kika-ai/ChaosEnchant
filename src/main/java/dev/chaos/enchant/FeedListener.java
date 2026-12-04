package dev.chaos.enchant;

import org.bukkit.GameMode;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Ageable;
import org.bukkit.entity.Animals;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Tameable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityBreedEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.List;

/**
 * Feeding mobs and players with enchanted items (right click, sneak for everything except taming):
 * Lure / Loyalty tame, Mending heals, Quick Charge grows babies, Fortune / Multishot
 * start breeding (Multishot = twins), Infinity keeps the item, and many enchantments
 * give the fed mob a potion effect.
 */
public final class FeedListener implements Listener {

    private final ChaosEnchantPlugin plugin;
    private final NamespacedKey twinsKey;

    public FeedListener(ChaosEnchantPlugin plugin) {
        this.plugin = plugin;
        this.twinsKey = new NamespacedKey(plugin, "twins");
    }

    private int lvl(ItemStack item, String key) {
        return Universal.level(plugin, item, key);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFeed(PlayerInteractEntityEvent event) {
        Settings s = plugin.settings();
        if (!s.universalEnabled || !s.feedEnabled) return;
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (!(event.getRightClicked() instanceof LivingEntity target) || target instanceof ArmorStand) return;
        if (target instanceof Player && !s.feedPlayers) return;

        Player player = event.getPlayer();
        ItemStack item = player.getInventory().getItemInMainHand();
        if (Universal.empty(item)) return;

        // taming works without sneaking so a bone with Lure tames a wolf with a plain right click
        boolean tameItem = lvl(item, "lure") > 0 || lvl(item, "loyalty") > 0;
        boolean wild = tameItem && target instanceof Tameable t && !t.isTamed();
        if (!wild && s.feedRequireSneak && !player.isSneaking()) return;

        World world = target.getWorld();
        boolean used = false;

        if (wild && target instanceof Tameable tameable) {
            tameable.setTamed(true);
            tameable.setOwner(player);
            world.spawnParticle(Particle.HEART, target.getEyeLocation(), 8, 0.4, 0.4, 0.4, 0);
            used = true;
        }

        // Quick Charge: babies grow up faster
        int quick = lvl(item, "quick_charge");
        if (quick > 0 && target instanceof Ageable baby && !baby.isAdult()) {
            baby.setAge((int) Math.min(0L, baby.getAge() + 1200L * quick));
            world.spawnParticle(Particle.HAPPY_VILLAGER, target.getEyeLocation(), 8, 0.4, 0.4, 0.4, 0);
            used = true;
        }

        // Fortune / Multishot: any item works as breeding food (Multishot = twins)
        int fortune = lvl(item, "fortune");
        int multishot = lvl(item, "multishot");
        if ((fortune > 0 || multishot > 0) && target instanceof Animals animal && animal.isAdult()) {
            animal.setLoveModeTicks(600);
            if (multishot > 0) {
                animal.getPersistentDataContainer().set(twinsKey, PersistentDataType.INTEGER, multishot);
            }
            world.spawnParticle(Particle.HEART, target.getEyeLocation(), 8, 0.4, 0.4, 0.4, 0);
            used = true;
        }

        // Healing, meals and potion effects (shared with eating)
        if (Buffs.apply(plugin, target, item)) {
            used = true;
        }

        if (!used) return;
        event.setCancelled(true);

        // Food is used up, tools are not; Infinity keeps everything
        boolean infinity = lvl(item, "infinity") > 0;
        if (!infinity && item.getType().getMaxStackSize() > 1 && player.getGameMode() != GameMode.CREATIVE) {
            if (item.getAmount() <= 1) {
                player.getInventory().setItemInMainHand(null);
            } else {
                item.setAmount(item.getAmount() - 1);
                player.getInventory().setItemInMainHand(item);
            }
        }
    }

    /** Eating or drinking an enchanted item gives the eater the same buffs. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEat(PlayerItemConsumeEvent event) {
        Settings s = plugin.settings();
        if (!s.universalEnabled || !s.eatBuffs) return;

        Player player = event.getPlayer();
        ItemStack eaten = event.getItem().clone();
        // one tick later, so milk and the food itself cannot overwrite the result
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (player.isOnline() && !player.isDead()) {
                Buffs.apply(plugin, player, eaten);
            }
        });
    }

    /** Twins: a Multishot feeding gives extra babies (one per level, at most 4). */
    @EventHandler
    public void onBreed(EntityBreedEvent event) {
        if (!plugin.settings().universalEnabled) return;

        int twins = Math.max(readTwins(event.getMother()), readTwins(event.getFather()));
        event.getMother().getPersistentDataContainer().remove(twinsKey);
        event.getFather().getPersistentDataContainer().remove(twinsKey);
        if (twins <= 0) return;

        LivingEntity child = event.getEntity();
        int extra = Math.min(twins, 4);
        for (int i = 0; i < extra; i++) {
            Entity twin = child.getWorld().spawnEntity(child.getLocation(), child.getType());
            if (twin instanceof Ageable baby) {
                baby.setBaby();
            }
        }
    }

    private int readTwins(LivingEntity parent) {
        Integer value = parent.getPersistentDataContainer().get(twinsKey, PersistentDataType.INTEGER);
        return value == null ? 0 : value;
    }
}
