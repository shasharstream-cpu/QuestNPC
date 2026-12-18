package ua.questnpc;

import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.ShapelessRecipe;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Кастомні предмети, сети броні й рецепти крафту. Усе налаштовується в грі (/mizkoprav і перо Мізкоправ),
 * зберігається в items.yml.
 */
final class CustomItems implements Listener {

    static final String[] SLOT_NAMES = {"Шолом", "Нагрудник", "Штани", "Черевики"};
    private static final String[] SLOT_KEYS = {"helmet", "chestplate", "leggings", "boots"};
    private static final Material[] BASE = {Material.IRON_HELMET, Material.IRON_CHESTPLATE, Material.IRON_LEGGINGS, Material.IRON_BOOTS};
    private static final Material[] LEATHER_BASE = {Material.LEATHER_HELMET, Material.LEATHER_CHESTPLATE, Material.LEATHER_LEGGINGS, Material.LEATHER_BOOTS};
    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    private static final EquipmentSlotGroup[] GROUPS = {EquipmentSlotGroup.HEAD, EquipmentSlotGroup.CHEST, EquipmentSlotGroup.LEGS, EquipmentSlotGroup.FEET};
    /** вигляд на тілі -> (id equipment-asset, префікс моделі іконки) */
    private static final Map<String, String[]> VISUALS = new LinkedHashMap<>();

    static {
        VISUALS.put("netherite", new String[]{"netherite", "netherite"});
        VISUALS.put("diamond", new String[]{"diamond", "diamond"});
        VISUALS.put("gold", new String[]{"gold", "golden"});
        VISUALS.put("iron", new String[]{"iron", "iron"});
        VISUALS.put("chainmail", new String[]{"chainmail", "chainmail"});
        VISUALS.put("leather", new String[]{"leather", "leather"});
    }

    static final class Item {
        String id;
        String name;
        String material = "IRON_SWORD";
        List<String> lore = new ArrayList<>();
        String model = "";
        int durability;
        boolean glow;
        List<String> holdEffects = new ArrayList<>();
        /** v0.16.0: здібності в руці, бонус шкоди по цілях, заборона зачарування. */
        List<String> perks = new ArrayList<>();
        List<String> bonus = new ArrayList<>();
        boolean noEnchant;
        /** v0.21.0: заряджена зброя: скільки шкоди треба завдати (0 = звичайна зброя) і унікальний удар «тип:шкода». */
        int charge;
        String strike = "shockwave:8";
    }

    static final class ArmorSet {
        String id;
        String name;
        String visual = "netherite";
        int[] prot = {2, 6, 5, 2};
        int[] dur = {55, 80, 75, 65};
        double toughness;
        double knockback;
        String particle = "";
        int pcount = 6;
        List<String> effects = new ArrayList<>();
        /** v0.15.0: «скалкові» особливості. */
        String color = "";
        boolean silent;
        boolean echo;
        int darkLight = 15;
        int sense;
        /** v0.15.0: скриптовані здібності: «ТРИГЕР|дія[:параметри]|шанс%|перезарядка_с». */
        List<String> perks = new ArrayList<>();
        /** v0.16.0: зменшення шкоди від цілей «ЦІЛЬ|число» і заборона зачарування. */
        List<String> guard = new ArrayList<>();
        boolean noEnchant;
    }

    static final class Rec {
        String id;
        boolean shapeless;
        final String[] grid = new String[9];
        String result = "";
        int amount = 1;

        Rec() {
            java.util.Arrays.fill(grid, "");
        }
    }

    private final QuestNPC pl;
    private final NamespacedKey keyItem;
    private final NamespacedKey keyBag;
    private final NamespacedKey keyBagData;
    private final NamespacedKey keyBagIds;
    private final NamespacedKey keySet;
    private final NamespacedKey keyChargeMax;
    private final NamespacedKey keyStrike;

    /** v0.21.0: унікальні удари зарядженої зброї (виконує аддон QuestGlyphs). */
    static final Map<String, String> STRIKES = new java.util.LinkedHashMap<>();

    static {
        STRIKES.put("shockwave", "Ударна хвиля");
        STRIKES.put("fire", "Вогняний розтин");
        STRIKES.put("chain", "Ланцюг блискавок");
        STRIKES.put("blood", "Кривавий випад");
        STRIKES.put("dash", "Ривок-проріз");
    }

    static String strikeName(String strike) {
        String k = strike == null ? "" : strike.split(":")[0].trim().toLowerCase(Locale.ROOT);
        return STRIKES.getOrDefault(k, k);
    }

    static boolean validStrike(String strike) {
        String[] a = strike.split(":");
        if (!STRIKES.containsKey(a[0].trim())) {
            return false;
        }
        if (a.length > 1) {
            try {
                return Double.parseDouble(a[1].trim()) > 0;
            } catch (NumberFormatException ex) {
                return false;
            }
        }
        return true;
    }
    final Map<String, Item> items = new LinkedHashMap<>();
    final Map<String, ArmorSet> sets = new LinkedHashMap<>();
    final Map<String, Rec> recipes = new LinkedHashMap<>();
    private final File file;

    CustomItems(QuestNPC plugin) {
        this.pl = plugin;
        this.keyItem = new NamespacedKey(plugin, "custom_item");
        this.keyBag = new NamespacedKey(plugin, "amulet_bag");
        this.keyBagData = new NamespacedKey(plugin, "amulet_bag_data");
        this.keyBagIds = new NamespacedKey(plugin, "amulet_bag_ids");
        this.keySet = new NamespacedKey(plugin, "armor_set");
        this.keyChargeMax = new NamespacedKey(plugin, "charge_max");
        this.keyStrike = new NamespacedKey(plugin, "strike");
        this.file = new File(plugin.getDataFolder(), "items.yml");
    }

    void start() {
        load();
        for (Rec r : recipes.values()) {
            register(r);
        }
        Bukkit.getPluginManager().registerEvents(this, pl);
        Bukkit.getScheduler().runTaskTimer(pl, this::tick, 40L, 10L);
    }

    void stop() {
        for (Rec r : recipes.values()) {
            Bukkit.removeRecipe(recipeKey(r));
        }
    }

    // ============================================================ helpers

    private static int intOf(String s, int def) {
        try {
            return Integer.parseInt(s.trim());
        } catch (RuntimeException ex) {
            return def;
        }
    }

    private static double dbl(String s, double def) {
        try {
            return Double.parseDouble(s.trim().replace(',', '.'));
        } catch (RuntimeException ex) {
            return def;
        }
    }

    private static String join4(int[] a) {
        return a[0] + "," + a[1] + "," + a[2] + "," + a[3];
    }

    private static int[] parse4(String raw, int[] def) {
        String[] p = raw.split("[,; ]+");
        if (p.length != 4) {
            return null;
        }
        int[] out = new int[4];
        for (int i = 0; i < 4; i++) {
            try {
                out[i] = Math.max(0, Integer.parseInt(p[i].trim()));
            } catch (NumberFormatException ex) {
                return null;
            }
        }
        return out;
    }

    private String slug(String name, Map<String, ?> taken, String fallback) {
        String base = QuestNPC.slug(name);
        if (base.isEmpty()) {
            base = fallback;
        }
        String id = base;
        int n = 2;
        while (taken.containsKey(id) || items.containsKey(id) || sets.containsKey(id) || recipes.containsKey(id)) {
            id = base + "-" + n++;
        }
        return id;
    }

    /** Перевіряє рядки «ЕФЕКТ:рівень»; повертає перший невідомий ефект або null. */
    private String badEffect(List<String> lines) {
        for (String l : lines) {
            String name = l.split(":")[0].trim();
            if (!name.isEmpty() && Creatures.effectType(name) == null) {
                return name;
            }
        }
        return null;
    }

    // ============================================================ скалкові особливості (v0.15.0)

    private ArmorSet fullSetOf(Player p) {
        ItemStack[] arm = p.getInventory().getArmorContents();
        if (arm.length != 4) {
            return null;
        }
        String sid = null;
        for (ItemStack it : arm) {
            String s = setOf(it);
            if (s == null || (sid != null && !sid.equals(s))) {
                return null;
            }
            sid = s;
        }
        return sid == null ? null : sets.get(sid);
    }

    private boolean anySet(boolean silentOnly) {
        for (ArmorSet a : sets.values()) {
            if (silentOnly ? a.silent : a.echo) {
                return true;
            }
        }
        return false;
    }

    /** Тиха хода: гравець у повному сеті не створює вібрацій для скалкових датчиків і вардена. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onGameEvent(org.bukkit.event.world.GenericGameEvent e) {
        if (!(e.getEntity() instanceof Player p) || !anySet(true)) {
            return;
        }
        ArmorSet a = fullSetOf(p);
        if (a != null && a.silent) {
            e.setCancelled(true);
        }
    }

    /** Відлуння: удар по гравцеві в повному сеті інколи відкидає нападника хвилею скалку. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEchoHit(org.bukkit.event.entity.EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player p) || !(e.getDamager() instanceof org.bukkit.entity.LivingEntity att) || !anySet(false)) {
            return;
        }
        ArmorSet a = fullSetOf(p);
        if (a == null || !a.echo) {
            return;
        }
        long now = System.currentTimeMillis();
        Long ready = echoReady.get(p.getUniqueId());
        if (ready != null && now < ready || java.util.concurrent.ThreadLocalRandom.current().nextInt(100) >= 30) {
            return;
        }
        echoReady.put(p.getUniqueId(), now + 6000L);
        org.bukkit.util.Vector away = att.getLocation().toVector().subtract(p.getLocation().toVector()).setY(0);
        if (away.lengthSquared() < 0.01) {
            away = new org.bukkit.util.Vector(0, 0, 1);
        }
        att.setVelocity(away.normalize().multiply(1.3).setY(0.45));
        Particle shock = Particle.valueOf("SCULK_CHARGE_POP");
        p.getWorld().spawnParticle(shock, p.getLocation().add(0, 1.0, 0), 25, 0.8, 0.6, 0.8, 0.02);
        p.getWorld().playSound(p.getLocation(), org.bukkit.Sound.ENTITY_WARDEN_SONIC_BOOM, 0.6f, 1.6f);
        p.sendActionBar(pl.text("&3Відлуння!"));
    }

    /** Чуйність: поблизу істот гравець бачить відблиски вібрацій і чує біття серця вардена. */
    private void sense(Player p, ArmorSet a) {
        double r = a.sense;
        int count = 0;
        double nearest = r * r;
        for (org.bukkit.entity.Entity en : p.getNearbyEntities(r, r / 2.0, r)) {
            if (!(en instanceof org.bukkit.entity.Monster m)) {
                continue;
            }
            count++;
            nearest = Math.min(nearest, m.getLocation().distanceSquared(p.getLocation()));
            p.spawnParticle(Particle.valueOf("SCULK_SOUL"), m.getLocation().add(0, 0.2, 0), 2, 0.2, 0.1, 0.2, 0.01);
        }
        if (count > 0 && senseTick % 6 == 0) {
            float closeness = (float) (1.0 - Math.sqrt(nearest) / r);
            p.playSound(p.getLocation(), org.bukkit.Sound.ENTITY_WARDEN_HEARTBEAT, 0.3f + 0.7f * Math.max(0f, closeness), 1.0f);
        }
    }

    private void applyEffects(Player p, List<String> lines) {
        for (String l : lines) {
            String[] a = l.split(":");
            PotionEffectType t = Creatures.effectType(a[0].trim());
            if (t == null) {
                continue;
            }
            int amp = a.length > 1 ? Math.max(0, intOf(a[1], 1) - 1) : 0;
            p.addPotionEffect(new PotionEffect(t, 40, amp, true, false, false));
        }
    }

    // ============================================================ storage

    private void load() {
        items.clear();
        sets.clear();
        recipes.clear();
        if (!file.exists()) {
            return;
        }
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection is = y.getConfigurationSection("items");
        if (is != null) {
            for (String id : is.getKeys(false)) {
                ConfigurationSection s = is.getConfigurationSection(id);
                if (s == null) {
                    continue;
                }
                Item it = new Item();
                it.id = id;
                it.name = s.getString("name", id);
                it.material = s.getString("material", "IRON_SWORD");
                it.lore = new ArrayList<>(s.getStringList("lore"));
                it.model = s.getString("model", "");
                it.durability = s.getInt("durability", 0);
                it.glow = s.getBoolean("glow", false);
                it.holdEffects = new ArrayList<>(s.getStringList("hold-effects"));
                it.perks = new ArrayList<>(s.getStringList("perks"));
                it.bonus = new ArrayList<>(s.getStringList("bonus"));
                it.noEnchant = s.getBoolean("no-enchant", false);
                it.charge = Math.max(0, s.getInt("charge", 0));
                it.strike = s.getString("strike", "shockwave:8");
                items.put(id, it);
            }
        }
        ConfigurationSection ss = y.getConfigurationSection("sets");
        if (ss != null) {
            for (String id : ss.getKeys(false)) {
                ConfigurationSection s = ss.getConfigurationSection(id);
                if (s == null) {
                    continue;
                }
                ArmorSet a = new ArmorSet();
                a.id = id;
                a.name = s.getString("name", id);
                a.visual = s.getString("visual", "netherite");
                int[] pr = parse4(s.getString("protection", "2,6,5,2"), null);
                int[] du = parse4(s.getString("durability", "55,80,75,65"), null);
                if (pr != null) {
                    a.prot = pr;
                }
                if (du != null) {
                    a.dur = du;
                }
                a.toughness = s.getDouble("toughness", 0.0);
                a.knockback = s.getDouble("knockback-resistance", 0.0);
                a.particle = s.getString("particle", "");
                a.pcount = Math.max(1, s.getInt("particle-count", 6));
                a.effects = new ArrayList<>(s.getStringList("effects"));
                a.color = s.getString("color", "");
                a.silent = s.getBoolean("silent", false);
                a.echo = s.getBoolean("echo", false);
                a.darkLight = Math.max(0, Math.min(15, s.getInt("dark-light", 15)));
                a.sense = Math.max(0, Math.min(32, s.getInt("sense", 0)));
                a.perks = new ArrayList<>(s.getStringList("perks"));
                a.guard = new ArrayList<>(s.getStringList("guard"));
                a.noEnchant = s.getBoolean("no-enchant", false);
                sets.put(id, a);
            }
        }
        ConfigurationSection rs = y.getConfigurationSection("recipes");
        if (rs != null) {
            for (String id : rs.getKeys(false)) {
                ConfigurationSection s = rs.getConfigurationSection(id);
                if (s == null) {
                    continue;
                }
                Rec r = new Rec();
                r.id = id;
                r.shapeless = s.getBoolean("shapeless", false);
                List<String> g = s.getStringList("grid");
                for (int i = 0; i < 9 && i < g.size(); i++) {
                    r.grid[i] = g.get(i) == null ? "" : g.get(i);
                }
                r.result = s.getString("result", "");
                r.amount = Math.max(1, s.getInt("amount", 1));
                recipes.put(id, r);
            }
        }
    }

    void save() {
        YamlConfiguration y = new YamlConfiguration();
        for (Item it : items.values()) {
            String b = "items." + it.id + ".";
            y.set(b + "name", it.name);
            y.set(b + "material", it.material);
            y.set(b + "lore", it.lore);
            y.set(b + "model", it.model);
            y.set(b + "durability", it.durability);
            y.set(b + "glow", it.glow);
            y.set(b + "hold-effects", it.holdEffects);
            y.set(b + "perks", it.perks);
            y.set(b + "bonus", it.bonus);
            y.set(b + "no-enchant", it.noEnchant);
            y.set(b + "charge", it.charge);
            y.set(b + "strike", it.strike);
        }
        for (ArmorSet a : sets.values()) {
            String b = "sets." + a.id + ".";
            y.set(b + "name", a.name);
            y.set(b + "visual", a.visual);
            y.set(b + "protection", join4(a.prot));
            y.set(b + "durability", join4(a.dur));
            y.set(b + "toughness", a.toughness);
            y.set(b + "knockback-resistance", a.knockback);
            y.set(b + "particle", a.particle);
            y.set(b + "particle-count", a.pcount);
            y.set(b + "effects", a.effects);
            y.set(b + "color", a.color);
            y.set(b + "silent", a.silent);
            y.set(b + "echo", a.echo);
            y.set(b + "dark-light", a.darkLight);
            y.set(b + "sense", a.sense);
            y.set(b + "perks", a.perks);
            y.set(b + "guard", a.guard);
            y.set(b + "no-enchant", a.noEnchant);
        }
        for (Rec r : recipes.values()) {
            String b = "recipes." + r.id + ".";
            y.set(b + "shapeless", r.shapeless);
            y.set(b + "grid", List.of(r.grid));
            y.set(b + "result", r.result);
            y.set(b + "amount", r.amount);
        }
        try {
            y.save(file);
        } catch (IOException ex) {
            pl.getLogger().severe("Не вдалося зберегти items.yml: " + ex.getMessage());
        }
    }

    // ============================================================ item factories

    /** Створює предмет за id: звичайний кастомний або частина сету (id_helmet, id_chestplate, id_leggings, id_boots). */
    ItemStack make(String id) {
        if (id.equals(BAG_ID)) {
            return makeBag();
        }
        if (id.equals(NpcLife.STICK_ID) && pl.life != null) {
            return pl.life.makeStick();
        }
        Item it = items.get(id);
        if (it != null) {
            return makeItem(it);
        }
        for (ArmorSet s : sets.values()) {
            for (int i = 0; i < 4; i++) {
                if (id.equals(s.id + "_" + SLOT_KEYS[i])) {
                    return makePiece(s, i);
                }
            }
        }
        return null;
    }

    private ItemStack makeItem(Item d) {
        Material m = Material.matchMaterial(d.material);
        if (m == null || !m.isItem()) {
            m = Material.STICK;
        }
        ItemStack st = new ItemStack(m);
        ItemMeta meta = st.getItemMeta();
        meta.displayName(pl.text(d.name));
        List<Component> lore = new ArrayList<>();
        for (String l : d.lore) {
            lore.add(pl.text(l));
        }
        if (d.charge > 0) {
            lore.add(pl.text("&e⚡ Заряджена зброя: &7завдай " + d.charge + " шкоди, і відкриється"));
            lore.add(pl.text("&7удар &6" + strikeName(d.strike) + "&7. Бий у стрибку."));
        }
        if (!lore.isEmpty()) {
            meta.lore(lore);
        }
        if (!d.model.isBlank()) {
            NamespacedKey k = NamespacedKey.fromString(d.model.trim().toLowerCase(Locale.ROOT));
            if (k != null) {
                meta.setItemModel(k);
            }
        }
        if (d.durability > 0 && meta instanceof Damageable dm) {
            dm.setMaxDamage(d.durability);
        }
        if (d.glow) {
            meta.setEnchantmentGlintOverride(true);
        }
        meta.getPersistentDataContainer().set(keyItem, PersistentDataType.STRING, d.id);
        if (d.charge > 0) {
            // v0.21.0: дані для аддона QuestGlyphs, що веде заряд і унікальний удар
            meta.getPersistentDataContainer().set(keyChargeMax, PersistentDataType.INTEGER, d.charge);
            meta.getPersistentDataContainer().set(keyStrike, PersistentDataType.STRING, d.strike);
        }
        st.setItemMeta(meta);
        return st;
    }

    private ItemStack makePiece(ArmorSet s, int slot) {
        String[] vis = VISUALS.getOrDefault(s.visual, VISUALS.get("netherite"));
        boolean leather = s.visual.equals("leather");
        ItemStack st = new ItemStack(leather ? LEATHER_BASE[slot] : BASE[slot]);
        ItemMeta meta = st.getItemMeta();
        if (leather && meta instanceof org.bukkit.inventory.meta.LeatherArmorMeta lam && s.color.matches("#?[0-9a-fA-F]{6}")) {
            lam.setColor(org.bukkit.Color.fromRGB(Integer.parseInt(s.color.replace("#", ""), 16)));
        }
        meta.displayName(pl.text(s.name + " &7- " + SLOT_NAMES[slot]));
        meta.setItemModel(NamespacedKey.minecraft(vis[1] + "_" + SLOT_KEYS[slot]));
        var eq = meta.getEquippable();
        eq.setSlot(SLOTS[slot]);
        eq.setModel(NamespacedKey.minecraft(vis[0]));
        meta.setEquippable(eq);
        NamespacedKey base = new NamespacedKey(pl, s.id + "_" + SLOT_KEYS[slot]);
        meta.addAttributeModifier(Attribute.ARMOR, new AttributeModifier(new NamespacedKey(pl, base.getKey() + "_armor"),
                s.prot[slot], AttributeModifier.Operation.ADD_NUMBER, GROUPS[slot]));
        if (s.toughness > 0) {
            meta.addAttributeModifier(Attribute.ARMOR_TOUGHNESS, new AttributeModifier(new NamespacedKey(pl, base.getKey() + "_tough"),
                    s.toughness, AttributeModifier.Operation.ADD_NUMBER, GROUPS[slot]));
        }
        if (s.knockback > 0) {
            meta.addAttributeModifier(Attribute.KNOCKBACK_RESISTANCE, new AttributeModifier(new NamespacedKey(pl, base.getKey() + "_kb"),
                    s.knockback, AttributeModifier.Operation.ADD_NUMBER, GROUPS[slot]));
        }
        if (meta instanceof Damageable dm) {
            dm.setMaxDamage(Math.max(1, s.dur[slot]));
        }
        List<Component> lore = new ArrayList<>();
        lore.add(pl.text("&7Частина сету: &f" + s.name));
        if (!s.particle.isBlank() || !s.effects.isEmpty()) {
            lore.add(pl.text("&8Повний сет дає особливу силу."));
        }
        if (s.silent) {
            lore.add(pl.text("&3Тиха хода: &7скалк і вардени не чують тебе."));
        }
        if (s.echo) {
            lore.add(pl.text("&3Відлуння: &7удар по тобі інколи відкидає нападника."));
        }
        if (s.sense > 0) {
            lore.add(pl.text("&3Чуйність: &7відчуваєш істот поблизу (" + s.sense + " бл.)."));
        }
        if (s.darkLight < 15) {
            lore.add(pl.text("&3Сила темряви: &7сет оживає, коли світло не вище " + s.darkLight + "."));
        }
        meta.lore(lore);
        meta.getPersistentDataContainer().set(keyItem, PersistentDataType.STRING, s.id + "_" + SLOT_KEYS[slot]);
        meta.getPersistentDataContainer().set(keySet, PersistentDataType.STRING, s.id);
        st.setItemMeta(meta);
        return st;
    }

    void giveSet(Player p, ArmorSet s) {
        for (int i = 0; i < 4; i++) {
            p.getInventory().addItem(makePiece(s, i)).values().forEach(rest -> p.getWorld().dropItemNaturally(p.getLocation(), rest));
        }
    }

    List<String> ids() {
        List<String> out = new ArrayList<>(items.keySet());
        out.add(BAG_ID);
        out.add(NpcLife.STICK_ID);
        for (ArmorSet s : sets.values()) {
            for (String k : SLOT_KEYS) {
                out.add(s.id + "_" + k);
            }
            out.add(s.id + "_set");
        }
        return out;
    }

    /** /mizkoprav item <id>: повертає true, якщо id належить цьому модулю. */
    boolean give(Player target, String id, CommandSender s) {
        if (id.endsWith("_set")) {
            ArmorSet a = sets.get(id.substring(0, id.length() - 4));
            if (a != null) {
                giveSet(target, a);
                s.sendMessage("§aСет видано: " + a.id);
                return true;
            }
        }
        ItemStack it = make(id);
        if (it == null) {
            return false;
        }
        target.getInventory().addItem(it).values().forEach(rest -> target.getWorld().dropItemNaturally(target.getLocation(), rest));
        s.sendMessage("§aПредмет видано: " + id);
        return true;
    }

    // ============================================================ tick: частинки сету й ефекти предметів

    private String setOf(ItemStack it) {
        if (it == null || !it.hasItemMeta()) {
            return null;
        }
        return it.getItemMeta().getPersistentDataContainer().get(keySet, PersistentDataType.STRING);
    }

    private int senseTick;
    private final Map<java.util.UUID, Long> echoReady = new java.util.HashMap<>();

    private void tick() {
        senseTick++;
        for (Player p : Bukkit.getOnlinePlayers()) {
            ItemStack[] arm = p.getInventory().getArmorContents();
            String sid = null;
            boolean full = arm.length == 4;
            for (int i = 0; i < arm.length && full; i++) {
                String s = setOf(arm[i]);
                if (s == null || (sid != null && !sid.equals(s))) {
                    full = false;
                } else {
                    sid = s;
                }
            }
            if (full && sid != null) {
                ArmorSet a = sets.get(sid);
                if (a != null && p.getLocation().getBlock().getLightLevel() <= a.darkLight) {
                    if (!a.particle.isBlank()) {
                        try {
                            Particle pt = Particle.valueOf(a.particle.trim().toUpperCase(Locale.ROOT));
                            if (pt.getDataType() == Void.class) {
                                p.getWorld().spawnParticle(pt, p.getLocation().add(0, 1.0, 0), a.pcount, 0.35, 0.6, 0.35, 0.01);
                            }
                        } catch (IllegalArgumentException ignored) {
                        }
                    }
                    applyEffects(p, a.effects);
                }
            }
            if (full && sid != null && senseTick % 2 == 0) {
                ArmorSet sa = sets.get(sid);
                if (sa != null && sa.sense > 0) {
                    sense(p, sa);
                }
            }
            for (Item d : activeItems(p)) {
                if (!d.holdEffects.isEmpty()) {
                    applyEffects(p, d.holdEffects);
                }
            }
        }
    }

    private Item itemOf(ItemStack hand) {
        if (hand == null || !hand.hasItemMeta()) {
            return null;
        }
        String id = hand.getItemMeta().getPersistentDataContainer().get(keyItem, PersistentDataType.STRING);
        return id == null ? null : items.get(id);
    }

    // ============================================================ recipes

    private NamespacedKey recipeKey(Rec r) {
        return new NamespacedKey(pl, "r_" + r.id);
    }

    private RecipeChoice choice(String enc) {
        ItemStack it = pl.decode(enc);
        it.setAmount(1);
        return it.hasItemMeta() ? new RecipeChoice.ExactChoice(it) : new RecipeChoice.MaterialChoice(it.getType());
    }

    /** Реєструє рецепт у сервері; повертає false, якщо він некоректний. */
    boolean register(Rec r) {
        Bukkit.removeRecipe(recipeKey(r));
        if (r.result.isBlank()) {
            return false;
        }
        try {
            ItemStack out = pl.decode(r.result);
            out.setAmount(Math.max(1, r.amount));
            Recipe recipe;
            if (r.shapeless) {
                ShapelessRecipe sl = new ShapelessRecipe(recipeKey(r), out);
                int n = 0;
                for (String g : r.grid) {
                    if (!g.isBlank()) {
                        sl.addIngredient(choice(g));
                        n++;
                    }
                }
                if (n == 0) {
                    return false;
                }
                recipe = sl;
            } else {
                int r0 = 3, r1 = -1, c0 = 3, c1 = -1;
                for (int i = 0; i < 9; i++) {
                    if (!r.grid[i].isBlank()) {
                        r0 = Math.min(r0, i / 3);
                        r1 = Math.max(r1, i / 3);
                        c0 = Math.min(c0, i % 3);
                        c1 = Math.max(c1, i % 3);
                    }
                }
                if (r1 < 0) {
                    return false;
                }
                Map<String, Character> letters = new LinkedHashMap<>();
                String[] rows = new String[r1 - r0 + 1];
                for (int rr = r0; rr <= r1; rr++) {
                    StringBuilder sb = new StringBuilder();
                    for (int cc = c0; cc <= c1; cc++) {
                        String g = r.grid[rr * 3 + cc];
                        if (g.isBlank()) {
                            sb.append(' ');
                        } else {
                            Character ch = letters.get(g);
                            if (ch == null) {
                                ch = (char) ('A' + letters.size());
                                letters.put(g, ch);
                            }
                            sb.append(ch);
                        }
                    }
                    rows[rr - r0] = sb.toString();
                }
                ShapedRecipe sh = new ShapedRecipe(recipeKey(r), out);
                sh.shape(rows);
                for (Map.Entry<String, Character> en : letters.entrySet()) {
                    sh.setIngredient(en.getValue(), choice(en.getKey()));
                }
                recipe = sh;
            }
            return Bukkit.addRecipe(recipe);
        } catch (RuntimeException ex) {
            pl.getLogger().warning("Рецепт " + r.id + " не зареєстровано: " + ex.getMessage());
            return false;
        }
    }

    // ============================================================ editor: меню

    void openMenu(Player p) {
        List<ActionButton> b = new ArrayList<>();
        b.add(pl.btn("&a+ Новий предмет", v -> pl.sync(() -> openNewItem(p))));
        b.add(pl.btn("&a+ Новий сет броні", v -> pl.sync(() -> openNewSet(p))));
        b.add(pl.btn("&a+ Новий рецепт крафту", v -> pl.sync(() -> openNewRecipe(p))));
        for (Item it : items.values()) {
            b.add(pl.btn("&f" + it.name + " &8(предмет " + it.id + ")", v -> pl.sync(() -> openItem(p, it))));
        }
        for (ArmorSet s : sets.values()) {
            b.add(pl.btn("&b" + s.name + " &8(сет " + s.id + ")", v -> pl.sync(() -> openSet(p, s))));
        }
        for (Rec r : recipes.values()) {
            b.add(pl.btn("&e" + recipeLabel(r) + " &8(рецепт " + r.id + ")", v -> pl.sync(() -> openRecipe(p, r))));
        }
        pl.showMenu(p, "&dПредмети", "Предметів: " + items.size() + ", сетів: " + sets.size() + ", рецептів: " + recipes.size()
                + ". Видати предмет можна командою /mizkoprav item <id>.", List.of(), b, null);
    }

    private String recipeLabel(Rec r) {
        try {
            if (!r.result.isBlank()) {
                return pl.itemNameStr(pl.decode(r.result));
            }
        } catch (RuntimeException ignored) {
        }
        return "без результату";
    }

    // ---- предмети ----

    private void openNewItem(Player p) {
        pl.showMenu(p, "&aНовий предмет", "Решту налаштуєш у редакторі.",
                List.of(pl.line("iname", "Назва (напр. &6Меч Кур'єра)", "&6Новий предмет", 80)), List.of(
                        pl.btn("&aСтворити", v -> pl.sync(() -> {
                            Item it = new Item();
                            it.name = QuestNPC.clean(v.apply("iname"), "Предмет");
                            it.id = slug(it.name, items, "item");
                            items.put(it.id, it);
                            save();
                            openItem(p, it);
                        }))), () -> openMenu(p));
    }

    private boolean applyItem(Player p, Item it, Function<String, String> v) {
        Material m = Material.matchMaterial(QuestNPC.clean(v.apply("imat"), it.material));
        if (m == null || !m.isItem()) {
            p.sendMessage(pl.text("&cНевідомий матеріал. Приклади: IRON_SWORD, DIAMOND_PICKAXE, STICK."));
            return false;
        }
        String model = QuestNPC.clean(v.apply("imodel"), "").toLowerCase(Locale.ROOT);
        if (!model.isEmpty() && NamespacedKey.fromString(model) == null) {
            p.sendMessage(pl.text("&cМодель має вигляд простір:назва, напр. questnpc:courier_sword."));
            return false;
        }
        List<String> eff = new ArrayList<>(QuestNPC.lines(QuestNPC.clean(v.apply("ieff"), "")));
        String bad = badEffect(eff);
        if (bad != null) {
            p.sendMessage(pl.text("&cНевідомий ефект: &f" + bad + "&c. Напр. SPEED:2, STRENGTH:1, REGENERATION:1."));
            return false;
        }
        it.name = QuestNPC.clean(v.apply("iname"), it.name);
        it.material = m.name();
        it.lore = new ArrayList<>(QuestNPC.lines(QuestNPC.clean(v.apply("ilore"), "")));
        it.model = model;
        it.durability = Math.max(0, intOf(QuestNPC.clean(v.apply("idur"), "0"), 0));
        List<String> iperks = new ArrayList<>();
        for (String line : QuestNPC.lines(QuestNPC.clean(v.apply("iperks"), ""))) {
            String bp = badPerk(line);
            if (bp != null) {
                p.sendMessage(pl.text("&cЗдібність «" + line + "»: " + bp));
                return false;
            }
            iperks.add(line.trim());
        }
        List<String> ibonus = new ArrayList<>(QuestNPC.lines(QuestNPC.clean(v.apply("ibonus"), "")));
        String bb = badBonus(ibonus);
        if (bb != null) {
            p.sendMessage(pl.text("&cБонус шкоди " + bb));
            return false;
        }
        String strike = QuestNPC.clean(v.apply("istrike"), "shockwave:8").toLowerCase(Locale.ROOT);
        if (!validStrike(strike)) {
            p.sendMessage(pl.text("&cУдар має вигляд тип:шкода. Типи: " + String.join(", ", STRIKES.keySet()) + ". Напр. fire:8."));
            return false;
        }
        it.perks = iperks;
        it.bonus = ibonus;
        it.holdEffects = eff;
        it.charge = Math.max(0, intOf(QuestNPC.clean(v.apply("icharge"), "0"), 0));
        it.strike = strike;
        return true;
    }

    private void openItem(Player p, Item it) {
        List<DialogInput> in = new ArrayList<>();
        in.add(pl.line("iname", "Назва (кольори &, hex)", it.name, 80));
        in.add(pl.line("imat", "Основа: матеріал (IRON_SWORD, STICK, DIAMOND_PICKAXE...)", it.material, 40));
        in.add(pl.block("ilore", "Опис (по рядку)", String.join("\n", it.lore), 400));
        in.add(pl.line("imodel", "Модель з ресурс-паку (порожньо = звичайна), напр. questnpc:courier_sword", it.model, 80));
        in.add(pl.line("idur", "Міцність (0 = стандартна)", String.valueOf(it.durability), 6));
        in.add(pl.block("ieff", "Ефекти, поки предмет у руці (ЕФЕКТ:рівень, по рядку)", String.join("\n", it.holdEffects), 200));
        in.add(pl.block("ibonus", "Бонус шкоди по цілях, по рядку: ЦІЛЬ|число (UNDEAD|3 = +3 проти нежиті). Цілі: " + TARGET_HELP, String.join("\n", it.bonus), 400));
        in.add(pl.block("iperks", "Здібності, поки предмет у руці: ТРИГЕР|дія|шанс%|перезарядка_с (див. бібліотеку)", String.join("\n", it.perks), 800));
        in.add(pl.line("icharge", "Заряджена зброя (потрібен аддон QuestGlyphs): скільки шкоди треба завдати для заряду (0 = вимкнено)", String.valueOf(it.charge), 6));
        in.add(pl.line("istrike", "Унікальний удар тип:шкода. Типи: " + String.join(", ", STRIKES.keySet()), it.strike, 40));
        List<ActionButton> b = new ArrayList<>();
        b.add(pl.btn("&aЗберегти", v -> pl.sync(() -> {
            if (applyItem(p, it, v)) {
                save();
                p.sendMessage(pl.text("&aЗбережено. Видані раніше предмети не змінюються, видай новий."));
            }
            openItem(p, it);
        })));
        b.add(pl.btn("Сяйво (зачарований вигляд): " + (it.glow ? "&aтак" : "&cні"), v -> pl.sync(() -> {
            applyItem(p, it, v);
            it.glow = !it.glow;
            save();
            openItem(p, it);
        })));
        b.add(pl.btn("Заборона зачарування гравцями: " + (it.noEnchant ? "&aтак" : "&cні"), v -> pl.sync(() -> {
            applyItem(p, it, v);
            it.noEnchant = !it.noEnchant;
            save();
            openItem(p, it);
        })));
        b.add(pl.btn("&dБібліотека здібностей", v -> pl.sync(() -> {
            if (applyItem(p, it, v)) {
                save();
                openPerkLibrary(p, it.perks, () -> openItem(p, it));
            } else {
                openItem(p, it);
            }
        })));
        b.add(pl.btn("&eВидати собі", v -> pl.sync(() -> {
            if (applyItem(p, it, v)) {
                save();
                ItemStack st = makeItem(it);
                p.getInventory().addItem(st).values().forEach(rest -> p.getWorld().dropItemNaturally(p.getLocation(), rest));
            }
            openItem(p, it);
        })));
        b.add(pl.btn("&cВидалити", v -> pl.sync(() -> {
            items.remove(it.id);
            save();
            openMenu(p);
        })));
        pl.showMenu(p, "&dПредмет: " + it.id, "id для команди: " + it.id
                + ". Щоб дати предмет у нагороду за квест, видай його собі й поклади у вікно нагороди в редакторі квесту.", in, b, () -> openMenu(p));
    }

    // ============================================================ шаблони й здібності (v0.15.0)

    private record Tpl(String name, String desc, String visual, String color, String prot, String dur, double tough, double kb,
                       String particle, int count, String effects, int dark, int sense, boolean silent, boolean echo, String perks) {
    }

    private static final List<Tpl> TEMPLATES = List.of(
        new Tpl("&#1b6f7eСкалкова броня", "Живе в темряві: нічний зір, чуйність, тиха хода, відлуння удару й випадкове «дістанься мені нікому».",
            "leather", "#0d4a52", "2,4,3,2", "77,76,74,75", 0, 0.05, "SCULK_SOUL", 2, "NIGHT_VISION:1", 4, 12, true, true,
            "HURT|teleport:8|20|10"),
        new Tpl("&cВогняна броня", "Вогнестійкість, палаючі нападники й вогняні іскри.",
            "leather", "#b3340f", "2,5,4,2", "110,160,150,130", 0, 0, "FLAME", 3, "FIRE_RESISTANCE:1", 15, 0, false, false,
            "HIT|ignite:5|40|3\nATTACK|ignite:4|20|4"),
        new Tpl("&bКрижана броня", "Сповільнює тих, хто б'є, і тих, кого б'єш.",
            "leather", "#8fd3ff", "2,5,4,2", "110,160,150,130", 0, 0.05, "SNOWFLAKE", 4, "", 15, 0, false, false,
            "HIT|foe_effect:SLOWNESS:2:3|35|4\nATTACK|foe_effect:SLOWNESS:3:3|25|5"),
        new Tpl("&8Тіньова броня", "Ухилення, ривки й швидкість у напівтемряві.",
            "leather", "#1a1a22", "2,4,3,2", "90,120,110,100", 0, 0, "LARGE_SMOKE", 3, "SPEED:1", 7, 0, true, false,
            "HURT|dodge|15|3\nATTACK|dash:0.8|20|4"),
        new Tpl("&2Лісова броня", "Лікує в скруті й додає швидкості.",
            "leather", "#3f7d2a", "2,5,3,2", "100,140,130,115", 0, 0, "HAPPY_VILLAGER", 3, "SPEED:1", 15, 0, false, false,
            "LOWHP|heal:8|100|90\nLOWHP|effect:RESISTANCE:2:6|100|90"),
        new Tpl("&6Золота лихоманка", "Блискуча броня: удача, поглинання після вбивств.",
            "gold", "", "2,5,3,2", "77,112,105,91", 0, 0, "END_ROD", 3, "LUCK:1", 15, 0, false, false,
            "KILL|absorb:4|100|0\nKILL|effect:SPEED:2:6|100|0"),
        new Tpl("&eГрозова броня", "Блискавка у відповідь і стрімкі удари.",
            "iron", "", "2,6,5,2", "165,240,225,195", 0, 0.05, "ELECTRIC_SPARK", 3, "", 15, 0, false, false,
            "HIT|lightning:6|15|8\nATTACK|dash:0.7|15|5")
    );

    private void applyTemplate(ArmorSet s, Tpl t) {
        s.visual = t.visual();
        s.color = t.color();
        int[] pr = parse4(t.prot(), null);
        int[] du = parse4(t.dur(), null);
        if (pr != null) {
            s.prot = pr;
        }
        if (du != null) {
            s.dur = du;
        }
        s.toughness = t.tough();
        s.knockback = t.kb();
        s.particle = t.particle();
        s.pcount = t.count();
        s.effects = t.effects().isEmpty() ? new ArrayList<>() : new ArrayList<>(List.of(t.effects().split("\n")));
        s.darkLight = t.dark();
        s.sense = t.sense();
        s.silent = t.silent();
        s.echo = t.echo();
        s.perks = t.perks().isEmpty() ? new ArrayList<>() : new ArrayList<>(List.of(t.perks().split("\n")));
    }

    /** Шаблони: s == null створює новий сет, інакше перезаписує налаштування наявного. */
    private void openTemplates(Player p, ArmorSet s) {
        List<ActionButton> b = new ArrayList<>();
        StringBuilder body = new StringBuilder(s == null ? "Обери шаблон: з нього буде створено новий сет.\n" : "Шаблон перезапише вигляд, захист, ефекти й здібності цього сету (назва лишиться).\n");
        for (Tpl t : TEMPLATES) {
            body.append("\n").append(t.name()).append("&r: &7").append(t.desc());
            b.add(pl.btn(t.name(), v -> pl.sync(() -> {
                ArmorSet target = s;
                if (target == null) {
                    target = new ArmorSet();
                    target.name = t.name();
                    target.id = slug(t.name(), sets, "set");
                    sets.put(target.id, target);
                }
                applyTemplate(target, t);
                save();
                p.sendMessage(pl.text("&aШаблон застосовано. Видані раніше частини не змінюються, видай нові."));
                openSet(p, target);
            })));
        }
        pl.showMenu(p, "&6Шаблони сетів", body.toString(), List.of(), b, () -> {
            if (s == null) {
                openNewSet(p);
            } else {
                openSet(p, s);
            }
        });
    }

    private record PerkLib(String name, String desc, String line) {
    }

    private static final List<PerkLib> PERK_LIB = List.of(
        new PerkLib("Дістанься мені нікому", "при ударі з шансом 25% телепортує на 8 блоків убік", "HURT|teleport:8|25|8"),
        new PerkLib("Ухилення", "з шансом 12% повністю уникає удару", "HURT|dodge|12|3"),
        new PerkLib("Шипи", "відкидає нападника", "HIT|push:1.4|40|4"),
        new PerkLib("Грім у відповідь", "блискавка в нападника", "HIT|lightning:6|15|8"),
        new PerkLib("Вогняна помста", "підпалює нападника на 5 с", "HIT|ignite:5|40|3"),
        new PerkLib("Кривава спрага", "лікує 2 здоров'я при ударі", "ATTACK|heal:2|25|2"),
        new PerkLib("Стрімкий удар", "ривок уперед при ударі", "ATTACK|dash:0.8|20|4"),
        new PerkLib("Паралізуючий укус", "сповільнює ціль", "ATTACK|foe_effect:SLOWNESS:3:3|25|5"),
        new PerkLib("Остання надія", "при малому здоров'ї лікує 8", "LOWHP|heal:8|100|90"),
        new PerkLib("Щит страху", "при малому здоров'ї стійкість II на 6 с", "LOWHP|effect:RESISTANCE:2:6|100|90"),
        new PerkLib("Полювання", "після вбивства швидкість II і 2 серця поглинання", "KILL|effect:SPEED:2:6|100|0\nKILL|absorb:4|100|0")
    );

    private void openPerkLibrary(Player p, List<String> perks, Runnable back) {
        List<ActionButton> b = new ArrayList<>();
        for (PerkLib pk : PERK_LIB) {
            b.add(pl.btn("&f" + pk.name() + " &8- &7" + pk.desc(), v -> pl.sync(() -> {
                for (String line : pk.line().split("\n")) {
                    if (!perks.contains(line)) {
                        perks.add(line);
                    }
                }
                save();
                p.sendMessage(pl.text("&aДодано: &f" + pk.name() + ". &7Видай нові частини чи предмет, щоб діяло."));
                openPerkLibrary(p, perks, back);
            })));
        }
        b.add(pl.btn("&cОчистити всі здібності", v -> pl.sync(() -> {
            perks.clear();
            save();
            openPerkLibrary(p, perks, back);
        })));
        pl.showMenu(p, "&dБібліотека здібностей", "Поточні здібності: " + (perks.isEmpty() ? "немає" : perks.size()) + ". Натисни, щоб додати. Шанс і перезарядку можна змінити в полі «Здібності» редактора.", List.of(), b, back);
    }

    private static final java.util.Set<String> TRIGGERS = java.util.Set.of("HURT", "HIT", "ATTACK", "KILL", "LOWHP");
    private static final java.util.Set<String> ACTIONS = java.util.Set.of("teleport", "dodge", "heal", "effect", "foe_effect", "push", "lightning", "ignite", "absorb", "dash", "cmd");

    /** Повертає опис помилки в рядку здібності або null, якщо все гаразд. */
    private String badPerk(String line) {
        String[] part = line.split("\\|", 4);
        if (part.length < 2) {
            return "формат ТРИГЕР|дія|шанс%|перезарядка.";
        }
        if (!TRIGGERS.contains(part[0].trim().toUpperCase(Locale.ROOT))) {
            return "тригер має бути HURT, HIT, ATTACK, KILL або LOWHP.";
        }
        String act = part[1].trim();
        String head = act.split(":", 2)[0].toLowerCase(Locale.ROOT);
        if (!ACTIONS.contains(head)) {
            return "невідома дія. Є: " + String.join(", ", ACTIONS) + ".";
        }
        if (head.equals("dodge") && !part[0].trim().equalsIgnoreCase("HURT")) {
            return "ухилення (dodge) працює лише з тригером HURT.";
        }
        if ((head.equals("push") || head.equals("lightning") || head.equals("ignite") || head.equals("foe_effect"))
            && !(part[0].trim().equalsIgnoreCase("HIT") || part[0].trim().equalsIgnoreCase("ATTACK") || part[0].trim().equalsIgnoreCase("KILL"))) {
            return "ця дія діє на іншу істоту, тож потрібен тригер HIT, ATTACK або KILL.";
        }
        if (head.equals("effect") || head.equals("foe_effect")) {
            String[] ef = act.split(":");
            if (ef.length < 2 || Creatures.effectType(ef[1].trim()) == null) {
                return "невідомий ефект (приклад: effect:SPEED:2:6).";
            }
        }
        try {
            if (part.length > 2 && !part[2].isBlank()) {
                int ch = Integer.parseInt(part[2].trim());
                if (ch < 1 || ch > 100) {
                    return "шанс має бути 1-100.";
                }
            }
            if (part.length > 3 && !part[3].isBlank()) {
                Integer.parseInt(part[3].trim());
            }
        } catch (NumberFormatException ex) {
            return "шанс і перезарядка мають бути цілими числами.";
        }
        return null;
    }

    private final Map<java.util.UUID, Map<String, Long>> perkReady = new java.util.HashMap<>();

    private boolean anyPerks() {
        for (ArmorSet a : sets.values()) {
            if (!a.perks.isEmpty()) {
                return true;
            }
        }
        for (Item it : items.values()) {
            if (!it.perks.isEmpty()) {
                return true;
            }
        }
        return false;
    }

    /** Усі здібності гравця: повного сету на ньому й предмета в основній руці. */
    private List<String> perksOf(Player p) {
        List<String> out = new ArrayList<>();
        ArmorSet a = fullSetOf(p);
        if (a != null) {
            out.addAll(a.perks);
        }
        for (Item d : activeItems(p)) {
            out.addAll(d.perks);
        }
        return out;
    }

    /** Предмети, що зараз діють: в обох руках і всередині сумок для амулетів. Без повторів. */
    private java.util.Set<Item> activeItems(Player p) {
        java.util.Set<Item> out = new java.util.LinkedHashSet<>();
        Item m = itemOf(p.getInventory().getItemInMainHand());
        if (m != null) {
            out.add(m);
        }
        Item o = itemOf(p.getInventory().getItemInOffHand());
        if (o != null) {
            out.add(o);
        }
        out.addAll(bagItems(p));
        return out;
    }

    private Item heldItem(Player p) {
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (!hand.hasItemMeta()) {
            return null;
        }
        String id = hand.getItemMeta().getPersistentDataContainer().get(keyItem, PersistentDataType.STRING);
        return id == null ? null : items.get(id);
    }

    private void runPerks(Player p, List<String> perks, String trigger, org.bukkit.entity.Entity other, org.bukkit.event.Cancellable ev) {
        long now = System.currentTimeMillis();
        for (String line : perks) {
            String[] part = line.split("\\|", 4);
            if (part.length < 2 || !part[0].trim().equalsIgnoreCase(trigger)) {
                continue;
            }
            int chance = 100;
            int cd = 0;
            try {
                if (part.length > 2 && !part[2].isBlank()) {
                    chance = Integer.parseInt(part[2].trim());
                }
                if (part.length > 3 && !part[3].isBlank()) {
                    cd = Integer.parseInt(part[3].trim());
                }
            } catch (NumberFormatException ex) {
                continue;
            }
            Map<String, Long> m = perkReady.computeIfAbsent(p.getUniqueId(), k -> new java.util.HashMap<>());
            Long ready = m.get(line);
            if (ready != null && now < ready) {
                continue;
            }
            if (java.util.concurrent.ThreadLocalRandom.current().nextInt(100) >= chance) {
                continue;
            }
            m.put(line, now + cd * 1000L);
            String[] ac = part[1].trim().split(":", 2);
            String head = ac[0].toLowerCase(Locale.ROOT);
            String arg = ac.length > 1 ? ac[1] : "";
            if (head.equals("dodge")) {
                if (ev != null) {
                    ev.setCancelled(true);
                    p.getWorld().spawnParticle(Particle.CLOUD, p.getLocation().add(0, 1, 0), 12, 0.4, 0.6, 0.4, 0.02);
                    p.getWorld().playSound(p.getLocation(), org.bukkit.Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.8f, 1.5f);
                    p.sendActionBar(pl.text("&bУхилення!"));
                }
                continue;
            }
            final org.bukkit.entity.Entity target = other;
            Bukkit.getScheduler().runTask(pl, () -> doPerk(p, head, arg, target));
        }
    }

    private void doPerk(Player p, String head, String arg, org.bukkit.entity.Entity other) {
        if (!p.isOnline() || p.isDead()) {
            return;
        }
        String[] ar = arg.split(":");
        switch (head) {
            case "teleport" -> {
                if (blink(p, ar.length > 0 && !ar[0].isBlank() ? Math.max(3.0, Math.min(32.0, dbl(ar[0], 8.0))) : 8.0)) {
                    p.sendActionBar(pl.text("&5Дістанься мені нікому!"));
                }
            }
            case "heal" -> {
                org.bukkit.attribute.AttributeInstance mh = p.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH);
                double max = mh == null ? 20.0 : mh.getValue();
                p.setHealth(Math.min(max, p.getHealth() + Math.max(0.5, dbl(ar[0], 2.0))));
                p.getWorld().spawnParticle(Particle.HEART, p.getLocation().add(0, 1.8, 0), 4, 0.3, 0.3, 0.3);
            }
            case "absorb" -> p.setAbsorptionAmount(Math.min(20.0, p.getAbsorptionAmount() + Math.max(0.5, dbl(ar[0], 4.0))));
            case "effect" -> addEffect(p, ar);
            case "foe_effect" -> {
                if (other instanceof org.bukkit.entity.LivingEntity le) {
                    addEffect(le, ar);
                }
            }
            case "push" -> {
                if (other != null) {
                    org.bukkit.util.Vector away = other.getLocation().toVector().subtract(p.getLocation().toVector()).setY(0);
                    if (away.lengthSquared() < 0.01) {
                        away = new org.bukkit.util.Vector(0, 0, 1);
                    }
                    other.setVelocity(away.normalize().multiply(Math.max(0.2, Math.min(3.0, dbl(ar[0], 1.2)))).setY(0.4));
                }
            }
            case "lightning" -> {
                if (other != null) {
                    other.getWorld().strikeLightningEffect(other.getLocation());
                    if (other instanceof org.bukkit.entity.LivingEntity le) {
                        le.damage(Math.max(1.0, dbl(ar[0], 5.0)), p);
                    }
                }
            }
            case "ignite" -> {
                if (other != null) {
                    other.setFireTicks((int) Math.max(20.0, dbl(ar[0], 4.0) * 20.0));
                }
            }
            case "dash" -> p.setVelocity(p.getLocation().getDirection().setY(0).normalize().multiply(Math.max(0.2, Math.min(3.0, dbl(ar[0], 0.8)))).setY(0.25));
            case "cmd" -> {
                if (!arg.isBlank()) {
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(), arg.replace("{player}", p.getName()));
                }
            }
            default -> {
            }
        }
    }

    private void addEffect(org.bukkit.entity.LivingEntity le, String[] ar) {
        if (ar.length < 1) {
            return;
        }
        PotionEffectType t = Creatures.effectType(ar[0].trim());
        if (t == null) {
            return;
        }
        int lvl = ar.length > 1 ? Math.max(1, intOf(ar[1], 1)) : 1;
        int sec = ar.length > 2 ? Math.max(1, intOf(ar[2], 5)) : 5;
        le.addPotionEffect(new PotionEffect(t, sec * 20, lvl - 1, true, true, true));
    }

    private boolean blink(Player p, double r) {
        Location base = p.getLocation();
        java.util.concurrent.ThreadLocalRandom rnd = java.util.concurrent.ThreadLocalRandom.current();
        for (int i = 0; i < 20; i++) {
            double ang = rnd.nextDouble() * Math.PI * 2.0;
            double d = Math.min(2.0, r) + rnd.nextDouble() * Math.max(0.0, r - 2.0);
            Location t = base.clone().add(Math.cos(ang) * d, 0, Math.sin(ang) * d);
            for (int dy = 3; dy >= -3; dy--) {
                Location c = t.clone().add(0, dy, 0);
                if (safeSpot(c)) {
                    c.setX(c.getBlockX() + 0.5);
                    c.setZ(c.getBlockZ() + 0.5);
                    c.setYaw(base.getYaw());
                    c.setPitch(base.getPitch());
                    base.getWorld().spawnParticle(Particle.PORTAL, base.clone().add(0, 1, 0), 30, 0.4, 0.8, 0.4, 0.1);
                    p.teleport(c);
                    c.getWorld().spawnParticle(Particle.PORTAL, c.clone().add(0, 1, 0), 30, 0.4, 0.8, 0.4, 0.1);
                    c.getWorld().playSound(c, org.bukkit.Sound.ENTITY_ENDERMAN_TELEPORT, 0.8f, 1.2f);
                    return true;
                }
            }
        }
        return false;
    }

    private boolean safeSpot(Location c) {
        org.bukkit.block.Block f = c.getBlock();
        org.bukkit.block.Block h = f.getRelative(0, 1, 0);
        org.bukkit.block.Block g = f.getRelative(0, -1, 0);
        return f.isPassable() && !f.isLiquid() && h.isPassable() && !h.isLiquid() && g.getType().isSolid();
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPerkHurt(org.bukkit.event.entity.EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p) || !anyPerks()) {
            return;
        }
        List<String> pk = perksOf(p);
        if (pk.isEmpty()) {
            return;
        }
        org.bukkit.entity.Entity src = null;
        if (e instanceof org.bukkit.event.entity.EntityDamageByEntityEvent be) {
            src = be.getDamager();
            if (src instanceof org.bukkit.entity.Projectile pr && pr.getShooter() instanceof org.bukkit.entity.Entity sh) {
                src = sh;
            }
        }
        runPerks(p, pk, "HURT", src, e);
        if (src instanceof org.bukkit.entity.LivingEntity && !e.isCancelled()) {
            runPerks(p, pk, "HIT", src, e);
        }
        if (!e.isCancelled()) {
            final org.bukkit.entity.Entity srcFinal = src;
            Bukkit.getScheduler().runTask(pl, () -> {
                if (p.isOnline() && !p.isDead() && p.getHealth() <= 6.0) {
                    runPerks(p, perksOf(p), "LOWHP", srcFinal, null);
                }
            });
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPerkAttack(org.bukkit.event.entity.EntityDamageByEntityEvent e) {
        if (!anyPerks() || !(e.getEntity() instanceof org.bukkit.entity.LivingEntity victim)) {
            return;
        }
        org.bukkit.entity.Entity d = e.getDamager();
        if (d instanceof org.bukkit.entity.Projectile pr && pr.getShooter() instanceof org.bukkit.entity.Entity sh) {
            d = sh;
        }
        if (!(d instanceof Player p) || p.equals(victim)) {
            return;
        }
        List<String> pk = perksOf(p);
        if (!pk.isEmpty()) {
            runPerks(p, pk, "ATTACK", victim, null);
        }
    }

    @EventHandler
    public void onPerkKill(org.bukkit.event.entity.EntityDeathEvent e) {
        Player p = e.getEntity().getKiller();
        if (p == null || !anyPerks()) {
            return;
        }
        List<String> pk = perksOf(p);
        if (!pk.isEmpty()) {
            runPerks(p, pk, "KILL", e.getEntity(), null);
        }
    }

    // ============================================================ бонус шкоди, захист від цілей, заборона зачарування (v0.16.0)

    private static final java.util.Set<String> UNDEAD = java.util.Set.of("ZOMBIE", "SKELETON", "WITHER_SKELETON", "HUSK", "DROWNED", "STRAY",
        "ZOMBIE_VILLAGER", "ZOMBIFIED_PIGLIN", "PHANTOM", "WITHER", "ZOGLIN", "SKELETON_HORSE", "ZOMBIE_HORSE", "BOGGED", "PARCHED", "CAMEL_HUSK");
    private static final java.util.Set<String> ARTHROPOD = java.util.Set.of("SPIDER", "CAVE_SPIDER", "SILVERFISH", "ENDERMITE", "BEE");
    private static final java.util.Set<String> ILLAGER = java.util.Set.of("PILLAGER", "VINDICATOR", "EVOKER", "ILLUSIONER", "RAVAGER", "WITCH", "VEX");
    private static final java.util.Set<String> NETHER = java.util.Set.of("BLAZE", "GHAST", "MAGMA_CUBE", "PIGLIN", "PIGLIN_BRUTE", "HOGLIN", "WITHER_SKELETON",
        "STRIDER", "ZOMBIFIED_PIGLIN", "ZOGLIN");
    private static final java.util.Set<String> ENDER = java.util.Set.of("ENDERMAN", "ENDERMITE", "SHULKER", "ENDER_DRAGON");
    private static final java.util.Set<String> BOSS = java.util.Set.of("ENDER_DRAGON", "WITHER", "ELDER_GUARDIAN", "WARDEN");
    static final String TARGET_HELP = "UNDEAD, ARTHROPOD, ILLAGER, NETHER, ENDER, BOSS, MONSTER, ANIMAL, PLAYER, CUSTOM (наші вороги), c:id ворога або тип сутності (ZOMBIE)";

    private boolean targetMatches(String target, org.bukkit.entity.Entity v) {
        String t = target.trim();
        String n = v.getType().name();
        String u = t.toUpperCase(Locale.ROOT);
        if (t.regionMatches(true, 0, "c:", 0, 2)) {
            String cid = pl.creatures.defIdOf(v);
            return cid != null && cid.equalsIgnoreCase(t.substring(2).trim());
        }
        return switch (u) {
            case "ALL" -> true;
            case "UNDEAD" -> UNDEAD.contains(n);
            case "ARTHROPOD" -> ARTHROPOD.contains(n);
            case "ILLAGER" -> ILLAGER.contains(n);
            case "NETHER" -> NETHER.contains(n);
            case "ENDER" -> ENDER.contains(n);
            case "BOSS" -> BOSS.contains(n);
            case "MONSTER" -> v instanceof org.bukkit.entity.Monster;
            case "ANIMAL" -> v instanceof org.bukkit.entity.Animals;
            case "PLAYER" -> v instanceof Player;
            case "CUSTOM" -> pl.creatures.defIdOf(v) != null;
            default -> n.equals(u);
        };
    }

    /** Перевіряє рядки «ЦІЛЬ|число»; повертає опис помилки або null. */
    private String badBonus(List<String> lines) {
        for (String line : lines) {
            String[] part = line.split("\\|", 2);
            if (part.length != 2 || part[0].isBlank()) {
                return "«" + line + "»: формат ЦІЛЬ|число, напр. UNDEAD|3. Цілі: " + TARGET_HELP + ".";
            }
            try {
                Double.parseDouble(part[1].trim().replace(',', '.'));
            } catch (NumberFormatException ex) {
                return "«" + line + "»: після | має бути число.";
            }
        }
        return null;
    }

    private double sumFor(List<String> lines, org.bukkit.entity.Entity target) {
        double sum = 0.0;
        for (String line : lines) {
            String[] part = line.split("\\|", 2);
            if (part.length == 2 && targetMatches(part[0], target)) {
                try {
                    sum += Double.parseDouble(part[1].trim().replace(',', '.'));
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return sum;
    }

    /** Бонус шкоди предмета в руці проти певних цілей і захист сету від певних нападників. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBonusDamage(org.bukkit.event.entity.EntityDamageByEntityEvent e) {
        org.bukkit.entity.Entity d = e.getDamager();
        if (d instanceof org.bukkit.entity.Projectile pr && pr.getShooter() instanceof org.bukkit.entity.Entity sh) {
            d = sh;
        }
        if (d instanceof Player atk && !(e.getDamager() instanceof org.bukkit.entity.Projectile)) {
            java.util.Set<Item> src = new java.util.LinkedHashSet<>(bagItems(atk));
            Item held = heldItem(atk);
            if (held != null) {
                src.add(held);
            }
            double add = 0.0;
            for (Item it : src) {
                add += sumFor(it.bonus, e.getEntity());
            }
            if (add != 0.0) {
                e.setDamage(Math.max(0.0, e.getDamage() + add));
            }
        }
        if (e.getEntity() instanceof Player def) {
            ArmorSet a = fullSetOf(def);
            if (a != null && !a.guard.isEmpty()) {
                double cut = sumFor(a.guard, d);
                if (cut != 0.0) {
                    e.setDamage(Math.max(0.0, e.getDamage() - cut));
                }
            }
        }
    }

    private boolean enchantLocked(ItemStack it) {
        if (it == null || !it.hasItemMeta()) {
            return false;
        }
        var pdc = it.getItemMeta().getPersistentDataContainer();
        String sid = pdc.get(keySet, PersistentDataType.STRING);
        if (sid != null) {
            ArmorSet a = sets.get(sid);
            if (a != null && a.noEnchant) {
                return true;
            }
        }
        String iid = pdc.get(keyItem, PersistentDataType.STRING);
        if (iid != null) {
            Item d = items.get(iid);
            return d != null && d.noEnchant;
        }
        return false;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onEnchantTable(org.bukkit.event.enchantment.PrepareItemEnchantEvent e) {
        if (enchantLocked(e.getItem())) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onAnvilPrepare(org.bukkit.event.inventory.PrepareAnvilEvent e) {
        ItemStack first = e.getInventory().getFirstItem();
        ItemStack res = e.getResult();
        if (res == null || !enchantLocked(first)) {
            return;
        }
        if (!res.getEnchantments().equals(first.getEnchantments())) {
            e.setResult(null);
        }
    }

    // ============================================================ сумка для амулетів (v0.16.0)

    static final String BAG_ID = "amulet_bag";
    private static final int[] BAG_SLOTS = {1, 2, 3};

    private static final class BagWin implements InventoryHolder {
        final String bagId;
        Inventory inv;

        BagWin(String bagId) {
            this.bagId = bagId;
        }

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    boolean isBag(ItemStack it) {
        return it != null && it.hasItemMeta() && it.getItemMeta().getPersistentDataContainer().has(keyBag, PersistentDataType.STRING);
    }

    private String bagIdOf(ItemStack it) {
        return isBag(it) ? it.getItemMeta().getPersistentDataContainer().get(keyBag, PersistentDataType.STRING) : null;
    }

    private ItemStack makeBag() {
        ItemStack st = new ItemStack(Material.BUNDLE);
        ItemMeta meta = st.getItemMeta();
        meta.displayName(pl.text(pl.getConfig().getString("amulet-bag.name", "&6Сумка для амулетів")));
        String model = pl.getConfig().getString("amulet-bag.model", "");
        if (model != null && !model.isBlank()) {
            NamespacedKey k = NamespacedKey.fromString(model.trim().toLowerCase(Locale.ROOT));
            if (k != null) {
                meta.setItemModel(k);
            }
        }
        meta.getPersistentDataContainer().set(keyBag, PersistentDataType.STRING, java.util.UUID.randomUUID().toString());
        meta.getPersistentDataContainer().set(keyBagData, PersistentDataType.STRING, ";;");
        meta.getPersistentDataContainer().set(keyBagIds, PersistentDataType.STRING, "");
        st.setItemMeta(meta);
        refreshBagLore(st, new ItemStack[3]);
        return st;
    }

    private void refreshBagLore(ItemStack bag, ItemStack[] contents) {
        ItemMeta meta = bag.getItemMeta();
        List<Component> lore = new ArrayList<>();
        lore.add(pl.text("&7Місткість: &f3 &7предмети"));
        lore.add(pl.text("&7ПКМ, щоб відкрити."));
        String mode = bagMode();
        lore.add(pl.text("&7Амулети всередині діють, поки сумка " + switch (mode) {
            case "hands" -> "в руці.";
            case "inventory" -> "в інвентарі.";
            default -> "на панелі швидкого доступу.";
        }));
        lore.add(Component.empty());
        boolean any = false;
        for (ItemStack c : contents) {
            if (c != null && !c.getType().isAir()) {
                lore.add(pl.text("&8• ").append(c.effectiveName()));
                any = true;
            }
        }
        if (!any) {
            lore.add(pl.text("&8Порожньо"));
        }
        meta.lore(lore);
        bag.setItemMeta(meta);
    }

    private String bagMode() {
        String m = pl.getConfig().getString("amulet-bag.mode", "hotbar");
        return m == null ? "hotbar" : m.toLowerCase(Locale.ROOT);
    }

    private ItemStack[] bagContents(ItemStack bag) {
        ItemStack[] out = new ItemStack[3];
        String data = bag.getItemMeta().getPersistentDataContainer().get(keyBagData, PersistentDataType.STRING);
        if (data == null) {
            return out;
        }
        String[] parts = data.split(";", -1);
        for (int i = 0; i < 3 && i < parts.length; i++) {
            if (!parts[i].isEmpty()) {
                try {
                    out[i] = pl.decode(parts[i]);
                } catch (RuntimeException ex) {
                    out[i] = null;
                }
            }
        }
        return out;
    }

    /** Усі кастомні предмети з сумок, які зараз «активні» за режимом amulet-bag.mode. */
    private List<Item> bagItems(Player p) {
        List<Item> out = new ArrayList<>();
        String mode = bagMode();
        List<ItemStack> bags = new ArrayList<>();
        bags.add(p.getInventory().getItemInMainHand());
        bags.add(p.getInventory().getItemInOffHand());
        if (!mode.equals("hands")) {
            int max = mode.equals("inventory") ? 36 : 9;
            for (int i = 0; i < max; i++) {
                bags.add(p.getInventory().getItem(i));
            }
        }
        for (ItemStack b : bags) {
            if (!isBag(b)) {
                continue;
            }
            String ids = b.getItemMeta().getPersistentDataContainer().get(keyBagIds, PersistentDataType.STRING);
            if (ids == null || ids.isEmpty()) {
                continue;
            }
            for (String id : ids.split(",")) {
                Item d = items.get(id);
                if (d != null && !out.contains(d)) {
                    out.add(d);
                }
            }
        }
        return out;
    }

    private boolean bagAllows(ItemStack it) {
        if (it == null || it.getType().isAir()) {
            return true;
        }
        if (isBag(it)) {
            return false;
        }
        if (pl.getConfig().getBoolean("amulet-bag.only-custom-items", true)) {
            return it.hasItemMeta() && it.getItemMeta().getPersistentDataContainer().has(keyItem, PersistentDataType.STRING);
        }
        return true;
    }

    private void openBag(Player p, ItemStack bag) {
        String id = bagIdOf(bag);
        if (id == null) {
            return;
        }
        BagWin h = new BagWin(id);
        Inventory inv = Bukkit.createInventory(h, org.bukkit.event.inventory.InventoryType.HOPPER, pl.text("&6Сумка для амулетів"));
        h.inv = inv;
        inv.setMaxStackSize(1);
        ItemStack pane = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta pm = pane.getItemMeta();
        pm.displayName(Component.space());
        pane.setItemMeta(pm);
        inv.setItem(0, pane);
        inv.setItem(4, pane);
        ItemStack[] c = bagContents(bag);
        for (int i = 0; i < 3; i++) {
            inv.setItem(BAG_SLOTS[i], c[i]);
        }
        p.openInventory(inv);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onBagUse(org.bukkit.event.player.PlayerInteractEvent e) {
        if (e.getAction() != org.bukkit.event.block.Action.RIGHT_CLICK_AIR && e.getAction() != org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        ItemStack it = e.getItem();
        if (!isBag(it)) {
            return;
        }
        e.setCancelled(true);
        if (e.getHand() == org.bukkit.inventory.EquipmentSlot.OFF_HAND && isBag(e.getPlayer().getInventory().getItemInMainHand())) {
            return;
        }
        openBag(e.getPlayer(), it);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onBagClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) {
            return;
        }
        Inventory top = e.getView().getTopInventory();
        ItemStack cur = e.getCurrentItem();
        ItemStack cursor = e.getCursor();
        if (top.getHolder() instanceof BagWin) {
            // поки вікно відкрите, саму сумку рухати не можна
            ItemStack hb = e.getHotbarButton() >= 0 ? p.getInventory().getItem(e.getHotbarButton()) : null;
            if (isBag(cur) || isBag(cursor) || isBag(hb)) {
                e.setCancelled(true);
                return;
            }
            if (e.getClickedInventory() == top) {
                if (e.getRawSlot() == 0 || e.getRawSlot() == 4) {
                    e.setCancelled(true);
                    return;
                }
                boolean bad = !bagAllows(cursor) || (hb != null && !bagAllows(hb));
                if (e.getClick() == org.bukkit.event.inventory.ClickType.SWAP_OFFHAND && !bagAllows(p.getInventory().getItemInOffHand())) {
                    bad = true;
                }
                if (bad) {
                    e.setCancelled(true);
                    p.sendMessage(pl.text("&cУ сумку можна класти лише наші амулети."));
                }
            } else if (e.isShiftClick() && !bagAllows(cur)) {
                e.setCancelled(true);
                p.sendMessage(pl.text("&cУ сумку можна класти лише наші амулети."));
            }
            return;
        }
        // ванільний мішечок: вимикаємо його вкладання/діставання
        if (e.getClick() == org.bukkit.event.inventory.ClickType.RIGHT) {
            if (isBag(cur) && (cursor == null || cursor.getType().isAir())) {
                e.setCancelled(true);
                ItemStack bag = cur;
                Bukkit.getScheduler().runTask(pl, () -> openBag(p, bag));
            } else if (isBag(cur) || (isBag(cursor) && cur != null && !cur.getType().isAir())) {
                e.setCancelled(true);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onBagDrag(InventoryDragEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof BagWin)) {
            return;
        }
        for (int raw : e.getRawSlots()) {
            if (raw == 0 || raw == 4 || (raw < 5 && !bagAllows(e.getOldCursor()))) {
                e.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler
    public void onBagClose(InventoryCloseEvent e) {
        if (!(e.getPlayer() instanceof Player p) || !(e.getInventory().getHolder() instanceof BagWin h)) {
            return;
        }
        ItemStack[] kept = new ItemStack[3];
        List<ItemStack> back = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            ItemStack it = e.getInventory().getItem(BAG_SLOTS[i]);
            if (it == null || it.getType().isAir()) {
                continue;
            }
            if (!bagAllows(it)) {
                back.add(it);
                continue;
            }
            ItemStack one = it.clone();
            one.setAmount(1);
            kept[i] = one;
            if (it.getAmount() > 1) {
                ItemStack rest = it.clone();
                rest.setAmount(it.getAmount() - 1);
                back.add(rest);
            }
        }
        // шукаємо саму сумку
        ItemStack target = null;
        ItemStack cursor = p.getItemOnCursor();
        if (h.bagId.equals(bagIdOf(cursor))) {
            target = cursor;
        }
        if (target == null) {
            org.bukkit.inventory.PlayerInventory inv = p.getInventory();
            for (int i = 0; i < inv.getSize() && target == null; i++) {
                ItemStack c = inv.getItem(i);
                if (h.bagId.equals(bagIdOf(c))) {
                    target = c;
                }
            }
        }
        if (target == null) {
            for (ItemStack k : kept) {
                if (k != null) {
                    back.add(k);
                }
            }
        } else {
            StringBuilder data = new StringBuilder();
            StringBuilder ids = new StringBuilder();
            for (int i = 0; i < 3; i++) {
                if (i > 0) {
                    data.append(';');
                }
                if (kept[i] != null) {
                    data.append(pl.encode(kept[i]));
                    String cid = kept[i].getItemMeta().getPersistentDataContainer().get(keyItem, PersistentDataType.STRING);
                    if (cid != null) {
                        if (ids.length() > 0) {
                            ids.append(',');
                        }
                        ids.append(cid);
                    }
                }
            }
            ItemMeta meta = target.getItemMeta();
            meta.getPersistentDataContainer().set(keyBagData, PersistentDataType.STRING, data.toString());
            meta.getPersistentDataContainer().set(keyBagIds, PersistentDataType.STRING, ids.toString());
            target.setItemMeta(meta);
            refreshBagLore(target, kept);
        }
        for (ItemStack r : back) {
            p.getInventory().addItem(r).values().forEach(rest -> p.getWorld().dropItemNaturally(p.getLocation(), rest));
        }
    }

    // ---- сети броні ----

    private void openNewSet(Player p) {
        pl.showMenu(p, "&aНовий сет броні", "Створюється з виглядом незериту, захистом заліза й міцністю шкіри.",
                List.of(pl.line("sname", "Назва сету (напр. &8Тіньова броня)", "&8Тіньова броня", 60)), List.of(
                        pl.btn("&6Створити з шаблону (скалкова, вогняна, крижана...)", v -> pl.sync(() -> openTemplates(p, null))),
                        pl.btn("&aСтворити", v -> pl.sync(() -> {
                            ArmorSet s = new ArmorSet();
                            s.name = QuestNPC.clean(v.apply("sname"), "Сет");
                            s.id = slug(s.name, sets, "set");
                            sets.put(s.id, s);
                            save();
                            openSet(p, s);
                        }))), () -> openMenu(p));
    }

    private boolean applySet(Player p, ArmorSet s, Function<String, String> v) {
        String vis = QuestNPC.clean(v.apply("svis"), s.visual).toLowerCase(Locale.ROOT);
        if (!VISUALS.containsKey(vis)) {
            p.sendMessage(pl.text("&cВигляд: " + String.join(", ", VISUALS.keySet()) + "."));
            return false;
        }
        int[] pr = parse4(QuestNPC.clean(v.apply("sprot"), join4(s.prot)), null);
        int[] du = parse4(QuestNPC.clean(v.apply("sdur"), join4(s.dur)), null);
        if (pr == null || du == null) {
            p.sendMessage(pl.text("&cЗахист і міцність: чотири числа через кому (шолом, нагрудник, штани, черевики), напр. 2,6,5,2."));
            return false;
        }
        String part = QuestNPC.clean(v.apply("spart"), "").toUpperCase(Locale.ROOT);
        if (!part.isEmpty()) {
            try {
                Particle pt = Particle.valueOf(part);
                if (pt.getDataType() != Void.class) {
                    p.sendMessage(pl.text("&cЦя частинка потребує додаткових даних. Спробуй SMOKE, FLAME, PORTAL, END_ROD, ENCHANT, SOUL, HEART."));
                    return false;
                }
            } catch (IllegalArgumentException ex) {
                p.sendMessage(pl.text("&cНевідома частинка. Спробуй SMOKE, FLAME, PORTAL, END_ROD, ENCHANT, SOUL, HEART."));
                return false;
            }
        }
        String col = QuestNPC.clean(v.apply("scol"), "");
        if (!col.isEmpty() && !col.matches("#?[0-9a-fA-F]{6}")) {
            p.sendMessage(pl.text("&cКолір: hex у форматі #0f4c5c (шість цифр). Працює лише з виглядом leather."));
            return false;
        }
        List<String> eff = new ArrayList<>(QuestNPC.lines(QuestNPC.clean(v.apply("seff"), "")));
        String bad = badEffect(eff);
        if (bad != null) {
            p.sendMessage(pl.text("&cНевідомий ефект: &f" + bad + "&c. Напр. SPEED:1, RESISTANCE:1."));
            return false;
        }
        List<String> perkLines = new ArrayList<>();
        for (String line : QuestNPC.lines(QuestNPC.clean(v.apply("sperks"), ""))) {
            String bad2 = badPerk(line);
            if (bad2 != null) {
                p.sendMessage(pl.text("&cЗдібність «" + line + "»: " + bad2));
                return false;
            }
            perkLines.add(line.trim());
        }
        s.perks = perkLines;
        List<String> guardLines = new ArrayList<>(QuestNPC.lines(QuestNPC.clean(v.apply("sguard"), "")));
        String bg = badBonus(guardLines);
        if (bg != null) {
            p.sendMessage(pl.text("&cЗахист від цілей " + bg));
            return false;
        }
        s.guard = guardLines;
        s.name = QuestNPC.clean(v.apply("sname"), s.name);
        s.visual = vis;
        s.prot = pr;
        s.dur = du;
        s.toughness = Math.max(0.0, dbl(QuestNPC.clean(v.apply("stough"), "0"), 0.0));
        s.knockback = Math.max(0.0, Math.min(1.0, dbl(QuestNPC.clean(v.apply("skb"), "0"), 0.0)));
        s.particle = part;
        s.pcount = Math.max(1, Math.min(50, intOf(QuestNPC.clean(v.apply("scount"), "6"), 6)));
        s.effects = eff;
        s.color = col;
        s.darkLight = Math.max(0, Math.min(15, intOf(QuestNPC.clean(v.apply("sdark"), "15"), 15)));
        s.sense = Math.max(0, Math.min(32, intOf(QuestNPC.clean(v.apply("ssense"), "0"), 0)));
        return true;
    }

    private void openSet(Player p, ArmorSet s) {
        List<DialogInput> in = new ArrayList<>();
        in.add(pl.line("sname", "Назва сету", s.name, 60));
        in.add(pl.line("svis", "Вигляд на тілі: " + String.join(" / ", VISUALS.keySet()), s.visual, 12));
        in.add(pl.line("sprot", "Захист: шолом,нагрудник,штани,черевики (залізо 2,6,5,2; діамант 3,8,6,3)", join4(s.prot), 20));
        in.add(pl.line("sdur", "Міцність: шолом,нагрудник,штани,черевики (шкіра 55,80,75,65; залізо 165,240,225,195)", join4(s.dur), 24));
        in.add(pl.line("stough", "Твердість броні (0 = немає; діамант 2, незерит 3)", String.valueOf(s.toughness), 5));
        in.add(pl.line("skb", "Опір відкиданню 0..1 (незерит 0.1 за частину)", String.valueOf(s.knockback), 5));
        in.add(pl.line("spart", "Частинки за повного сету (SMOKE, FLAME, PORTAL, END_ROD...; порожньо = немає)", s.particle, 30));
        in.add(pl.line("scount", "Кількість частинок за раз (1-50)", String.valueOf(s.pcount), 3));
        in.add(pl.block("seff", "Ефекти за повного сету (ЕФЕКТ:рівень, по рядку)", String.join("\n", s.effects), 200));
        in.add(pl.line("scol", "Колір шкіри hex (#0f4c5c; лише для вигляду leather)", s.color, 8));
        in.add(pl.line("sdark", "Частинки й ефекти лише коли світла не вище N (0-15; 15 = завжди; печера = 0-4)", String.valueOf(s.darkLight), 3));
        in.add(pl.block("sperks", "Здібності, по рядку: ТРИГЕР|дія|шанс%|перезарядка_с. Тригери: HURT, HIT, ATTACK, KILL, LOWHP. Приклад: HURT|teleport:8|25|10 (кнопка «Бібліотека» нижче)", String.join("\n", s.perks), 800));
        in.add(pl.block("sguard", "Захист від нападників, по рядку: ЦІЛЬ|число (UNDEAD|2 = на 2 менше шкоди від нежиті). Цілі: " + TARGET_HELP, String.join("\n", s.guard), 400));
        in.add(pl.line("ssense", "Чуйність: радіус у блоках, де відчуваєш істот (0 = вимкнено, до 32)", String.valueOf(s.sense), 3));
        List<ActionButton> b = new ArrayList<>();
        b.add(pl.btn("&aЗберегти", v -> pl.sync(() -> {
            if (applySet(p, s, v)) {
                save();
                p.sendMessage(pl.text("&aЗбережено. Видані раніше частини не змінюються, видай нові."));
            }
            openSet(p, s);
        })));
        b.add(pl.btn("Заборона зачарування гравцями: " + (s.noEnchant ? "&aтак" : "&cні"), v -> pl.sync(() -> {
            if (applySet(p, s, v)) {
                s.noEnchant = !s.noEnchant;
                save();
            }
            openSet(p, s);
        })));
        b.add(pl.btn("Тиха хода (скалк і вардени не чують): " + (s.silent ? "&aтак" : "&cні"), v -> pl.sync(() -> {
            if (applySet(p, s, v)) {
                s.silent = !s.silent;
                save();
            }
            openSet(p, s);
        })));
        b.add(pl.btn("Відлуння удару (відкидає нападника): " + (s.echo ? "&aтак" : "&cні"), v -> pl.sync(() -> {
            if (applySet(p, s, v)) {
                s.echo = !s.echo;
                save();
            }
            openSet(p, s);
        })));
        b.add(pl.btn("&dБібліотека здібностей (готові)", v -> pl.sync(() -> {
            if (applySet(p, s, v)) {
                save();
                openPerkLibrary(p, s.perks, () -> openSet(p, s));
            } else {
                openSet(p, s);
            }
        })));
        b.add(pl.btn("&6Шаблони вигляду й поведінки", v -> pl.sync(() -> {
            if (applySet(p, s, v)) {
                save();
            }
            openTemplates(p, s);
        })));
        b.add(pl.btn("&eВидати весь сет собі", v -> pl.sync(() -> {
            if (applySet(p, s, v)) {
                save();
                giveSet(p, s);
            }
            openSet(p, s);
        })));
        b.add(pl.btn("&cВидалити сет", v -> pl.sync(() -> {
            sets.remove(s.id);
            save();
            openMenu(p);
        })));
        pl.showMenu(p, "&bСет: " + s.id, "Частини: " + s.id + "_helmet, _chestplate, _leggings, _boots; увесь сет: /mizkoprav item " + s.id
                + "_set. Вигляд на тілі не бачать Bedrock-гравці, решта працює для всіх.", in, b, () -> openMenu(p));
    }

    // ---- рецепти ----

    private static final int[] GRID = {1, 2, 3, 10, 11, 12, 19, 20, 21};
    private static final int RESULT = 15;

    private static final class RecipeHolder implements InventoryHolder {
        final Rec rec;
        Inventory inv;

        RecipeHolder(Rec rec) {
            this.rec = rec;
        }

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private boolean allowedSlot(int slot) {
        if (slot == RESULT) {
            return true;
        }
        for (int g : GRID) {
            if (g == slot) {
                return true;
            }
        }
        return false;
    }

    private ItemStack pane(String name) {
        ItemStack it = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta m = it.getItemMeta();
        m.displayName(Component.text(name));
        it.setItemMeta(m);
        return it;
    }

    private void openNewRecipe(Player p) {
        Rec r = new Rec();
        r.id = slug("recipe", recipes, "recipe");
        recipes.put(r.id, r);
        save();
        openRecipe(p, r);
    }

    private void openRecipe(Player p, Rec r) {
        List<ActionButton> b = new ArrayList<>();
        b.add(pl.btn("&aВідкрити вікно крафту (сітка + результат)", v -> pl.sync(() -> openRecipeBox(p, r))));
        b.add(pl.btn("Без форми (шаблон не важливий): " + (r.shapeless ? "&aтак" : "&cні"), v -> pl.sync(() -> {
            r.shapeless = !r.shapeless;
            register(r);
            save();
            openRecipe(p, r);
        })));
        b.add(pl.btn("&cВидалити рецепт", v -> pl.sync(() -> {
            Bukkit.removeRecipe(recipeKey(r));
            recipes.remove(r.id);
            save();
            openMenu(p);
        })));
        int n = 0;
        for (String g : r.grid) {
            if (!g.isBlank()) {
                n++;
            }
        }
        pl.showMenu(p, "&eРецепт " + r.id, "Результат: " + recipeLabel(r) + " x" + r.amount + ". Інгредієнтів: " + n
                + ". Рецепт " + (r.shapeless ? "без форми" : "за формою (як у верстаку)") + ".", List.of(), b, () -> openMenu(p));
    }

    private void openRecipeBox(Player p, Rec r) {
        RecipeHolder h = new RecipeHolder(r);
        Inventory inv = Bukkit.createInventory(h, 27, Component.text("Рецепт: сітка зліва, результат праворуч"));
        h.inv = inv;
        for (int i = 0; i < 27; i++) {
            if (!allowedSlot(i)) {
                inv.setItem(i, pane(i == 13 ? "-> результат" : " "));
            }
        }
        for (int i = 0; i < 9; i++) {
            if (!r.grid[i].isBlank()) {
                try {
                    inv.setItem(GRID[i], pl.decode(r.grid[i]));
                } catch (RuntimeException ignored) {
                }
            }
        }
        if (!r.result.isBlank()) {
            try {
                ItemStack res = pl.decode(r.result);
                res.setAmount(Math.max(1, Math.min(r.amount, res.getMaxStackSize())));
                inv.setItem(RESULT, res);
            } catch (RuntimeException ignored) {
            }
        }
        p.openInventory(inv);
        p.sendMessage(pl.text("&7Клади інгредієнти в сітку 3x3, а що вийде, у слот праворуч (кількість у стаку = скільки видається). Закрий вікно, щоб зберегти."));
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof RecipeHolder
                && e.getClickedInventory() == e.getView().getTopInventory() && !allowedSlot(e.getSlot())) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof RecipeHolder) {
            for (int slot : e.getRawSlots()) {
                if (slot < 27 && !allowedSlot(slot)) {
                    e.setCancelled(true);
                    return;
                }
            }
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getPlayer() instanceof Player p) || !(e.getInventory().getHolder() instanceof RecipeHolder h)) {
            return;
        }
        Rec r = h.rec;
        for (int i = 0; i < 9; i++) {
            ItemStack it = e.getInventory().getItem(GRID[i]);
            if (it == null || it.getType().isAir()) {
                r.grid[i] = "";
            } else {
                ItemStack one = it.clone();
                one.setAmount(1);
                r.grid[i] = pl.encode(one);
            }
        }
        ItemStack res = e.getInventory().getItem(RESULT);
        if (res == null || res.getType().isAir()) {
            r.result = "";
            r.amount = 1;
        } else {
            ItemStack one = res.clone();
            one.setAmount(1);
            r.result = pl.encode(one);
            r.amount = res.getAmount();
        }
        boolean ok = register(r);
        save();
        p.sendMessage(pl.text(ok ? "&aРецепт збережено й увімкнено." : "&eРецепт збережено, але він неповний: потрібні інгредієнти й результат."));
        Bukkit.getScheduler().runTask(pl, () -> openRecipe(p, r));
    }

    Set<String> setIds() {
        return sets.keySet();
    }

    /** Для перевірки помилок: що з даних модуля не в порядку. */
    List<String> problems() {
        List<String> out = new ArrayList<>();
        for (Item it : items.values()) {
            Material m = Material.matchMaterial(it.material);
            if (m == null || !m.isItem()) {
                out.add("Предмет " + it.id + ": невідомий матеріал " + it.material);
            }
        }
        for (ArmorSet s : sets.values()) {
            if (!s.particle.isBlank()) {
                try {
                    Particle.valueOf(s.particle.toUpperCase(Locale.ROOT));
                } catch (IllegalArgumentException ex) {
                    out.add("Сет " + s.id + ": невідома частинка " + s.particle);
                }
            }
        }
        for (Rec r : recipes.values()) {
            if (r.result.isBlank()) {
                out.add("Рецепт " + r.id + ": немає результату");
            }
            boolean any = false;
            for (String g : r.grid) {
                any |= !g.isBlank();
            }
            if (!any) {
                out.add("Рецепт " + r.id + ": порожня сітка");
            }
        }
        return out;
    }
}
