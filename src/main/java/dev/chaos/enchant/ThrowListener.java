package dev.chaos.enchant;

import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Particle;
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
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Loyalty on ANY item: right click throws it, it hits and flies back.
 * Other enchantments change the throw (Multishot = more throws, Piercing, Quick Charge, ...).
 */
public final class ThrowListener implements Listener {

    private final ChaosEnchantPlugin plugin;
    private final Set<Flight> flights = new HashSet<>();
    private final Map<UUID, Long> cooldown = new HashMap<>();

    /** The real item of the throw that is dealing damage right now (used by KillListener). */
    private ItemStack activeItem;

    public ThrowListener(ChaosEnchantPlugin plugin) {
        this.plugin = plugin;
    }

    public ItemStack activeItem() {
        return activeItem;
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        Settings s = plugin.settings();
        if (!s.universalEnabled || !s.throwEnabled) return;
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;

        Player player = event.getPlayer();
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (Universal.empty(hand) || s.throwExcluded.contains(hand.getType().name())) return;

        int loyalty = Universal.level(plugin, hand, "loyalty");
        if (loyalty <= 0) return;

        event.setCancelled(true);

        UUID id = player.getUniqueId();
        int active = 0;
        for (Flight f : flights) {
            if (f.ownerId.equals(id)) active++;
        }
        if (active >= s.throwMaxActive) return;

        boolean infinite = Universal.level(plugin, hand, "infinity") > 0;
        if (infinite) {
            int quick = Universal.level(plugin, hand, "quick_charge");
            long wait = Math.max(1, 10 - 2L * quick) * 50L;
            long now = System.currentTimeMillis();
            Long next = cooldown.get(id);
            if (next != null && now < next) return;
            cooldown.put(id, now + wait);
        }

        ItemStack thrown = hand.clone();
        thrown.setAmount(1);
        ItemStack real = null;
        if (!infinite) {
            real = thrown;
            if (hand.getAmount() > 1) {
                hand.setAmount(hand.getAmount() - 1);
                player.getInventory().setItemInMainHand(hand);
            } else {
                player.getInventory().setItemInMainHand(null);
            }
        }

        int pairs = Math.min(Universal.level(plugin, thrown, "multishot"), s.multishotPairs);
        Vector base = player.getLocation().getDirection().normalize();

        for (int i = -pairs; i <= pairs; i++) {
            Vector dir = i == 0 ? base.clone()
                    : base.clone().rotateAroundY(Math.toRadians(-i * s.multishotAngle));
            boolean isReal = i == 0 && real != null;
            ItemStack flightItem = isReal ? real : thrown.clone();
            flights.add(new Flight(player, flightItem, real, dir, isReal, loyalty, s));
        }

        player.swingMainHand();
        player.getWorld().playSound(player.getLocation(), "item.trident.throw", SoundCategory.PLAYERS, 1.0f, 1.0f);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        cooldown.remove(id);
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

    private final class Flight implements Runnable {
        final UUID ownerId;
        final Player owner;
        final ItemStack item;      // what this flight shows / deals damage with
        final ItemStack realItem;  // the item that comes back to the owner (null with Infinity)
        final boolean real;        // only the real flight returns the item
        final int loyalty;
        final Settings s;
        final ItemDisplay display;
        final BukkitTask task;
        final double speedMul;
        final Set<UUID> hitEntities = new HashSet<>();

        Location pos;
        Vector dir;
        double traveled;
        boolean returning;
        boolean done;
        boolean broken;
        int ticks;
        int hits;
        float spin;

        Flight(Player owner, ItemStack item, ItemStack realItem, Vector dir, boolean real, int loyalty, Settings s) {
            this.owner = owner;
            this.ownerId = owner.getUniqueId();
            this.item = item;
            this.realItem = realItem;
            this.real = real;
            this.loyalty = loyalty;
            this.s = s;
            this.dir = dir;
            this.speedMul = Math.min(s.throwMaxSpeedMul,
                    1.0 + 0.25 * Universal.level(plugin, item, "quick_charge"));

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

        private int lvl(String key) {
            return Universal.level(plugin, item, key);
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
                double step = s.throwSpeed * speedMul;
                RayTraceResult hit = world.rayTrace(pos, dir, step, FluidCollisionMode.NEVER, true, 0.3,
                        e -> e instanceof LivingEntity && !(e instanceof ArmorStand)
                                && !e.equals(owner) && !hitEntities.contains(e.getUniqueId()));
                if (hit != null && hit.getHitEntity() instanceof LivingEntity target) {
                    pos = hit.getHitPosition().toLocation(world);
                    hitEntity(target);
                    if (done) return;
                    if (++hits > lvl("piercing")) returning = true;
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
                double speed = Math.min(4.0, (0.8 + 0.2 * loyalty) * speedMul);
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

        private void hitEntity(LivingEntity target) {
            hitEntities.add(target.getUniqueId());
            World world = target.getWorld();

            double damage = s.throwDamage;
            int sharpness = lvl("sharpness");
            if (sharpness > 0) damage += 0.5 * sharpness + 0.5;
            int power = lvl("power");
            if (power > 0) damage += 0.5 * power + 0.5;
            int smite = lvl("smite");
            if (smite > 0 && Tag.ENTITY_TYPES_SENSITIVE_TO_SMITE.isTagged(target.getType())) damage += 2.5 * smite;
            int bane = lvl("bane_of_arthropods");
            if (bane > 0 && Tag.ENTITY_TYPES_SENSITIVE_TO_BANE_OF_ARTHROPODS.isTagged(target.getType())) damage += 2.5 * bane;
            int impaling = lvl("impaling");
            if (impaling > 0 && Tag.ENTITY_TYPES_SENSITIVE_TO_IMPALING.isTagged(target.getType())) damage += 2.5 * impaling;

            // kills made while the item is flying enchant the flying item (see KillListener)
            activeItem = realItem;
            try {
                target.damage(damage, owner);

                int sweeping = lvl("sweeping_edge");
                if (sweeping > 0) {
                    double radius = Math.min(5.0, 1.0 + 0.5 * sweeping);
                    for (LivingEntity other : world.getNearbyLivingEntities(target.getLocation(), radius)) {
                        if (other.equals(owner) || other.equals(target) || other instanceof ArmorStand) continue;
                        other.damage(damage * 0.5, owner);
                    }
                }
            } finally {
                activeItem = null;
            }

            int fire = Math.max(lvl("fire_aspect") > 0 ? (int) Math.min(80L * lvl("fire_aspect"), 20L * 600) : 0,
                    lvl("flame") > 0 ? 100 : 0);
            if (fire > 0 && target.isValid()) {
                target.setFireTicks(Math.max(target.getFireTicks(), fire));
            }

            int frost = lvl("frost_walker");
            if (frost > 0 && target.isValid()) {
                Universal.freeze(target, frost);
            }

            double knock = Math.min(4.0, 0.5 * lvl("knockback") + 0.6 * lvl("punch"));
            if (knock > 0 && target.isValid()) {
                Vector push = dir.clone().setY(0);
                if (push.lengthSquared() > 1.0E-6) {
                    push.normalize().multiply(knock).setY(0.2);
                    target.setVelocity(target.getVelocity().add(push));
                }
            }

            if (lvl("channeling") > 0 && world.isThundering()
                    && target.getLocation().getBlock().getLightFromSky() >= 15) {
                world.strikeLightning(target.getLocation());
            }

            int windBurst = lvl("wind_burst");
            if (windBurst > 0) {
                double push = Math.min(s.pushMax, s.pushBase + s.pushPerLevel * windBurst);
                for (LivingEntity other : world.getNearbyLivingEntities(pos, s.pushRadius)) {
                    if (other.equals(owner)) continue;
                    Vector away = other.getLocation().toVector().subtract(pos.toVector()).setY(0);
                    if (away.lengthSquared() > 1.0E-6) {
                        away.normalize().multiply(push);
                    } else {
                        away = new Vector(0, 0, 0);
                    }
                    other.setVelocity(other.getVelocity().add(away.setY(Math.min(s.pushMax, 0.4 + push * 0.3))));
                }
                world.spawnParticle(Particle.GUST_EMITTER_LARGE, pos, 1);
                world.playSound(pos, "entity.wind_charge.wind_burst", SoundCategory.PLAYERS, 1.0f, 1.0f);
            }

            world.playSound(pos, "item.trident.hit", SoundCategory.PLAYERS, 1.0f, 1.0f);
            wearOut();
        }

        /** Each hit costs the real item one durability point (Unbreaking applies). */
        private void wearOut() {
            if (!real) return;
            ItemMeta meta = item.getItemMeta();
            if (!(meta instanceof Damageable damageable) || meta.isUnbreakable()) return;
            int max = item.getType().getMaxDurability();
            if (max <= 0) return;

            int unbreaking = lvl("unbreaking");
            if (unbreaking > 0 && ThreadLocalRandom.current().nextInt(unbreaking + 1) != 0) return;

            damageable.setDamage(damageable.getDamage() + 1);
            item.setItemMeta(meta);
            if (damageable.getDamage() >= max) {
                broken = true;
                finish();
            }
        }

        /** Ends the flight; the real flight hands the item back (or drops it if the owner is gone). */
        void finish() {
            if (done) return;
            done = true;
            task.cancel();
            flights.remove(this);

            Location at = display.isValid() ? display.getLocation() : pos;
            if (display.isValid()) display.remove();

            if (!real) return;
            if (broken) {
                at.getWorld().playSound(at, "entity.item.break", SoundCategory.PLAYERS, 1.0f, 1.0f);
                return;
            }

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
