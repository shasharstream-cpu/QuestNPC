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
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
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
    private final NamespacedKey keyTool;
    /** Останній вибір у меню Мобдекоратора: хто, поза, розмір, радіус, висота, кількість, швидкість. */
    private final java.util.Map<UUID, String[]> last = new java.util.HashMap<>();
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
        this.keyTool = new NamespacedKey(pl, "mob_decorator");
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
        if (anim.equals("fly")) {
            // політ по колу: крен у бік центру (у моделі є fly_r і fly_l; якщо нема - лишиться fly)
            Orbit o = Orbit.parse(le.getPersistentDataContainer().getOrDefault(keyOrbit, PersistentDataType.STRING, ""));
            if (o != null) {
                String side = o.w() > 0 ? "fly_r" : "fly_l";
                le.getPersistentDataContainer().set(keyAnim, PersistentDataType.STRING, side);
                Bukkit.getScheduler().runTaskLater(pl, () -> {
                    if (le.isValid()) {
                        cr.animate(le, "fly");
                        cr.animate(le, side);
                    }
                }, 5L);
                return;
            }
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

        /** Кут на колі: швидкість «дихає» (змах - розгін, ковзання - гальмування), у кожного свій ритм. */
        private double angle(double t) {
            return phase + w * t + 0.18 * Math.sin(t * 0.9 + phase * 3);
        }

        Location at(World world, double t) {
            double a = angle(t);
            // не ідеальне коло: радіус повільно пливе, кожна летить своєю «петлею»
            double rr = r * (1 + 0.12 * Math.sin(a * 2 + phase * 5) + 0.05 * Math.sin(t * 0.37 + phase));
            double px = x + rr * Math.cos(a);
            double pz = z + rr * Math.sin(a);
            // повільні підйоми й спуски на кілька блоків плюс дрібне погойдування від змахів
            double py = y + 1.8 * Math.sin(a + phase * 2) + 0.9 * Math.sin(t * 0.53 + phase * 7) + 0.25 * Math.sin(t * 7.85);
            // напрям - за реальним рухом (з точки трохи попереду), тож вона повертає разом із «петлею»
            double a2 = angle(t + 0.15);
            double rr2 = r * (1 + 0.12 * Math.sin(a2 * 2 + phase * 5) + 0.05 * Math.sin((t + 0.15) * 0.37 + phase));
            double dx = x + rr2 * Math.cos(a2) - px;
            double dz = z + rr2 * Math.sin(a2) - pz;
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
            Location to = o.at(en.getWorld(), t);
            en.teleport(to);
            if (en instanceof LivingEntity le) {
                // без ШІ тіло само не повертається за поглядом: модель BetterModel іде за тілом
                le.setBodyYaw(to.getYaw());
            }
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
        if (kindOf(e.getRightClicked()) == null) {
            return;
        }
        e.setCancelled(true);
        Player p = e.getPlayer();
        if (e.getHand() == org.bukkit.inventory.EquipmentSlot.HAND && isTool(p.getInventory().getItemInMainHand())
                && p.hasPermission("questnpc.admin")) {
            openEntity(p, e.getRightClicked());
        }
    }

    // ======================= Мобдекоратор (предмет і меню) =======================

    ItemStack tool() {
        ItemStack it = new ItemStack(org.bukkit.Material.AMETHYST_SHARD);
        org.bukkit.inventory.meta.ItemMeta m = it.getItemMeta();
        m.displayName(pl.text("&dМобдекоратор"));
        m.lore(List.of(pl.text("&7ПКМ - меню: статуї й кружляння в повітрі."),
                pl.text("&7ПКМ по статуї чи кружляльнику - змінити або прибрати.")));
        m.setEnchantmentGlintOverride(true);
        m.getPersistentDataContainer().set(keyTool, PersistentDataType.BYTE, (byte) 1);
        it.setItemMeta(m);
        return it;
    }

    boolean isTool(ItemStack it) {
        return it != null && it.hasItemMeta() && it.getItemMeta().getPersistentDataContainer().has(keyTool, PersistentDataType.BYTE);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onUseTool(PlayerInteractEvent e) {
        if (e.getHand() != org.bukkit.inventory.EquipmentSlot.HAND || !isTool(e.getItem())) {
            return;
        }
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        e.setCancelled(true);
        Player p = e.getPlayer();
        if (!p.hasPermission("questnpc.admin")) {
            p.sendMessage(pl.text("&cМобдекоратор лише для адміністрації."));
            return;
        }
        openMain(p);
    }

    /** Аметист не має ставитись на блок і не крафтиться в інше. */
    @EventHandler(ignoreCancelled = true)
    public void onCraft(org.bukkit.event.inventory.PrepareItemCraftEvent e) {
        for (ItemStack it : e.getInventory().getMatrix()) {
            if (isTool(it)) {
                e.getInventory().setResult(null);
                return;
            }
        }
    }

    private String[] lastOf(Player p) {
        return last.computeIfAbsent(p.getUniqueId(), u -> new String[] {"valkyrie", "idle", "1", "16", "20", "3", "6"});
    }

    private String ours() {
        StringBuilder b = new StringBuilder();
        for (Creatures.Def d : cr.defs.values()) {
            if (b.length() > 0) {
                b.append(", ");
            }
            b.append(d.id);
        }
        return b.length() == 0 ? "немає" : b.toString();
    }

    void openMain(Player p) {
        String[] l = lastOf(p);
        List<io.papermc.paper.registry.data.dialog.input.DialogInput> in = List.of(
                pl.line("dwho", "Хто: id нашого ворога або тип моба (ZOMBIE, ALLAY...)", l[0], 40),
                pl.line("dpose", "Поза: анімація моделі (idle, attack, block...), - без пози", l[1], 24),
                pl.line("dscale", "Розмір статуї (1 = звичайний)", l[2], 6));
        List<io.papermc.paper.registry.data.dialog.ActionButton> b = new ArrayList<>();
        b.add(pl.btn("&aСтатуя тут", v -> pl.sync(() -> {
            remember(p, v);
            command(p, new String[] {"statue", l[0], l[1], l[2]});
        })));
        b.add(pl.btn("&bКоло в повітрі над тобою...", v -> pl.sync(() -> {
            remember(p, v);
            openOrbit(p);
        })));
        b.add(pl.btn("&eЩо поруч", v -> pl.sync(() -> command(p, new String[] {"decor", "list"}))));
        b.add(pl.btn("&cПрибрати найближче", v -> pl.sync(() -> command(p, new String[] {"decor", "remove"}))));
        pl.showMenu(p, "&dМобдекоратор", "Статуя стане там, де ти стоїш, обличчям до тебе. Декорації не говорять, не б'ються й не гинуть.\n"
                + "&7Наші вороги: &f" + ours(), in, b, null);
    }

    private void remember(Player p, java.util.function.Function<String, String> v) {
        String[] l = lastOf(p);
        l[0] = QuestNPC.clean(v.apply("dwho"), l[0]);
        l[1] = QuestNPC.clean(v.apply("dpose"), "-");
        l[2] = QuestNPC.clean(v.apply("dscale"), "1");
    }

    private void openOrbit(Player p) {
        String[] l = lastOf(p);
        List<io.papermc.paper.registry.data.dialog.input.DialogInput> in = List.of(
                pl.line("orad", "Радіус кола (блоків)", l[3], 4),
                pl.line("ohgt", "Висота над тобою (блоків)", l[4], 4),
                pl.line("ocnt", "Скільки (1-12)", l[5], 3),
                pl.line("ospd", "Швидкість, блоків/с (мінус - в інший бік)", l[6], 6));
        pl.showMenu(p, "&bКоло: " + l[0], "Центр кола - точно над тобою. Стань посередині площі чи храму.", in, List.of(
                pl.btn("&aЗапустити", v -> pl.sync(() -> {
                    l[3] = QuestNPC.clean(v.apply("orad"), l[3]);
                    l[4] = QuestNPC.clean(v.apply("ohgt"), l[4]);
                    l[5] = QuestNPC.clean(v.apply("ocnt"), l[5]);
                    l[6] = QuestNPC.clean(v.apply("ospd"), l[6]);
                    String pose = l[1].equals("-") || l[1].equals("idle") ? "fly" : l[1];
                    command(p, new String[] {"orbit", l[0], l[3], l[4], l[5], l[6], pose});
                }))), () -> openMain(p));
    }

    private void openEntity(Player p, Entity en) {
        String kind = kindOf(en);
        String group = en.getPersistentDataContainer().get(keyGroup, PersistentDataType.STRING);
        String model = en.getPersistentDataContainer().get(keyModel, PersistentDataType.STRING);
        String anim = en.getPersistentDataContainer().getOrDefault(keyAnim, PersistentDataType.STRING, "-");
        double sc = en instanceof LivingEntity le && le.getAttribute(Attribute.SCALE) != null ? le.getAttribute(Attribute.SCALE).getBaseValue() : 1.0;
        List<io.papermc.paper.registry.data.dialog.input.DialogInput> in = List.of(
                pl.line("epose", "Поза (анімація моделі), - без пози", anim, 24),
                pl.line("escale", "Розмір", String.valueOf(sc), 6));
        List<io.papermc.paper.registry.data.dialog.ActionButton> b = new ArrayList<>();
        b.add(pl.btn("&aЗастосувати позу й розмір", v -> pl.sync(() -> {
            if (!en.isValid() || !(en instanceof LivingEntity le)) {
                return;
            }
            String pose = QuestNPC.clean(v.apply("epose"), "-");
            double ns = num(new String[] {QuestNPC.clean(v.apply("escale"), "1")}, 0, 1);
            AttributeInstance ai = le.getAttribute(Attribute.SCALE);
            if (ai != null) {
                ai.setBaseValue(Math.max(0.0625, Math.min(16.0, ns)));
            }
            if (pose.equals("-")) {
                le.getPersistentDataContainer().remove(keyAnim);
            } else {
                pose(le, pose);
            }
            p.sendMessage(pl.text("&aГотово."));
        })));
        if ("statue".equals(kind)) {
            b.add(pl.btn("&bПовернути обличчям до мене", v -> pl.sync(() -> {
                if (en.isValid()) {
                    Location to = p.getLocation().clone().subtract(en.getLocation());
                    en.setRotation((float) Math.toDegrees(Math.atan2(-to.getX(), to.getZ())), 0f);
                }
            })));
        }
        b.add(pl.btn("&cПрибрати" + (group != null ? " все коло" : ""), v -> pl.sync(() -> {
            int n = 0;
            for (Entity o : group == null ? List.of(en) : en.getWorld().getEntities()) {
                if (o == en || (group != null && group.equals(o.getPersistentDataContainer().get(keyGroup, PersistentDataType.STRING)))) {
                    orbiters.remove(o.getUniqueId());
                    o.remove();
                    n++;
                }
            }
            p.sendMessage(pl.text("&aПрибрано: " + n));
        })));
        if (group != null) {
            b.add(pl.btn("&cПрибрати лише цю", v -> pl.sync(() -> {
                orbiters.remove(en.getUniqueId());
                en.remove();
            })));
        }
        pl.showMenu(p, "&d" + ("orbit".equals(kind) ? "Кружляє" : "Статуя") + ": " + en.getType().name().toLowerCase(Locale.ROOT),
                (model != null ? "Модель: &f" + model : "Ванільний вигляд") + "&7. Поза зараз: &f" + anim, in, b, null);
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
                    s.sendMessage("§e/mizkoprav orbit <ворог|моб> [радіус 12] [висота 15] [кількість 1] [швидкість 6] [поза fly]"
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
                String anim = a.length > 6 ? a[6] : "fly";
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
                if (act.equals("give") || act.equals("tool")) {
                    p.getInventory().addItem(tool()).values().forEach(rest -> p.getWorld().dropItemNaturally(p.getLocation(), rest));
                    s.sendMessage("§aМобдекоратор у тебе. ПКМ - меню.");
                    return true;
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
                s.sendMessage("§e/mizkoprav statue ... §7| §e/mizkoprav orbit ... §7| §e/mizkoprav decor give §7(Мобдекоратор) |  §e/mizkoprav decor list [радіус] §7| §e/mizkoprav decor remove [радіус]"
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
