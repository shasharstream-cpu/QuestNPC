package ua.questnpc;

import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

/**
 * Досягнення. Типи: quests (виконати N квестів), quest (виконати конкретний квест), ckill (вбити N ворогів
 * певного типу або будь-яких кастомних), hire (найняти N найманців), inspect (оглянути N об'єктів), manual (видає адмін).
 */
final class Achievements {

    static final String[] TYPES = {"quests", "quest", "ckill", "hire", "inspect", "manual"};

    static final class Ach {
        String id;
        String name;
        String desc = "";
        String type = "quests";
        String target = "";
        int amount = 1;
        boolean hidden;
        int xp;
        List<String> commands = new ArrayList<>();
    }

    private static final class Prog {
        int count;
        boolean done;
        long at;
    }

    private final QuestNPC pl;
    final Map<String, Ach> achs = new LinkedHashMap<>();
    private final Map<UUID, Map<String, Prog>> data = new HashMap<>();
    private final File defFile;
    private final File dataFile;
    private boolean dirty;

    Achievements(QuestNPC plugin) {
        this.pl = plugin;
        this.defFile = new File(plugin.getDataFolder(), "achievements.yml");
        this.dataFile = new File(plugin.getDataFolder(), "achievements-progress.yml");
    }

    void start() {
        load();
        Bukkit.getScheduler().runTaskTimer(pl, () -> {
            if (dirty) {
                saveProgress();
            }
        }, 200L, 200L);
    }

    void stop() {
        saveDefs();
        saveProgress();
    }

    // ============================================================ storage

    private void load() {
        achs.clear();
        data.clear();
        if (defFile.exists()) {
            YamlConfiguration y = YamlConfiguration.loadConfiguration(defFile);
            ConfigurationSection cs = y.getConfigurationSection("achievements");
            if (cs != null) {
                for (String id : cs.getKeys(false)) {
                    ConfigurationSection s = cs.getConfigurationSection(id);
                    if (s == null) {
                        continue;
                    }
                    Ach a = new Ach();
                    a.id = id;
                    a.name = s.getString("name", id);
                    a.desc = s.getString("description", "");
                    a.type = s.getString("type", "quests");
                    a.target = s.getString("target", "");
                    a.amount = Math.max(1, s.getInt("amount", 1));
                    a.hidden = s.getBoolean("hidden", false);
                    a.xp = s.getInt("xp", 0);
                    a.commands = new ArrayList<>(s.getStringList("commands"));
                    achs.put(id, a);
                }
            }
        }
        if (dataFile.exists()) {
            YamlConfiguration y = YamlConfiguration.loadConfiguration(dataFile);
            ConfigurationSection ps = y.getConfigurationSection("players");
            if (ps != null) {
                for (String u : ps.getKeys(false)) {
                    try {
                        UUID id = UUID.fromString(u);
                        ConfigurationSection as = ps.getConfigurationSection(u);
                        if (as == null) {
                            continue;
                        }
                        Map<String, Prog> m = new HashMap<>();
                        for (String aid : as.getKeys(false)) {
                            Prog pr = new Prog();
                            pr.count = as.getInt(aid + ".count", 0);
                            pr.done = as.getBoolean(aid + ".done", false);
                            pr.at = as.getLong(aid + ".at", 0L);
                            m.put(aid, pr);
                        }
                        data.put(id, m);
                    } catch (IllegalArgumentException ignored) {
                    }
                }
            }
        }
    }

    void saveDefs() {
        YamlConfiguration y = new YamlConfiguration();
        for (Ach a : achs.values()) {
            String b = "achievements." + a.id + ".";
            y.set(b + "name", a.name);
            y.set(b + "description", a.desc);
            y.set(b + "type", a.type);
            y.set(b + "target", a.target);
            y.set(b + "amount", a.amount);
            y.set(b + "hidden", a.hidden);
            y.set(b + "xp", a.xp);
            y.set(b + "commands", a.commands);
        }
        try {
            y.save(defFile);
        } catch (IOException ex) {
            pl.getLogger().severe("Не вдалося зберегти achievements.yml: " + ex.getMessage());
        }
    }

    private void saveProgress() {
        dirty = false;
        YamlConfiguration y = new YamlConfiguration();
        for (Map.Entry<UUID, Map<String, Prog>> en : data.entrySet()) {
            for (Map.Entry<String, Prog> pe : en.getValue().entrySet()) {
                String b = "players." + en.getKey() + "." + pe.getKey() + ".";
                y.set(b + "count", pe.getValue().count);
                y.set(b + "done", pe.getValue().done);
                y.set(b + "at", pe.getValue().at);
            }
        }
        try {
            y.save(dataFile);
        } catch (IOException ex) {
            pl.getLogger().severe("Не вдалося зберегти achievements-progress.yml: " + ex.getMessage());
        }
    }

    private Prog prog(UUID u, String id) {
        return data.computeIfAbsent(u, k -> new HashMap<>()).computeIfAbsent(id, k -> new Prog());
    }

    // ============================================================ logic

    boolean has(UUID u, String id) {
        Map<String, Prog> m = data.get(u);
        Prog pr = m == null ? null : m.get(id);
        return pr != null && pr.done;
    }

    private void bump(Player p, String type, String key, int n) {
        for (Ach a : new ArrayList<>(achs.values())) {
            if (!a.type.equals(type)) {
                continue;
            }
            if (!a.target.isBlank() && !a.target.equalsIgnoreCase(key)) {
                continue;
            }
            Prog pr = prog(p.getUniqueId(), a.id);
            if (pr.done) {
                continue;
            }
            pr.count += n;
            dirty = true;
            if (pr.count >= a.amount) {
                unlock(p, a, pr);
            }
        }
    }

    private void unlock(Player p, Ach a, Prog pr) {
        pr.done = true;
        pr.count = Math.max(pr.count, a.amount);
        pr.at = System.currentTimeMillis();
        dirty = true;
        p.showTitle(Title.title(QuestNPC.colored("&6&lДосягнення!"), QuestNPC.colored("&f" + a.name),
                Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(3), Duration.ofMillis(600))));
        p.sendMessage(pl.text("&6Досягнення отримано: &f" + a.name + (a.desc.isBlank() ? "" : " &7- " + a.desc)));
        p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
        if (pl.getConfig().getBoolean("achievements.broadcast", false)) {
            Bukkit.broadcast(pl.text("&6" + p.getName() + " &7отримав досягнення: &f" + a.name));
        }
        if (a.xp > 0) {
            p.giveExp(a.xp);
        }
        for (String c : a.commands) {
            if (!c.isBlank()) {
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), c.replace("{player}", p.getName()));
            }
        }
    }

    void onQuestComplete(Player p, String questId) {
        bump(p, "quests", "", 1);
        bump(p, "quest", questId, 1);
    }

    void onCustomKill(Player p, String defId) {
        bump(p, "ckill", defId, 1);
    }

    void onHire(Player p) {
        bump(p, "hire", "", 1);
    }

    void onInspect(Player p) {
        bump(p, "inspect", "", 1);
    }

    boolean grant(Player p, String id) {
        Ach a = achs.get(id);
        if (a == null) {
            return false;
        }
        Prog pr = prog(p.getUniqueId(), id);
        if (pr.done) {
            return true;
        }
        unlock(p, a, pr);
        return true;
    }

    // ============================================================ player view

    void openPlayer(Player p) {
        List<ActionButton> b = new ArrayList<>();
        int done = 0;
        for (Ach a : achs.values()) {
            Prog pr = data.getOrDefault(p.getUniqueId(), Map.of()).get(a.id);
            boolean ok = pr != null && pr.done;
            if (ok) {
                done++;
            }
            if (a.hidden && !ok) {
                continue;
            }
            String prog = ok ? "&a[✔] " : "&7[" + Math.min(pr == null ? 0 : pr.count, a.amount) + "/" + a.amount + "] ";
            b.add(pl.btn(prog + (ok ? "&f" : "&7") + a.name, v -> pl.sync(() -> showOne(p, a, ok))));
        }
        if (b.isEmpty()) {
            b.add(pl.btn("&7Досягнень поки немає", null));
        }
        pl.showMenu(p, "&6Досягнення", "Отримано: " + done + " з " + achs.size(), List.of(), b, null);
    }

    private void showOne(Player p, Ach a, boolean ok) {
        pl.showMenu(p, "&6" + a.name, (a.desc.isBlank() ? "" : a.desc + "\n") + (ok ? "&aОтримано" : "&7Ще не отримано"),
                List.of(), List.of(), () -> openPlayer(p));
    }

    // ============================================================ editor

    private static String typeLabel(String t) {
        return switch (t) {
            case "quests" -> "виконати N квестів (будь-яких)";
            case "quest" -> "виконати конкретний квест";
            case "ckill" -> "вбити N кастомних ворогів";
            case "hire" -> "найняти N найманців";
            case "inspect" -> "оглянути N об'єктів";
            default -> "видає адмін вручну";
        };
    }

    void openList(Player p) {
        List<ActionButton> b = new ArrayList<>();
        b.add(pl.btn("&a+ Нове досягнення", v -> pl.sync(() -> openNew(p))));
        for (Ach a : achs.values()) {
            b.add(pl.btn("&f" + a.name + " &8(" + a.id + ", " + a.type + ")", v -> pl.sync(() -> openEditor(p, a))));
        }
        pl.showMenu(p, "&6Досягнення (редактор)", "Створено: " + achs.size(), List.of(), b, null);
    }

    private void openNew(Player p) {
        List<DialogInput> in = List.of(pl.line("aname", "Назва досягнення", "Перша кров", 60));
        pl.showMenu(p, "&aНове досягнення", "Умову й нагороду налаштуєш далі.", in, List.of(
                pl.btn("&aСтворити", v -> pl.sync(() -> {
                    String name = QuestNPC.clean(v.apply("aname"), "Досягнення");
                    String base = QuestNPC.slug(name);
                    String id = base;
                    int n = 2;
                    while (achs.containsKey(id)) {
                        id = base + "-" + n++;
                    }
                    Ach a = new Ach();
                    a.id = id;
                    a.name = name;
                    achs.put(id, a);
                    saveDefs();
                    openEditor(p, a);
                }))), () -> openList(p));
    }

    private boolean apply(Player p, Ach a, Function<String, String> v) {
        String t = QuestNPC.clean(v.apply("atype"), a.type).toLowerCase(Locale.ROOT);
        boolean ok = false;
        for (String x : TYPES) {
            ok |= x.equals(t);
        }
        if (!ok) {
            p.sendMessage(pl.text("&cТип: quests, quest, ckill, hire, inspect або manual."));
            return false;
        }
        String target = QuestNPC.clean(v.apply("atarget"), "").toLowerCase(Locale.ROOT);
        if (t.equals("quest") && !pl.hasQuest(target)) {
            p.sendMessage(pl.text("&cДля типу quest у полі «ціль» вкажи id існуючого квесту."));
            return false;
        }
        a.name = QuestNPC.clean(v.apply("aname"), a.name);
        a.desc = QuestNPC.clean(v.apply("adesc"), "");
        a.type = t;
        a.target = target;
        try {
            a.amount = Math.max(1, Integer.parseInt(QuestNPC.clean(v.apply("aamount"), "1")));
            a.xp = Math.max(0, Integer.parseInt(QuestNPC.clean(v.apply("axp"), "0")));
        } catch (NumberFormatException ex) {
            p.sendMessage(pl.text("&cКількість і досвід мають бути числами."));
            return false;
        }
        a.commands = new ArrayList<>(QuestNPC.lines(QuestNPC.clean(v.apply("acmds"), "")));
        return true;
    }

    void openEditor(Player p, Ach a) {
        List<DialogInput> in = new ArrayList<>();
        in.add(pl.line("aname", "Назва", a.name, 60));
        in.add(pl.block("adesc", "Опис", a.desc, 200));
        in.add(pl.line("atype", "Тип: " + String.join(" / ", TYPES), a.type, 10));
        in.add(pl.line("atarget", "Ціль: id квесту (quest) або id ворога (ckill); порожньо = будь-який", a.target, 40));
        in.add(pl.line("aamount", "Скільки разів потрібно", String.valueOf(a.amount), 6));
        in.add(pl.line("axp", "Нагорода: досвід", String.valueOf(a.xp), 6));
        in.add(pl.block("acmds", "Нагорода: команди ({player}), по рядку", String.join("\n", a.commands), 400));
        List<ActionButton> b = new ArrayList<>();
        b.add(pl.btn("&aЗберегти", v -> pl.sync(() -> {
            if (apply(p, a, v)) {
                saveDefs();
                p.sendMessage(pl.text("&aЗбережено."));
            }
            openEditor(p, a);
        })));
        b.add(pl.btn("Прихована, поки не отримана: " + (a.hidden ? "&aтак" : "&cні"), v -> pl.sync(() -> {
            apply(p, a, v);
            a.hidden = !a.hidden;
            saveDefs();
            openEditor(p, a);
        })));
        b.add(pl.btn("&cВидалити", v -> pl.sync(() -> {
            achs.remove(a.id);
            saveDefs();
            openList(p);
        })));
        pl.showMenu(p, "&6Досягнення: " + a.id, "Умова: " + typeLabel(a.type), in, b, () -> openList(p));
    }

    boolean command(CommandSender s, String[] a) {
        String sub = a[0].toLowerCase(Locale.ROOT);
        if (sub.equals("achievements") || sub.equals("ach")) {
            if (a.length >= 4 && a[1].equalsIgnoreCase("grant")) {
                Player t = Bukkit.getPlayerExact(a[2]);
                if (t == null || !grant(t, a[3].toLowerCase(Locale.ROOT))) {
                    s.sendMessage("§cГравця або досягнення не знайдено.");
                } else {
                    s.sendMessage("§aВидано.");
                }
                return true;
            }
            if (s instanceof Player p) {
                openList(p);
            } else {
                s.sendMessage("§e/mizkoprav ach grant <гравець> <id>");
            }
            return true;
        }
        return false;
    }

    List<String> ids() {
        return new ArrayList<>(achs.keySet());
    }
}
