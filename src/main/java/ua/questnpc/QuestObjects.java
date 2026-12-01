package ua.questnpc;

import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.EulerAngle;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Квестові об'єкти й трупи. Об'єкт бачать тільки гравці з активним квестом.
 * Кожен гравець може забрати предмет один раз за проходження квесту, тож наступний, хто бере квест, теж його отримає.
 */
final class QuestObjects implements Listener {

    static final class Obj {
        String id;
        String name = "&7Тіло";
        String look = "corpse";
        String head = "PLAYER_HEAD";
        String skin = "";
        String quest = "";
        String text = "";
        String stack = "";
        int amount = 1;
        Location loc;
        /** гравець -> час, коли забрав предмет */
        final Map<UUID, Long> taken = new HashMap<>();
        UUID entity;
        final Set<UUID> shown = new HashSet<>();
    }

    private final QuestNPC pl;
    private final NamespacedKey keyObj;
    final Map<String, Obj> objs = new LinkedHashMap<>();
    private final File file;
    private boolean dirty;

    QuestObjects(QuestNPC plugin) {
        this.pl = plugin;
        this.keyObj = new NamespacedKey(plugin, "quest_object");
        this.file = new File(plugin.getDataFolder(), "objects.yml");
    }

    void start() {
        load();
        Bukkit.getPluginManager().registerEvents(this, pl);
        Bukkit.getScheduler().runTaskTimer(pl, this::tick, 60L, 20L);
        Bukkit.getScheduler().runTaskTimer(pl, () -> {
            if (dirty) {
                save();
            }
        }, 200L, 200L);
    }

    void stop() {
        for (Obj o : objs.values()) {
            removeEntity(o);
        }
        save();
    }

    // ============================================================ storage

    private void load() {
        objs.clear();
        if (!file.exists()) {
            return;
        }
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection cs = y.getConfigurationSection("objects");
        if (cs == null) {
            return;
        }
        for (String id : cs.getKeys(false)) {
            ConfigurationSection s = cs.getConfigurationSection(id);
            if (s == null) {
                continue;
            }
            World w = Bukkit.getWorld(s.getString("world", ""));
            if (w == null) {
                continue;
            }
            Obj o = new Obj();
            o.id = id;
            o.name = s.getString("name", o.name);
            o.look = s.getString("look", "corpse");
            o.head = s.getString("head", "PLAYER_HEAD");
            o.skin = s.getString("skin", "");
            o.quest = s.getString("quest", "");
            o.text = s.getString("text", "");
            o.stack = s.getString("stack", "");
            o.amount = Math.max(1, s.getInt("amount", 1));
            o.loc = new Location(w, s.getDouble("x"), s.getDouble("y"), s.getDouble("z"), (float) s.getDouble("yaw"), 0f);
            ConfigurationSection ts = s.getConfigurationSection("taken");
            if (ts != null) {
                for (String u : ts.getKeys(false)) {
                    try {
                        o.taken.put(UUID.fromString(u), ts.getLong(u));
                    } catch (IllegalArgumentException ignored) {
                    }
                }
            }
            objs.put(id, o);
        }
        pl.getLogger().info("Завантажено квестових об'єктів: " + objs.size());
    }

    void save() {
        dirty = false;
        YamlConfiguration y = new YamlConfiguration();
        for (Obj o : objs.values()) {
            String b = "objects." + o.id + ".";
            y.set(b + "name", o.name);
            y.set(b + "look", o.look);
            y.set(b + "head", o.head);
            y.set(b + "skin", o.skin);
            y.set(b + "quest", o.quest);
            y.set(b + "text", o.text);
            y.set(b + "stack", o.stack);
            y.set(b + "amount", o.amount);
            y.set(b + "world", o.loc.getWorld().getName());
            y.set(b + "x", o.loc.getX());
            y.set(b + "y", o.loc.getY());
            y.set(b + "z", o.loc.getZ());
            y.set(b + "yaw", (double) o.loc.getYaw());
            for (Map.Entry<UUID, Long> en : o.taken.entrySet()) {
                y.set(b + "taken." + en.getKey(), en.getValue());
            }
        }
        try {
            y.save(file);
        } catch (IOException ex) {
            pl.getLogger().severe("Не вдалося зберегти objects.yml: " + ex.getMessage());
        }
    }

    // ============================================================ entity

    private void removeEntity(Obj o) {
        if (o.entity != null) {
            Entity e = Bukkit.getEntity(o.entity);
            if (e != null) {
                e.remove();
            }
            o.entity = null;
        }
        o.shown.clear();
    }

    private ItemStack headItem(Obj o) {
        Material m = Material.matchMaterial(o.head);
        if (m == null) {
            m = Material.PLAYER_HEAD;
        }
        ItemStack it = new ItemStack(m);
        if (m == Material.PLAYER_HEAD && !o.skin.isBlank() && it.getItemMeta() instanceof SkullMeta sm) {
            sm.setPlayerProfile(Bukkit.createProfile(o.skin));
            it.setItemMeta(sm);
        }
        return it;
    }

    private void spawnEntity(Obj o) {
        Location at = o.loc.clone();
        boolean corpse = o.look.equals("corpse");
        ArmorStand st = at.getWorld().spawn(at, ArmorStand.class, a -> {
            a.setVisibleByDefault(false);
            a.setPersistent(false);
            a.setGravity(false);
            a.setInvulnerable(true);
            a.setSilent(true);
            a.setCanPickupItems(false);
            a.setArms(corpse);
            a.setBasePlate(false);
            a.setSmall(!corpse);
            a.customName(QuestNPC.colored(o.name));
            a.setCustomNameVisible(true);
            a.getEquipment().setHelmet(headItem(o));
            for (EquipmentSlot sl : EquipmentSlot.values()) {
                try {
                    a.addEquipmentLock(sl, ArmorStand.LockType.REMOVING_OR_CHANGING);
                } catch (RuntimeException ignored) {
                }
            }
            if (corpse) {
                a.setBodyPose(new EulerAngle(Math.toRadians(-90), 0, 0));
                a.setLeftLegPose(new EulerAngle(Math.toRadians(-90), 0, 0));
                a.setRightLegPose(new EulerAngle(Math.toRadians(-90), 0, 0));
                a.setLeftArmPose(new EulerAngle(Math.toRadians(-80), 0, Math.toRadians(-10)));
                a.setRightArmPose(new EulerAngle(Math.toRadians(-80), 0, Math.toRadians(10)));
                a.setHeadPose(new EulerAngle(Math.toRadians(-90), 0, 0));
            }
            a.getPersistentDataContainer().set(keyObj, PersistentDataType.STRING, o.id);
        });
        o.entity = st.getUniqueId();
        o.shown.clear();
    }

    private boolean available(Player p, Obj o) {
        if (!o.quest.isBlank() && !pl.questActive(p, o.quest)) {
            return false;
        }
        Long t = o.taken.get(p.getUniqueId());
        if (t == null) {
            return true;
        }
        long started = pl.questStartedAt(p, o.quest);
        return started > t;
    }

    private void tick() {
        for (Obj o : objs.values()) {
            World w = o.loc.getWorld();
            if (w == null || !w.isChunkLoaded(o.loc.getBlockX() >> 4, o.loc.getBlockZ() >> 4)) {
                continue;
            }
            Entity e = o.entity == null ? null : Bukkit.getEntity(o.entity);
            if (e == null || !e.isValid()) {
                spawnEntity(o);
                e = Bukkit.getEntity(o.entity);
                if (e == null) {
                    continue;
                }
            }
            for (Player p : Bukkit.getOnlinePlayers()) {
                boolean want = p.getWorld().equals(w) && p.getLocation().distanceSquared(o.loc) <= 48 * 48 && available(p, o);
                boolean has = o.shown.contains(p.getUniqueId());
                if (want && !has) {
                    p.showEntity(pl, e);
                    o.shown.add(p.getUniqueId());
                } else if (!want && has) {
                    p.hideEntity(pl, e);
                    o.shown.remove(p.getUniqueId());
                }
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        for (Obj o : objs.values()) {
            o.shown.remove(e.getPlayer().getUniqueId());
        }
    }

    private Obj objOf(Entity e) {
        String id = e.getPersistentDataContainer().get(keyObj, PersistentDataType.STRING);
        return id == null ? null : objs.get(id);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractAtEntityEvent e) {
        Obj o = objOf(e.getRightClicked());
        if (o == null) {
            return;
        }
        e.setCancelled(true);
        if (e.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Player p = e.getPlayer();
        if (!o.shown.contains(p.getUniqueId()) || !available(p, o)) {
            return;
        }
        if (!o.text.isBlank()) {
            p.sendMessage(pl.text(o.text.replace("{player}", p.getName())));
        }
        if (!o.stack.isBlank()) {
            try {
                ItemStack it = pl.decode(o.stack);
                it.setAmount(Math.max(1, Math.min(o.amount, it.getMaxStackSize())));
                p.getInventory().addItem(it).values().forEach(rest -> p.getWorld().dropItemNaturally(p.getLocation(), rest));
                p.sendMessage(pl.text("&aТи взяв: &f" + pl.itemNameStr(it)));
            } catch (RuntimeException ex) {
                pl.getLogger().warning("Пошкоджений предмет в об'єкті " + o.id);
            }
        }
        o.taken.put(p.getUniqueId(), System.currentTimeMillis());
        dirty = true;
        p.playSound(p.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.8f, 1.0f);
        Entity ent = o.entity == null ? null : Bukkit.getEntity(o.entity);
        if (ent != null) {
            p.hideEntity(pl, ent);
            o.shown.remove(p.getUniqueId());
        }
        pl.actionProgress(p, "inspect", 1, sg -> sg.targets.equalsIgnoreCase(o.id));
        pl.achievements.onInspect(p);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDamage(EntityDamageEvent e) {
        if (objOf(e.getEntity()) != null) {
            e.setCancelled(true);
        }
    }

    // ============================================================ editor

    private Obj create(Player p, String name) {
        String base = QuestNPC.slug(name);
        String id = base;
        int n = 2;
        while (objs.containsKey(id)) {
            id = base + "-" + n++;
        }
        Obj o = new Obj();
        o.id = id;
        o.name = name;
        o.loc = p.getLocation().clone();
        objs.put(id, o);
        dirty = true;
        return o;
    }

    void openList(Player p) {
        List<ActionButton> b = new ArrayList<>();
        b.add(pl.btn("&a+ Новий об'єкт / труп (де я стою)", v -> pl.sync(() -> openNew(p))));
        for (Obj o : objs.values()) {
            b.add(pl.btn("&f" + o.name + " &8(" + o.id + ")" + (o.quest.isBlank() ? "" : " &d[" + o.quest + "]"),
                    v -> pl.sync(() -> openEditor(p, o))));
        }
        pl.showMenu(p, "&5Квестові об'єкти", "Об'єкт бачать лише гравці з активним квестом. Кожен забирає предмет один раз за проходження квесту.",
                List.of(), b, null);
    }

    private void openNew(Player p) {
        List<DialogInput> in = List.of(pl.line("oname", "Назва (напр. &7Тіло розвідника)", "&7Тіло розвідника", 80));
        pl.showMenu(p, "&aНовий об'єкт", "Об'єкт з'явиться там, де ти стоїш.", in, List.of(
                pl.btn("&aСтворити", v -> pl.sync(() -> {
                    Obj o = create(p, QuestNPC.clean(v.apply("oname"), "Тіло"));
                    save();
                    spawnEntity(o);
                    openEditor(p, o);
                }))), () -> openList(p));
    }

    private boolean apply(Player p, Obj o, java.util.function.Function<String, String> v) {
        String look = QuestNPC.clean(v.apply("olook"), o.look).toLowerCase(Locale.ROOT);
        if (!look.equals("corpse") && !look.equals("prop")) {
            p.sendMessage(pl.text("&cВигляд: corpse (лежить тіло) або prop (предмет/блок на підставці)."));
            return false;
        }
        String head = QuestNPC.clean(v.apply("ohead"), o.head).toUpperCase(Locale.ROOT);
        if (Material.matchMaterial(head) == null) {
            p.sendMessage(pl.text("&cНевідомий матеріал голови: " + head));
            return false;
        }
        String q = QuestNPC.clean(v.apply("oquest"), "").toLowerCase(Locale.ROOT);
        if (!q.isEmpty() && !pl.hasQuest(q)) {
            p.sendMessage(pl.text("&eУвага: квесту «" + q + "» ще немає."));
        }
        o.name = QuestNPC.clean(v.apply("oname"), o.name);
        o.look = look;
        o.head = head;
        o.skin = QuestNPC.clean(v.apply("oskin"), "");
        o.quest = q;
        o.text = QuestNPC.clean(v.apply("otext"), "");
        try {
            o.amount = Math.max(1, Integer.parseInt(QuestNPC.clean(v.apply("oamount"), "1")));
        } catch (NumberFormatException ex) {
            o.amount = 1;
        }
        dirty = true;
        removeEntity(o);
        spawnEntity(o);
        return true;
    }

    void openEditor(Player p, Obj o) {
        List<DialogInput> in = new ArrayList<>();
        in.add(pl.line("oname", "Назва над об'єктом", o.name, 80));
        in.add(pl.line("olook", "Вигляд: corpse (труп) / prop (підставка з предметом)", o.look, 10));
        in.add(pl.line("ohead", "Голова: PLAYER_HEAD, SKELETON_SKULL, CHEST, BARREL...", o.head, 40));
        in.add(pl.line("oskin", "Скін голови (нік гравця, для PLAYER_HEAD)", o.skin, 16));
        in.add(pl.line("oquest", "Id квесту, при якому видно об'єкт", o.quest, 40));
        in.add(pl.block("otext", "Текст при огляді (порожньо = без тексту)", o.text, 300));
        in.add(pl.line("oamount", "Скільки предметів видати", String.valueOf(o.amount), 4));
        List<ActionButton> b = new ArrayList<>();
        b.add(pl.btn("&aЗберегти", v -> pl.sync(() -> {
            if (apply(p, o, v)) {
                save();
                p.sendMessage(pl.text("&aЗбережено."));
            }
            openEditor(p, o);
        })));
        String cur = "&8немає";
        if (!o.stack.isBlank()) {
            try {
                cur = "&f" + pl.itemNameStr(pl.decode(o.stack));
            } catch (RuntimeException ex) {
                cur = "&cпошкоджено";
            }
        }
        b.add(pl.btn("Предмет-знахідка: " + cur + " &7(вікно)", v -> pl.sync(() -> {
            apply(p, o, v);
            openItemWindow(p, o);
        })));
        b.add(pl.btn("Перенести сюди (де я стою)", v -> pl.sync(() -> {
            apply(p, o, v);
            o.loc = p.getLocation().clone();
            removeEntity(o);
            spawnEntity(o);
            save();
            openEditor(p, o);
        })));
        b.add(pl.btn("Скинути «вже забрали»", v -> pl.sync(() -> {
            apply(p, o, v);
            o.taken.clear();
            save();
            p.sendMessage(pl.text("&aТепер усі з активним квестом знову можуть забрати предмет."));
            openEditor(p, o);
        })));
        b.add(pl.btn("&eТелепортуватись", v -> pl.sync(() -> p.teleportAsync(o.loc))));
        b.add(pl.btn("&cВидалити", v -> pl.sync(() -> {
            removeEntity(o);
            objs.remove(o.id);
            save();
            openList(p);
        })));
        pl.showMenu(p, "&5Об'єкт: " + o.id,
                "Етап квесту «Оглянути об'єкт» зараховується, коли гравець клацає по ньому ПКМ. Id цього об'єкта: " + o.id,
                in, b, () -> openList(p));
    }

    static final class ItemWin implements org.bukkit.inventory.InventoryHolder {
        final Obj obj;
        org.bukkit.inventory.Inventory inv;

        ItemWin(Obj o) {
            this.obj = o;
        }

        public org.bukkit.inventory.Inventory getInventory() {
            return this.inv;
        }
    }

    private void openItemWindow(Player p, Obj o) {
        ItemWin w = new ItemWin(o);
        org.bukkit.inventory.Inventory inv = Bukkit.createInventory(w, 9, pl.text("&5Предмет-знахідка"));
        w.inv = inv;
        if (!o.stack.isBlank()) {
            try {
                ItemStack it = pl.decode(o.stack);
                it.setAmount(Math.max(1, Math.min(o.amount, it.getMaxStackSize())));
                inv.setItem(4, it);
            } catch (RuntimeException ignored) {
            }
        }
        p.openInventory(inv);
        p.sendMessage(pl.text("&7Поклади у вікно предмет, який гравець знайде (з назвою й зачаруваннями теж). Порожнє вікно = без предмета. Закрий вікно, щоб зберегти."));
    }

    @EventHandler
    public void onItemWinClose(org.bukkit.event.inventory.InventoryCloseEvent e) {
        if (!(e.getInventory().getHolder() instanceof ItemWin w)) {
            return;
        }
        ItemStack found = null;
        for (ItemStack it : e.getInventory().getContents()) {
            if (it != null && !it.getType().isAir()) {
                found = it;
                break;
            }
        }
        if (found == null) {
            w.obj.stack = "";
        } else {
            ItemStack one = found.clone();
            one.setAmount(1);
            w.obj.stack = pl.encode(one);
            w.obj.amount = found.getAmount();
        }
        save();
        if (e.getPlayer() instanceof Player p) {
            p.sendMessage(pl.text(found == null ? "&7Предмет прибрано." : "&aПредмет збережено: &f" + pl.itemNameStr(found) + " x" + found.getAmount()));
            Bukkit.getScheduler().runTask(pl, () -> {
                if (p.isOnline()) {
                    openEditor(p, w.obj);
                }
            });
        }
    }

    boolean command(CommandSender s, String[] a) {
        if (!a[0].equalsIgnoreCase("objects") && !a[0].equalsIgnoreCase("corpses")) {
            return false;
        }
        if (!(s instanceof Player p)) {
            s.sendMessage("Тільки для гравців.");
            return true;
        }
        if (a.length >= 2 && a[1].equalsIgnoreCase("clean")) {
            double r = 64.0;
            if (a.length >= 3) {
                try {
                    r = Math.max(1.0, Math.min(300.0, Double.parseDouble(a[2])));
                } catch (NumberFormatException ignored) {
                }
            }
            int n = 0;
            for (Entity e : p.getWorld().getNearbyEntities(p.getLocation(), r, r, r)) {
                if (isOrphan(e)) {
                    e.remove();
                    n++;
                }
            }
            p.sendMessage(pl.text("&aПрибрано «осиротілих» об'єктів у радіусі " + (int) r + " блоків: &f" + n));
            return true;
        }
        openList(p);
        return true;
    }

    /** Підставка квестового об'єкта, якої немає у списку (залишок від видаленого або загубленого об'єкта). */
    private boolean isOrphan(Entity e) {
        if (!(e instanceof org.bukkit.entity.ArmorStand)) {
            return false;
        }
        String id = e.getPersistentDataContainer().get(keyObj, PersistentDataType.STRING);
        if (id == null) {
            return false;
        }
        Obj o = objs.get(id);
        return o == null || o.entity == null || !o.entity.equals(e.getUniqueId());
    }

    @EventHandler
    public void onEntitiesLoad(org.bukkit.event.world.EntitiesLoadEvent e) {
        for (Entity en : e.getEntities()) {
            if (isOrphan(en)) {
                en.remove();
            }
        }
    }

    List<String> ids() {
        return new ArrayList<>(objs.keySet());
    }
}
