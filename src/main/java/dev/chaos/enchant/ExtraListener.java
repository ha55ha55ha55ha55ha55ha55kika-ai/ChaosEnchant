package dev.chaos.enchant;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.loot.LootContext;
import org.bukkit.loot.LootTable;

import java.util.Collection;
import java.util.concurrent.ThreadLocalRandom;

/** Creative uses for enchantments that normally do nothing on the item they are on. */
public final class ExtraListener implements Listener {

    private static final String[] TOOL_SUFFIXES = {"_PICKAXE", "_AXE", "_SHOVEL", "_HOE"};
    private static final Material[] FALLBACK_TREASURE = {
            Material.NAME_TAG, Material.SADDLE, Material.NAUTILUS_SHELL, Material.BOW
    };

    private final ChaosEnchantPlugin plugin;

    public ExtraListener(ChaosEnchantPlugin plugin) {
        this.plugin = plugin;
    }

    /** Vanilla tools already handle Efficiency / Fortune / Silk Touch themselves. */
    static boolean isTool(Material material) {
        if (material == Material.SHEARS) return true;
        String name = material.name();
        for (String suffix : TOOL_SUFFIXES) {
            if (name.endsWith(suffix)) return true;
        }
        return false;
    }

    // ---------------------------------------------------------------- Looting / Luck of the Sea

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(EntityDeathEvent event) {
        Settings s = plugin.settings();
        if (!s.universalEnabled) return;

        LivingEntity dead = event.getEntity();
        Player killer = dead.getKiller();
        if (killer == null) return;

        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        ItemStack thrown = plugin.throwListener().activeItem();

        // Looting from items vanilla ignores (off-hand, armor, thrown item)
        int looting = Universal.extra(plugin, killer, "looting") + Universal.level(plugin, thrown, "looting");
        if (looting > 0 && s.lootMaxExtra > 0) {
            int cap = Math.min(looting, s.lootMaxExtra);
            for (ItemStack drop : event.getDrops()) {
                if (Universal.empty(drop)) continue;
                int add = rnd.nextInt(cap + 1);
                if (add > 0) {
                    drop.setAmount(Math.min(drop.getMaxStackSize(), drop.getAmount() + add));
                }
            }
        }

        // Luck of the Sea: chance for a fishing treasure
        int luck = Universal.total(plugin, killer, "luck_of_the_sea") + Universal.level(plugin, thrown, "luck_of_the_sea");
        if (luck > 0 && rnd.nextDouble() < Math.min(1.0, s.luckChance * luck)) {
            ItemStack treasure = treasure(dead.getLocation(), luck);
            if (treasure != null) event.getDrops().add(treasure);
        }

        // Mending: every kill repairs equipped items and the thrown item
        int exp = Math.max(1, event.getDroppedExp());
        PlayerInventory inv = killer.getInventory();
        for (EquipmentSlot slot : Universal.SLOTS) {
            ItemStack equipped = inv.getItem(slot);
            if (repair(equipped, exp)) inv.setItem(slot, equipped);
        }
        repair(thrown, exp);

        // Silk Touch: chance for a trophy (head or spawn egg)
        int silk = Universal.total(plugin, killer, "silk_touch") + Universal.level(plugin, thrown, "silk_touch");
        if (silk > 0 && rnd.nextDouble() < Math.min(1.0, s.silkChance * silk)) {
            ItemStack trophy = trophy(dead);
            if (trophy != null) event.getDrops().add(trophy);
        }
    }

    private boolean repair(ItemStack item, int exp) {
        int mending = Universal.level(plugin, item, "mending");
        if (mending <= 0) return false;
        ItemMeta meta = item.getItemMeta();
        if (!(meta instanceof Damageable damageable) || damageable.getDamage() <= 0) return false;
        long amount = 2L * exp * mending;
        damageable.setDamage((int) Math.max(0L, damageable.getDamage() - amount));
        item.setItemMeta(meta);
        return true;
    }

    private ItemStack trophy(LivingEntity dead) {
        EntityType type = dead.getType();
        Material head = switch (type) {
            case ZOMBIE -> Material.ZOMBIE_HEAD;
            case SKELETON -> Material.SKELETON_SKULL;
            case WITHER_SKELETON -> Material.WITHER_SKELETON_SKULL;
            case CREEPER -> Material.CREEPER_HEAD;
            case PIGLIN -> Material.PIGLIN_HEAD;
            case ENDER_DRAGON -> Material.DRAGON_HEAD;
            case PLAYER -> Material.PLAYER_HEAD;
            default -> null;
        };
        if (head == null) {
            Material egg = Material.matchMaterial(type.name() + "_SPAWN_EGG");
            return egg == null ? null : new ItemStack(egg);
        }
        ItemStack stack = new ItemStack(head);
        if (dead instanceof Player victim && stack.getItemMeta() instanceof SkullMeta meta) {
            meta.setOwningPlayer(victim);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private ItemStack treasure(Location location, int luck) {
        try {
            LootTable table = plugin.getServer().getLootTable(NamespacedKey.minecraft("gameplay/fishing/treasure"));
            if (table != null) {
                LootContext context = new LootContext.Builder(location).luck((float) luck).build();
                Collection<ItemStack> loot = table.populateLoot(ThreadLocalRandom.current(), context);
                if (!loot.isEmpty()) return loot.iterator().next();
            }
        } catch (Exception ignored) {
            // the table may need parameters we cannot provide: use the fallback below
        }
        return new ItemStack(FALLBACK_TREASURE[ThreadLocalRandom.current().nextInt(FALLBACK_TREASURE.length)]);
    }

    // ---------------------------------------------------------------- Fortune / Silk Touch on non-tools

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockDrop(BlockDropItemEvent event) {
        Settings s = plugin.settings();
        if (!s.universalEnabled) return;

        ItemStack tool = event.getPlayer().getInventory().getItemInMainHand();
        if (Universal.empty(tool) || isTool(tool.getType())) return;

        if (Universal.level(plugin, tool, "silk_touch") > 0) {
            Material type = event.getBlockState().getType();
            if (type.isItem() && !type.isAir()) {
                Location at = event.getBlockState().getLocation().add(0.5, 0.5, 0.5);
                event.getItems().clear();
                at.getWorld().dropItemNaturally(at, new ItemStack(type));
            }
            return;
        }

        int fortune = Universal.level(plugin, tool, "fortune");
        if (fortune > 0 && s.fortuneMaxExtra > 0) {
            int cap = Math.min(fortune, s.fortuneMaxExtra);
            for (Item item : event.getItems()) {
                ItemStack stack = item.getItemStack();
                int multiplier = 1 + ThreadLocalRandom.current().nextInt(cap + 1);
                stack.setAmount(Math.min(stack.getMaxStackSize(), stack.getAmount() * multiplier));
                item.setItemStack(stack);
            }
        }
    }

    // ---------------------------------------------------------------- Curse of Binding on any item

    @EventHandler(ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent event) {
        if (!plugin.settings().universalEnabled) return;
        if (Universal.level(plugin, event.getItemDrop().getItemStack(), "binding_curse") > 0) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        if (!plugin.settings().universalEnabled) return;
        if (!(event.getWhoClicked() instanceof Player)) return;

        ItemStack current = event.getCurrentItem();
        ItemStack cursor = event.getCursor();
        boolean currentBound = Universal.level(plugin, current, "binding_curse") > 0;
        boolean cursorBound = Universal.level(plugin, cursor, "binding_curse") > 0;
        if (!currentBound && !cursorBound) return;

        Inventory clicked = event.getClickedInventory();
        InventoryAction action = event.getAction();

        // dropping it from the slot or from the cursor
        if (currentBound && (action == InventoryAction.DROP_ALL_SLOT || action == InventoryAction.DROP_ONE_SLOT)) {
            event.setCancelled(true);
            return;
        }
        if (cursorBound && (clicked == null
                || action == InventoryAction.DROP_ALL_CURSOR || action == InventoryAction.DROP_ONE_CURSOR)) {
            event.setCancelled(true);
            return;
        }

        // putting it into a chest / hopper / any non-player inventory
        if (cursorBound && clicked != null && isExternal(clicked)) {
            event.setCancelled(true);
            return;
        }
        if (currentBound && action == InventoryAction.MOVE_TO_OTHER_INVENTORY
                && clicked != null && !isExternal(clicked) && isExternal(event.getView().getTopInventory())) {
            event.setCancelled(true);
        }
    }

    private static boolean isExternal(Inventory inventory) {
        InventoryType type = inventory.getType();
        return type != InventoryType.PLAYER && type != InventoryType.CRAFTING;
    }
}
