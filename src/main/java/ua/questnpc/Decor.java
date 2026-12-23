package ua.questnpc;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityCombustEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

/**
 * Декорації з мобів: статуї (нерухомі, невразливі, з позою-анімацією) і кружляння в повітрі над точкою
 * (Валькірії над храмом тощо). Декорація - не ворог: без ШІ, без шкали, без фраз і звуків,
 * її не чіпають здібності й поведінка ворогів.
 */
final class Decor implements Listener {

    private final Creatures cr;
    private final QuestNPC pl;
    private final NamespacedKey keyKind;
    private final NamespacedKey keyModel;
    private final NamespacedKey keyAnim;
    private final NamespacedKey keyOrbit;
    private final NamespacedKey keyGroup;
    /** Кружляльники в завантажених чанках. */
    private final Set<UUID> orbiters = new HashSet<>();
    private long tick;

    Decor(Creatures cr) {
        this.cr = cr;
        this.pl = cr.plugin();
        this.keyKind = new NamespacedKey(pl, "decor");
        this.keyModel = new NamespacedKey(pl, "decor_model");
        this.keyAnim = new NamespacedKey(pl, "decor_anim");
        this.keyOrbit = new NamespacedKey(pl, "decor_orbit");
        this.keyGroup = new NamespacedKey(pl, "decor_group");
    }

    void start() {
        Bukkit.getPluginManager().registerEvents(this, pl);
        Bukkit.getScheduler().runTaskTimer(pl, this::tickOrbit, 20L, 1L);
        Bukkit.getScheduler().runTaskLater(pl, () -> {
            for (World w : Bukkit.getWorlds()) {
                adopt(w.getEntities());
            }
        }, 40L);
    }

    String kindOf(Entity e) {
        return e == null ? null : e.getPersistentDataContainer().get(keyKind, PersistentDataType.STRING);
    }

    // ======================= створення =======================

    /** Ставить носія декорації: наш ворог (з моделлю, одягом, скіном) або ванільний моб. */
    private LivingEntity make(String what, Location at, double scale, String kind) {
        Creatures.Def d = cr.defs.get(what.toLowerCase(Locale.ROOT));
        if (d == null) {
            d = cr.preset(what.toLowerCase(Locale.ROOT));
        }
        Entity en;
        if (d != null && d.playerModel) {
            en = at.getWorld().spawn(at, Mannequin.class, mq -> {
                mq.setDescription(null);
                mq.setImmovable(true);
            });
        } else {
            String t = Creatures.validType(d != null ? d.type : what);
            if (t == null) {
                return null;
            }
            en = at.getWorld().spawnEntity(at, EntityType.valueOf(t));
        }
        if (!(en instanceof LivingEntity le)) {
            en.remove();
            return null;
        }
        le.setAI(false);
        le.setInvulnerable(true);
        le.setSilent(true);
        le.setGravity(false);
        le.setCollidable(false);
        le.setPersistent(true);
        le.setRemoveWhenFarAway(false);
        le.setCanPickupItems(false);
        le.customName(null);
        le.setCustomNameVisible(false);
        if (le instanceof org.bukkit.entity.Ageable a) {
            a.setAdult();
        }
        double sc = scale > 0 ? scale : (d != null && d.scale > 0 ? d.scale : 1.0);
        if (sc != 1.0) {
            AttributeInstance ai = le.getAttribute(Attribute.SCALE);
            if (ai != null) {
                ai.setBaseValue(Math.max(0.0625, Math.min(16.0, sc)));
            }
        }
        EntityEquipment eq = le.getEquipment();
        if (eq != null) {
            for (org.bukkit.inventory.EquipmentSlot s : org.bukkit.inventory.EquipmentSlot.values()) {
                try {
                    eq.setDropChance(s, 0f);
                } catch (IllegalArgumentException ignored) {
                    // слот, якого в цього моба немає
                }
            }
            if (d != null) {
                for (int i = 0; i < 6; i++) {
                    if (!d.gear[i].isBlank()) {
                        try {
                            eq.setItem(Creatures.GEAR_SLOTS[i], pl.decode(d.gear[i]));
                        } catch (RuntimeException ignored) {
                            // пошкоджений предмет одягу - статуя без нього
                        }
                    }
                }
            } else {
                // ванільний зомбі чи скелет не мають горіти й нічого не тримають випадково
                eq.clear();
            }
        }
        if (d != null && d.playerModel && le instanceof Mannequin mq) {
            cr.applyPlayerProfile(mq, d.skin);
        } else if (d != null && !d.skin.isBlank() && d.gear[0].isBlank()) {
            cr.applySkinHead(le, d.skin);
        }
        PersistentDataContainer pdc = le.getPersistentDataContainer();
        pdc.set(keyKind, PersistentDataType.STRING, kind);
        if (d != null && !d.model.isBlank()) {
            pdc.set(keyModel, PersistentDataType.STRING, d.model);
            cr.applyModel(le, d.model);
        }
        return le;
    }

    private void pose(LivingEntity le, String anim) {
        if (anim == null || anim.isBlank() || anim.equals("-")) {
            return;
        }
        le.getPersistentDataContainer().set(keyAnim, PersistentDataType.STRING, anim);
        Bukkit.getScheduler().runTaskLater(pl, () -> {
            if (le.isValid()) {
                cr.animate(le, anim);
            }
        }, 5L);
    }

    // ======================= кружляння =======================

    /** Дані кола: x;y;z;радіус;кутова швидкість (рад/с);початковий кут. */
    private record Orbit(double x, double y, double z, double r, double w, double phase) {
        static Orbit parse(String s) {
            try {
                String[] p = s.split(";");
                return new Orbit(Double.parseDouble(p[0]), Double.parseDouble(p[1]), Double.parseDouble(p[2]),
                        Double.parseDouble(p[3]), Double.parseDouble(p[4]), Double.parseDouble(p[5]));
            } catch (RuntimeException ex) {
                return null;
            }
        }

        String raw() {
            return x + ";" + y + ";" + z + ";" + r + ";" + w + ";" + phase;
        }

        Location at(World world, double t) {
            double a = phase + w * t;
            double px = x + r * Math.cos(a);
            double pz = z + r * Math.sin(a);
            // легке погойдування вгору-вниз, у кожного зі своїм зсувом
            double py = y + Math.sin(a * 2 + phase) * 0.7;
            double dx = -Math.sin(a) * Math.signum(w);
            double dz = Math.cos(a) * Math.signum(w);
            float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
            return new Location(world, px, py, pz, yaw, 0f);
        }
    }

    private void tickOrbit() {
        tick++;
        if (orbiters.isEmpty()) {
            return;
        }
        double t = tick / 20.0;
        for (java.util.Iterator<UUID> it = orbiters.iterator(); it.hasNext();) {
            Entity en = Bukkit.getEntity(it.next());
            if (en == null || !en.isValid()) {
                // чанк вивантажився: повернеться через EntitiesLoadEvent
                it.remove();
                continue;
            }
            Orbit o = Orbit.parse(en.getPersistentDataContainer().getOrDefault(keyOrbit, PersistentDataType.STRING, ""));
            if (o == null) {
                it.remove();
                continue;
            }
            en.teleport(o.at(en.getWorld(), t));
        }
    }

    // ======================= життя декорацій =======================

    @EventHandler
    public void onLoad(EntitiesLoadEvent e) {
        adopt(e.getEntities());
    }

    private void adopt(List<Entity> list) {
        for (Entity en : list) {
            String k = kindOf(en);
            if (k == null || !(en instanceof LivingEntity le)) {
                continue;
            }
            if (k.equals("orbit")) {
                orbiters.add(en.getUniqueId());
            }
            String model = en.getPersistentDataContainer().get(keyModel, PersistentDataType.STRING);
            if (model != null && cr.modelMissing(en)) {
                cr.applyModel(le, model);
            }
            String anim = en.getPersistentDataContainer().get(keyAnim, PersistentDataType.STRING);
            if (anim != null) {
                Bukkit.getScheduler().runTaskLater(pl, () -> {
                    if (en.isValid()) {
                        cr.animate(en, anim);
                    }
                }, 10L);
            }
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onHurt(EntityDamageEvent e) {
        if (kindOf(e.getEntity()) != null) {
            e.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onBurn(EntityCombustEvent e) {
        if (kindOf(e.getEntity()) != null) {
            e.setCancelled(true);
        }
    }

    /** Ні торгівлі з жителем-статуєю, ні повідця, ні бирки з іменем. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onTouch(PlayerInteractEntityEvent e) {
        if (kindOf(e.getRightClicked()) != null) {
            e.setCancelled(true);
        }
    }

    // ======================= команди =======================

    private static double num(String[] a, int i, double def) {
        if (a.length <= i) {
            return def;
        }
        try {
            return Double.parseDouble(a[i].replace(',', '.'));
        } catch (NumberFormatException ex) {
            return def;
        }
    }

    boolean command(CommandSender s, String[] a) {
        String sub = a[0].toLowerCase(Locale.ROOT);
        if (!(s instanceof Player p)) {
            s.sendMessage("Тільки з гри: декорація ставиться там, де ти стоїш.");
            return true;
        }
        switch (sub) {
            case "statue" -> {
                if (a.length < 2) {
                    s.sendMessage("§e/mizkoprav statue <ворог|моб> [поза] [розмір] §7- статуя там, де стоїш, обличчям до тебе."
                            + " Поза - анімація моделі (idle, attack, block...), §f- §7без пози. Приклади: §fstatue valkyrie block 1.5§7, §fstatue zombie");
                    return true;
                }
                Location at = p.getLocation().getBlock().getLocation().add(0.5, 0, 0.5);
                at.setYaw(p.getLocation().getYaw() + 180f);
                at.setPitch(0f);
                LivingEntity le = make(a[1], at, num(a, 3, 0), "statue");
                if (le == null) {
                    s.sendMessage("§cНемає такого ворога чи моба: " + a[1]);
                    return true;
                }
                le.setRotation(at.getYaw(), 0f);
                pose(le, a.length > 2 ? a[2] : "");
                p.teleport(p.getLocation().add(p.getLocation().getDirection().setY(0).normalize().multiply(-1.2)));
                s.sendMessage("§aСтатую поставлено. Прибрати: §f/mizkoprav decor remove");
                return true;
            }
            case "orbit" -> {
                if (a.length < 2) {
                    s.sendMessage("§e/mizkoprav orbit <ворог|моб> [радіус 12] [висота 15] [кількість 1] [швидкість 6] [поза idle]"
                            + " §7- кружляють у повітрі над тобою. Висота - над тобою, швидкість - блоків за секунду (мінус - в інший бік)."
                            + " Приклад: §forbit valkyrie 16 20 3");
                    return true;
                }
                double r = Math.max(2, Math.min(96, num(a, 2, 12)));
                double h = Math.max(0, Math.min(200, num(a, 3, 15)));
                int n = (int) Math.max(1, Math.min(12, num(a, 4, 1)));
                double v = num(a, 5, 6);
                if (v == 0) {
                    v = 6;
                }
                String anim = a.length > 6 ? a[6] : "idle";
                Location c = p.getLocation();
                double w = v / r;
                String group = UUID.randomUUID().toString().substring(0, 8);
                int ok = 0;
                for (int i = 0; i < n; i++) {
                    Orbit o = new Orbit(c.getX(), c.getY() + h, c.getZ(), r, w, Math.PI * 2 * i / n);
                    LivingEntity le = make(a[1], o.at(c.getWorld(), tick / 20.0), 0, "orbit");
                    if (le == null) {
                        s.sendMessage("§cНемає такого ворога чи моба: " + a[1]);
                        return true;
                    }
                    le.getPersistentDataContainer().set(keyOrbit, PersistentDataType.STRING, o.raw());
                    le.getPersistentDataContainer().set(keyGroup, PersistentDataType.STRING, group);
                    pose(le, anim);
                    orbiters.add(le.getUniqueId());
                    ok++;
                }
                s.sendMessage("§aКружляють: " + ok + " §7(коло " + (int) r + ", висота +" + (int) h + "). Прибрати: §f/mizkoprav decor remove");
                return true;
            }
            default -> {
                String act = a.length > 1 ? a[1].toLowerCase(Locale.ROOT) : "";
                double rad = Math.max(1, Math.min(128, num(a, 2, act.equals("list") ? 64 : 8)));
                List<Entity> near = new ArrayList<>();
                for (Entity en : p.getWorld().getEntities()) {
                    if (kindOf(en) == null) {
                        continue;
                    }
                    if (inRange(p.getLocation(), en, rad)) {
                        near.add(en);
                    }
                }
                if (act.equals("list")) {
                    s.sendMessage("§eДекорації в радіусі " + (int) rad + ": " + near.size());
                    for (Entity en : near) {
                        Location l = en.getLocation();
                        s.sendMessage("§7- §f" + kindOf(en) + " §7" + en.getType().name().toLowerCase(Locale.ROOT)
                                + " " + l.getBlockX() + " " + l.getBlockY() + " " + l.getBlockZ());
                    }
                    return true;
                }
                if (act.equals("remove")) {
                    Entity best = null;
                    double bd = Double.MAX_VALUE;
                    for (Entity en : near) {
                        double dd = horizontal(p.getLocation(), en);
                        if (dd < bd) {
                            bd = dd;
                            best = en;
                        }
                    }
                    if (best == null) {
                        s.sendMessage("§cПоруч немає декорацій (радіус " + (int) rad + "). Для кружляння стань під центром кола.");
                        return true;
                    }
                    String group = best.getPersistentDataContainer().get(keyGroup, PersistentDataType.STRING);
                    int n = 0;
                    for (Entity en : group == null ? List.of(best) : p.getWorld().getEntities()) {
                        if (en == best || (group != null && group.equals(en.getPersistentDataContainer().get(keyGroup, PersistentDataType.STRING)))) {
                            orbiters.remove(en.getUniqueId());
                            en.remove();
                            n++;
                        }
                    }
                    s.sendMessage("§aПрибрано: " + n);
                    return true;
                }
                s.sendMessage("§e/mizkoprav statue ... §7| §e/mizkoprav orbit ... §7| §e/mizkoprav decor list [радіус] §7| §e/mizkoprav decor remove [радіус]"
                        + " §7- прибрати найближчу статую або все коло, під центром якого стоїш");
                return true;
            }
        }
    }

    /** Для кола міряємо від центру, а не від того, де зараз пролітає Валькірія. */
    private double horizontal(Location from, Entity en) {
        Location l = en.getLocation();
        Orbit o = Orbit.parse(en.getPersistentDataContainer().getOrDefault(keyOrbit, PersistentDataType.STRING, ""));
        double x = o != null ? o.x() : l.getX();
        double z = o != null ? o.z() : l.getZ();
        double y = o != null ? from.getY() : l.getY();
        return Math.pow(from.getX() - x, 2) + Math.pow(from.getZ() - z, 2) + Math.pow(from.getY() - y, 2);
    }

    private boolean inRange(Location from, Entity en, double rad) {
        return en.getWorld().equals(from.getWorld()) && horizontal(from, en) <= rad * rad;
    }
}
