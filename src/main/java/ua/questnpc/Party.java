package ua.questnpc;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Партії (загони) гравців. Партія живе, поки сервер працює (не зберігається між перезапусками).
 * Гравці: /party invite|accept|deny|leave|kick|list|chat. Адмін (івент-мейкер): /mizkoprav party ...
 * Партійний квест (поле «Партійний квест» у «Додатково»): узяв один - беруть усі онлайн-учасники,
 * етап, виконаний одним, зараховується всім, хто на тому самому етапі, здача одним здає за всіх.
 */
final class Party implements Listener {

    static final class Group {
        final int id;
        String name;
        UUID leader;
        final Set<UUID> members = new LinkedHashSet<>();
        /** 0.25: адмін-група. Ведучий (адмін) керує нею, бачить її борд, але сам не є учасником і не отримує квестів. */
        UUID host;

        Group(int id, String name, UUID leader) {
            this.id = id;
            this.name = name;
            this.leader = leader;
            this.members.add(leader);
        }
    }

    private static final long INVITE_MS = 120_000L;

    private final QuestNPC pl;
    private final Map<UUID, Group> byMember = new HashMap<>();
    private final Map<UUID, UUID> invites = new HashMap<>();
    private final Map<UUID, Long> inviteAt = new HashMap<>();
    private int nextId = 1;
    /** Хто сховав борд групи. */
    private final Set<UUID> boardOff = new java.util.HashSet<>();
    /** Гравці, яким ми поставили власний scoreboard (щоб повернути головний). */
    private final Map<UUID, org.bukkit.scoreboard.Scoreboard> boards = new HashMap<>();

    Party(QuestNPC pl) {
        this.pl = pl;
        Bukkit.getPluginManager().registerEvents(this, pl);
        Bukkit.getScheduler().runTaskTimer(pl, this::tickBoards, 40L, 20L);
    }

    // ------------------------------------------------------------------ API для QuestNPC

    Group of(Player p) {
        return p == null ? null : byMember.get(p.getUniqueId());
    }

    boolean inParty(Player p) {
        return of(p) != null;
    }

    boolean isLeader(Player p) {
        Group g = of(p);
        return g != null && g.leader.equals(p.getUniqueId());
    }

    /** Онлайн-учасники партії гравця, крім нього самого. */
    List<Player> others(Player p) {
        Group g = of(p);
        List<Player> out = new ArrayList<>();
        if (g == null) {
            return out;
        }
        for (UUID u : g.members) {
            if (u.equals(p.getUniqueId())) {
                continue;
            }
            Player m = Bukkit.getPlayer(u);
            if (m != null && m.isOnline()) {
                out.add(m);
            }
        }
        return out;
    }

    List<Player> online(Group g) {
        List<Player> out = new ArrayList<>();
        for (UUID u : g.members) {
            Player m = Bukkit.getPlayer(u);
            if (m != null && m.isOnline()) {
                out.add(m);
            }
        }
        return out;
    }

    void tell(Group g, String msg) {
        for (Player m : online(g)) {
            m.sendMessage(pl.text(msg));
        }
    }

    // ------------------------------------------------------------------ створення й зміни

    private Group create(Player leader, String name) {
        leave(leader, true);
        Group g = new Group(nextId++, name == null || name.isBlank() ? "Партія " + leader.getName() : name, leader.getUniqueId());
        byMember.put(leader.getUniqueId(), g);
        return g;
    }

    private void join(Group g, Player p) {
        leave(p, true);
        g.members.add(p.getUniqueId());
        byMember.put(p.getUniqueId(), g);
    }

    /** Виходить з партії; лідерство переходить до наступного; порожня партія зникає. */
    void leave(Player p, boolean silent) {
        Group g = byMember.remove(p.getUniqueId());
        if (g == null) {
            return;
        }
        g.members.remove(p.getUniqueId());
        if (g.members.isEmpty()) {
            return;
        }
        if (g.leader.equals(p.getUniqueId())) {
            g.leader = g.members.iterator().next();
            Player nl = Bukkit.getPlayer(g.leader);
            if (!silent) {
                tell(g, "&e" + p.getName() + " вийшов з партії. Новий лідер: &f" + (nl == null ? "?" : nl.getName()));
            }
        } else if (!silent) {
            tell(g, "&e" + p.getName() + " вийшов з партії.");
        }
    }

    void disband(Group g) {
        tell(g, "&cПартію &f" + g.name + " &cрозпущено.");
        for (UUID u : new ArrayList<>(g.members)) {
            byMember.remove(u);
        }
        g.members.clear();
        g.host = null;
    }

    /** Усі гравці в радіусі навколо точки стають однією партією (кожен виходить зі старої). */
    Group gather(Location center, double radius, String name, Player exclude) {
        List<Player> found = new ArrayList<>();
        for (Player p : center.getWorld().getPlayers()) {
            if (exclude != null && p.equals(exclude)) {
                continue;
            }
            if (p.getLocation().distanceSquared(center) <= radius * radius) {
                found.add(p);
            }
        }
        if (found.isEmpty()) {
            return null;
        }
        found.sort((x, y) -> Double.compare(x.getLocation().distanceSquared(center), y.getLocation().distanceSquared(center)));
        Group g = create(found.get(0), name);
        for (int i = 1; i < found.size(); i++) {
            join(g, found.get(i));
        }
        for (Player m : found) {
            m.sendMessage(pl.text("&aТебе додано до партії &f" + g.name + "&a. Учасників: &f" + found.size() + "&a. Лідер: &f" + found.get(0).getName()));
            m.playSound(m.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.8f, 1.2f);
        }
        return g;
    }

    /** Адмін-група, яку веде цей адмін. */
    Group hosted(Player admin) {
        for (Group g : all()) {
            if (admin.getUniqueId().equals(g.host)) {
                return g;
            }
        }
        return null;
    }

    List<Group> all() {
        List<Group> out = new ArrayList<>();
        for (Group g : byMember.values()) {
            if (!out.contains(g)) {
                out.add(g);
            }
        }
        out.sort((a, b) -> Integer.compare(a.id, b.id));
        return out;
    }

    Group byId(String raw) {
        try {
            int id = Integer.parseInt(raw.trim());
            for (Group g : all()) {
                if (g.id == id) {
                    return g;
                }
            }
        } catch (NumberFormatException ignored) {
        }
        return null;
    }

    /** Партія за номером або за ніком учасника. */
    Group find(String raw) {
        Group g = byId(raw);
        if (g != null) {
            return g;
        }
        Player p = Bukkit.getPlayerExact(raw);
        return p == null ? null : of(p);
    }

    String describe(Group g) {
        StringBuilder sb = new StringBuilder();
        for (UUID u : g.members) {
            if (sb.length() > 0) {
                sb.append(", ");
            }
            Player m = Bukkit.getPlayer(u);
            String nm = m != null ? m.getName() : String.valueOf(Bukkit.getOfflinePlayer(u).getName());
            sb.append(u.equals(g.leader) ? "&6" + nm + "&7" : (m == null ? "&8" + nm + "&7" : "&f" + nm + "&7"));
        }
        return "&d#" + g.id + " &f" + g.name + " &7(" + g.members.size() + "): " + sb;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        invites.remove(e.getPlayer().getUniqueId());
        inviteAt.remove(e.getPlayer().getUniqueId());
        boards.remove(e.getPlayer().getUniqueId());
    }

    // ------------------------------------------------------------------ 0.25: борд групи (sidebar)

    private Group boardGroup(Player p) {
        Group g = of(p);
        return g != null ? g : hosted(p);
    }

    private void tickBoards() {
        boolean enabled = pl.getConfig().getBoolean("party.board", true);
        org.bukkit.scoreboard.Scoreboard main = Bukkit.getScoreboardManager().getMainScoreboard();
        for (Player p : Bukkit.getOnlinePlayers()) {
            Group g = enabled && !boardOff.contains(p.getUniqueId()) ? boardGroup(p) : null;
            org.bukkit.scoreboard.Scoreboard mine = boards.get(p.getUniqueId());
            if (g == null) {
                if (mine != null) {
                    if (p.getScoreboard() == mine) {
                        p.setScoreboard(main);
                    }
                    boards.remove(p.getUniqueId());
                }
                continue;
            }
            if (mine == null) {
                // Не чіпаємо чужий scoreboard (інший плагін): борд лише поверх головного.
                if (p.getScoreboard() != main) {
                    continue;
                }
                mine = Bukkit.getScoreboardManager().getNewScoreboard();
                boards.put(p.getUniqueId(), mine);
                p.setScoreboard(mine);
            } else if (p.getScoreboard() != mine) {
                boards.remove(p.getUniqueId());
                continue;
            }
            drawBoard(p, g, mine);
        }
    }

    private void drawBoard(Player viewer, Group g, org.bukkit.scoreboard.Scoreboard sb) {
        org.bukkit.scoreboard.Objective old = sb.getObjective("qparty");
        if (old != null) {
            old.unregister();
        }
        org.bukkit.scoreboard.Objective o = sb.registerNewObjective("qparty", org.bukkit.scoreboard.Criteria.DUMMY,
                pl.text((g.host != null ? "&c⚑ " : "&d⚔ ") + g.name));
        o.numberFormat(io.papermc.paper.scoreboard.numbers.NumberFormat.blank());
        o.setDisplaySlot(org.bukkit.scoreboard.DisplaySlot.SIDEBAR);
        int line = 15;
        for (UUID u : g.members) {
            if (line <= 1) {
                break;
            }
            Player m = Bukkit.getPlayer(u);
            String nm = m != null ? m.getName() : String.valueOf(Bukkit.getOfflinePlayer(u).getName());
            StringBuilder t = new StringBuilder();
            t.append(u.equals(g.leader) ? "&6★ " : "&7• ");
            if (m == null) {
                t.append("&8").append(nm).append(" &8(офлайн)");
            } else {
                double hp = m.getHealth();
                String hc = hp > 12 ? "&a" : hp > 6 ? "&e" : "&c";
                t.append(m.isDead() ? "&8" : "&f").append(nm).append(" ").append(hc).append("❤").append((int) Math.ceil(hp));
                if (!m.equals(viewer)) {
                    if (m.getWorld() == viewer.getWorld()) {
                        t.append(" &b").append(QuestNPC.arrowTo(viewer, m.getLocation())).append(Math.round(m.getLocation().distance(viewer.getLocation()))).append("м");
                    } else {
                        t.append(" &8(інший світ)");
                    }
                }
            }
            org.bukkit.scoreboard.Score sc = o.getScore("m" + line);
            sc.setScore(line);
            sc.customName(pl.text(t.toString()));
            line--;
        }
        if (g.host != null && line > 1) {
            Player h = Bukkit.getPlayer(g.host);
            org.bukkit.scoreboard.Score sc = o.getScore("host");
            sc.setScore(line);
            sc.customName(pl.text("&8Веде: &c" + (h == null ? "?" : h.getName())));
        }
    }

    // ------------------------------------------------------------------ 0.25: меню групи для гравця

    void openMenu(Player p) {
        Group g = of(p);
        List<io.papermc.paper.registry.data.dialog.ActionButton> b = new ArrayList<>();
        StringBuilder body = new StringBuilder();
        UUID inv = invites.get(p.getUniqueId());
        Long invAt = inviteAt.get(p.getUniqueId());
        if (inv != null && invAt != null && System.currentTimeMillis() - invAt <= INVITE_MS) {
            Player from = Bukkit.getPlayer(inv);
            Group ig = from == null ? null : of(from);
            if (ig != null) {
                body.append("&d").append(from.getName()).append(" &7кличе тебе до групи &f").append(ig.name).append("\n\n");
                b.add(pl.btn("&aПрийняти запрошення", v -> pl.sync(() -> {
                    command(p, new String[]{"accept"});
                    openMenu(p);
                })));
                b.add(pl.btn("&cВідхилити", v -> pl.sync(() -> {
                    command(p, new String[]{"deny"});
                    openMenu(p);
                })));
            }
        }
        if (g == null) {
            body.append("&7Ти не в групі. Запроси когось поруч - група створиться сама.");
        } else {
            body.append("&f").append(g.name).append(g.host != null ? " &c(адмін-група)" : "").append("\n");
            for (UUID u : g.members) {
                Player m = Bukkit.getPlayer(u);
                String nm = m != null ? m.getName() : String.valueOf(Bukkit.getOfflinePlayer(u).getName());
                body.append("\n").append(u.equals(g.leader) ? "&6★ " : "&7• ").append(m == null ? "&8" : "&f").append(nm);
                if (m != null) {
                    body.append(" &c❤").append((int) Math.ceil(m.getHealth()));
                    if (!m.equals(p) && m.getWorld() == p.getWorld()) {
                        body.append(" &7").append(Math.round(m.getLocation().distance(p.getLocation()))).append(" м");
                    }
                }
            }
        }
        boolean lead = g == null || g.leader.equals(p.getUniqueId());
        if (lead) {
            b.add(pl.btn("&a+ Запросити гравця поруч", v -> pl.sync(() -> openInvite(p))));
        }
        if (g != null && g.leader.equals(p.getUniqueId())) {
            for (UUID u : g.members) {
                if (u.equals(p.getUniqueId())) {
                    continue;
                }
                String nm = String.valueOf(Bukkit.getOfflinePlayer(u).getName());
                b.add(pl.btn("&f" + nm + " &8- керувати", v -> pl.sync(() -> openMember(p, u))));
            }
            b.add(pl.btn("&eПерейменувати групу", v -> pl.sync(() -> pl.showMenu(p, "&dНазва групи", "", List.of(pl.line("name", "Нова назва", g.name, 32)),
                    List.of(pl.btn("&aЗберегти", v2 -> pl.sync(() -> {
                        String n = QuestNPC.clean(v2.apply("name"), "");
                        if (!n.isBlank()) {
                            command(p, ("name " + n).split(" "));
                        }
                        openMenu(p);
                    }))), () -> openMenu(p)))));
            b.add(pl.btn("&cРозпустити групу", v -> pl.sync(() -> {
                disband(g);
                openMenu(p);
            })));
        }
        if (g != null) {
            b.add(pl.btn("Борд групи на екрані: " + (boardOff.contains(p.getUniqueId()) ? "&cсховано" : "&aпоказано"), v -> pl.sync(() -> {
                if (!boardOff.remove(p.getUniqueId())) {
                    boardOff.add(p.getUniqueId());
                }
                openMenu(p);
            })));
            b.add(pl.btn("&cВийти з групи", v -> pl.sync(() -> {
                command(p, new String[]{"leave"});
                openMenu(p);
            })));
        }
        pl.showMenu(p, "&dГрупа", body.toString(), List.of(), b, null);
    }

    private void openInvite(Player p) {
        List<io.papermc.paper.registry.data.dialog.ActionButton> b = new ArrayList<>();
        Group g = of(p);
        List<Player> near = new ArrayList<>();
        for (Player o : p.getWorld().getPlayers()) {
            if (!o.equals(p) && o.getLocation().distanceSquared(p.getLocation()) <= 48 * 48 && (g == null || !g.members.contains(o.getUniqueId()))) {
                near.add(o);
            }
        }
        near.sort((x, y) -> Double.compare(x.getLocation().distanceSquared(p.getLocation()), y.getLocation().distanceSquared(p.getLocation())));
        for (Player o : near) {
            b.add(pl.btn("&f" + o.getName() + " &8(" + Math.round(o.getLocation().distance(p.getLocation())) + " м)" + (of(o) != null ? " &7в іншій групі" : ""),
                    v -> pl.sync(() -> {
                        command(p, new String[]{"invite", o.getName()});
                        openMenu(p);
                    })));
        }
        b.add(pl.btn("&7Запросити за ніком...", v -> pl.sync(() -> pl.showMenu(p, "&dЗапросити", "", List.of(pl.line("nick", "Нік гравця", "", 16)),
                List.of(pl.btn("&aЗапросити", v2 -> pl.sync(() -> {
                    command(p, new String[]{"invite", QuestNPC.clean(v2.apply("nick"), "")});
                    openMenu(p);
                }))), () -> openInvite(p)))));
        pl.showMenu(p, "&dЗапросити до групи", near.isEmpty() ? "Поруч (48 блоків) нікого немає." : "Гравці поруч:", List.of(), b, () -> openMenu(p));
    }

    private void openMember(Player p, UUID u) {
        String nm = String.valueOf(Bukkit.getOfflinePlayer(u).getName());
        List<io.papermc.paper.registry.data.dialog.ActionButton> b = new ArrayList<>();
        b.add(pl.btn("&6Зробити лідером", v -> pl.sync(() -> {
            Group g = of(p);
            if (g != null && g.leader.equals(p.getUniqueId()) && g.members.contains(u)) {
                g.leader = u;
                tell(g, "&6Новий лідер групи: &f" + nm);
            }
            openMenu(p);
        })));
        b.add(pl.btn("&cВигнати з групи", v -> pl.sync(() -> {
            Group g = of(p);
            if (g != null && g.leader.equals(p.getUniqueId()) && g.members.contains(u)) {
                Player t = Bukkit.getPlayer(u);
                if (t != null) {
                    leave(t, true);
                    t.sendMessage(pl.text("&cТебе виключили з групи."));
                } else {
                    g.members.remove(u);
                    byMember.remove(u);
                }
                tell(g, "&e" + nm + " виключено з групи.");
            }
            openMenu(p);
        })));
        pl.showMenu(p, "&d" + nm, "Що зробити з цим учасником?", List.of(), b, () -> openMenu(p));
    }

    // ------------------------------------------------------------------ 0.25: адмін-меню груп

    void openAdmin(Player p) {
        List<io.papermc.paper.registry.data.dialog.ActionButton> b = new ArrayList<>();
        Group mine = hosted(p);
        StringBuilder body = new StringBuilder("&7Адмін-група: ти ведеш її (бачиш борд, керуєш), але сам не отримуєш квестів і не рахуєшся учасником.");
        if (mine != null) {
            body.append("\n\n&fТвоя група: ").append(describe(mine));
            b.add(pl.btn("&c⚑ Керувати своєю адмін-групою", v -> pl.sync(() -> openGroupAdmin(p, mine))));
        }
        for (int r : new int[]{20, 50, 100}) {
            b.add(pl.btn("&a+ Адмін-група з усіх у радіусі " + r, v -> pl.sync(() -> {
                Group old = hosted(p);
                if (old != null) {
                    old.host = null;
                }
                Group g = gather(p.getLocation(), r, "Загін " + p.getName(), p);
                if (g == null) {
                    p.sendMessage(pl.text("&7У радіусі " + r + " нікого немає."));
                    openAdmin(p);
                    return;
                }
                g.host = p.getUniqueId();
                tell(g, "&cЗагін веде &f" + p.getName() + "&c.");
                openGroupAdmin(p, g);
            })));
        }
        b.add(pl.btn("&6Видати квест УСІМ онлайн-гравцям", v -> pl.sync(() -> pickQuest(p, "Видати всім онлайн", qid -> {
            int ok = 0;
            for (Player m : Bukkit.getOnlinePlayers()) {
                if (!m.equals(p) && pl.partyStart(m, qid)) {
                    ok++;
                }
            }
            p.sendMessage(pl.text("&aКвест &f" + qid + "&a видано гравцям: &f" + ok));
        }, () -> openAdmin(p)))));
        for (Group g : all()) {
            b.add(pl.btn((g.host != null ? "&c⚑ " : "&d") + "#" + g.id + " " + g.name + " &8(" + g.members.size() + ")", v -> pl.sync(() -> openGroupAdmin(p, g))));
        }
        pl.showMenu(p, "&cГрупи гравців (адмін)", body.toString(), List.of(), b, null);
    }

    private void openGroupAdmin(Player p, Group g) {
        if (g.members.isEmpty()) {
            openAdmin(p);
            return;
        }
        List<io.papermc.paper.registry.data.dialog.ActionButton> b = new ArrayList<>();
        b.add(pl.btn("&6Видати квест групі", v -> pl.sync(() -> pickQuest(p, "Видати групі", qid -> giveQuest(p, g, qid), () -> openGroupAdmin(p, g)))));
        b.add(pl.btn("&6Зарахувати етап квесту групі", v -> pl.sync(() -> pickQuest(p, "Зарахувати етап", qid -> {
            int n = 0;
            for (Player m : online(g)) {
                if (pl.adminAdvance(m, qid)) {
                    n++;
                }
            }
            p.sendMessage(pl.text("&aЕтап зараховано гравцям: &f" + n));
        }, () -> openGroupAdmin(p, g)))));
        b.add(pl.btn("&bЗібрати всіх до себе (телепорт)", v -> pl.sync(() -> {
            for (Player m : online(g)) {
                if (!m.equals(p)) {
                    m.teleport(p.getLocation());
                }
            }
            tell(g, "&bВедучий зібрав загін.");
            openGroupAdmin(p, g);
        })));
        b.add(pl.btn("&bТелепорт до лідера", v -> pl.sync(() -> {
            Player l = Bukkit.getPlayer(g.leader);
            if (l != null) {
                p.teleport(l.getLocation());
            }
            openGroupAdmin(p, g);
        })));
        b.add(pl.btn("&aЗцілити й нагодувати всіх", v -> pl.sync(() -> {
            for (Player m : online(g)) {
                org.bukkit.attribute.AttributeInstance mh = m.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH);
                m.setHealth(mh == null ? 20.0 : mh.getValue());
                m.setFoodLevel(20);
                m.setSaturation(10f);
                m.setFireTicks(0);
            }
            tell(g, "&aВедучий зцілив загін.");
            openGroupAdmin(p, g);
        })));
        b.add(pl.btn("&eПідсвітити учасників (30 с)", v -> pl.sync(() -> {
            for (Player m : online(g)) {
                m.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.GLOWING, 600, 0, false, false));
            }
            openGroupAdmin(p, g);
        })));
        b.add(pl.btn("&dНапис на екрані всім...", v -> pl.sync(() -> pl.showMenu(p, "&dНапис загону", "Великий і малий напис на екрані кожного учасника.",
                List.of(pl.line("t", "Великий напис", "", 60), pl.line("s", "Малий напис", "", 80)),
                List.of(pl.btn("&aПоказати", v2 -> pl.sync(() -> {
                    String t = QuestNPC.clean(v2.apply("t"), "");
                    String sub = QuestNPC.clean(v2.apply("s"), "");
                    for (Player m : online(g)) {
                        m.showTitle(net.kyori.adventure.title.Title.title(pl.text(t), pl.text(sub)));
                        m.playSound(m.getLocation(), Sound.BLOCK_BELL_USE, 0.8f, 1f);
                    }
                    openGroupAdmin(p, g);
                }))), () -> openGroupAdmin(p, g)))));
        b.add(pl.btn("&a+ Додати гравців у радіусі 20", v -> pl.sync(() -> {
            for (Player o : p.getWorld().getPlayers()) {
                if (!o.equals(p) && !g.members.contains(o.getUniqueId()) && o.getLocation().distanceSquared(p.getLocation()) <= 400) {
                    join(g, o);
                    o.sendMessage(pl.text("&aТебе додано до загону &f" + g.name));
                }
            }
            openGroupAdmin(p, g);
        })));
        for (UUID u : new ArrayList<>(g.members)) {
            String nm = String.valueOf(Bukkit.getOfflinePlayer(u).getName());
            b.add(pl.btn((u.equals(g.leader) ? "&6★ " : "&7") + nm + " &8- вивести з групи", v -> pl.sync(() -> {
                Player t = Bukkit.getPlayer(u);
                if (t != null) {
                    leave(t, true);
                    t.sendMessage(pl.text("&eТебе виведено з групи."));
                } else {
                    g.members.remove(u);
                    byMember.remove(u);
                }
                openGroupAdmin(p, g);
            })));
        }
        if (g.host == null) {
            b.add(pl.btn("&c⚑ Стати ведучим цієї групи", v -> pl.sync(() -> {
                Group old = hosted(p);
                if (old != null) {
                    old.host = null;
                }
                g.host = p.getUniqueId();
                openGroupAdmin(p, g);
            })));
        } else if (g.host.equals(p.getUniqueId())) {
            b.add(pl.btn("&7Перестати вести групу", v -> pl.sync(() -> {
                g.host = null;
                openAdmin(p);
            })));
        }
        b.add(pl.btn("&cРозпустити групу", v -> pl.sync(() -> {
            disband(g);
            openAdmin(p);
        })));
        pl.showMenu(p, "&c#" + g.id + " " + g.name, describe(g), List.of(), b, () -> openAdmin(p));
    }

    private void pickQuest(Player p, String title, java.util.function.Consumer<String> act, Runnable back) {
        List<io.papermc.paper.registry.data.dialog.ActionButton> b = new ArrayList<>();
        b.add(pl.btn("&aЗа id з поля вище", v -> pl.sync(() -> {
            String id = QuestNPC.clean(v.apply("qid"), "");
            if (!pl.quests.containsKey(id)) {
                p.sendMessage(pl.text("&cКвест не знайдено: " + id));
                pickQuest(p, title, act, back);
                return;
            }
            act.accept(id);
            back.run();
        })));
        int n = 0;
        for (QuestNPC.Quest q : pl.quests.values()) {
            if (n++ >= 60) {
                break;
            }
            b.add(pl.btn("&f" + q.name + " &8" + q.id, v -> pl.sync(() -> {
                act.accept(q.id);
                back.run();
            })));
        }
        pl.showMenu(p, "&6" + title, "Натисни квест або впиши id." + (pl.quests.size() > 60 ? " Показано перші 60." : ""),
                List.of(pl.line("qid", "id квесту", "", 40)), b, back);
    }

    // ------------------------------------------------------------------ /party (гравці)

    boolean command(CommandSender s, String[] a) {
        if (!(s instanceof Player p)) {
            s.sendMessage("Тільки для гравців. Адміну: /mizkoprav party ...");
            return true;
        }
        String sub = a.length == 0 ? "menu" : a[0].toLowerCase(Locale.ROOT);
        Group g = of(p);
        switch (sub) {
            case "invite", "inv" -> {
                if (a.length < 2) {
                    p.sendMessage(pl.text("&c/party invite <нік>"));
                    return true;
                }
                Player t = Bukkit.getPlayerExact(a[1]);
                if (t == null || t.equals(p)) {
                    p.sendMessage(pl.text("&cГравця не знайдено."));
                    return true;
                }
                if (g != null && !g.leader.equals(p.getUniqueId())) {
                    p.sendMessage(pl.text("&cЗапрошувати може лише лідер партії."));
                    return true;
                }
                if (g == null) {
                    g = create(p, null);
                }
                if (g.members.contains(t.getUniqueId())) {
                    p.sendMessage(pl.text("&7" + t.getName() + " уже в партії."));
                    return true;
                }
                invites.put(t.getUniqueId(), p.getUniqueId());
                inviteAt.put(t.getUniqueId(), System.currentTimeMillis());
                p.sendMessage(pl.text("&aЗапрошення надіслано: &f" + t.getName()));
                t.sendMessage(pl.text("&d" + p.getName() + " &7кличе тебе до партії &f" + g.name + "&7. &a/party accept &7або &c/party deny &7(2 хв)."));
                t.playSound(t.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, 1.4f);
            }
            case "accept", "join" -> {
                UUID from = invites.remove(p.getUniqueId());
                Long at = inviteAt.remove(p.getUniqueId());
                if (from == null || at == null || System.currentTimeMillis() - at > INVITE_MS) {
                    p.sendMessage(pl.text("&7Немає активних запрошень."));
                    return true;
                }
                Player lp = Bukkit.getPlayer(from);
                Group tg = lp == null ? null : of(lp);
                if (tg == null) {
                    p.sendMessage(pl.text("&7Ця партія вже розпалась."));
                    return true;
                }
                join(tg, p);
                tell(tg, "&a" + p.getName() + " приєднався до партії.");
            }
            case "deny" -> {
                invites.remove(p.getUniqueId());
                inviteAt.remove(p.getUniqueId());
                p.sendMessage(pl.text("&7Запрошення відхилено."));
            }
            case "leave" -> {
                if (g == null) {
                    p.sendMessage(pl.text("&7Ти не в партії."));
                    return true;
                }
                leave(p, false);
                p.sendMessage(pl.text("&eТи вийшов з партії."));
            }
            case "kick" -> {
                if (g == null || !g.leader.equals(p.getUniqueId())) {
                    p.sendMessage(pl.text("&cВиключати може лише лідер партії."));
                    return true;
                }
                if (a.length < 2) {
                    p.sendMessage(pl.text("&c/party kick <нік>"));
                    return true;
                }
                Player t = Bukkit.getPlayerExact(a[1]);
                if (t == null || !g.members.contains(t.getUniqueId()) || t.equals(p)) {
                    p.sendMessage(pl.text("&cТакого гравця в партії немає."));
                    return true;
                }
                leave(t, true);
                t.sendMessage(pl.text("&cТебе виключили з партії."));
                tell(g, "&e" + t.getName() + " виключено з партії.");
            }
            case "leader" -> {
                if (g == null || !g.leader.equals(p.getUniqueId()) || a.length < 2) {
                    p.sendMessage(pl.text("&c/party leader <нік> (лише лідер)"));
                    return true;
                }
                Player t = Bukkit.getPlayerExact(a[1]);
                if (t == null || !g.members.contains(t.getUniqueId())) {
                    p.sendMessage(pl.text("&cТакого гравця в партії немає."));
                    return true;
                }
                g.leader = t.getUniqueId();
                tell(g, "&6Новий лідер партії: &f" + t.getName());
            }
            case "name" -> {
                if (g == null || !g.leader.equals(p.getUniqueId()) || a.length < 2) {
                    p.sendMessage(pl.text("&c/party name <назва> (лише лідер)"));
                    return true;
                }
                g.name = String.join(" ", java.util.Arrays.copyOfRange(a, 1, a.length));
                tell(g, "&aПартія тепер зветься &f" + g.name);
            }
            case "chat", "c" -> {
                if (g == null || a.length < 2) {
                    p.sendMessage(pl.text("&c/party chat <текст> (треба бути в партії)"));
                    return true;
                }
                String msg = String.join(" ", java.util.Arrays.copyOfRange(a, 1, a.length));
                List<Player> to = online(g);
                Player host = g.host == null ? null : Bukkit.getPlayer(g.host);
                if (host != null && !to.contains(host)) {
                    to.add(host);
                }
                for (Player m : to) {
                    m.sendMessage(pl.text("&d[" + g.name + "] &f" + p.getName() + "&7: ").append(net.kyori.adventure.text.Component.text(msg)));
                }
            }
            case "menu" -> openMenu(p);
            case "board" -> {
                if (!boardOff.remove(p.getUniqueId())) {
                    boardOff.add(p.getUniqueId());
                    p.sendMessage(pl.text("&7Борд групи сховано. &f/party board &7- показати."));
                } else {
                    p.sendMessage(pl.text("&aБорд групи показано."));
                }
            }
            case "list", "info" -> {
                if (g == null) {
                    p.sendMessage(pl.text("&7Ти не в партії. &f/party invite <нік> &7створює партію й кличе гравця."));
                } else {
                    p.sendMessage(pl.text(describe(g)));
                }
            }
            default -> p.sendMessage(pl.text("&d/party &7(меню) | invite <нік> | accept | deny | leave | kick <нік> | leader <нік> | name <назва> | chat <текст> | board | list"));
        }
        return true;
    }

    List<String> tab(String[] a) {
        if (a.length == 1) {
            return List.of("menu", "invite", "accept", "deny", "leave", "kick", "leader", "name", "chat", "board", "list").stream()
                    .filter(x -> x.startsWith(a[0].toLowerCase(Locale.ROOT))).toList();
        }
        if (a.length == 2 && List.of("invite", "kick", "leader").contains(a[0].toLowerCase(Locale.ROOT))) {
            return Bukkit.getOnlinePlayers().stream().map(Player::getName)
                    .filter(x -> x.toLowerCase(Locale.ROOT).startsWith(a[1].toLowerCase(Locale.ROOT))).toList();
        }
        return List.of();
    }

    // ------------------------------------------------------------------ /mizkoprav party (адмін, івент-мейкер)

    boolean admin(CommandSender s, String[] a) {
        String sub = a.length < 2 ? "help" : a[1].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "menu" -> {
                if (s instanceof Player p) {
                    openAdmin(p);
                }
            }
            case "gather" -> {
                if (!(s instanceof Player p)) {
                    s.sendMessage("Лише з гри: збирає гравців навколо тебе.");
                    return true;
                }
                if (a.length < 3) {
                    s.sendMessage(pl.text("&c/mizkoprav party gather <радіус> [id_квесту] [назва партії...]"));
                    return true;
                }
                double r;
                try {
                    r = Math.max(1, Math.min(500, Double.parseDouble(a[2])));
                } catch (NumberFormatException ex) {
                    s.sendMessage(pl.text("&cРадіус має бути числом."));
                    return true;
                }
                String qid = a.length > 3 && pl.quests.containsKey(a[3]) ? a[3] : null;
                int nameFrom = qid == null ? 3 : 4;
                String name = a.length > nameFrom ? String.join(" ", java.util.Arrays.copyOfRange(a, nameFrom, a.length)) : null;
                Group g = gather(p.getLocation(), r, name, p);
                if (g == null) {
                    s.sendMessage(pl.text("&7У радіусі " + (int) r + " бл. немає гравців (тебе не враховано)."));
                    return true;
                }
                s.sendMessage(pl.text("&aСтворено партію: " + describe(g)));
                if (qid != null) {
                    giveQuest(s, g, qid);
                }
            }
            case "give", "quest" -> {
                if (a.length < 4) {
                    s.sendMessage(pl.text("&c/mizkoprav party give <№ партії | нік учасника> <id_квесту>"));
                    return true;
                }
                Group g = find(a[2]);
                if (g == null) {
                    s.sendMessage(pl.text("&cПартію не знайдено. /mizkoprav party list"));
                    return true;
                }
                if (!pl.quests.containsKey(a[3])) {
                    s.sendMessage(pl.text("&cКвест не знайдено: " + a[3]));
                    return true;
                }
                giveQuest(s, g, a[3]);
            }
            case "stage", "advance" -> {
                if (a.length < 4) {
                    s.sendMessage(pl.text("&c/mizkoprav party stage <№ партії | нік> <id_квесту> - зарахувати поточний етап"));
                    return true;
                }
                Group g = find(a[2]);
                if (g == null) {
                    s.sendMessage(pl.text("&cПартію не знайдено."));
                    return true;
                }
                int n = 0;
                for (Player m : online(g)) {
                    if (pl.adminAdvance(m, a[3])) {
                        n++;
                    }
                }
                s.sendMessage(pl.text("&aЕтап зараховано гравцям: &f" + n));
            }
            case "add" -> {
                if (a.length < 4) {
                    s.sendMessage(pl.text("&c/mizkoprav party add <№ партії | нік учасника> <нік>"));
                    return true;
                }
                Group g = find(a[2]);
                Player t = Bukkit.getPlayerExact(a[3]);
                if (g == null || t == null) {
                    s.sendMessage(pl.text("&cПартію або гравця не знайдено."));
                    return true;
                }
                join(g, t);
                tell(g, "&a" + t.getName() + " доданий до партії.");
            }
            case "remove" -> {
                Player t = a.length > 2 ? Bukkit.getPlayerExact(a[2]) : null;
                if (t == null || !inParty(t)) {
                    s.sendMessage(pl.text("&c/mizkoprav party remove <нік> (гравець має бути в партії)"));
                    return true;
                }
                Group g = of(t);
                leave(t, true);
                t.sendMessage(pl.text("&eТебе виведено з партії."));
                tell(g, "&e" + t.getName() + " виведений з партії.");
            }
            case "disband" -> {
                Group g = a.length > 2 ? find(a[2]) : null;
                if (g == null) {
                    s.sendMessage(pl.text("&c/mizkoprav party disband <№ партії | нік учасника>"));
                    return true;
                }
                disband(g);
                s.sendMessage(pl.text("&aРозпущено."));
            }
            case "say", "msg" -> {
                if (a.length < 4) {
                    s.sendMessage(pl.text("&c/mizkoprav party say <№ партії | нік> <текст> - повідомлення всій партії"));
                    return true;
                }
                Group g = find(a[2]);
                if (g == null) {
                    s.sendMessage(pl.text("&cПартію не знайдено."));
                    return true;
                }
                tell(g, String.join(" ", java.util.Arrays.copyOfRange(a, 3, a.length)));
            }
            case "list" -> {
                List<Group> gs = all();
                if (gs.isEmpty()) {
                    s.sendMessage(pl.text("&7Партій немає."));
                }
                for (Group g : gs) {
                    s.sendMessage(pl.text(describe(g)));
                }
            }
            default -> {
                s.sendMessage(pl.text("&d/mizkoprav party menu &7- меню груп і адмін-група"));
                s.sendMessage(pl.text("&d/mizkoprav party gather <радіус> [квест] [назва] &7- усі в радіусі стають партією (і беруть квест)"));
                s.sendMessage(pl.text("&d/mizkoprav party give <№|нік> <квест> &7- видати квест усій партії"));
                s.sendMessage(pl.text("&d/mizkoprav party stage <№|нік> <квест> &7- зарахувати поточний етап усій партії"));
                s.sendMessage(pl.text("&d/mizkoprav party say <№|нік> <текст> &7- повідомлення партії"));
                s.sendMessage(pl.text("&d/mizkoprav party add|remove|disband|list"));
            }
        }
        return true;
    }

    List<String> adminTab(String[] a) {
        if (a.length == 2) {
            return List.of("menu", "gather", "give", "stage", "say", "add", "remove", "disband", "list").stream()
                    .filter(x -> x.startsWith(a[1].toLowerCase(Locale.ROOT))).toList();
        }
        String sub = a[1].toLowerCase(Locale.ROOT);
        if (a.length == 3 && List.of("give", "stage", "say", "add", "remove", "disband").contains(sub)) {
            List<String> out = new ArrayList<>();
            for (Group g : all()) {
                out.add(String.valueOf(g.id));
            }
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (sub.equals("remove") ? inParty(p) : true) {
                    out.add(p.getName());
                }
            }
            return out.stream().filter(x -> x.toLowerCase(Locale.ROOT).startsWith(a[2].toLowerCase(Locale.ROOT))).toList();
        }
        if ((a.length == 4 && (sub.equals("give") || sub.equals("stage"))) || (a.length == 4 && sub.equals("gather"))) {
            return pl.quests.keySet().stream().filter(x -> x.startsWith(a[3].toLowerCase(Locale.ROOT))).toList();
        }
        if (a.length == 4 && sub.equals("add")) {
            return Bukkit.getOnlinePlayers().stream().map(Player::getName)
                    .filter(x -> x.toLowerCase(Locale.ROOT).startsWith(a[3].toLowerCase(Locale.ROOT))).toList();
        }
        return List.of();
    }

    private void giveQuest(CommandSender s, Group g, String qid) {
        int ok = 0;
        List<String> failed = new ArrayList<>();
        for (Player m : online(g)) {
            if (pl.partyStart(m, qid)) {
                ok++;
            } else {
                failed.add(m.getName());
            }
        }
        s.sendMessage(pl.text("&aКвест &f" + qid + " &aвидано: &f" + ok + (failed.isEmpty() ? "" : " &7(не вдалося: " + String.join(", ", failed) + ")")));
    }
}
