package dev.chaos.enchant;

import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashMap;
import java.util.Map;

public final class ChaosEnchantPlugin extends JavaPlugin {

    private Settings settings;
    private ThrowListener throwListener;
    private final Map<String, Enchantment> cache = new HashMap<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        load();
        var pm = getServer().getPluginManager();
        pm.registerEvents(new WindBurstListener(this), this);
        pm.registerEvents(new DefenseListener(this), this);
        pm.registerEvents(new OffenseListener(this), this);
        pm.registerEvents(new UtilityListener(this), this);
        throwListener = new ThrowListener(this);
        pm.registerEvents(throwListener, this);
        pm.registerEvents(new ExtraListener(this), this);
        pm.registerEvents(new FeedListener(this), this);
        pm.registerEvents(new KillListener(this), this);
        getServer().getScheduler().runTaskTimer(this, new AttributeSync(this), 20L, 10L);
        getServer().getScheduler().runTaskTimer(this, new MagnetTask(this), 20L, 2L);
    }

    @Override
    public void onDisable() {
        if (throwListener != null) throwListener.shutdown();
    }

    private void load() {
        reloadConfig();
        settings = Settings.load(getConfig());
        cache.clear();
    }

    public ThrowListener throwListener() {
        return throwListener;
    }

    public Settings settings() {
        return settings;
    }

    /** Looks up a vanilla enchantment by its key (e.g. "protection"), or null. */
    public Enchantment ench(String key) {
        return cache.computeIfAbsent(key, k -> RegistryAccess.registryAccess()
                .getRegistry(RegistryKey.ENCHANTMENT)
                .get(NamespacedKey.minecraft(k)));
    }

    public Enchantment windBurst() {
        return ench("wind_burst");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            load();
            sender.sendMessage("ChaosEnchant: config reloaded.");
            return true;
        }
        return false;
    }
}
