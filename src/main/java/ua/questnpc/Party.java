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

    Party(QuestNPC pl) {
        this.pl = pl;
        Bukkit.getPluginManager().registerEvents(this, pl);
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
    }

    // ------------------------------------------------------------------ /party (гравці)

    boolean command(CommandSender s, String[] a) {
        if (!(s instanceof Player p)) {
            s.sendMessage("Тільки для гравців. Адміну: /mizkoprav party ...");
            return true;
        }
        String sub = a.length == 0 ? "list" : a[0].toLowerCase(Locale.ROOT);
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
                for (Player m : online(g)) {
                    m.sendMessage(pl.text("&d[" + g.name + "] &f" + p.getName() + "&7: ").append(net.kyori.adventure.text.Component.text(msg)));
                }
            }
            case "list", "info" -> {
                if (g == null) {
                    p.sendMessage(pl.text("&7Ти не в партії. &f/party invite <нік> &7створює партію й кличе гравця."));
                } else {
                    p.sendMessage(pl.text(describe(g)));
                }
            }
            default -> p.sendMessage(pl.text("&d/party &7invite <нік> | accept | deny | leave | kick <нік> | leader <нік> | name <назва> | chat <текст> | list"));
        }
        return true;
    }

    List<String> tab(String[] a) {
        if (a.length == 1) {
            return List.of("invite", "accept", "deny", "leave", "kick", "leader", "name", "chat", "list").stream()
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
            return List.of("gather", "give", "stage", "say", "add", "remove", "disband", "list").stream()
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
