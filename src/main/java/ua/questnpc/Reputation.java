package ua.questnpc;

import java.io.File;
import java.io.IOException;
import io.papermc.paper.registry.data.dialog.ActionButton;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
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
    /** Реєстр фракцій: ключ -> {назва, опис}. Фракція може існувати й без запису (просто за назвою в квестах). */
    private final Map<String, String[]> factions = new LinkedHashMap<>();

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
        factions.clear();
        if (!file.exists()) {
            return;
        }
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection fs = y.getConfigurationSection("factions");
        if (fs != null) {
            for (String k : fs.getKeys(false)) {
                factions.put(k, new String[] {fs.getString(k + ".name", k), fs.getString(k + ".desc", "")});
            }
        }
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
        for (Map.Entry<String, String[]> fe : factions.entrySet()) {
            y.set("factions." + fe.getKey() + ".name", fe.getValue()[0]);
            y.set("factions." + fe.getKey() + ".desc", fe.getValue()[1]);
        }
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
        p.sendMessage(pl.text((delta > 0 ? "&a+" : "&c") + delta + " &7репутації: &f" + label(f) + " &7(" + rank(now) + "&7)"));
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
            p.sendMessage(pl.text("&e" + label(e.getKey()) + "&7: &f" + e.getValue() + " &7(" + rank(e.getValue()) + "&7)"));
        }
        return true;
    }

    String label(String key) {
        String[] f = factions.get(key(key));
        return f != null && !f[0].isBlank() ? f[0] : key.replace('_', ' ');
    }

    /** Усі фракції, відомі плагіну: з реєстру, квестів, ворогів і збережених очок гравців. */
    private Set<String> known() {
        Set<String> out = new LinkedHashSet<>(factions.keySet());
        for (QuestNPC.Quest q : pl.quests.values()) {
            if (!q.repFaction.isEmpty()) {
                out.add(key(q.repFaction));
            }
            if (!q.reqFaction.isEmpty()) {
                out.add(key(q.reqFaction));
            }
        }
        for (Creatures.Def d : pl.creatures.defs.values()) {
            if (!d.repFaction.isEmpty()) {
                out.add(key(d.repFaction));
            }
        }
        for (Map<String, Integer> m : data.values()) {
            out.addAll(m.keySet());
        }
        out.remove("");
        return out;
    }

    private int usage(String fk) {
        int n = 0;
        for (QuestNPC.Quest q : pl.quests.values()) {
            if (key(q.repFaction).equals(fk) || key(q.reqFaction).equals(fk)) {
                n++;
            }
        }
        for (Creatures.Def d : pl.creatures.defs.values()) {
            if (key(d.repFaction).equals(fk)) {
                n++;
            }
        }
        return n;
    }

    void openMenu(Player p, Runnable back) {
        List<ActionButton> b = new ArrayList<>();
        for (String fk : known()) {
            int players = 0;
            for (Map<String, Integer> m : data.values()) {
                if (m.containsKey(fk)) {
                    players++;
                }
            }
            b.add(pl.btn("&e" + label(fk) + " &8- &7квестів/ворогів: " + usage(fk) + ", гравців: " + players, v -> pl.sync(() -> openFaction(p, fk, back))));
        }
        b.add(pl.btn("&a+ Нова фракція", v -> pl.sync(() -> pl.showMenu(p, "&aНова фракція",
            "Ключ фракції пишеться латиницею без пробілів (напр. guards). Саме його вказують у квестах і ворогах.",
            List.of(pl.line("fkey", "Ключ (латиницею)", "", 30), pl.line("fname", "Назва (кольори &, hex)", "", 60)),
            List.of(pl.btn("&aСтворити", w -> pl.sync(() -> {
                String k = key(QuestNPC.slug(QuestNPC.clean(w.apply("fkey"), "")));
                if (k.isEmpty()) {
                    p.sendMessage(pl.text("&cВкажи ключ латиницею."));
                    openMenu(p, back);
                    return;
                }
                String nm = QuestNPC.clean(w.apply("fname"), "");
                factions.put(k, new String[] {nm.isEmpty() ? k : nm, ""});
                save();
                openFaction(p, k, back);
            }))), () -> openMenu(p, back)))));
        pl.showMenu(p, "&6Фракції й репутація",
            "Фракція - це група, з якою гравець набуває репутації (квести, вбивства ворогів). Ранги: від -100 Ворожий до 500+ Шанований. Гравець бачить свою репутацію командою /reputation.",
            List.of(), b, back);
    }

    private void openFaction(Player p, String fk, Runnable back) {
        String[] f = factions.getOrDefault(fk, new String[] {fk, ""});
        List<ActionButton> b = new ArrayList<>();
        b.add(pl.btn("&aЗберегти назву й опис", v -> pl.sync(() -> {
            String nm = QuestNPC.clean(v.apply("fname"), "");
            factions.put(fk, new String[] {nm.isEmpty() ? fk : nm, QuestNPC.clean(v.apply("fdesc"), "")});
            save();
            p.sendMessage(pl.text("&aЗбережено."));
            openFaction(p, fk, back);
        })));
        b.add(pl.btn("&eНарахувати репутацію гравцю", v -> pl.sync(() -> {
            Player t = Bukkit.getPlayerExact(QuestNPC.clean(v.apply("fplayer"), ""));
            if (t == null) {
                p.sendMessage(pl.text("&cГравця онлайн не знайдено."));
            } else {
                try {
                    add(t, fk, Integer.parseInt(QuestNPC.clean(v.apply("famt"), "0").trim()));
                } catch (NumberFormatException ex) {
                    p.sendMessage(pl.text("&cКількість має бути цілим числом (можна від'ємне)."));
                }
            }
            openFaction(p, fk, back);
        })));
        b.add(pl.btn("&cСкинути репутацію всіх гравців з цією фракцією", v -> pl.sync(() -> {
            for (Map<String, Integer> m : data.values()) {
                m.remove(fk);
            }
            dirty = true;
            p.sendMessage(pl.text("&aРепутацію скинуто."));
            openFaction(p, fk, back);
        })));
        b.add(pl.btn("&cПрибрати з реєстру (назва й опис)", v -> pl.sync(() -> {
            factions.remove(fk);
            save();
            openMenu(p, back);
        })));
        pl.showMenu(p, "&6Фракція: " + label(fk),
            "Ключ: " + fk + ". Використовується в квестах і ворогах: " + usage(fk) + ". Прибрати фракцію з квестів/ворогів треба в їхніх редакторах.",
            List.of(pl.line("fname", "Назва (кольори &, hex)", f[0], 60), pl.line("fdesc", "Опис", f[1], 200),
                pl.line("fplayer", "Нарахувати: нік гравця", "", 16), pl.line("famt", "Нарахувати: кількість (можна мінус)", "10", 8)),
            b, () -> openMenu(p, back));
    }
}
