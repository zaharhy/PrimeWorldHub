package com.primeworld.hub;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.persistence.PersistentDataType;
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
    private NamespacedKey returnNpcKey;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        returnNpcKey = new NamespacedKey(this, "return_npc");
        loadHubLocation();
        // Multiverse may finish loading worlds after this plugin enables.
        Bukkit.getScheduler().runTaskLater(this, this::loadHubLocation, 40L);
        Bukkit.getPluginManager().registerEvents(this, this);
        getLogger().info("Плагин PrimeWorldHub успешно включён.");
    }

    private void loadHubLocation() {
        if (!getConfig().contains("hub.world")) return;
        World world = Bukkit.getWorld(getConfig().getString("hub.world", "hub"));
        if (world == null) {
            getLogger().warning("Мир хаба не загружен. Используйте /hub create или /hub set.");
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
        return world != null && world.getName().equalsIgnoreCase(
                getConfig().getString("hub.world", "hub"));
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

    private void saveLastLocation(Player player) {
        Location loc = player.getLocation();
        if (isHubWorld(loc.getWorld())) return;
        String path = "players." + player.getUniqueId();
        getConfig().set(path + ".world", loc.getWorld().getName());
        getConfig().set(path + ".x", loc.getX());
        getConfig().set(path + ".y", loc.getY());
        getConfig().set(path + ".z", loc.getZ());
        getConfig().set(path + ".yaw", loc.getYaw());
        getConfig().set(path + ".pitch", loc.getPitch());
        saveConfig();
    }

    private Location getReturnLocation(Player player) {
        String path = "players." + player.getUniqueId();
        String worldName = getConfig().getString(path + ".world");
        World world = worldName == null ? null : Bukkit.getWorld(worldName);
        if (world != null) {
            return new Location(world,
                    getConfig().getDouble(path + ".x"),
                    getConfig().getDouble(path + ".y"),
                    getConfig().getDouble(path + ".z"),
                    (float) getConfig().getDouble(path + ".yaw"),
                    (float) getConfig().getDouble(path + ".pitch"));
        }

        // New players (or players without a saved world) go to the main-world spawn.
        World mainWorld = Bukkit.getWorld("world");
        return mainWorld == null ? null : mainWorld.getSpawnLocation();
    }

    private void createReturnNpc(Player player) {
        if (hubLocation == null || hubLocation.getWorld() == null) {
            player.sendMessage(color("&cСначала настрой точку хаба командой /hub set."));
            return;
        }
        if (!isHubWorld(player.getWorld())) {
            player.sendMessage(color("&cСоздавать NPC можно только в мире хаба."));
            return;
        }

        for (World world : Bukkit.getWorlds()) {
            for (Entity entity : world.getEntities()) {
                if (entity.getPersistentDataContainer().has(returnNpcKey, PersistentDataType.STRING)) {
                    entity.remove();
                }
            }
        }

        Villager npc = (Villager) player.getWorld().spawnEntity(player.getLocation(), EntityType.VILLAGER);
        npc.setCustomName(color("&d&lПЕРЕЙТИ В ИГРУ"));
        npc.setCustomNameVisible(true);
        npc.setAI(false);
        npc.setInvulnerable(true);
        npc.setSilent(true);
        npc.setPersistent(true);
        npc.setRemoveWhenFarAway(false);
        npc.setCanPickupItems(false);
        npc.setCollidable(false);
        npc.setProfession(Villager.Profession.LIBRARIAN);
        npc.getPersistentDataContainer().set(returnNpcKey, PersistentDataType.STRING, "return");
        getConfig().set("return-npc.created", true);
        saveConfig();
        player.sendMessage(color("&aNPC возврата создан! Нажми на него, чтобы вернуться в свой мир."));
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!command.getName().equalsIgnoreCase("hub")) return false;
        if (!(sender instanceof Player)) {
            sender.sendMessage("Эту команду может использовать только игрок.");
            return true;
        }
        Player player = (Player) sender;
        if (args.length > 0) {
            if (!player.hasPermission("primeworldhub.admin")) {
                player.sendMessage(color("&cНедостаточно прав."));
                return true;
            }
            if (args[0].equalsIgnoreCase("create")) {
                World world = Bukkit.getWorld("hub");
                if (world == null) world = Bukkit.createWorld(new WorldCreator("hub").environment(World.Environment.NORMAL));
                if (world == null) {
                    player.sendMessage(color("&cНе удалось создать мир hub."));
                    return true;
                }
                Location spawn = world.getSpawnLocation();
                saveHubLocation(spawn);
                player.teleport(spawn);
                player.sendMessage(color("&aМир hub создан, точка появления установлена."));
                return true;
            }
            if (args[0].equalsIgnoreCase("set")) {
                saveHubLocation(player.getLocation());
                player.sendMessage(color("&aТочка хаба сохранена."));
                return true;
            }
            if (args[0].equalsIgnoreCase("npc")) {
                createReturnNpc(player);
                return true;
            }
            if (args[0].equalsIgnoreCase("reload")) {
                reloadConfig();
                loadHubLocation();
                player.sendMessage(color("&aНастройки PrimeWorldHub перезагружены."));
                return true;
            }
            player.sendMessage(color("&eИспользование: /hub, /hub create, /hub set, /hub npc, /hub reload"));
            return true;
        }

        if (hubLocation == null || hubLocation.getWorld() == null) {
            player.sendMessage(color("&cХаб ещё не настроен. Администратор должен выполнить /hub create или /hub set."));
            return true;
        }
        if (isInCombat(player)) {
            respawnAtHub.add(player.getUniqueId());
            player.sendMessage(color("&cНельзя сбежать из PvP! Вы погибнете на месте боя, а затем возродитесь в хабе."));
            player.setHealth(0.0);
            return true;
        }
        player.teleport(hubLocation);
        player.sendMessage(color("&dВы телепортированы в хаб."));
        return true;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onReturnNpcClick(PlayerInteractEntityEvent event) {
        Entity clicked = event.getRightClicked();
        if (!clicked.getPersistentDataContainer().has(returnNpcKey, PersistentDataType.STRING)) return;
        event.setCancelled(true);
        Player player = event.getPlayer();
        Location destination = getReturnLocation(player);
        if (destination == null) {
            player.sendMessage(color("&cГлавный мир world не найден. Обратись к администрации."));
            return;
        }
        player.teleport(destination);
        player.sendMessage(color("&dВозвращение в твой мир..."));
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

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onHubCommand(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        if (!isHubWorld(player.getWorld())) return;

        // Operators have unrestricted command access in the hub.
        if (player.isOp()) return;

        String message = event.getMessage().trim().toLowerCase();
        String commandLabel = message.startsWith("/") ? message.substring(1).split("\\s+")[0] : message;
        int namespace = commandLabel.indexOf(':');
        if (namespace >= 0) commandLabel = commandLabel.substring(namespace + 1);

        // AuthMe commands must remain available before and after authentication.
        if (commandLabel.equals("login") || commandLabel.equals("l") || commandLabel.equals("log")
                || commandLabel.equals("register") || commandLabel.equals("reg")
                || commandLabel.equals("email") || commandLabel.equals("captcha")
                || commandLabel.equals("2fa") || commandLabel.equals("totp")) {
            // Explicitly un-cancel AuthMe commands if another hub restriction cancelled them earlier.
            event.setCancelled(false);
            return;
        }

        // Only operators may use /spawn in the hub.
        if (commandLabel.equals("spawn") && player.isOp()) return;

        event.setCancelled(true);
        player.sendMessage(color("&cЭта команда недоступна в хабе."));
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

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorldChange(PlayerChangedWorldEvent event) {
        saveLastLocation(event.getPlayer());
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
        saveLastLocation(event.getPlayer());
        combatUntil.remove(event.getPlayer().getUniqueId());
        respawnAtHub.remove(event.getPlayer().getUniqueId());
    }

    private String color(String text) {
        return ChatColor.translateAlternateColorCodes('&', text);
    }
}
