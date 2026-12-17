package ua.questnpc;

import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;

/**
 * v0.18.0 «Дошка оголошень»: блок у світі, де гравець бере квести зі списку; добірка може змінюватись щодня чи щотижня.
 * Тут же лічильники квестів (скільки разів взяли й виконали) для статистики.
 */
final class Boards implements Listener {
    static final class Board {
        final String id;
        String name = "Дошка оголошень";
        String world = "";
        int x;
        int y;
        int z;
        List<String> quests = new ArrayList<>();
        int pick;              // 0 - показувати всі, N - лише N квестів із списку
        String rotate = "day"; // none | day | week

        Board(String id) {
            this.id = id;
        }
    }

    private final QuestNPC pl;
    private final File file;
    private final File statsFile;
    private final Map<String, Board> boards = new LinkedHashMap<>();
    private final Map<String, int[]> stats = new HashMap<>();   // quest id -> {взято, виконано}
    private boolean statsDirty;
    private final File titlesFile;
    /** Перші виконавці титулованих квестів: id квесту -> {uuid, нік, час мс}. */
    private final Map<String, String[]> titles = new LinkedHashMap<>();

    Boards(QuestNPC plugin) {
        this.pl = plugin;
        this.file = new File(plugin.getDataFolder(), "boards.yml");
        this.statsFile = new File(plugin.getDataFolder(), "queststats.yml");
        this.titlesFile = new File(plugin.getDataFolder(), "titles.yml");
    }

    void start() {
        load();
        Bukkit.getPluginManager().registerEvents(this, pl);
        Bukkit.getScheduler().runTaskTimer(pl, this::sparkle, 100L, 60L);
        Bukkit.getScheduler().runTaskTimer(pl, () -> {
            if (statsDirty) {
                saveStats();
            }
        }, 600L, 600L);
    }

    void stop() {
        saveStats();
    }

    // ------------------------------------------------------------ файли

    private void load() {
        boards.clear();
        stats.clear();
        titles.clear();
        if (titlesFile.exists()) {
            YamlConfiguration ty = YamlConfiguration.loadConfiguration(titlesFile);
            ConfigurationSection tr = ty.getConfigurationSection("titles");
            if (tr != null) {
                for (String id : tr.getKeys(false)) {
                    titles.put(id, new String[] {tr.getString(id + ".uuid", ""), tr.getString(id + ".name", "?"), String.valueOf(tr.getLong(id + ".at"))});
                }
            }
        }
        if (file.exists()) {
            YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
            ConfigurationSection root = y.getConfigurationSection("boards");
            if (root != null) {
                for (String id : root.getKeys(false)) {
                    ConfigurationSection s = root.getConfigurationSection(id);
                    if (s == null) {
                        continue;
                    }
                    Board b = new Board(id);
                    b.name = s.getString("name", b.name);
                    b.world = s.getString("world", "");
                    b.x = s.getInt("x");
                    b.y = s.getInt("y");
                    b.z = s.getInt("z");
                    b.quests = new ArrayList<>(s.getStringList("quests"));
                    b.pick = Math.max(0, s.getInt("pick", 0));
                    b.rotate = s.getString("rotate", "day");
                    boards.put(id, b);
                }
            }
        }
        if (statsFile.exists()) {
            YamlConfiguration y = YamlConfiguration.loadConfiguration(statsFile);
            ConfigurationSection root = y.getConfigurationSection("quests");
            if (root != null) {
                for (String id : root.getKeys(false)) {
                    stats.put(id, new int[] {root.getInt(id + ".started"), root.getInt(id + ".completed")});
                }
            }
        }
    }

    void save() {
        YamlConfiguration y = new YamlConfiguration();
        for (Board b : boards.values()) {
            String p = "boards." + b.id + ".";
            y.set(p + "name", b.name);
            y.set(p + "world", b.world);
            y.set(p + "x", b.x);
            y.set(p + "y", b.y);
            y.set(p + "z", b.z);
            y.set(p + "quests", b.quests);
            y.set(p + "pick", b.pick);
            y.set(p + "rotate", b.rotate);
        }
        try {
            y.save(file);
        } catch (IOException ex) {
            pl.getLogger().severe("Не вдалося зберегти boards.yml: " + ex.getMessage());
        }
    }

    private void saveStats() {
        statsDirty = false;
        YamlConfiguration y = new YamlConfiguration();
        for (Map.Entry<String, int[]> e : stats.entrySet()) {
            y.set("quests." + e.getKey() + ".started", e.getValue()[0]);
            y.set("quests." + e.getKey() + ".completed", e.getValue()[1]);
        }
        try {
            y.save(statsFile);
        } catch (IOException ex) {
            pl.getLogger().severe("Не вдалося зберегти queststats.yml: " + ex.getMessage());
        }
    }

    // ------------------------------------------------------------ статистика

    void started(String qid) {
        stats.computeIfAbsent(qid, k -> new int[2])[0]++;
        statsDirty = true;
    }

    void completed(String qid) {
        stats.computeIfAbsent(qid, k -> new int[2])[1]++;
        statsDirty = true;
    }

    void openStats(Player p, Runnable back) {
        StringBuilder sb = new StringBuilder();
        List<Map.Entry<String, int[]>> rows = new ArrayList<>(stats.entrySet());
        rows.sort((a, b) -> Integer.compare(b.getValue()[0], a.getValue()[0]));
        int shown = 0;
        for (Map.Entry<String, int[]> e : rows) {
            QuestNPC.Quest q = pl.quests.get(e.getKey());
            if (q == null) {
                continue;
            }
            int st = e.getValue()[0];
            int dn = e.getValue()[1];
            int pct = st == 0 ? 0 : Math.min(100, dn * 100 / st);
            sb.append("&f").append(q.name).append(" &8- &7взято ").append(st).append(", виконано ").append(dn)
                .append(" (").append(pct).append("%)\n");
            if (++shown >= 25) {
                break;
            }
        }
        if (shown == 0) {
            sb.append("&7Поки що ніхто не брав квестів з моменту оновлення.");
        }
        List<ActionButton> b = new ArrayList<>();
        b.add(pl.btn("&cСкинути статистику", v -> pl.sync(() -> {
            stats.clear();
            saveStats();
            openStats(p, back);
        })));
        pl.showMenu(p, "&6Статистика квестів", sb.toString().trim(), List.of(), b, back);
    }


    // ------------------------------------------------------------ титуловані квести (перший виконавець)

    private void saveTitles() {
        YamlConfiguration y = new YamlConfiguration();
        for (Map.Entry<String, String[]> e : titles.entrySet()) {
            y.set("titles." + e.getKey() + ".uuid", e.getValue()[0]);
            y.set("titles." + e.getKey() + ".name", e.getValue()[1]);
            y.set("titles." + e.getKey() + ".at", Long.parseLong(e.getValue()[2]));
        }
        try {
            y.save(titlesFile);
        } catch (IOException ex) {
            pl.getLogger().severe("Не вдалося зберегти titles.yml: " + ex.getMessage());
        }
    }

    private static String fill(String line, String player, String uuid, String quest) {
        return line.replace("{player}", player).replace("{uuid}", uuid).replace("{quest}", quest);
    }

    private void runCommands(List<String> cmds, String player, String uuid, String quest) {
        for (String c : cmds) {
            String cmd = fill(c, player, uuid, quest);
            if (cmd.startsWith("/")) {
                cmd = cmd.substring(1);
            }
            if (!cmd.isBlank()) {
                try {
                    boolean ok = Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
                    pl.getLogger().info("[Титул] > " + cmd + (ok ? "" : "   <-- команда не виконалась (невідома або без прав)"));
                } catch (RuntimeException ex) {
                    pl.getLogger().warning("Команда титулу «" + cmd + "» не виконалась: " + ex.getMessage());
                }
            }
        }
    }

    /** Викликається при виконанні квесту: якщо він титулований і ще ніхто не виконував, гравець стає першим і отримує привілей. */
    void titleCheck(Player p, QuestNPC.Quest q) {
        if (!q.titled) {
            return;
        }
        if (titles.containsKey(q.id)) {
            pl.getLogger().info("[Титул] " + p.getName() + " виконав «" + q.id + "», але титул уже в " + titles.get(q.id)[1] + " (перший виконавець). Скинути: /mizkoprav title reset " + q.id);
            return;
        }
        pl.getLogger().info("[Титул] " + p.getName() + " першим виконав «" + q.id + "». Виконую команд: " + q.titleCmds.size()
            + (q.titleCmds.isEmpty() ? " (список порожній: додай команди в редакторі титулу!)" : ""));
        titles.put(q.id, new String[] {p.getUniqueId().toString(), p.getName(), String.valueOf(System.currentTimeMillis())});
        saveTitles();
        runCommands(q.titleCmds, p.getName(), p.getUniqueId().toString(), q.name);
        String msg = pl.getConfig().getString("titled.broadcast", "&6&l{player} &eпершим виконав квест &f«{quest}»&e і здобув привілей!");
        Bukkit.broadcast(pl.text(fill(msg, p.getName(), p.getUniqueId().toString(), q.name)));
        p.playSound(p.getLocation(), org.bukkit.Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 0.8f);
    }

    /** Команда /mizkoprav title: list | test <квест> [нік] | untest <квест> [нік] | reset <квест|all>. */
    void titleCommand(org.bukkit.command.CommandSender s, String[] a) {
        String sub = a.length > 1 ? a[1].toLowerCase() : "list";
        if (sub.equals("list")) {
            int n = 0;
            for (QuestNPC.Quest q : pl.quests.values()) {
                if (!q.titled) {
                    continue;
                }
                String[] t = titles.get(q.id);
                s.sendMessage(pl.text("&e" + q.id + " &7- " + (t == null ? "вільний" : "перший: &f" + t[1])));
                n++;
            }
            s.sendMessage(pl.text(n == 0 ? "&7Титулованих квестів немає." : "&7Тест: &f/mizkoprav title test <квест> [нік]&7, скидання: &f/mizkoprav title reset <квест|all>"));
            return;
        }
        if (a.length < 3) {
            s.sendMessage("Використання: /mizkoprav title list | test <квест> [нік] | untest <квест> [нік] | reset <квест|all>");
            return;
        }
        if (sub.equals("reset")) {
            int cleared = 0;
            for (QuestNPC.Quest q : pl.quests.values()) {
                if (!(a[2].equalsIgnoreCase("all") || q.id.equals(a[2])) || !titles.containsKey(q.id)) {
                    continue;
                }
                String[] t = titles.remove(q.id);
                runCommands(q.titleRevoke, t[1], t[0], q.name);
                cleared++;
            }
            saveTitles();
            s.sendMessage(pl.text("&aТитулів скинуто: &f" + cleared + "&a (привілеї зняті командами зняття). Наступний виконавець знову стане першим."));
            return;
        }
        QuestNPC.Quest q = pl.quests.get(a[2]);
        if (q == null) {
            s.sendMessage(pl.text("&cКвесту '" + a[2] + "' не існує."));
            return;
        }
        Player target = a.length > 3 ? Bukkit.getPlayerExact(a[3]) : (s instanceof Player sp ? sp : null);
        if (target == null) {
            s.sendMessage(pl.text("&cВкажи нік гравця онлайн."));
            return;
        }
        List<String> cmds = sub.equals("untest") ? q.titleRevoke : q.titleCmds;
        if (!sub.equals("test") && !sub.equals("untest")) {
            s.sendMessage("Невідомо: " + sub);
            return;
        }
        if (cmds.isEmpty()) {
            s.sendMessage(pl.text("&eУ квесту немає команд " + (sub.equals("test") ? "при виконанні" : "зняття") + "."));
            return;
        }
        for (String c : cmds) {
            s.sendMessage(pl.text("&7> &f" + fill(c, target.getName(), target.getUniqueId().toString(), q.name)));
        }
        runCommands(cmds, target.getName(), target.getUniqueId().toString(), q.name);
        s.sendMessage(pl.text("&aВиконано від консолі для &f" + target.getName() + "&a. Титул НЕ записано (тест). Дивись відповідь LuckPerms у консолі."));
    }

    /** Рядок для вікна пропозиції квесту; null, якщо квест не титулований. */
    String titleLine(QuestNPC.Quest q) {
        if (!q.titled) {
            return null;
        }
        String[] t = titles.get(q.id);
        return t == null ? "&6Титулований квест: перший, хто його виконає, здобуде особливий привілей!"
            : "&7Титул уже здобув: &f" + t[1];
    }

    void openTitleEditor(Player p, QuestNPC.Quest q, Runnable back) {
        String[] t = titles.get(q.id);
        List<DialogInput> in = new ArrayList<>();
        in.add(pl.block("tcmd", "Команди при першому виконанні ({player}, {uuid}, {quest}), по одній в рядок", String.join("\n", q.titleCmds), 800));
        in.add(pl.block("trev", "Команди скасування титулу (коли знімаєш його кнопкою), по одній в рядок", String.join("\n", q.titleRevoke), 800));
        List<ActionButton> b = new ArrayList<>();
        b.add(pl.btn("&aЗберегти команди", v -> pl.sync(() -> {
            applyTitle(q, v);
            pl.saveQuestsNow();
            p.sendMessage(pl.text("&aЗбережено."));
            openTitleEditor(p, q, back);
        })));
        b.add(pl.btn("Титулований: " + (q.titled ? "&aтак" : "&cні"), v -> pl.sync(() -> {
            applyTitle(q, v);
            q.titled = !q.titled;
            pl.saveQuestsNow();
            openTitleEditor(p, q, back);
        })));
        b.add(pl.btn("&dПриклад для LuckPerms", v -> pl.sync(() -> {
            applyTitle(q, v);
            q.titleCmds = new ArrayList<>(List.of("lp user {player} permission set title." + q.id + " true"));
            q.titleRevoke = new ArrayList<>(List.of("lp user {player} permission unset title." + q.id));
            pl.saveQuestsNow();
            openTitleEditor(p, q, back);
        })));
        if (t != null) {
            b.add(pl.btn("&cЗняти титул з " + t[1] + " і відкрити квест знову", v -> pl.sync(() -> {
                runCommands(q.titleRevoke, t[1], t[0], q.name);
                titles.remove(q.id);
                saveTitles();
                p.sendMessage(pl.text("&eТитул знято. Наступний, хто виконає квест, стане першим."));
                openTitleEditor(p, q, back);
            })));
        }
        String holder = t == null ? "ще ніхто" : t[1];
        pl.showMenu(p, "&6Титул: " + q.name,
            "Перший гравець, що виконає титулований квест, отримує привілей: ми виконуємо від консолі твої команди, напр. видачу права чи групи через LuckPerms. "
                + "Зараз перший виконавець: " + holder + ".",
            in, b, back);
    }

    private void applyTitle(QuestNPC.Quest q, java.util.function.Function<String, String> v) {
        List<String> a = new ArrayList<>();
        for (String c : QuestNPC.lines(QuestNPC.clean(v.apply("tcmd"), ""))) {
            a.add(c.startsWith("/") ? c.substring(1) : c);
        }
        q.titleCmds = a;
        List<String> r = new ArrayList<>();
        for (String c : QuestNPC.lines(QuestNPC.clean(v.apply("trev"), ""))) {
            r.add(c.startsWith("/") ? c.substring(1) : c);
        }
        q.titleRevoke = r;
    }

    private void openTitles(Player p, Runnable back) {
        List<ActionButton> btns = new ArrayList<>();
        for (QuestNPC.Quest q : pl.quests.values()) {
            if (!q.titled) {
                continue;
            }
            String[] t = titles.get(q.id);
            btns.add(pl.btn("&e" + q.name + " &8- &7" + (t == null ? "вільний" : "перший: " + t[1]),
                v -> pl.sync(() -> openTitleEditor(p, q, () -> openTitles(p, back)))));
        }
        pl.showMenu(p, "&6Титуловані квести",
            btns.isEmpty() ? "Поки що жоден квест не титулований. Увімкни це в редакторі квесту: «Додатково» -> «Титул: перший виконавець»." : "Квести, за які перший виконавець здобуває привілей.",
            List.of(), btns, back);
    }

    // ------------------------------------------------------------ допоміжне

    private Location locOf(Board b) {
        World w = Bukkit.getWorld(b.world);
        return w == null ? null : new Location(w, b.x, b.y, b.z);
    }

    private Board at(Block block) {
        for (Board b : boards.values()) {
            if (b.x == block.getX() && b.y == block.getY() && b.z == block.getZ() && b.world.equals(block.getWorld().getName())) {
                return b;
            }
        }
        return null;
    }

    /** Добірка квестів дошки на зараз: або всі, або N випадкових, однакових для всіх гравців протягом дня/тижня. */
    private List<QuestNPC.Quest> selection(Board b) {
        List<QuestNPC.Quest> all = new ArrayList<>();
        for (String id : b.quests) {
            QuestNPC.Quest q = pl.quests.get(id);
            if (q != null) {
                all.add(q);
            }
        }
        if (b.pick <= 0 || all.size() <= b.pick) {
            return all;
        }
        java.time.LocalDate today = java.time.LocalDate.now(pl.zoneId());
        long key = switch (b.rotate) {
            case "week" -> today.toEpochDay() / 7L;
            case "none" -> 0L;
            default -> today.toEpochDay();
        };
        Random rnd = new Random(b.id.hashCode() * 31L + key);
        List<QuestNPC.Quest> copy = new ArrayList<>(all);
        Collections.shuffle(copy, rnd);
        return new ArrayList<>(copy.subList(0, b.pick));
    }

    // ------------------------------------------------------------ дошка для гравця

    void openPlayer(Player p, Board b) {
        List<QuestNPC.Quest> sel = selection(b);
        List<ActionButton> btns = new ArrayList<>();
        for (QuestNPC.Quest q : sel) {
            btns.add(pl.btn(pl.questTagFor(p, q) + q.name, v -> pl.sync(() -> pl.offerQuest(p, q.id, () -> openPlayer(p, b)))));
        }
        String when = b.pick > 0 && !b.rotate.equals("none")
            ? (b.rotate.equals("week") ? "Добірка змінюється щотижня." : "Добірка змінюється щодня.") : "";
        String body = sel.isEmpty() ? "&7Зараз тут немає оголошень." : "Обери оголошення, щоб побачити подробиці. " + when;
        pl.showMenu(p, b.name, body, List.of(), btns, null);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onUse(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getHand() != EquipmentSlot.HAND || e.getClickedBlock() == null) {
            return;
        }
        Board b = at(e.getClickedBlock());
        if (b == null) {
            return;
        }
        Player p = e.getPlayer();
        if (p.isSneaking() && p.hasPermission("questnpc.admin")) {
            e.setCancelled(true);
            openEdit(p, b);
            return;
        }
        e.setCancelled(true);
        openPlayer(p, b);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        Board b = at(e.getBlock());
        if (b == null) {
            return;
        }
        if (e.getPlayer().hasPermission("questnpc.admin") && e.getPlayer().isSneaking()) {
            boards.remove(b.id);
            save();
            e.getPlayer().sendMessage(pl.text("&eДошку «" + b.name + "» прибрано разом із блоком."));
            return;
        }
        e.setCancelled(true);
        e.getPlayer().sendMessage(pl.text("&7Це дошка оголошень. Адмін може зламати її, присівши."));
    }

    private void sparkle() {
        for (Board b : boards.values()) {
            Location l = locOf(b);
            if (l == null || !l.getWorld().isChunkLoaded(l.getBlockX() >> 4, l.getBlockZ() >> 4)) {
                continue;
            }
            for (Player p : l.getWorld().getPlayers()) {
                if (p.getLocation().distanceSquared(l) < 24.0 * 24.0) {
                    p.spawnParticle(Particle.HAPPY_VILLAGER, l.clone().add(0.5, 1.3, 0.5), 2, 0.25, 0.2, 0.25, 0.0);
                }
            }
        }
    }

    // ------------------------------------------------------------ адмін

    void openAdmin(Player p, Runnable back) {
        List<ActionButton> btns = new ArrayList<>();
        for (Board b : boards.values()) {
            btns.add(pl.btn("&e" + b.name + " &8- &7квестів: " + b.quests.size() + ", " + b.world + " " + b.x + "," + b.y + "," + b.z,
                v -> pl.sync(() -> openEdit(p, b))));
        }
        btns.add(pl.btn("&a+ Нова дошка на блоці, на який дивлюсь", v -> pl.sync(() -> {
            Block t = p.getTargetBlockExact(6);
            if (t == null || t.getType() == Material.AIR) {
                p.sendMessage(pl.text("&cПодивись на блок (до 6 блоків), який стане дошкою. Гарно підійдуть кафедра, дошка з табличкою чи стіл."));
                openAdmin(p, back);
                return;
            }
            if (at(t) != null) {
                p.sendMessage(pl.text("&cЦей блок уже дошка."));
                openAdmin(p, back);
                return;
            }
            String base = "board";
            int n = 1;
            while (boards.containsKey(base + n)) {
                n++;
            }
            Board nb = new Board(base + n);
            nb.world = t.getWorld().getName();
            nb.x = t.getX();
            nb.y = t.getY();
            nb.z = t.getZ();
            boards.put(nb.id, nb);
            save();
            openEdit(p, nb);
        })));
        btns.add(pl.btn("&6Титуловані квести", v -> pl.sync(() -> openTitles(p, () -> openAdmin(p, back)))));
        btns.add(pl.btn("&6Статистика квестів", v -> pl.sync(() -> openStats(p, () -> openAdmin(p, back)))));
        pl.showMenu(p, "&6Дошки оголошень",
            "Дошка - це блок у світі: гравець тисне ПКМ і бере квест зі списку. Присядь + ПКМ по дошці, щоб налаштувати, присядь і зламай, щоб прибрати.",
            List.of(), btns, back);
    }

    private void openEdit(Player p, Board b) {
        List<DialogInput> in = new ArrayList<>();
        in.add(pl.line("bname", "Назва дошки (кольори &)", b.name, 60));
        in.add(pl.line("bpick", "Показувати лише N квестів (0 = усі)", String.valueOf(b.pick), 3));
        List<ActionButton> btns = new ArrayList<>();
        btns.add(pl.btn("&aЗберегти назву й число", v -> pl.sync(() -> {
            applyFields(b, v);
            save();
            openEdit(p, b);
        })));
        btns.add(pl.btn("&eВибрати квести (" + b.quests.size() + ")", v -> pl.sync(() -> {
            applyFields(b, v);
            save();
            openQuestPicker(p, b);
        })));
        btns.add(pl.btn("Зміна добірки: " + rotLabel(b.rotate), v -> pl.sync(() -> {
            applyFields(b, v);
            b.rotate = b.rotate.equals("day") ? "week" : b.rotate.equals("week") ? "none" : "day";
            save();
            openEdit(p, b);
        })));
        btns.add(pl.btn("&dПоказати як гравцю", v -> pl.sync(() -> openPlayer(p, b))));
        btns.add(pl.btn("&cВидалити дошку (блок лишається)", v -> pl.sync(() -> {
            boards.remove(b.id);
            save();
            openAdmin(p, null);
        })));
        pl.showMenu(p, "&6Дошка: " + b.name,
            "Якщо вказати N, дошка щоразу показує N випадкових квестів зі списку, однакових для всіх гравців, і змінює їх щодня чи щотижня. "
                + "Для щоденних і щотижневих квестів ще вкажи оновлення в їхньому редакторі («Додатково»).",
            in, btns, () -> openAdmin(p, null));
    }

    private void applyFields(Board b, java.util.function.Function<String, String> v) {
        String nm = QuestNPC.clean(v.apply("bname"), b.name);
        b.name = nm;
        try {
            b.pick = Math.max(0, Math.min(50, Integer.parseInt(QuestNPC.clean(v.apply("bpick"), "0"))));
        } catch (NumberFormatException ignored) {
        }
    }

    private static String rotLabel(String r) {
        return switch (r) {
            case "week" -> "&eщотижня";
            case "none" -> "&7не змінюється";
            default -> "&aщодня";
        };
    }

    private void openQuestPicker(Player p, Board b) {
        List<ActionButton> btns = new ArrayList<>();
        for (QuestNPC.Quest q : pl.quests.values()) {
            boolean on = b.quests.contains(q.id);
            btns.add(pl.btn((on ? "&a[✓] &f" : "&8[ ] &7") + q.name, v -> pl.sync(() -> {
                if (on) {
                    b.quests.remove(q.id);
                } else {
                    b.quests.add(q.id);
                }
                save();
                openQuestPicker(p, b);
            })));
        }
        pl.showMenu(p, "&6Квести дошки «" + b.name + "»", "Натисни квест, щоб додати чи прибрати його з дошки.", List.of(), btns, () -> openEdit(p, b));
    }

    // ------------------------------------------------------------ API для аддонів

    /** Нова дошка на блоці. Повертає її id. */
    String apiCreate(String name, Location block, List<String> quests, int pick, String rotate) {
        String base = "board";
        int n = 1;
        while (boards.containsKey(base + n)) {
            n++;
        }
        Board b = new Board(base + n);
        if (name != null && !name.isBlank()) {
            b.name = name;
        }
        b.world = block.getWorld().getName();
        b.x = block.getBlockX();
        b.y = block.getBlockY();
        b.z = block.getBlockZ();
        b.quests = new ArrayList<>(quests == null ? List.of() : quests);
        b.pick = Math.max(0, pick);
        b.rotate = rotate == null ? "day" : rotate;
        boards.put(b.id, b);
        save();
        return b.id;
    }

    boolean apiSetQuests(String id, List<String> quests) {
        Board b = boards.get(id);
        if (b == null) {
            return false;
        }
        b.quests = new ArrayList<>(quests == null ? List.of() : quests);
        save();
        return true;
    }

    boolean apiRemove(String id) {
        if (boards.remove(id) == null) {
            return false;
        }
        save();
        return true;
    }

    java.util.Set<String> apiIds() {
        return java.util.Collections.unmodifiableSet(new java.util.LinkedHashSet<>(boards.keySet()));
    }
}
