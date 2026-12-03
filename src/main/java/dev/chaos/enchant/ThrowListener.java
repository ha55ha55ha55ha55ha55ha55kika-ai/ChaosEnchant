package dev.chaos.enchant;

import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.SoundCategory;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Loyalty on any weapon: right click throws it, it hits once and flies back. */
public final class ThrowListener implements Listener {

    private final ChaosEnchantPlugin plugin;
    private final Set<Flight> flights = new HashSet<>();

    public ThrowListener(ChaosEnchantPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        Settings s = plugin.settings();
        if (!s.universalEnabled || !s.throwEnabled) return;
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;

        Player player = event.getPlayer();
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (Universal.empty(hand) || !throwable(hand.getType(), s)) return;

        int loyalty = Universal.level(plugin, hand, "loyalty");
        if (loyalty <= 0) return;

        event.setCancelled(true);

        ItemStack thrown = hand.clone();
        thrown.setAmount(1);
        if (hand.getAmount() > 1) {
            hand.setAmount(hand.getAmount() - 1);
            player.getInventory().setItemInMainHand(hand);
        } else {
            player.getInventory().setItemInMainHand(null);
        }

        player.swingMainHand();
        player.getWorld().playSound(player.getLocation(), "item.trident.throw", SoundCategory.PLAYERS, 1.0f, 1.0f);
        flights.add(new Flight(player, thrown, loyalty, s));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        for (Flight flight : new ArrayList<>(flights)) {
            if (flight.ownerId.equals(id)) flight.finish();
        }
    }

    /** Called on plugin disable: nothing may stay in the air. */
    public void shutdown() {
        for (Flight flight : new ArrayList<>(flights)) {
            flight.finish();
        }
    }

    private static boolean throwable(Material material, Settings s) {
        if (material == Material.TRIDENT) return false; // vanilla handles it
        String name = material.name();
        for (String suffix : s.throwSuffixes) {
            if (name.endsWith(suffix)) return true;
        }
        return false;
    }

    private final class Flight implements Runnable {
        final UUID ownerId;
        final Player owner;
        final ItemStack item;
        final int loyalty;
        final Settings s;
        final ItemDisplay display;
        final BukkitTask task;

        Location pos;
        Vector dir;
        double traveled;
        boolean returning;
        boolean done;
        int ticks;
        float spin;

        Flight(Player owner, ItemStack item, int loyalty, Settings s) {
            this.owner = owner;
            this.ownerId = owner.getUniqueId();
            this.item = item;
            this.loyalty = loyalty;
            this.s = s;

            this.dir = owner.getLocation().getDirection().normalize();
            this.pos = owner.getEyeLocation().add(dir.clone().multiply(0.6)).subtract(0, 0.2, 0);
            this.pos.setDirection(dir);

            this.display = pos.getWorld().spawn(pos, ItemDisplay.class, d -> {
                d.setItemStack(item);
                d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
                d.setPersistent(false);
                d.setTeleportDuration(1);
                d.setInterpolationDuration(1);
                d.setViewRange(2.0f);
                d.setTransformation(transform(0f));
            });

            this.task = plugin.getServer().getScheduler().runTaskTimer(plugin, this, 1L, 1L);
        }

        private Transformation transform(float angle) {
            return new Transformation(new Vector3f(), new Quaternionf().rotateZ(angle),
                    new Vector3f(1.6f, 1.6f, 1.6f), new Quaternionf());
        }

        @Override
        public void run() {
            if (done) return;
            if (!display.isValid() || !owner.isOnline() || owner.isDead()
                    || !owner.getWorld().equals(pos.getWorld())) {
                finish();
                return;
            }

            ticks++;
            spin += 0.7f;
            if (ticks > s.throwMaxTicks) returning = true;

            World world = pos.getWorld();
            if (!returning) {
                double step = s.throwSpeed;
                RayTraceResult hit = world.rayTrace(pos, dir, step, FluidCollisionMode.NEVER, true, 0.3,
                        e -> e instanceof LivingEntity && !(e instanceof ArmorStand) && !e.equals(owner));
                if (hit != null && hit.getHitEntity() instanceof LivingEntity target) {
                    pos = hit.getHitPosition().toLocation(world);
                    hitEntity(target);
                    returning = true;
                } else if (hit != null && hit.getHitBlock() != null) {
                    pos = hit.getHitPosition().toLocation(world);
                    world.playSound(pos, "item.trident.hit_ground", SoundCategory.PLAYERS, 1.0f, 1.0f);
                    returning = true;
                } else {
                    pos.add(dir.clone().multiply(step));
                    traveled += step;
                    if (traveled >= s.throwRange) returning = true;
                }
            } else {
                Location target = owner.getEyeLocation().subtract(0, 0.5, 0);
                Vector to = target.toVector().subtract(pos.toVector());
                double dist = to.length();
                double speed = Math.min(3.0, 0.8 + 0.2 * loyalty);
                if (dist <= Math.max(speed, 1.3)) {
                    finish();
                    return;
                }
                dir = to.multiply(1.0 / dist);
                pos.add(dir.clone().multiply(speed));
            }

            pos.setDirection(dir);
            display.teleport(pos);
            display.setTransformation(transform(spin));
            display.setInterpolationDelay(0);
        }

        private int lvl(String key) {
            return Universal.level(plugin, item, key);
        }

        private void hitEntity(LivingEntity target) {
            double damage = s.throwDamage;

            int sharpness = lvl("sharpness");
            if (sharpness > 0) damage += 0.5 * sharpness + 0.5;
            int smite = lvl("smite");
            if (smite > 0 && Tag.ENTITY_TYPES_SENSITIVE_TO_SMITE.isTagged(target.getType())) damage += 2.5 * smite;
            int bane = lvl("bane_of_arthropods");
            if (bane > 0 && Tag.ENTITY_TYPES_SENSITIVE_TO_BANE_OF_ARTHROPODS.isTagged(target.getType())) damage += 2.5 * bane;
            int impaling = lvl("impaling");
            if (impaling > 0 && Tag.ENTITY_TYPES_SENSITIVE_TO_IMPALING.isTagged(target.getType())) damage += 2.5 * impaling;

            target.damage(damage, owner);

            int fire = lvl("fire_aspect");
            if (fire > 0 && target.isValid()) {
                int ticks = (int) Math.min(80L * fire, 20L * 600);
                target.setFireTicks(Math.max(target.getFireTicks(), ticks));
            }

            int knockback = lvl("knockback");
            if (knockback > 0 && target.isValid()) {
                Vector push = dir.clone().setY(0);
                if (push.lengthSquared() > 1.0E-6) {
                    push.normalize().multiply(Math.min(4.0, 0.5 * knockback)).setY(0.2);
                    target.setVelocity(target.getVelocity().add(push));
                }
            }

            if (lvl("channeling") > 0 && target.getWorld().isThundering()
                    && target.getLocation().getBlock().getLightFromSky() >= 15) {
                target.getWorld().strikeLightning(target.getLocation());
            }

            target.getWorld().playSound(pos, "item.trident.hit", SoundCategory.PLAYERS, 1.0f, 1.0f);
        }

        /** Ends the flight and hands the item back (or drops it if the owner is gone). */
        void finish() {
            if (done) return;
            done = true;
            task.cancel();
            flights.remove(this);

            Location at = display.isValid() ? display.getLocation() : pos;
            if (display.isValid()) display.remove();

            if (owner.isOnline() && !owner.isDead()) {
                PlayerInventory inv = owner.getInventory();
                if (Universal.empty(inv.getItemInMainHand())) {
                    inv.setItemInMainHand(item);
                } else {
                    Map<Integer, ItemStack> left = inv.addItem(item);
                    for (ItemStack rest : left.values()) {
                        owner.getWorld().dropItemNaturally(owner.getLocation(), rest);
                    }
                }
                owner.getWorld().playSound(owner.getLocation(), "item.trident.return", SoundCategory.PLAYERS, 1.0f, 1.0f);
            } else {
                at.getWorld().dropItemNaturally(at, item);
            }
        }
    }
}
