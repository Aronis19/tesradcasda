package cz.zevyx.management;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

public final class ZevyxManagementPlugin extends JavaPlugin {
    private ZoneId zoneId;
    private LocalTime startTime;
    private Duration interval;
    private String placeholderFormat;
    private List<String> rewards;
    private BukkitTask timerTask;
    private KeyAllPlaceholderExpansion placeholderExpansion;
    private LocalDateTime lastExecutedSlot;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        loadSettings();
        registerPlaceholder();
        startTimer();
    }

    @Override
    public void onDisable() {
        if (timerTask != null) {
            timerTask.cancel();
        }
        if (placeholderExpansion != null) {
            placeholderExpansion.unregister();
        }
    }

    public void loadSettings() {
        reloadConfig();
        FileConfiguration config = getConfig();

        zoneId = parseZone(config.getString("timezone", "Europe/Prague"));
        startTime = parseTime(config.getString("start-time", "00:00:00"), LocalTime.MIDNIGHT);
        interval = parseDuration(config.getString("interval", "03:00:00"), Duration.ofHours(3));
        if (interval.isZero() || interval.isNegative()) {
            getLogger().warning("Interval musi byt vetsi nez 0. Pouzivam 03:00:00.");
            interval = Duration.ofHours(3);
        }

        placeholderFormat = config.getString("placeholder-format", "HH:mm:ss");
        rewards = new ArrayList<>(config.getStringList("rewards"));
    }

    private ZoneId parseZone(String value) {
        try {
            return ZoneId.of(value);
        } catch (Exception exception) {
            getLogger().warning("Neplatna timezone '" + value + "'. Pouzivam Europe/Prague.");
            return ZoneId.of("Europe/Prague");
        }
    }

    private LocalTime parseTime(String value, LocalTime fallback) {
        try {
            return LocalTime.parse(normalizeTime(value));
        } catch (DateTimeParseException exception) {
            getLogger().warning("Neplatny cas '" + value + "'. Pouzivam " + fallback + ".");
            return fallback;
        }
    }

    private Duration parseDuration(String value, Duration fallback) {
        String normalized = normalizeTime(value);
        String[] parts = normalized.split(":");
        try {
            long hours = Long.parseLong(parts[0]);
            long minutes = Long.parseLong(parts[1]);
            long seconds = Long.parseLong(parts[2]);
            return Duration.ofHours(hours).plusMinutes(minutes).plusSeconds(seconds);
        } catch (RuntimeException exception) {
            getLogger().warning("Neplatny interval '" + value + "'. Pouzivam 03:00:00.");
            return fallback;
        }
    }

    private String normalizeTime(String value) {
        if (value == null || value.isBlank()) {
            return "00:00:00";
        }

        String[] parts = value.trim().split(":");
        if (parts.length == 1) {
            return pad(parts[0]) + ":00:00";
        }
        if (parts.length == 2) {
            return pad(parts[0]) + ":" + pad(parts[1]) + ":00";
        }
        return pad(parts[0]) + ":" + pad(parts[1]) + ":" + pad(parts[2]);
    }

    private String pad(String value) {
        String trimmed = value.trim();
        if (trimmed.length() >= 2) {
            return trimmed;
        }
        return "0" + trimmed;
    }

    private void registerPlaceholder() {
        if (!Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            getLogger().info("PlaceholderAPI nebylo nalezeno, placeholder nebude registrovan.");
            return;
        }

        placeholderExpansion = new KeyAllPlaceholderExpansion(this);
        placeholderExpansion.register();
    }

    private void startTimer() {
        if (timerTask != null) {
            timerTask.cancel();
        }

        timerTask = Bukkit.getScheduler().runTaskTimer((Plugin) this, () -> {
            ZonedDateTime now = ZonedDateTime.now(zoneId);
            LocalDateTime currentSlot = getCurrentKeyAllSlot(now);
            if (currentSlot == null || currentSlot.equals(lastExecutedSlot)) {
                return;
            }

            Duration sinceSlot = Duration.between(currentSlot, now.toLocalDateTime());
            if (!sinceSlot.isNegative() && sinceSlot.getSeconds() < 2) {
                lastExecutedSlot = currentSlot;
                runKeyAll();
            }
        }, 20L, 20L);
    }

    private LocalDateTime getCurrentKeyAllSlot(ZonedDateTime now) {
        LocalDateTime dayStart = LocalDateTime.of(now.toLocalDate(), startTime);
        LocalDateTime slot = dayStart;
        while (!slot.isAfter(now.toLocalDateTime())) {
            if (Duration.between(slot, now.toLocalDateTime()).getSeconds() < 2) {
                return slot;
            }
            slot = slot.plus(interval);
        }
        return null;
    }

    public ZonedDateTime getNextKeyAllTime() {
        ZonedDateTime now = ZonedDateTime.now(zoneId);
        LocalDate date = now.toLocalDate();
        LocalDateTime next = LocalDateTime.of(date, startTime);

        while (!next.isAfter(now.toLocalDateTime())) {
            next = next.plus(interval);
        }

        return next.atZone(zoneId);
    }

    public Duration getTimeUntilNextKeyAll() {
        ZonedDateTime now = ZonedDateTime.now(zoneId);
        return Duration.between(now, getNextKeyAllTime());
    }

    public String formatTimeUntilNextKeyAll() {
        Duration duration = getTimeUntilNextKeyAll();
        if (duration.isNegative()) {
            duration = Duration.ZERO;
        }

        long totalSeconds = duration.getSeconds();
        long hours = totalSeconds / 3600;
        long minutes = (totalSeconds % 3600) / 60;
        long seconds = totalSeconds % 60;

        if ("HH:mm:ss".equalsIgnoreCase(placeholderFormat)) {
            return String.format(Locale.ROOT, "%02d:%02d:%02d", hours, minutes, seconds);
        }

        return placeholderFormat
                .replace("%hours%", String.valueOf(hours))
                .replace("%minutes%", String.valueOf(minutes))
                .replace("%seconds%", String.valueOf(seconds))
                .replace("%hours_padded%", String.format(Locale.ROOT, "%02d", hours))
                .replace("%minutes_padded%", String.format(Locale.ROOT, "%02d", minutes))
                .replace("%seconds_padded%", String.format(Locale.ROOT, "%02d", seconds));
    }

    public void runKeyAll() {
        Bukkit.broadcastMessage(color(getConfig().getString("messages.started", "&6KeyAll zacal!")));

        for (Player player : Bukkit.getOnlinePlayers()) {
            UUID uuid = player.getUniqueId();
            for (String reward : rewards) {
                String command = reward
                        .replace("%player%", player.getName())
                        .replace("%uuid%", uuid.toString());
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command);
            }
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("zevyxmanagement.keyall.admin")) {
            sender.sendMessage(color(getConfig().getString("messages.no-permission", "&cNa tohle nemas opravneni.")));
            return true;
        }

        if (args.length == 0 || args[0].equalsIgnoreCase("next")) {
            sender.sendMessage(color(getConfig().getString("messages.next", "&aDalsi KeyAll bude za &f%time%&a.")
                    .replace("%time%", formatTimeUntilNextKeyAll())));
            return true;
        }

        if (args[0].equalsIgnoreCase("reload")) {
            loadSettings();
            sender.sendMessage(color(getConfig().getString("messages.reload", "&aZevyxManagement byl znovu nacten.")));
            return true;
        }

        if (args[0].equalsIgnoreCase("now")) {
            runKeyAll();
            return true;
        }

        sender.sendMessage(color("&cPouziti: /keyall <reload|now|next>"));
        return true;
    }

    private String color(String message) {
        return ChatColor.translateAlternateColorCodes('&', message == null ? "" : message);
    }

    private static final class KeyAllPlaceholderExpansion extends PlaceholderExpansion {
        private final ZevyxManagementPlugin plugin;

        private KeyAllPlaceholderExpansion(ZevyxManagementPlugin plugin) {
            this.plugin = plugin;
        }

        @Override
        public String getIdentifier() {
            return "zevyxmanagement";
        }

        @Override
        public String getAuthor() {
            return "Zevyx";
        }

        @Override
        public String getVersion() {
            return plugin.getDescription().getVersion();
        }

        @Override
        public boolean persist() {
            return true;
        }

        @Override
        public String onRequest(OfflinePlayer player, String params) {
            if (params.equalsIgnoreCase("keyall")) {
                return plugin.formatTimeUntilNextKeyAll();
            }
            if (params.equalsIgnoreCase("gender")) {
                return plugin.getGenderPlaceholder(player);
            }
            if (params.equalsIgnoreCase("gender_tab") || params.equalsIgnoreCase("tab_gender")) {
                return plugin.getGenderTabPlaceholder(player);
            }
            return null;
        }
    }

    private String getGenderPlaceholder(OfflinePlayer player) {
        if (player == null) {
            return getGenderPlaceholderValue("none");
        }

        Plugin genderPlugin = Bukkit.getPluginManager().getPlugin("ZevyxManagementGender");
        if (!(genderPlugin instanceof JavaPlugin javaPlugin) || !genderPlugin.isEnabled()) {
            return getGenderPlaceholderValue("none");
        }

        try {
            Object storage = genderPlugin.getClass().getMethod("getGenderStorage").invoke(genderPlugin);
            Object optional = storage.getClass().getMethod("getGender", UUID.class).invoke(storage, player.getUniqueId());
            if (!(optional instanceof Optional<?> genderOptional) || genderOptional.isEmpty()) {
                return getGenderPlaceholderValue(javaPlugin, "none");
            }

            Object gender = genderOptional.get();
            String configKey = switch (((Enum<?>) gender).name()) {
                case "MEN" -> "men";
                case "WOMEN" -> "women";
                case "TRANSGEDER" -> "transgeder";
                default -> "none";
            };
            return getGenderPlaceholderValue(javaPlugin, configKey);
        } catch (ReflectiveOperationException | ClassCastException exception) {
            return getGenderPlaceholderValue(javaPlugin, "none");
        }
    }

    private String getGenderPlaceholderValue(String key) {
        Plugin genderPlugin = Bukkit.getPluginManager().getPlugin("ZevyxManagementGender");
        if (genderPlugin instanceof JavaPlugin javaPlugin) {
            return getGenderPlaceholderValue(javaPlugin, key);
        }
        return "%img_non%";
    }

    private String getGenderPlaceholderValue(JavaPlugin genderPlugin, String key) {
        String fallback = switch (key) {
            case "men" -> "%img_man%";
            case "women" -> "%img_woman%";
            case "transgeder" -> "%img_transgender%";
            default -> "%img_non%";
        };
        return genderPlugin.getConfig().getString("placeholders." + key, fallback);
    }

    private String getGenderTabPlaceholder(OfflinePlayer player) {
        if (player == null) {
            return getGenderTabPlaceholderValue("none");
        }

        Plugin genderPlugin = Bukkit.getPluginManager().getPlugin("ZevyxManagementGender");
        if (!(genderPlugin instanceof JavaPlugin javaPlugin) || !genderPlugin.isEnabled()) {
            return getGenderTabPlaceholderValue("none");
        }

        try {
            Object storage = genderPlugin.getClass().getMethod("getGenderStorage").invoke(genderPlugin);
            Object optional = storage.getClass().getMethod("getGender", UUID.class).invoke(storage, player.getUniqueId());
            if (!(optional instanceof Optional<?> genderOptional) || genderOptional.isEmpty()) {
                return getGenderTabPlaceholderValue(javaPlugin, "none");
            }

            Object gender = genderOptional.get();
            String configKey = switch (((Enum<?>) gender).name()) {
                case "MEN" -> "men";
                case "WOMEN" -> "women";
                case "TRANSGEDER" -> "transgeder";
                default -> "none";
            };
            return getGenderTabPlaceholderValue(javaPlugin, configKey);
        } catch (ReflectiveOperationException | ClassCastException exception) {
            return getGenderTabPlaceholderValue(javaPlugin, "none");
        }
    }

    private String getGenderTabPlaceholderValue(String key) {
        Plugin genderPlugin = Bukkit.getPluginManager().getPlugin("ZevyxManagementGender");
        if (genderPlugin instanceof JavaPlugin javaPlugin) {
            return getGenderTabPlaceholderValue(javaPlugin, key);
        }
        return "%img_non%";
    }

    private String getGenderTabPlaceholderValue(JavaPlugin genderPlugin, String key) {
        String fallback = switch (key) {
            case "men" -> "%img_man%";
            case "women" -> "%img_woman%";
            case "transgeder" -> "%img_transgender%";
            default -> "%img_non%";
        };
        String configuredFallback = getConfig().getString("gender-tab-placeholders." + key, fallback);
        return genderPlugin.getConfig().getString("placeholders-tab." + key, configuredFallback);
    }
}
