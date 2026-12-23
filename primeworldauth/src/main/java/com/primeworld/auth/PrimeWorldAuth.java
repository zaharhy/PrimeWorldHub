package com.primeworld.auth;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class PrimeWorldAuth extends JavaPlugin implements Listener {
    private final Map<UUID, PlayerState> frozen = new HashMap<>();
    private final Set<UUID> handled = new HashSet<>();

    private Object authMeApi;
    private Method isAuthenticatedMethod;
    private BukkitTask checker;

    private static final class PlayerState {
        private final boolean allowFlight;
        private final boolean flying;
        private final float walkSpeed;
        private final float flySpeed;

        private PlayerState(Player player) {
            this.allowFlight = player.getAllowFlight();
            this.flying = player.isFlying();
            this.walkSpeed = player.getWalkSpeed();
            this.flySpeed = player.getFlySpeed();
        }

        private void restore(Player player) {
            player.setFlying(false);
            player.setAllowFlight(allowFlight);
            player.setWalkSpeed(walkSpeed);
            player.setFlySpeed(flySpeed);
            if (allowFlight && flying) {
                player.setFlying(true);
            }
            player.setFallDistance(0.0F);
            player.setVelocity(new Vector(0, 0, 0));
        }
    }

    @Override
    public void onEnable() {
        saveDefaultConfig();

        Plugin authMe = Bukkit.getPluginManager().getPlugin("AuthMe");
        Plugin hub = Bukkit.getPluginManager().getPlugin("PrimeWorldHub");
        if (authMe == null || !authMe.isEnabled()) {
            getLogger().severe("AuthMe не найден. PrimeWorldAuth будет выключен.");
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }
        if (hub == null || !hub.isEnabled()) {
            getLogger().severe("PrimeWorldHub не найден. PrimeWorldAuth будет выключен.");
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }

        try {
            Class<?> apiClass = Class.forName(
                    "fr.xephi.authme.api.v3.AuthMeApi",
                    true,
                    authMe.getClass().getClassLoader()
            );
            Method getInstance = apiClass.getMethod("getInstance");
            authMeApi = getInstance.invoke(null);
            if (authMeApi == null) {
                throw new IllegalStateException("AuthMeApi.getInstance() вернул null");
            }
            isAuthenticatedMethod = apiClass.getMethod("isAuthenticated", Player.class);
        } catch (Exception ex) {
            getLogger().severe("Не удалось подключиться к API AuthMe: " + ex.getMessage());
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }

        Bukkit.getPluginManager().registerEvents(this, this);

        long interval = Math.max(1L, getConfig().getLong("check-interval-ticks", 1L));
        checker = Bukkit.getScheduler().runTaskTimer(this, this::checkPlayers, 1L, interval);

        getLogger().info("PrimeWorldAuth включён. Ожидание авторизации AuthMe.");
    }

    @Override
    public void onDisable() {
        if (checker != null) checker.cancel();
        for (Map.Entry<UUID, PlayerState> entry : frozen.entrySet()) {
            Player player = Bukkit.getPlayer(entry.getKey());
            if (player != null) entry.getValue().restore(player);
        }
        frozen.clear();
        handled.clear();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        frozen.remove(player.getUniqueId());
        handled.remove(player.getUniqueId());

        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (!player.isOnline()) return;
            if (isAuthenticated(player)) {
                finishLogin(player);
            } else {
                freeze(player);
            }
        }, 2L);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (event instanceof org.bukkit.event.player.PlayerTeleportEvent) return;
        if (!frozen.containsKey(event.getPlayer().getUniqueId())) return;

        if (event.getTo() != null
                && (event.getFrom().getX() != event.getTo().getX()
                || event.getFrom().getY() != event.getTo().getY()
                || event.getFrom().getZ() != event.getTo().getZ())) {
            event.setCancelled(true);
            event.getPlayer().setFallDistance(0.0F);
            event.getPlayer().setVelocity(new Vector(0, 0, 0));
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        frozen.remove(id);
        handled.remove(id);
    }

    private void checkPlayers() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            UUID id = player.getUniqueId();
            if (isAuthenticated(player)) {
                if (!handled.contains(id)) {
                    finishLogin(player);
                }
            } else if (!frozen.containsKey(id)) {
                freeze(player);
            } else {
                keepFloating(player);
            }
        }
    }

    private boolean isAuthenticated(Player player) {
        try {
            return Boolean.TRUE.equals(isAuthenticatedMethod.invoke(authMeApi, player));
        } catch (Exception ex) {
            getLogger().warning("Ошибка проверки авторизации " + player.getName() + ": " + ex.getMessage());
            return false;
        }
    }

    private void freeze(Player player) {
        UUID id = player.getUniqueId();
        if (frozen.containsKey(id)) return;

        frozen.put(id, new PlayerState(player));
        player.setWalkSpeed(0.0F);
        player.setAllowFlight(true);
        player.setFlying(true);
        player.setFallDistance(0.0F);
        player.setVelocity(new Vector(0, 0, 0));
    }

    private void keepFloating(Player player) {
        player.setAllowFlight(true);
        player.setFlying(true);
        player.setFallDistance(0.0F);
        player.setVelocity(new Vector(0, 0, 0));
    }

    private void finishLogin(Player player) {
        UUID id = player.getUniqueId();
        if (!handled.add(id)) return;

        PlayerState state = frozen.remove(id);
        if (state != null) {
            state.restore(player);
        }

        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (!player.isOnline()) return;
            String command = getConfig().getString("hub-command", "hub");
            player.performCommand(command);
            String message = getConfig().getString(
                    "success-message",
                    "&dВы успешно вошли! Добро пожаловать в хаб."
            );
            player.sendMessage(ChatColor.translateAlternateColorCodes('&', message));
        }, 2L);
    }
}