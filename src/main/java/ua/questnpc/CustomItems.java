package ua.questnpc;

import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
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
    private final NamespacedKey keySet;
    final Map<String, Item> items = new LinkedHashMap<>();
    final Map<String, ArmorSet> sets = new LinkedHashMap<>();
    final Map<String, Rec> recipes = new LinkedHashMap<>();
    private final File file;

    CustomItems(QuestNPC plugin) {
        this.pl = plugin;
        this.keyItem = new NamespacedKey(plugin, "custom_item");
        this.keySet = new NamespacedKey(plugin, "armor_set");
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
        st.setItemMeta(meta);
        return st;
    }

    private ItemStack makePiece(ArmorSet s, int slot) {
        String[] vis = VISUALS.getOrDefault(s.visual, VISUALS.get("netherite"));
        ItemStack st = new ItemStack(BASE[slot]);
        ItemMeta meta = st.getItemMeta();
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

    private void tick() {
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
                if (a != null) {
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
            ItemStack hand = p.getInventory().getItemInMainHand();
            if (hand.hasItemMeta()) {
                String id = hand.getItemMeta().getPersistentDataContainer().get(keyItem, PersistentDataType.STRING);
                Item d = id == null ? null : items.get(id);
                if (d != null && !d.holdEffects.isEmpty()) {
                    applyEffects(p, d.holdEffects);
                }
            }
        }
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
        it.holdEffects = eff;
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

    // ---- сети броні ----

    private void openNewSet(Player p) {
        pl.showMenu(p, "&aНовий сет броні", "Створюється з виглядом незериту, захистом заліза й міцністю шкіри.",
                List.of(pl.line("sname", "Назва сету (напр. &8Тіньова броня)", "&8Тіньова броня", 60)), List.of(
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
        List<String> eff = new ArrayList<>(QuestNPC.lines(QuestNPC.clean(v.apply("seff"), "")));
        String bad = badEffect(eff);
        if (bad != null) {
            p.sendMessage(pl.text("&cНевідомий ефект: &f" + bad + "&c. Напр. SPEED:1, RESISTANCE:1."));
            return false;
        }
        s.name = QuestNPC.clean(v.apply("sname"), s.name);
        s.visual = vis;
        s.prot = pr;
        s.dur = du;
        s.toughness = Math.max(0.0, dbl(QuestNPC.clean(v.apply("stough"), "0"), 0.0));
        s.knockback = Math.max(0.0, Math.min(1.0, dbl(QuestNPC.clean(v.apply("skb"), "0"), 0.0)));
        s.particle = part;
        s.pcount = Math.max(1, Math.min(50, intOf(QuestNPC.clean(v.apply("scount"), "6"), 6)));
        s.effects = eff;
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
        List<ActionButton> b = new ArrayList<>();
        b.add(pl.btn("&aЗберегти", v -> pl.sync(() -> {
            if (applySet(p, s, v)) {
                save();
                p.sendMessage(pl.text("&aЗбережено. Видані раніше частини не змінюються, видай нові."));
            }
            openSet(p, s);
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
