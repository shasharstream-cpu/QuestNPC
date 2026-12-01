package ua.questnpc;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

/** Репутація гравців з фракціями (v0.12.0). Фракція = просто назва; очки можуть бути від'ємними. */
final class Reputation {
    private final QuestNPC pl;
    private final File file;
    private final Map<UUID, Map<String, Integer>> data = new HashMap<>();
    private boolean dirty;

    Reputation(QuestNPC plugin) {
        this.pl = plugin;
        this.file = new File(plugin.getDataFolder(), "reputation.yml");
    }

    void start() {
        load();
        Bukkit.getScheduler().runTaskTimer(pl, () -> {
            if (dirty) {
                save();
            }
        }, 200L, 200L);
    }

    void stop() {
        save();
    }

    static String key(String raw) {
        return raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT).replace(' ', '_');
    }

    private void load() {
        data.clear();
        if (!file.exists()) {
            return;
        }
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection root = y.getConfigurationSection("players");
        if (root == null) {
            return;
        }
        for (String u : root.getKeys(false)) {
            try {
                UUID id = UUID.fromString(u);
                ConfigurationSection cs = root.getConfigurationSection(u);
                if (cs == null) {
                    continue;
                }
                Map<String, Integer> m = new LinkedHashMap<>();
                for (String f : cs.getKeys(false)) {
                    m.put(f, cs.getInt(f));
                }
                data.put(id, m);
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    void save() {
        dirty = false;
        YamlConfiguration y = new YamlConfiguration();
        for (Map.Entry<UUID, Map<String, Integer>> e : data.entrySet()) {
            for (Map.Entry<String, Integer> f : e.getValue().entrySet()) {
                y.set("players." + e.getKey() + "." + f.getKey(), f.getValue());
            }
        }
        try {
            y.save(file);
        } catch (IOException ex) {
            pl.getLogger().severe("Не вдалося зберегти reputation.yml: " + ex.getMessage());
        }
    }

    int get(UUID id, String faction) {
        Map<String, Integer> m = data.get(id);
        return m == null ? 0 : m.getOrDefault(key(faction), 0);
    }

    void add(Player p, String faction, int delta) {
        String f = key(faction);
        if (f.isEmpty() || delta == 0) {
            return;
        }
        Map<String, Integer> m = data.computeIfAbsent(p.getUniqueId(), k -> new LinkedHashMap<>());
        int now = m.getOrDefault(f, 0) + delta;
        m.put(f, now);
        dirty = true;
        p.sendMessage(pl.text((delta > 0 ? "&a+" : "&c") + delta + " &7репутації: &f" + f.replace('_', ' ') + " &7(" + rank(now) + "&7)"));
    }

    static String rank(int pts) {
        if (pts <= -100) return "&4Ворожий";
        if (pts < 0) return "&cНедовіра";
        if (pts < 100) return "&7Нейтральний";
        if (pts < 500) return "&aДружній";
        return "&6Шанований";
    }

    boolean command(CommandSender s, String[] a) {
        if (a.length >= 4 && a[0].equalsIgnoreCase("give")) {
            if (!s.hasPermission("questnpc.admin")) {
                s.sendMessage("§cНемає прав.");
                return true;
            }
            Player t = Bukkit.getPlayerExact(a[1]);
            if (t == null) {
                s.sendMessage("§cГравця не знайдено.");
                return true;
            }
            try {
                add(t, a[2], Integer.parseInt(a[3]));
                s.sendMessage("§aГотово.");
            } catch (NumberFormatException ex) {
                s.sendMessage("§cКількість має бути цілим числом.");
            }
            return true;
        }
        if (!(s instanceof Player p)) {
            s.sendMessage("§e/reputation give <гравець> <фракція> <кількість>");
            return true;
        }
        Map<String, Integer> m = data.get(p.getUniqueId());
        if (m == null || m.isEmpty()) {
            p.sendMessage(pl.text("&7У тебе ще немає репутації ні з ким."));
            return true;
        }
        p.sendMessage(pl.text("&6Твоя репутація:"));
        for (Map.Entry<String, Integer> e : m.entrySet()) {
            p.sendMessage(pl.text("&e" + e.getKey().replace('_', ' ') + "&7: &f" + e.getValue() + " &7(" + rank(e.getValue()) + "&7)"));
        }
        return true;
    }
}
