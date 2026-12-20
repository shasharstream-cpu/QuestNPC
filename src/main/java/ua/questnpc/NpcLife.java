package ua.questnpc;

import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;

/**
 * v0.17.0 «Живі NPC»: погляд на гравця, помахи «роботи», привітання, маршрут з точок, розклад доби, переляк.
 * Налаштування кожного NPC лежать в npclife.yml і не чіпають решту даних NPC.
 */
final class NpcLife implements org.bukkit.event.Listener {
    static final class Cfg {
        boolean lookAt;
        double lookRange = 6.0;
        String workItem = "";
        int workEvery = 3;
        boolean greet;
        boolean react;
        List<String> route = new ArrayList<>();
        int routeWait = 3;
        double routeSpeed = 0.1;
        String routeMode = "loop";
        boolean pauseNear = true;
        List<String> schedule = new ArrayList<>();

        boolean any() {
            return lookAt || greet || react || !workItem.isBlank() || !route.isEmpty() || !schedule.isEmpty();
        }
    }

    private record Sched(int minute, String pose, Location loc) {
    }

    private static final class Rt {
        int mode;          // 0 - стоїть, 1 - маршрут, 2 - іде до місця з розкладу
        Location dest;
        int idx;
        int dir = 1;
        boolean done;
        long waitUntil;
        long nextSwing;
        long lastGreet;
        boolean scared;
        boolean moved;
        boolean looking;
        float baseYaw;
        Sched sched;
        final Set<UUID> near = new HashSet<>();
    }

    private static final Set<String> POSES = Set.of("stand", "sit", "lie", "sneak", "route");

    private final QuestNPC pl;
    private final File file;
    private final Map<Integer, Cfg> cfg = new HashMap<>();
    private final Map<Integer, Rt> rts = new HashMap<>();
    private int ticks;

    NpcLife(QuestNPC plugin) {
        this.pl = plugin;
        this.file = new File(plugin.getDataFolder(), "npclife.yml");
    }

    void start() {
        load();
        Bukkit.getPluginManager().registerEvents(this, pl);
        Bukkit.getScheduler().runTaskTimer(pl, this::tick, 40L, 2L);
        Bukkit.getScheduler().runTaskTimer(pl, this::drawRoutes, 40L, 10L);
    }

    void stop() {
        save();
    }

    void forget(int id) {
        cfg.remove(id);
        rts.remove(id);
        save();
    }

    // ------------------------------------------------------------ файл

    private void load() {
        cfg.clear();
        if (!file.exists()) {
            return;
        }
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection root = y.getConfigurationSection("npcs");
        if (root == null) {
            return;
        }
        for (String k : root.getKeys(false)) {
            ConfigurationSection s = root.getConfigurationSection(k);
            if (s == null) {
                continue;
            }
            try {
                Cfg c = new Cfg();
                c.lookAt = s.getBoolean("look-at");
                c.lookRange = s.getDouble("look-range", 6.0);
                c.workItem = s.getString("work-item", "");
                c.workEvery = s.getInt("work-every", 3);
                c.greet = s.getBoolean("greet");
                c.react = s.getBoolean("react");
                c.route = new ArrayList<>(s.getStringList("route"));
                c.routeWait = s.getInt("route-wait", 3);
                c.routeSpeed = s.getDouble("route-speed", 0.1);
                c.routeMode = s.getString("route-mode", "loop");
                c.pauseNear = s.getBoolean("pause-near", true);
                c.schedule = new ArrayList<>(s.getStringList("schedule"));
                cfg.put(Integer.parseInt(k), c);
            } catch (NumberFormatException ignored) {
            }
        }
    }

    void save() {
        YamlConfiguration y = new YamlConfiguration();
        for (Map.Entry<Integer, Cfg> e : cfg.entrySet()) {
            Cfg c = e.getValue();
            if (!c.any() && c.workItem.isBlank()) {
                continue;
            }
            String b = "npcs." + e.getKey() + ".";
            y.set(b + "look-at", c.lookAt);
            y.set(b + "look-range", c.lookRange);
            y.set(b + "work-item", c.workItem);
            y.set(b + "work-every", c.workEvery);
            y.set(b + "greet", c.greet);
            y.set(b + "react", c.react);
            y.set(b + "route", c.route);
            y.set(b + "route-wait", c.routeWait);
            y.set(b + "route-speed", c.routeSpeed);
            y.set(b + "route-mode", c.routeMode);
            y.set(b + "pause-near", c.pauseNear);
            y.set(b + "schedule", c.schedule);
        }
        try {
            y.save(file);
        } catch (IOException ex) {
            pl.getLogger().severe("Не вдалося зберегти npclife.yml: " + ex.getMessage());
        }
    }

    // ------------------------------------------------------------ допоміжне

    private static Location point(World w, String s) {
        String[] p = s.trim().split("[,; ]+");
        if (p.length != 3) {
            return null;
        }
        try {
            return new Location(w, Double.parseDouble(p[0]), Double.parseDouble(p[1]), Double.parseDouble(p[2]));
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static String ptText(String line) {
        int i = line.indexOf('|');
        return i < 0 ? line : line.substring(0, i);
    }

    /** Пауза в конкретній точці: «x,y,z|секунди»; інакше загальна. */
    private static int ptWait(String line, int def) {
        int i = line.indexOf('|');
        if (i < 0) {
            return def;
        }
        try {
            return Math.max(0, Math.min(600, Integer.parseInt(line.substring(i + 1).trim())));
        } catch (NumberFormatException ex) {
            return def;
        }
    }

    private static String fmt(Location l) {
        return String.format(Locale.ROOT, "%.1f,%.1f,%.1f", l.getX(), l.getY(), l.getZ());
    }

    private static double horiz(Location a, Location b) {
        double dx = a.getX() - b.getX();
        double dz = a.getZ() - b.getZ();
        return Math.sqrt(dx * dx + dz * dz);
    }

    /** Рядок розкладу «ГГ:ХХ|поза|x,y,z»; null, якщо формат хибний. */
    private static Sched parseSched(World w, String line) {
        String[] p = line.split("\\|");
        if (p.length < 2) {
            return null;
        }
        String[] hm = p[0].trim().split(":");
        if (hm.length != 2) {
            return null;
        }
        int minute;
        try {
            int h = Integer.parseInt(hm[0].trim());
            int m = Integer.parseInt(hm[1].trim());
            if (h < 0 || h > 23 || m < 0 || m > 59) {
                return null;
            }
            minute = h * 60 + m;
        } catch (NumberFormatException ex) {
            return null;
        }
        String pose = p[1].trim().toLowerCase(Locale.ROOT);
        if (!POSES.contains(pose)) {
            return null;
        }
        Location loc = null;
        if (p.length >= 3 && !p[2].isBlank()) {
            loc = point(w, p[2]);
            if (loc == null) {
                return null;
            }
        }
        return new Sched(minute, pose, loc);
    }

    /** Ігровий час у хвилинах доби: 0 = 00:00. У Minecraft tick 0 = 06:00. */
    private static int clockMinutes(World w) {
        double hours = (w.getTime() / 1000.0 + 6.0) % 24.0;
        return (int) (hours * 60.0);
    }

    private Sched active(Cfg c, World w) {
        int now = clockMinutes(w);
        Sched best = null;
        Sched last = null;
        for (String line : c.schedule) {
            Sched s = parseSched(w, line);
            if (s == null) {
                continue;
            }
            if (last == null || s.minute() > last.minute()) {
                last = s;
            }
            if (s.minute() <= now && (best == null || s.minute() > best.minute())) {
                best = s;
            }
        }
        return best != null ? best : last;
    }

    private Player nearestPlayer(Entity e, double range) {
        Player best = null;
        double bd = range * range;
        for (Player p : e.getWorld().getPlayers()) {
            if (p.getGameMode() == GameMode.SPECTATOR) {
                continue;
            }
            double d = p.getLocation().distanceSquared(e.getLocation());
            if (d <= bd) {
                bd = d;
                best = p;
            }
        }
        return best;
    }

    /** Поза, яку має мати NPC зараз (її використовує QuestNPC.maintainPoses). */
    String effectivePose(QuestNPC.Npc n) {
        Cfg c = cfg.get(n.id);
        Rt rt = rts.get(n.id);
        if (c == null || rt == null || !c.any()) {
            return n.pose;
        }
        if (rt.scared) {
            return "sneak";
        }
        if (rt.mode != 0) {
            return "stand";
        }
        if (rt.sched != null) {
            return rt.sched.pose().equals("route") ? "stand" : rt.sched.pose();
        }
        return n.pose;
    }

    // ------------------------------------------------------------ тік

    private void tick() {
        ticks++;
        boolean med = ticks % 2 == 0;
        boolean slow = ticks % 5 == 0;
        long now = System.currentTimeMillis();
        for (QuestNPC.Npc n : new ArrayList<>(pl.allNpcs())) {
            Cfg c = cfg.get(n.id);
            if (c == null || !c.any()) {
                continue;
            }
            Entity e = pl.npcEntity(n);
            if (e == null || !e.isValid()) {
                continue;
            }
            Rt rt = rts.computeIfAbsent(n.id, k -> new Rt());
            if (slow) {
                decide(n, c, e, rt);
                work(n, c, e, rt, now);
                greet(c, e, rt, now);
            }
            if (rt.mode != 0) {
                walk(n, c, e, rt, now);
            }
            if (med) {
                look(c, e, rt);
            }
        }
    }

    private void decide(QuestNPC.Npc n, Cfg c, Entity e, Rt rt) {
        World w = e.getWorld();
        int before = rt.mode;
        rt.sched = c.schedule.isEmpty() ? null : active(c, w);
        if (rt.sched == null) {
            rt.mode = c.route.isEmpty() ? 0 : 1;
        } else if (rt.sched.pose().equals("route")) {
            rt.mode = c.route.isEmpty() ? 0 : 1;
        } else if (rt.sched.loc() != null && horiz(e.getLocation(), rt.sched.loc()) > 1.5) {
            rt.mode = 2;
            rt.dest = rt.sched.loc();
        } else {
            rt.mode = 0;
        }
        if (!(e instanceof Mannequin) || (rt.mode == 1 && rt.done)) {
            rt.mode = 0;
        }
        if (before != 0 && rt.mode == 0 && rt.moved && e instanceof Mannequin mq) {
            pl.creatures.stopWalk(mq);
            rt.moved = false;
            n.loc = e.getLocation().clone();
            pl.markNpcsDirty();
        }
        boolean scared = false;
        if (c.react) {
            for (Entity x : e.getNearbyEntities(8.0, 4.0, 8.0)) {
                if (x instanceof Monster && !x.isInvisible() && !x.isInvulnerable()) {
                    scared = true;
                    break;
                }
            }
        }
        rt.scared = scared;
    }

    private void walk(QuestNPC.Npc n, Cfg c, Entity e, Rt rt, long now) {
        if (!(e instanceof Mannequin mq) || e.getVehicle() != null) {
            return;
        }
        if (rt.scared) {
            return;
        }
        Location cur = e.getLocation();
        Location dest;
        if (rt.mode == 2) {
            dest = rt.dest;
        } else {
            if (now < rt.waitUntil) {
                return;
            }
            if (rt.done) {
                return;
            }
            List<Location> pts = new ArrayList<>();
            for (String s : c.route) {
                Location l = point(e.getWorld(), ptText(s));
                if (l != null) {
                    pts.add(l);
                }
            }
            if (pts.isEmpty()) {
                return;
            }
            rt.idx = Math.max(0, Math.min(pts.size() - 1, rt.idx));
            dest = pts.get(rt.idx);
            if (horiz(cur, dest) < 1.2 && Math.abs(cur.getY() - dest.getY()) < 2.5) {
                int pause = ptWait(c.route.get(Math.min(rt.idx, c.route.size() - 1)), c.routeWait);
                rt.waitUntil = now + pause * 1000L;
                if (c.routeMode.equals("pingpong") && pts.size() > 1) {
                    int next = rt.idx + rt.dir;
                    if (next >= pts.size()) {
                        rt.dir = -1;
                        next = pts.size() - 2;
                    } else if (next < 0) {
                        rt.dir = 1;
                        next = 1;
                    }
                    rt.idx = next;
                } else if (c.routeMode.equals("once")) {
                    if (rt.idx + 1 >= pts.size()) {
                        rt.done = true;
                    } else {
                        rt.idx++;
                    }
                } else {
                    rt.idx = (rt.idx + 1) % pts.size();
                }
                pl.creatures.stopWalk(mq);
                return;
            }
        }
        if (dest == null || dest.getWorld() != e.getWorld()) {
            return;
        }
        if (c.pauseNear && nearestPlayer(e, 3.0) != null) {
            return;
        }
        pl.creatures.walk(mq, dest, c.routeSpeed);
        rt.moved = true;
        n.loc = e.getLocation().clone();
        pl.markNpcsDirty();
    }

    private void look(Cfg c, Entity e, Rt rt) {
        boolean moving = rt.mode != 0 && !(c.pauseNear && nearestPlayer(e, 3.0) != null);
        if (!c.lookAt || moving || rt.scared) {
            return;
        }
        Player p = nearestPlayer(e, Math.max(2.0, Math.min(20.0, c.lookRange)));
        if (p == null) {
            if (rt.looking) {
                rt.looking = false;
                e.setRotation(rt.baseYaw, 0f);
                if (e instanceof LivingEntity le) {
                    le.setBodyYaw(rt.baseYaw);
                }
            }
            return;
        }
        if (!rt.looking) {
            rt.looking = true;
            rt.baseYaw = e.getLocation().getYaw();
        }
        Location from = e instanceof LivingEntity le ? le.getEyeLocation() : e.getLocation();
        double dx = p.getEyeLocation().getX() - from.getX();
        double dy = p.getEyeLocation().getY() - from.getY();
        double dz = p.getEyeLocation().getZ() - from.getZ();
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
        e.setRotation(yaw, Math.max(-60f, Math.min(60f, pitch)));
        if (e instanceof LivingEntity le) {
            le.setBodyYaw(yaw);
        }
    }

    private void work(QuestNPC.Npc n, Cfg c, Entity e, Rt rt, long now) {
        if (c.workItem.isBlank() || !(e instanceof LivingEntity le)) {
            return;
        }
        Material m = Material.matchMaterial(c.workItem.trim());
        if (m == null || !m.isItem() || m.isAir()) {
            return;
        }
        EntityEquipment eq = le.getEquipment();
        if (eq != null && eq.getItemInMainHand().getType() != m) {
            eq.setItemInMainHand(new ItemStack(m));
        }
        if (c.workEvery > 0 && now >= rt.nextSwing && !rt.scared && !"lie".equals(effectivePose(n)) && rt.mode == 0) {
            le.swingMainHand();
            rt.nextSwing = now + c.workEvery * 1000L;
        }
    }

    private void greet(Cfg c, Entity e, Rt rt, long now) {
        if (!c.greet || !(e instanceof LivingEntity le)) {
            return;
        }
        Set<UUID> cur = new HashSet<>();
        for (Player p : e.getWorld().getPlayers()) {
            if (p.getGameMode() != GameMode.SPECTATOR && p.getLocation().distanceSquared(e.getLocation()) <= 16.0) {
                cur.add(p.getUniqueId());
            }
        }
        boolean fresh = false;
        for (UUID id : cur) {
            if (!rt.near.contains(id)) {
                fresh = true;
            }
        }
        rt.near.clear();
        rt.near.addAll(cur);
        if (fresh && now - rt.lastGreet > 10000L && !rt.scared) {
            rt.lastGreet = now;
            le.swingMainHand();
        }
    }

    // ------------------------------------------------------------ редактор

    private static final String HELP = "Погляд, помахи, привітання, маршрут і розклад. Працює для NPC-людей (без типу моба); "
        + "погляд і помахи - для будь-яких. Маршрут: точки по рядку x,y,z. Розклад: ГГ:ХХ|поза|x,y,z "
        + "(поза: stand, sit, lie, sneak або route = іти маршрутом; місце x,y,z необов'язкове: туди NPC піде, перш ніж прийняти позу). "
        + "Час - ігровий: 06:00 схід, 12:00 полудень, 18:00 захід, 00:00 північ.";

    void openMenu(Player p, QuestNPC.Npc n) {
        Cfg c = cfg.computeIfAbsent(n.id, k -> new Cfg());
        List<DialogInput> in = new ArrayList<>();
        in.add(pl.line("lrange", "Погляд: радіус, блоків", String.valueOf(c.lookRange), 5));
        in.add(pl.line("work", "Робота: предмет у руці (матеріал)", c.workItem, 40));
        in.add(pl.line("wevery", "Робота: помах кожні N с (0 = без помахів)", String.valueOf(c.workEvery), 4));
        in.add(pl.block("route", "Маршрут: точки x,y,z по рядку", String.join("\n", c.route), 600));
        in.add(pl.line("rwait", "Маршрут: пауза в точці, с", String.valueOf(c.routeWait), 4));
        in.add(pl.line("rspeed", "Маршрут: швидкість 0.03-0.3", String.valueOf(c.routeSpeed), 6));
        in.add(pl.block("sched", "Розклад: ГГ:ХХ|поза|x,y,z по рядку", String.join("\n", c.schedule), 800));
        List<ActionButton> b = new ArrayList<>();
        b.add(pl.btn("&aЗберегти", v -> pl.sync(() -> {
            if (apply(p, n, c, v)) {
                p.sendMessage(pl.text("&aЗбережено."));
            }
            openMenu(p, n);
        })));
        b.add(pl.btn("Дивитись на гравця: " + (c.lookAt ? "&aтак" : "&cні"), v -> pl.sync(() -> {
            apply(p, n, c, v);
            c.lookAt = !c.lookAt;
            save();
            openMenu(p, n);
        })));
        b.add(pl.btn("Вітати помахом: " + (c.greet ? "&aтак" : "&cні"), v -> pl.sync(() -> {
            apply(p, n, c, v);
            c.greet = !c.greet;
            save();
            openMenu(p, n);
        })));
        b.add(pl.btn("Присідати від ворогів поруч: " + (c.react ? "&aтак" : "&cні"), v -> pl.sync(() -> {
            apply(p, n, c, v);
            c.react = !c.react;
            save();
            openMenu(p, n);
        })));
        b.add(pl.btn("Режим маршруту: " + modeLabel(c.routeMode), v -> pl.sync(() -> {
            apply(p, n, c, v);
            c.routeMode = c.routeMode.equals("loop") ? "pingpong" : c.routeMode.equals("pingpong") ? "once" : "loop";
            routeChanged(n.id);
            openMenu(p, n);
        })));
        b.add(pl.btn("&6Взяти Дороговказ і обрати цього NPC", v -> pl.sync(() -> {
            apply(p, n, c, v);
            p.getInventory().addItem(makeStick()).values().forEach(r -> p.getWorld().dropItemNaturally(p.getLocation(), r));
            selected.put(p.getUniqueId(), n.id);
            p.sendMessage(pl.text("&6Дороговказ: &fПКМ по блоку додає точку, Shift+ПКМ по блоку прибирає найближчу, ЛКМ скасовує останню, Shift+ПКМ у повітря відкриває меню."));
        })));
        b.add(pl.btn("Зупинятись, коли гравець поруч: " + (c.pauseNear ? "&aтак" : "&cні"), v -> pl.sync(() -> {
            apply(p, n, c, v);
            c.pauseNear = !c.pauseNear;
            save();
            openMenu(p, n);
        })));
        b.add(pl.btn("&e+ Додати до маршруту точку, де я стою", v -> pl.sync(() -> {
            if (apply(p, n, c, v)) {
                c.route.add(fmt(p.getLocation()));
                save();
            }
            openMenu(p, n);
        })));
        b.add(pl.btn("&cОчистити маршрут", v -> pl.sync(() -> {
            apply(p, n, c, v);
            c.route.clear();
            save();
            openMenu(p, n);
        })));
        b.add(pl.btn("&dШаблон розкладу (дім = де я стою)", v -> pl.sync(() -> {
            apply(p, n, c, v);
            String home = fmt(p.getLocation());
            c.schedule = new ArrayList<>(List.of("07:00|route", "19:00|sit|" + home, "22:00|lie|" + home));
            save();
            p.sendMessage(pl.text("&aШаблон: вдень ходить маршрутом, ввечері іде сюди й сідає, вночі лягає."));
            openMenu(p, n);
        })));
        b.add(pl.btn("&cОчистити розклад", v -> pl.sync(() -> {
            apply(p, n, c, v);
            c.schedule.clear();
            save();
            openMenu(p, n);
        })));
        pl.showMenu(p, "&bЖиве NPC #" + n.id + ": " + n.name, HELP, in, b, () -> pl.openNpcSettings(p, n));
    }

    private static String modeLabel(String m) {
        return switch (m) {
            case "pingpong" -> "&eтуди-назад";
            case "once" -> "&eодин раз";
            default -> "&aпо колу";
        };
    }

    /** Після зміни маршруту NPC починає його з першої точки. */
    void routeChanged(int id) {
        Rt rt = rts.get(id);
        if (rt != null) {
            rt.idx = 0;
            rt.dir = 1;
            rt.done = false;
            rt.waitUntil = 0L;
        }
        save();
    }

    private boolean apply(Player p, QuestNPC.Npc n, Cfg c, java.util.function.Function<String, String> v) {
        double lr = num(v.apply("lrange"), c.lookRange);
        String work = QuestNPC.clean(v.apply("work"), "");
        if (!work.isBlank()) {
            Material m = Material.matchMaterial(work);
            if (m == null || !m.isItem() || m.isAir()) {
                p.sendMessage(pl.text("&cНевідомий предмет «" + work + "». Приклад: IRON_PICKAXE, BOW, STICK."));
                return false;
            }
        }
        int every = (int) num(v.apply("wevery"), c.workEvery);
        List<String> route = new ArrayList<>(QuestNPC.lines(QuestNPC.clean(v.apply("route"), "")));
        for (String line : route) {
            if (point(n.loc.getWorld(), ptText(line)) == null) {
                p.sendMessage(pl.text("&cТочка маршруту «" + line + "»: формат x,y,z або x,y,z|пауза_с."));
                return false;
            }
        }
        List<String> sched = new ArrayList<>(QuestNPC.lines(QuestNPC.clean(v.apply("sched"), "")));
        for (String line : sched) {
            if (parseSched(n.loc.getWorld(), line) == null) {
                p.sendMessage(pl.text("&cРозклад «" + line + "»: формат ГГ:ХХ|поза|x,y,z, поза: stand, sit, lie, sneak, route."));
                return false;
            }
        }
        boolean clearHand = !c.workItem.isBlank() && work.isBlank();
        c.lookRange = Math.max(2.0, Math.min(20.0, lr));
        c.workItem = work;
        c.workEvery = Math.max(0, Math.min(600, every));
        c.route = route;
        c.routeWait = (int) Math.max(0, Math.min(600, num(v.apply("rwait"), c.routeWait)));
        c.routeSpeed = Math.max(0.03, Math.min(0.3, num(v.apply("rspeed"), c.routeSpeed)));
        c.schedule = sched;
        routeChanged(n.id);
        if (clearHand) {
            Entity e = pl.npcEntity(n);
            if (e instanceof LivingEntity le && le.getEquipment() != null) {
                le.getEquipment().setItemInMainHand(null);
            }
        }
        save();
        return true;
    }

    private static double num(String s, double def) {
        if (s == null || s.isBlank()) {
            return def;
        }
        try {
            return Double.parseDouble(s.trim().replace(',', '.'));
        } catch (NumberFormatException ex) {
            return def;
        }
    }

    // ------------------------------------------------------------ Дороговказ (v0.17.0)

    static final String STICK_ID = "route_stick";
    private NamespacedKey keyStick;
    private final Map<UUID, Integer> selected = new HashMap<>();
    private final Map<UUID, Long> lastUse = new HashMap<>();

    private NamespacedKey stickKey() {
        if (keyStick == null) {
            keyStick = new NamespacedKey(pl, "route_stick");
        }
        return keyStick;
    }

    ItemStack makeStick() {
        ItemStack st = new ItemStack(Material.STICK);
        org.bukkit.inventory.meta.ItemMeta m = st.getItemMeta();
        m.displayName(pl.text(pl.getConfig().getString("route-tool.name", "&6Дороговказ")));
        m.lore(List.of(
            pl.text("&7ПКМ по NPC: обрати, чий маршрут задаєш."),
            pl.text("&7ПКМ по блоку: додати точку."),
            pl.text("&7Shift+ПКМ по блоку: прибрати найближчу точку."),
            pl.text("&7ЛКМ: скасувати останню точку."),
            pl.text("&7Shift+ПКМ у повітря: меню маршруту.")));
        String model = pl.getConfig().getString("route-tool.model", "");
        if (model != null && !model.isBlank()) {
            NamespacedKey k = NamespacedKey.fromString(model.trim().toLowerCase(Locale.ROOT));
            if (k != null) {
                m.setItemModel(k);
            }
        }
        m.setEnchantmentGlintOverride(true);
        m.getPersistentDataContainer().set(stickKey(), org.bukkit.persistence.PersistentDataType.STRING, STICK_ID);
        st.setItemMeta(m);
        return st;
    }

    boolean isStick(ItemStack it) {
        return it != null && it.hasItemMeta()
            && it.getItemMeta().getPersistentDataContainer().has(stickKey(), org.bukkit.persistence.PersistentDataType.STRING);
    }

    private boolean debounce(Player p, long ms) {
        long now = System.currentTimeMillis();
        Long last = lastUse.get(p.getUniqueId());
        if (last != null && now - last < ms) {
            return true;
        }
        lastUse.put(p.getUniqueId(), now);
        return false;
    }

    /** ПКМ Дороговказом по NPC: обрати, чий маршрут редагуємо. */
    void pickNpc(Player p, QuestNPC.Npc n) {
        if (!p.hasPermission("questnpc.admin")) {
            return;
        }
        selected.put(p.getUniqueId(), n.id);
        Cfg c = cfg.computeIfAbsent(n.id, k -> new Cfg());
        p.sendMessage(pl.text("&6Дороговказ: &fобрано NPC #" + n.id + " &7" + n.name + "&f. Точок маршруту: " + c.route.size() + "."));
        if (n.mobType != null && !n.mobType.isBlank()) {
            p.sendMessage(pl.text("&eУвага: ходити маршрутом уміють лише NPC-люди (без типу моба)."));
        }
    }

    private QuestNPC.Npc selectedNpc(Player p) {
        Integer id = selected.get(p.getUniqueId());
        if (id == null) {
            p.sendActionBar(pl.text("&cСпершу ПКМ Дороговказом по NPC."));
            return null;
        }
        for (QuestNPC.Npc n : pl.allNpcs()) {
            if (n.id == id) {
                return n;
            }
        }
        selected.remove(p.getUniqueId());
        p.sendActionBar(pl.text("&cЦього NPC вже нема. Обери іншого."));
        return null;
    }

    @org.bukkit.event.EventHandler(priority = org.bukkit.event.EventPriority.HIGH)
    public void onStick(org.bukkit.event.player.PlayerInteractEvent e) {
        if (e.getHand() != org.bukkit.inventory.EquipmentSlot.HAND) {
            return;
        }
        Player p = e.getPlayer();
        if (!isStick(p.getInventory().getItemInMainHand())) {
            return;
        }
        e.setCancelled(true);
        if (!p.hasPermission("questnpc.admin")) {
            return;
        }
        org.bukkit.event.block.Action a = e.getAction();
        if (a == org.bukkit.event.block.Action.PHYSICAL) {
            return;
        }
        QuestNPC.Npc n = selectedNpc(p);
        if (n == null) {
            return;
        }
        Cfg c = cfg.computeIfAbsent(n.id, k -> new Cfg());
        if (a == org.bukkit.event.block.Action.LEFT_CLICK_AIR || a == org.bukkit.event.block.Action.LEFT_CLICK_BLOCK) {
            if (debounce(p, 250L) || c.route.isEmpty()) {
                return;
            }
            c.route.remove(c.route.size() - 1);
            routeChanged(n.id);
            p.sendActionBar(pl.text("&eОстанню точку скасовано. Лишилось: " + c.route.size()));
            return;
        }
        if (a == org.bukkit.event.block.Action.RIGHT_CLICK_AIR) {
            if (p.isSneaking()) {
                if (!debounce(p, 300L)) {
                    openStickMenu(p, n);
                }
            } else {
                p.sendActionBar(pl.text("&6NPC #" + n.id + " " + n.name + " &7| точок: " + c.route.size() + " | " + modeLabel(c.routeMode)));
            }
            return;
        }
        org.bukkit.block.Block b = e.getClickedBlock();
        if (b == null || debounce(p, 200L)) {
            return;
        }
        Location at = b.getLocation().add(0.5, 1.0, 0.5);
        if (n.loc != null && n.loc.getWorld() != null && !n.loc.getWorld().equals(at.getWorld())) {
            p.sendActionBar(pl.text("&cЦей NPC в іншому світі."));
            return;
        }
        if (p.isSneaking()) {
            int best = -1;
            double bd = 3.0 * 3.0;
            for (int i = 0; i < c.route.size(); i++) {
                Location l = point(at.getWorld(), ptText(c.route.get(i)));
                if (l != null && l.distanceSquared(at) <= bd) {
                    bd = l.distanceSquared(at);
                    best = i;
                }
            }
            if (best < 0) {
                p.sendActionBar(pl.text("&cПоруч із цим блоком нема точок."));
                return;
            }
            c.route.remove(best);
            routeChanged(n.id);
            p.sendActionBar(pl.text("&eТочку #" + (best + 1) + " прибрано. Лишилось: " + c.route.size()));
            return;
        }
        if (c.route.size() >= 64) {
            p.sendActionBar(pl.text("&cМаксимум 64 точки."));
            return;
        }
        c.route.add(fmt(at));
        routeChanged(n.id);
        p.sendActionBar(pl.text("&aТочка #" + c.route.size() + " додана (" + fmt(at) + ")"));
        p.playSound(p.getLocation(), org.bukkit.Sound.BLOCK_NOTE_BLOCK_PLING, 0.6f, 1.6f);
    }

    @org.bukkit.event.EventHandler(priority = org.bukkit.event.EventPriority.HIGH)
    public void onStickBreak(org.bukkit.event.block.BlockBreakEvent e) {
        if (isStick(e.getPlayer().getInventory().getItemInMainHand())) {
            e.setCancelled(true);
        }
    }

    private void openStickMenu(Player p, QuestNPC.Npc n) {
        Cfg c = cfg.computeIfAbsent(n.id, k -> new Cfg());
        List<DialogInput> in = new ArrayList<>();
        in.add(pl.line("rwait", "Пауза в точках, с", String.valueOf(c.routeWait), 4));
        in.add(pl.line("rspeed", "Швидкість 0.03-0.3", String.valueOf(c.routeSpeed), 6));
        List<ActionButton> b = new ArrayList<>();
        b.add(pl.btn("&aЗберегти паузу й швидкість", v -> pl.sync(() -> {
            c.routeWait = (int) Math.max(0, Math.min(600, num(v.apply("rwait"), c.routeWait)));
            c.routeSpeed = Math.max(0.03, Math.min(0.3, num(v.apply("rspeed"), c.routeSpeed)));
            routeChanged(n.id);
            openStickMenu(p, n);
        })));
        b.add(pl.btn("Режим: " + modeLabel(c.routeMode), v -> pl.sync(() -> {
            c.routeMode = c.routeMode.equals("loop") ? "pingpong" : c.routeMode.equals("pingpong") ? "once" : "loop";
            routeChanged(n.id);
            openStickMenu(p, n);
        })));
        b.add(pl.btn("&eПовести NPC на початок маршруту", v -> pl.sync(() -> {
            routeChanged(n.id);
            p.sendMessage(pl.text("&aNPC піде з першої точки маршруту."));
        })));
        b.add(pl.btn("&cОчистити маршрут (" + c.route.size() + ")", v -> pl.sync(() -> {
            c.route.clear();
            routeChanged(n.id);
            openStickMenu(p, n);
        })));
        b.add(pl.btn("Повне меню NPC: розклад, робота, погляд", v -> pl.sync(() -> openMenu(p, n))));
        pl.showMenu(p, "&6Дороговказ: NPC #" + n.id + " " + n.name,
            "Точок: " + c.route.size() + ". Щоб задати паузу в окремій точці, у повному меню допиши до рядка точки |секунди, напр. 100,64,200|10.",
            in, b, null);
    }

    /** Показує маршрут обраного NPC гравцю, що тримає Дороговказ: точки стовпчиками, лінії пунктиром. */
    private void drawRoutes() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!isStick(p.getInventory().getItemInMainHand())) {
                continue;
            }
            Integer id = selected.get(p.getUniqueId());
            Cfg c = id == null ? null : cfg.get(id);
            if (c == null || c.route.isEmpty()) {
                continue;
            }
            List<Location> pts = new ArrayList<>();
            for (String line : c.route) {
                Location l = point(p.getWorld(), ptText(line));
                if (l != null) {
                    pts.add(l);
                }
            }
            org.bukkit.Particle.DustOptions orange = new org.bukkit.Particle.DustOptions(org.bukkit.Color.fromRGB(255, 170, 0), 1.0f);
            org.bukkit.Particle.DustOptions grey = new org.bukkit.Particle.DustOptions(org.bukkit.Color.fromRGB(160, 160, 160), 0.8f);
            int budget = 400;
            for (int i = 0; i < pts.size(); i++) {
                Location l = pts.get(i);
                if (l.distanceSquared(p.getLocation()) > 60.0 * 60.0) {
                    continue;
                }
                org.bukkit.Particle mark = i == 0 ? org.bukkit.Particle.HAPPY_VILLAGER : org.bukkit.Particle.END_ROD;
                for (double y = 0; y <= 1.6; y += 0.4) {
                    p.spawnParticle(mark, l.clone().add(0, y, 0), 1, 0, 0, 0, 0);
                }
                budget -= 5;
                if (i + 1 < pts.size() || c.routeMode.equals("loop") && pts.size() > 2) {
                    Location to = pts.get((i + 1) % pts.size());
                    boolean closing = i + 1 >= pts.size();
                    double dist = l.distance(to);
                    int steps = (int) Math.min(40, dist / 0.7);
                    for (int k = 1; k < steps && budget > 0; k++) {
                        Location q = l.clone().add(to.clone().subtract(l).toVector().multiply((double) k / steps)).add(0, 0.2, 0);
                        p.spawnParticle(org.bukkit.Particle.DUST, q, 1, 0, 0, 0, 0, closing ? grey : orange);
                        budget--;
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------ API для аддонів

    /** Налаштування «Живого NPC» з секції у форматі npclife.yml (look-at, work-item, route, schedule...). */
    void apiSet(int id, ConfigurationSection s) {
        Cfg c = new Cfg();
        c.lookAt = s.getBoolean("look-at");
        c.lookRange = s.getDouble("look-range", 6.0);
        c.workItem = s.getString("work-item", "");
        c.workEvery = s.getInt("work-every", 3);
        c.greet = s.getBoolean("greet");
        c.react = s.getBoolean("react");
        c.route = new ArrayList<>(s.getStringList("route"));
        c.routeWait = s.getInt("route-wait", 3);
        c.routeSpeed = s.getDouble("route-speed", 0.1);
        c.routeMode = s.getString("route-mode", "loop");
        c.pauseNear = s.getBoolean("pause-near", true);
        c.schedule = new ArrayList<>(s.getStringList("schedule"));
        cfg.put(id, c);
        rts.remove(id);
        save();
    }
}
