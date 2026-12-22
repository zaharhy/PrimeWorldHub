package com.primeworld.hub;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class PrimeWorldHub extends JavaPlugin implements Listener {
    private final Map<UUID, Long> combatUntil = new HashMap<>();
    private final Set<UUID> respawnAtHub = new HashSet<>();
    private Location hubLocation;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        loadHubLocation();
        Bukkit.getPluginManager().registerEvents(this, this);
        getLogger().info("PrimeWorldHub enabled.");
    }

    private void loadHubLocation() {
        if (!getConfig().contains("hub.world")) return;
        World world = Bukkit.getWorld(getConfig().getString("hub.world", "hub"));
        if (world == null) {
            getLogger().warning("Hub world is not loaded. Use /hub create or /hub set.");
            return;
        }
        hubLocation = new Location(world,
                getConfig().getDouble("hub.x"), getConfig().getDouble("hub.y"), getConfig().getDouble("hub.z"),
                (float) getConfig().getDouble("hub.yaw"), (float) getConfig().getDouble("hub.pitch"));
    }

    private void saveHubLocation(Location loc) {
        hubLocation = loc.clone();
        getConfig().set("hub.world", loc.getWorld().getName());
        getConfig().set("hub.x", loc.getX());
        getConfig().set("hub.y", loc.getY());
        getConfig().set("hub.z", loc.getZ());
        getConfig().set("hub.yaw", loc.getYaw());
        getConfig().set("hub.pitch", loc.getPitch());
        saveConfig();
    }

    private boolean isHubWorld(World world) {
        return hubLocation != null && hubLocation.getWorld() != null
                && world.getName().equalsIgnoreCase(hubLocation.getWorld().getName());
    }

    private boolean isInCombat(Player player) {
        Long until = combatUntil.get(player.getUniqueId());
        return until != null && until > System.currentTimeMillis();
    }

    private Player getPlayerDamager(Entity entity) {
        if (entity instanceof Player) return (Player) entity;
        if (entity instanceof Projectile) {
            Object shooter = ((Projectile) entity).getShooter();
            if (shooter instanceof Player) return (Player) shooter;
        }
        return null;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCombatDamage(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player)) return;
        Player victim = (Player) event.getEntity();
        Player attacker = getPlayerDamager(event.getDamager());
        if (attacker == null || attacker.equals(victim)) return;
        if (isHubWorld(victim.getWorld()) || isHubWorld(attacker.getWorld())) return;
        long until = System.currentTimeMillis() + getConfig().getInt("combat-seconds", 15) * 1000L;
        combatUntil.put(victim.getUniqueId(), until);
        combatUntil.put(attacker.getUniqueId(), until);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!command.getName().equalsIgnoreCase("hub")) return false;
        if (!(sender instanceof Player)) {
            sender.sendMessage("This command can only be used by a player.");
            return true;
        }
        Player player = (Player) sender;
        if (args.length > 0) {
            if (!player.hasPermission("primeworldhub.admin")) {
                player.sendMessage(color("&cНедостатньо прав."));
                return true;
            }
            if (args[0].equalsIgnoreCase("create")) {
                World world = Bukkit.getWorld("hub");
                if (world == null) world = Bukkit.createWorld(new WorldCreator("hub").environment(World.Environment.NORMAL));
                if (world == null) {
                    player.sendMessage(color("&cНе вдалося створити світ hub."));
                    return true;
                }
                Location spawn = world.getSpawnLocation();
                saveHubLocation(spawn);
                player.teleport(spawn);
                player.sendMessage(color("&aСвіт hub створено, точку появи встановлено."));
                return true;
            }
            if (args[0].equalsIgnoreCase("set")) {
                saveHubLocation(player.getLocation());
                player.sendMessage(color("&aТочку хабу збережено."));
                return true;
            }
            if (args[0].equalsIgnoreCase("reload")) {
                reloadConfig();
                loadHubLocation();
                player.sendMessage(color("&aНалаштування PrimeWorldHub перезавантажено."));
                return true;
            }
            player.sendMessage(color("&eВикористання: /hub, /hub create, /hub set, /hub reload"));
            return true;
        }

        if (hubLocation == null || hubLocation.getWorld() == null) {
            player.sendMessage(color("&cХаб ще не налаштований. Адмін має виконати /hub create або /hub set."));
            return true;
        }
        if (isInCombat(player)) {
            respawnAtHub.add(player.getUniqueId());
            player.sendMessage(color("&cТи використав /hub під час PvP! Смерть буде на місці бою."));
            player.setHealth(0.0);
            return true;
        }
        player.teleport(hubLocation);
        player.sendMessage(color("&dТи телепортований у хаб."));
        return true;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onHubBlockBreak(BlockBreakEvent event) {
        if (isHubWorld(event.getBlock().getWorld())
                && !event.getPlayer().hasPermission("primeworldhub.build")) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onHubBlockPlace(BlockPlaceEvent event) {
        if (isHubWorld(event.getBlock().getWorld())
                && !event.getPlayer().hasPermission("primeworldhub.build")) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onHubDamage(EntityDamageByEntityEvent event) {
        if (event.getEntity() instanceof Player && isHubWorld(event.getEntity().getWorld())) event.setCancelled(true);
        Player attacker = getPlayerDamager(event.getDamager());
        if (attacker != null && isHubWorld(attacker.getWorld())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onHubExplosion(EntityExplodeEvent event) {
        if (isHubWorld(event.getLocation().getWorld())) event.blockList().clear();
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        if (respawnAtHub.remove(player.getUniqueId()) && hubLocation != null && hubLocation.getWorld() != null) {
            event.setRespawnLocation(hubLocation);
            combatUntil.remove(player.getUniqueId());
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        combatUntil.remove(event.getPlayer().getUniqueId());
        respawnAtHub.remove(event.getPlayer().getUniqueId());
    }

    private String color(String text) {
        return org.bukkit.ChatColor.translateAlternateColorCodes('&', text);
    }
}