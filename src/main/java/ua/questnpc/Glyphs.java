package ua.questnpc;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * v0.21.0: гліфи (камені, що вставляються в зброю й броню на Столі гліфів) і заряджена зброя
 * (завдай N шкоди, і удар у стрибку відкриває унікальний удар).
 *
 * Стіл гліфів - ванільний стіл лучника (FLETCHING_TABLE), якому ресурс-пак дає нову модель.
 * Налаштування - секції glyphs і charge у config.yml.
 */
final class Glyphs implements Listener {

    static final String TABLE_ID = "glyph_table";

    /** Тип гліфа. weapon = вставляється у зброю, інакше в броню. */
    record Type(String key, String name, String color, String model, boolean weapon) {
    }

    static final Map<String, Type> TYPES = new LinkedHashMap<>();

    static {
        add(new Type("fury", "Лють", "&c", "minecraft:blaze_powder", true));
        add(new Type("vampire", "Вампіризм", "&4", "minecraft:redstone", true));
        add(new Type("stoneskin", "Камінна шкіра", "&7", "minecraft:flint", false));
        add(new Type("fire_heart", "Вогняне серце", "&6", "minecraft:fire_charge", false));
        add(new Type("wound_fire", "Жар ран", "&c", "minecraft:magma_cream", false));
        add(new Type("ash_shield", "Попіл щита", "&8", "minecraft:gunpowder", false));
    }

    private static void add(Type t) {
        TYPES.put(t.key(), t);
    }

    /** Вогняні гліфи: що саме рахується в шкалу «Жар». */
    private static final List<String> FIRE = List.of("fire_heart", "wound_fire", "ash_shield");

    static final Map<String, String> STRIKES = new LinkedHashMap<>();

    static {
        STRIKES.put("shockwave", "Ударна хвиля");
        STRIKES.put("fire", "Вогняний розтин");
        STRIKES.put("chain", "Ланцюг блискавок");
        STRIKES.put("blood", "Кривавий випад");
        STRIKES.put("dash", "Ривок-проріз");
    }

    private static final String[] ROMAN = {"I", "II", "III"};
    private static final int SLOT_EQUIP = 10;
    private static final int SLOT_GLYPH = 12;
    private static final int[] SOCKET_SLOTS = {14, 15, 16};
    private static final int SLOT_INFO = 22;

    private final QuestNPC pl;
    private final NamespacedKey keyGlyph;
    private final NamespacedKey keySockets;
    private final NamespacedKey keyLoreN;
    private final NamespacedKey keyCharge;
    private final NamespacedKey keyTable;

    /** Сира шкода до броні й гліфів, записана на початку обробки події. */
    private final Map<EntityDamageEvent, Double> rawDamage = new WeakHashMap<>();
    /** Удари, що вже розрядили зброю: їм не додаємо заряд. */
    private final Set<EntityDamageEvent> unleashed = java.util.Collections.newSetFromMap(new WeakHashMap<>());
    /** Шкала «Жар»: [час мс, шкода] окремо для кожного вогняного гліфа. */
    private final Map<UUID, Map<String, Deque<double[]>>> heat = new HashMap<>();
    private final Map<UUID, Long> fireReady = new HashMap<>();
    /** Наша власна шкода (вибухи й удари): не рахуємо як новий удар гравця. */
    private boolean striking;

    Glyphs(QuestNPC plugin) {
        this.pl = plugin;
        this.keyGlyph = new NamespacedKey(plugin, "glyph");
        this.keySockets = new NamespacedKey(plugin, "glyph_sockets");
        this.keyLoreN = new NamespacedKey(plugin, "glyph_lore_n");
        this.keyCharge = new NamespacedKey(plugin, "weapon_charge");
        this.keyTable = new NamespacedKey(plugin, "glyph_table");
    }

    void start() {
        Bukkit.getPluginManager().registerEvents(this, pl);
        registerTableRecipe();
    }

    void stop() {
        Bukkit.removeRecipe(tableRecipeKey());
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getOpenInventory().getTopInventory().getHolder() instanceof Table) {
                p.closeInventory();
            }
        }
    }

    // ============================================================ config

    private ConfigurationSection cfg() {
        ConfigurationSection s = pl.getConfig().getConfigurationSection("glyphs");
        return s != null ? s : pl.getConfig().createSection("glyphs");
    }

    private static double lvlValue(ConfigurationSection s, String path, int lvl, double[] def) {
        List<Double> l = s == null ? List.of() : s.getDoubleList(path);
        int i = Math.max(0, Math.min(2, lvl - 1));
        if (l.size() > i) {
            return l.get(i);
        }
        return def[i];
    }

    private double fury(int lvl) {
        return lvlValue(cfg(), "fury", lvl, new double[]{10, 20, 30});
    }

    private double vampire(int lvl) {
        return lvlValue(cfg(), "vampire", lvl, new double[]{5, 10, 15});
    }

    private double stoneskin(int lvl) {
        return lvlValue(cfg(), "stoneskin", lvl, new double[]{8, 15, 22});
    }

    private ConfigurationSection fireCfg(String type) {
        return cfg().getConfigurationSection("fire." + type);
    }

    private double fireThreshold(String type) {
        double def = switch (type) {
            case "wound_fire" -> 12;
            case "ash_shield" -> 15;
            default -> 25;
        };
        ConfigurationSection s = fireCfg(type);
        return Math.max(1.0, s == null ? def : s.getDouble("threshold", def));
    }

    private double fireDamage(String type, int lvl) {
        double[] def = type.equals("wound_fire") ? new double[]{6, 8, 10} : new double[]{4, 6, 8};
        return lvlValue(fireCfg(type), "damage", lvl, def);
    }

    private double fireRadius(String type, int lvl) {
        return lvlValue(fireCfg(type), "radius", lvl, new double[]{3, 4, 5});
    }

    private int slotsFor(boolean weapon) {
        return Math.max(1, Math.min(3, cfg().getInt(weapon ? "weapon-slots" : "armor-slots", weapon ? 2 : 1)));
    }

    /** Необов'язково: ванільний блок, що теж відкриває Стіл гліфів (порожньо = жоден). */
    private Material legacyTableBlock() {
        String raw = cfg().getString("table-block", "");
        Material m = raw == null || raw.isBlank() ? null : Material.matchMaterial(raw);
        return m == null || !m.isBlock() ? null : m;
    }

    private Material tableBase() {
        Material m = Material.matchMaterial(cfg().getString("table-base", "BARRIER"));
        return m == null || !m.isBlock() || !m.isSolid() ? Material.BARRIER : m;
    }

    // ============================================================ гліфи як предмети

    static String roman(int lvl) {
        return ROMAN[Math.max(0, Math.min(2, lvl - 1))];
    }

    List<String> ids() {
        List<String> out = new ArrayList<>();
        out.add(TABLE_ID);
        for (String k : TYPES.keySet()) {
            for (int l = 1; l <= 3; l++) {
                out.add("glyph_" + k + "_" + l);
            }
        }
        return out;
    }

    /** glyph_<тип>_<рівень> або glyph_table. */
    ItemStack make(String id) {
        if (id.equals(TABLE_ID)) {
            return makeTable();
        }
        if (!id.startsWith("glyph_")) {
            return null;
        }
        String rest = id.substring(6);
        int cut = rest.lastIndexOf('_');
        if (cut < 0) {
            return null;
        }
        Type t = TYPES.get(rest.substring(0, cut));
        int lvl;
        try {
            lvl = Integer.parseInt(rest.substring(cut + 1));
        } catch (NumberFormatException ex) {
            return null;
        }
        if (t == null || lvl < 1 || lvl > 3) {
            return null;
        }
        return makeGlyph(t, lvl);
    }

    ItemStack makeGlyph(Type t, int lvl) {
        ItemStack st = new ItemStack(Material.ECHO_SHARD);
        ItemMeta m = st.getItemMeta();
        m.displayName(pl.text(t.color() + "Гліф: " + t.name() + " " + roman(lvl)));
        List<net.kyori.adventure.text.Component> lore = new ArrayList<>();
        lore.add(pl.text("&7" + describe(t.key(), lvl)));
        lore.add(pl.text(t.weapon() ? "&8Вставляється у зброю." : "&8Вставляється в броню."));
        lore.add(pl.text("&8Встав на Столі гліфів. Вийняти не можна:"));
        lore.add(pl.text("&8новий гліф знищить старий."));
        m.lore(lore);
        String model = cfg().getString("models." + t.key(), "");
        if (model == null || model.isBlank()) {
            model = "questnpc:glyph_" + t.key() + "_" + lvl;
        }
        NamespacedKey mk = model == null || model.isBlank() ? null : NamespacedKey.fromString(model.toLowerCase(Locale.ROOT));
        if (mk != null) {
            m.setItemModel(mk);
        }
        m.setEnchantmentGlintOverride(true);
        m.getPersistentDataContainer().set(keyGlyph, PersistentDataType.STRING, t.key() + ":" + lvl);
        st.setItemMeta(m);
        return st;
    }

    private String describe(String key, int lvl) {
        return switch (key) {
            case "fury" -> "+" + fmt(fury(lvl)) + "% шкоди, поки зброя в руці.";
            case "vampire" -> "лікує " + fmt(vampire(lvl)) + "% від завданої шкоди.";
            case "stoneskin" -> "поглинає " + fmt(stoneskin(lvl)) + "% отриманої шкоди.";
            case "fire_heart" -> "вся шкода, що прилітає, гріє серце: " + fmt(fireThreshold(key)) + " за " + window() + " с = вогняний вибух (" + fmt(fireDamage(key, lvl)) + " шкоди).";
            case "wound_fire" -> "шкода, що пройшла крізь броню: " + fmt(fireThreshold(key)) + " за " + window() + " с = вогняний вибух (" + fmt(fireDamage(key, lvl)) + " шкоди).";
            case "ash_shield" -> "шкода, яку поглинула броня: " + fmt(fireThreshold(key)) + " за " + window() + " с = вогняний вибух (" + fmt(fireDamage(key, lvl)) + " шкоди).";
            default -> "";
        };
    }

    private int window() {
        return Math.max(1, cfg().getInt("fire.window", 5));
    }

    private static String fmt(double d) {
        return d == Math.rint(d) ? String.valueOf((long) d) : String.format(Locale.ROOT, "%.1f", d);
    }

    /** "fury:2" з гліфа або null. */
    private String glyphOf(ItemStack it) {
        if (it == null || it.getType() != Material.ECHO_SHARD || !it.hasItemMeta()) {
            return null;
        }
        String g = it.getItemMeta().getPersistentDataContainer().get(keyGlyph, PersistentDataType.STRING);
        return g != null && TYPES.containsKey(g.split(":")[0]) ? g : null;
    }

    private static int lvlOf(String glyph) {
        try {
            return Math.max(1, Math.min(3, Integer.parseInt(glyph.split(":")[1])));
        } catch (RuntimeException ex) {
            return 1;
        }
    }

    // ============================================================ гнізда у спорядженні

    /** 1 = зброя, 2 = броня, 0 = не підходить. */
    private int kindOf(ItemStack it) {
        if (it == null || it.getType().isAir() || it.getAmount() != 1) {
            return 0;
        }
        String n = it.getType().name();
        if (n.endsWith("_HELMET") || n.endsWith("_CHESTPLATE") || n.endsWith("_LEGGINGS") || n.endsWith("_BOOTS")) {
            return 2;
        }
        if (n.endsWith("_SWORD") || n.endsWith("_AXE") || n.endsWith("_SPEAR") || n.equals("MACE") || n.equals("TRIDENT")
                || n.equals("BOW") || n.equals("CROSSBOW")) {
            return 1;
        }
        CustomItems.Item d = pl.customItems == null ? null : pl.customItems.itemOf(it);
        return d != null && d.charge > 0 ? 1 : 0;
    }

    /** Гнізда предмета: масив довжиною кількості гнізд, порожнє гніздо = "". */
    private String[] sockets(ItemStack it) {
        int kind = kindOf(it);
        if (kind == 0) {
            return new String[0];
        }
        String[] out = new String[slotsFor(kind == 1)];
        java.util.Arrays.fill(out, "");
        String raw = it.hasItemMeta() ? it.getItemMeta().getPersistentDataContainer().get(keySockets, PersistentDataType.STRING) : null;
        if (raw != null) {
            String[] p = raw.split("\\|", -1);
            for (int i = 0; i < out.length && i < p.length; i++) {
                out[i] = TYPES.containsKey(p[i].split(":")[0]) ? p[i] : "";
            }
        }
        return out;
    }

    private void writeSockets(ItemStack it, String[] s) {
        ItemMeta m = it.getItemMeta();
        PersistentDataContainer pdc = m.getPersistentDataContainer();
        pdc.set(keySockets, PersistentDataType.STRING, String.join("|", s));
        List<net.kyori.adventure.text.Component> lore = m.hasLore() && m.lore() != null ? new ArrayList<>(m.lore()) : new ArrayList<>();
        int old = pdc.getOrDefault(keyLoreN, PersistentDataType.INTEGER, 0);
        for (int i = 0; i < old && !lore.isEmpty(); i++) {
            lore.remove(lore.size() - 1);
        }
        List<net.kyori.adventure.text.Component> add = new ArrayList<>();
        add.add(pl.text("&8── Гнізда гліфів ──"));
        for (String g : s) {
            if (g.isEmpty()) {
                add.add(pl.text("&8◇ порожнє гніздо"));
            } else {
                Type t = TYPES.get(g.split(":")[0]);
                int lvl = lvlOf(g);
                add.add(pl.text(t.color() + "◆ " + t.name() + " " + roman(lvl) + "&7: " + describe(t.key(), lvl)));
            }
        }
        lore.addAll(add);
        pdc.set(keyLoreN, PersistentDataType.INTEGER, add.size());
        m.lore(lore);
        it.setItemMeta(m);
    }

    /** Рівні гліфів зі зброї в основній руці: тип -> рівні в усіх гніздах. */
    private Map<String, List<Integer>> weaponGlyphs(Player p) {
        Map<String, List<Integer>> out = new HashMap<>();
        ItemStack h = p.getInventory().getItemInMainHand();
        if (kindOf(h) == 1) {
            collect(h, out, true);
        }
        return out;
    }

    /** Рівні гліфів з усіх частин броні на гравцеві. */
    private Map<String, List<Integer>> armorGlyphs(Player p) {
        Map<String, List<Integer>> out = new HashMap<>();
        for (ItemStack a : p.getInventory().getArmorContents()) {
            if (kindOf(a) == 2) {
                collect(a, out, false);
            }
        }
        return out;
    }

    private void collect(ItemStack it, Map<String, List<Integer>> out, boolean weapon) {
        for (String g : sockets(it)) {
            if (g.isEmpty()) {
                continue;
            }
            Type t = TYPES.get(g.split(":")[0]);
            if (t != null && t.weapon() == weapon) {
                out.computeIfAbsent(t.key(), k -> new ArrayList<>()).add(lvlOf(g));
            }
        }
    }

    /** Сила, поглинання й вампіризм з кількох гліфів одного типу складаються. */
    private static double sumPct(Map<String, List<Integer>> m, String key, java.util.function.IntToDoubleFunction per) {
        double sum = 0;
        for (int lvl : m.getOrDefault(key, List.of())) {
            sum += per.applyAsDouble(lvl);
        }
        return sum;
    }

    /** Вогняні гліфи не складаються: діє найвищий рівень. */
    private static int maxLvl(Map<String, List<Integer>> m, String key) {
        int best = 0;
        for (int lvl : m.getOrDefault(key, List.of())) {
            best = Math.max(best, lvl);
        }
        return best;
    }

    // ============================================================ Стіл гліфів

    static final class Table implements InventoryHolder {
        Inventory inv;
        Block block;
        int armed = -1;
        long armedAt;

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    // ---- Стіл гліфів як окремий блок: модель (ItemDisplay) над твердою основою (за замовчуванням бар'єр)

    private ItemStack makeTable() {
        ItemStack st = new ItemStack(Material.PAPER);
        ItemMeta m = st.getItemMeta();
        m.displayName(pl.text("&dСтіл гліфів"));
        m.lore(List.of(pl.text("&7Постав і натисни ПКМ, щоб вставити гліф"), pl.text("&7у зброю чи броню. ЛКМ - зламати.")));
        m.setItemModel(tableModel());
        m.getPersistentDataContainer().set(keyTable, PersistentDataType.BYTE, (byte) 2);
        st.setItemMeta(m);
        return st;
    }

    private NamespacedKey tableModel() {
        NamespacedKey k = NamespacedKey.fromString(cfg().getString("table-model", "questnpc:glyph_table").toLowerCase(Locale.ROOT));
        return k == null ? NamespacedKey.fromString("questnpc:glyph_table") : k;
    }

    private boolean isTableItem(ItemStack it) {
        return it != null && it.hasItemMeta()
                && it.getItemMeta().getPersistentDataContainer().getOrDefault(keyTable, PersistentDataType.BYTE, (byte) 0) == 2;
    }

    /** Модель столу на цьому блоці або null. */
    private org.bukkit.entity.ItemDisplay displayAt(Block b) {
        Location c = b.getLocation().add(0.5, 0.5, 0.5);
        for (Entity en : b.getWorld().getNearbyEntities(c, 0.45, 0.45, 0.45)) {
            if (en instanceof org.bukkit.entity.ItemDisplay d && d.getPersistentDataContainer().has(keyTable, PersistentDataType.BYTE)) {
                return d;
            }
        }
        return null;
    }

    private boolean isTable(Block b) {
        if (b == null) {
            return false;
        }
        Material legacy = legacyTableBlock();
        if (legacy != null && b.getType() == legacy) {
            return true;
        }
        return b.getType() == tableBase() && displayAt(b) != null;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onTableUse(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || e.getClickedBlock() == null || !cfg().getBoolean("enabled", true)) {
            return;
        }
        Player p = e.getPlayer();
        Block b = e.getClickedBlock();
        if (e.getAction() == Action.LEFT_CLICK_BLOCK) {
            if (b.getType() == tableBase() && displayAt(b) != null) {
                e.setCancelled(true);
                breakTable(p, b);
            }
            return;
        }
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (isTable(b) && !(p.isSneaking() && !hand.getType().isAir())) {
            e.setCancelled(true);
            openTable(p, b);
            return;
        }
        if (isTableItem(hand)) {
            e.setCancelled(true);
            placeTable(p, b, e.getBlockFace(), hand);
        }
    }

    private void placeTable(Player p, Block clicked, org.bukkit.block.BlockFace face, ItemStack hand) {
        Block target = clicked.isReplaceable() ? clicked : clicked.getRelative(face);
        if (!target.isReplaceable() || target.getY() >= target.getWorld().getMaxHeight()) {
            return;
        }
        Location c = target.getLocation().add(0.5, 0.5, 0.5);
        if (!target.getWorld().getNearbyEntities(c, 0.5, 0.5, 0.5, en -> en instanceof LivingEntity).isEmpty()) {
            return;
        }
        org.bukkit.block.BlockState before = target.getState();
        target.setType(tableBase(), false);
        org.bukkit.event.block.BlockPlaceEvent ev = new org.bukkit.event.block.BlockPlaceEvent(target, before, clicked, hand, p, true, EquipmentSlot.HAND);
        Bukkit.getPluginManager().callEvent(ev);
        if (ev.isCancelled()) {
            before.update(true, false);
            return;
        }
        float yaw = Math.round((p.getLocation().getYaw() + 180f) / 90f) * 90f;
        target.getWorld().spawn(c, org.bukkit.entity.ItemDisplay.class, d -> {
            ItemStack model = new ItemStack(Material.PAPER);
            ItemMeta mm = model.getItemMeta();
            mm.setItemModel(tableModel());
            model.setItemMeta(mm);
            d.setItemStack(model);
            d.setItemDisplayTransform(org.bukkit.entity.ItemDisplay.ItemDisplayTransform.NONE);
            d.setRotation(yaw, 0f);
            d.setPersistent(true);
            d.getPersistentDataContainer().set(keyTable, PersistentDataType.BYTE, (byte) 1);
        });
        if (p.getGameMode() != org.bukkit.GameMode.CREATIVE) {
            hand.setAmount(hand.getAmount() - 1);
        }
        p.swingMainHand();
        target.getWorld().playSound(c, Sound.BLOCK_WOOD_PLACE, 1f, 0.9f);
        target.getWorld().playSound(c, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.8f, 1.2f);
    }

    private void breakTable(Player p, Block b) {
        org.bukkit.event.block.BlockBreakEvent ev = new org.bukkit.event.block.BlockBreakEvent(b, p);
        ev.setDropItems(false);
        Bukkit.getPluginManager().callEvent(ev);
        if (ev.isCancelled()) {
            return;
        }
        org.bukkit.entity.ItemDisplay d = displayAt(b);
        if (d != null) {
            d.remove();
        }
        Location c = b.getLocation().add(0.5, 0.5, 0.5);
        b.setType(Material.AIR);
        c.getWorld().spawnParticle(Particle.BLOCK, c, 30, 0.3, 0.3, 0.3, 0, Material.DARK_OAK_PLANKS.createBlockData());
        c.getWorld().spawnParticle(Particle.ENCHANT, c, 20, 0.3, 0.4, 0.3, 0.5);
        c.getWorld().playSound(c, Sound.BLOCK_WOOD_BREAK, 1f, 0.9f);
        if (p.getGameMode() != org.bukkit.GameMode.CREATIVE) {
            c.getWorld().dropItemNaturally(c, makeTable());
        }
    }

    /** Рецепт Столу гліфів: золото й аметист зверху, дошки темного дуба, глибинний сланець знизу. */
    private NamespacedKey tableRecipeKey() {
        return new NamespacedKey(pl, "glyph_table");
    }

    private void registerTableRecipe() {
        Bukkit.removeRecipe(tableRecipeKey());
        if (!cfg().getBoolean("table-recipe", true)) {
            return;
        }
        org.bukkit.inventory.ShapedRecipe r = new org.bukkit.inventory.ShapedRecipe(tableRecipeKey(), makeTable());
        r.shape("GAG", "PPP", " S ");
        r.setIngredient('G', Material.GOLD_INGOT);
        r.setIngredient('A', Material.AMETHYST_SHARD);
        r.setIngredient('P', Material.DARK_OAK_PLANKS);
        r.setIngredient('S', Material.POLISHED_DEEPSLATE);
        Bukkit.addRecipe(r);
    }

    void openTable(Player p, Block b) {
        Table t = new Table();
        t.block = b;
        t.inv = Bukkit.createInventory(t, 27, pl.text("&5Стіл гліфів"));
        ItemStack fill = named(Material.BLACK_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < 27; i++) {
            t.inv.setItem(i, fill);
        }
        t.inv.setItem(SLOT_EQUIP, null);
        t.inv.setItem(SLOT_GLYPH, null);
        render(t);
        p.openInventory(t.inv);
        p.playSound(p.getLocation(), Sound.BLOCK_ENCHANTMENT_TABLE_USE, 0.7f, 1.3f);
    }

    private ItemStack named(Material m, String name, String... lore) {
        ItemStack st = new ItemStack(m);
        ItemMeta meta = st.getItemMeta();
        meta.displayName(pl.text(name));
        List<net.kyori.adventure.text.Component> l = new ArrayList<>();
        for (String s : lore) {
            l.add(pl.text(s));
        }
        if (!l.isEmpty()) {
            meta.lore(l);
        }
        meta.getPersistentDataContainer().set(keyTable, PersistentDataType.BYTE, (byte) 1);
        st.setItemMeta(meta);
        return st;
    }

    private void render(Table t) {
        ItemStack eq = t.inv.getItem(SLOT_EQUIP);
        ItemStack gl = t.inv.getItem(SLOT_GLYPH);
        String glyph = glyphOf(gl);
        int kind = kindOf(eq);
        String[] s = sockets(eq);
        ItemStack fill = named(Material.BLACK_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < SOCKET_SLOTS.length; i++) {
            int slot = SOCKET_SLOTS[i];
            if (kind == 0) {
                t.inv.setItem(slot, i == 0 ? named(Material.BARRIER, "&8Поклади зброю чи броню", "&7у ліве віконце, а гліф - поруч.") : fill);
                continue;
            }
            if (i >= s.length) {
                t.inv.setItem(slot, fill);
                continue;
            }
            List<String> lore = new ArrayList<>();
            String title;
            Material icon;
            if (s[i].isEmpty()) {
                title = "&7◇ Гніздо " + (i + 1) + ": порожнє";
                icon = Material.LIGHT_GRAY_DYE;
            } else {
                Type ty = TYPES.get(s[i].split(":")[0]);
                title = ty.color() + "◆ Гніздо " + (i + 1) + ": " + ty.name() + " " + roman(lvlOf(s[i]));
                icon = Material.AMETHYST_SHARD;
                lore.add("&7" + describe(ty.key(), lvlOf(s[i])));
            }
            if (glyph == null) {
                lore.add("&8Поклади гліф у праве віконце.");
            } else if (TYPES.get(glyph.split(":")[0]).weapon() != (kind == 1)) {
                lore.add(TYPES.get(glyph.split(":")[0]).weapon() ? "&cЦей гліф вставляється лише у зброю." : "&cЦей гліф вставляється лише в броню.");
            } else if (s[i].isEmpty()) {
                lore.add("&eНатисни, щоб вставити гліф.");
            } else if (t.armed == i && System.currentTimeMillis() - t.armedAt < confirmMs()) {
                title = "&c&lНатисни ще раз: старий гліф буде знищено";
                icon = Material.RED_DYE;
            } else {
                lore.add("&cНовий гліф знищить цей. Натисни, щоб замінити.");
            }
            t.inv.setItem(slot, named(icon, title, lore.toArray(new String[0])));
        }
        t.inv.setItem(SLOT_INFO, named(Material.BOOK, "&dСтіл гліфів",
                "&7Ліворуч - зброя чи броня, праворуч - гліф.",
                "&7Натисни на гніздо, щоб вставити гліф.",
                "&7Зброя: " + slotsFor(true) + " гн., кожна частина броні: " + slotsFor(false) + " гн.",
                "&cГліф не можна вийняти: новий знищує старий."));
    }

    private long confirmMs() {
        return Math.max(1, cfg().getInt("confirm-seconds", 4)) * 1000L;
    }

    private boolean fitsSlot(int slot, ItemStack it) {
        if (it == null || it.getType().isAir()) {
            return true;
        }
        return slot == SLOT_EQUIP ? kindOf(it) != 0 : glyphOf(it) != null;
    }

    @EventHandler(ignoreCancelled = true)
    public void onTableClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Table t) || !(e.getWhoClicked() instanceof Player p)) {
            return;
        }
        if (e.getAction() == InventoryAction.COLLECT_TO_CURSOR) {
            e.setCancelled(true);
            return;
        }
        int raw = e.getRawSlot();
        if (raw >= t.inv.getSize()) {
            // клік у власному інвентарі гравця
            if (e.isShiftClick()) {
                e.setCancelled(true);
                ItemStack it = e.getCurrentItem();
                int target = glyphOf(it) != null ? SLOT_GLYPH : kindOf(it) != 0 ? SLOT_EQUIP : -1;
                if (target >= 0 && t.inv.getItem(target) == null) {
                    t.inv.setItem(target, it.clone());
                    e.setCurrentItem(null);
                    t.armed = -1;
                    Bukkit.getScheduler().runTask(pl, () -> render(t));
                }
            }
            return;
        }
        e.setCancelled(true);
        if (raw == SLOT_EQUIP || raw == SLOT_GLYPH) {
            if (e.getClick() != ClickType.LEFT && e.getClick() != ClickType.RIGHT && !e.isShiftClick()) {
                return;
            }
            ItemStack in = t.inv.getItem(raw);
            if (e.isShiftClick()) {
                if (in != null) {
                    p.getInventory().addItem(in).values().forEach(r -> p.getWorld().dropItemNaturally(p.getLocation(), r));
                    t.inv.setItem(raw, null);
                }
            } else {
                ItemStack cur = e.getCursor();
                ItemStack curN = cur == null || cur.getType().isAir() ? null : cur;
                if (!fitsSlot(raw, curN)) {
                    p.sendActionBar(pl.text(raw == SLOT_EQUIP ? "&cСюди кладеться зброя чи броня (по одній)." : "&cСюди кладеться гліф."));
                    return;
                }
                t.inv.setItem(raw, curN);
                p.setItemOnCursor(in);
            }
            t.armed = -1;
            Bukkit.getScheduler().runTask(pl, () -> render(t));
            return;
        }
        for (int i = 0; i < SOCKET_SLOTS.length; i++) {
            if (raw == SOCKET_SLOTS[i]) {
                insert(p, t, i);
                return;
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onTableDrag(InventoryDragEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Table)) {
            return;
        }
        for (int s : e.getRawSlots()) {
            if (s < e.getView().getTopInventory().getSize()) {
                e.setCancelled(true);
                return;
            }
        }
    }

    private void insert(Player p, Table t, int idx) {
        ItemStack eq = t.inv.getItem(SLOT_EQUIP);
        ItemStack gl = t.inv.getItem(SLOT_GLYPH);
        String glyph = glyphOf(gl);
        int kind = kindOf(eq);
        if (kind == 0 || glyph == null) {
            return;
        }
        Type ty = TYPES.get(glyph.split(":")[0]);
        if (ty.weapon() != (kind == 1)) {
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.6f);
            return;
        }
        String[] s = sockets(eq);
        if (idx >= s.length) {
            return;
        }
        long now = System.currentTimeMillis();
        if (!s[idx].isEmpty() && !(t.armed == idx && now - t.armedAt < confirmMs())) {
            t.armed = idx;
            t.armedAt = now;
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, 0.5f);
            render(t);
            return;
        }
        String broken = s[idx];
        s[idx] = glyph;
        writeSockets(eq, s);
        t.inv.setItem(SLOT_EQUIP, eq);
        gl.setAmount(gl.getAmount() - 1);
        t.inv.setItem(SLOT_GLYPH, gl.getAmount() <= 0 ? null : gl);
        t.armed = -1;
        Location at = t.block.getLocation().add(0.5, 1.2, 0.5);
        if (!broken.isEmpty()) {
            Type bt = TYPES.get(broken.split(":")[0]);
            p.playSound(p.getLocation(), Sound.BLOCK_GLASS_BREAK, 0.9f, 0.8f);
            p.sendMessage(pl.text("&8Гліф " + bt.name() + " " + roman(lvlOf(broken)) + " тріснув і розсипався."));
        }
        at.getWorld().spawnParticle(Particle.ENCHANT, at, 40, 0.4, 0.4, 0.4, 0.6);
        at.getWorld().spawnParticle(Particle.END_ROD, at, 8, 0.2, 0.2, 0.2, 0.02);
        p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 1f, 1.2f);
        p.playSound(p.getLocation(), Sound.BLOCK_SMITHING_TABLE_USE, 0.6f, 1.4f);
        p.sendActionBar(pl.text(ty.color() + "Гліф " + ty.name() + " " + roman(lvlOf(glyph)) + " &7вставлено."));
        render(t);
    }

    @EventHandler
    public void onTableClose(InventoryCloseEvent e) {
        if (!(e.getInventory().getHolder() instanceof Table t) || !(e.getPlayer() instanceof Player p)) {
            return;
        }
        for (int slot : new int[]{SLOT_EQUIP, SLOT_GLYPH}) {
            ItemStack it = t.inv.getItem(slot);
            if (it != null && !it.getType().isAir()) {
                t.inv.setItem(slot, null);
                p.getInventory().addItem(it).values().forEach(r -> p.getWorld().dropItemNaturally(p.getLocation(), r));
            }
        }
    }

    /** Гліф - не інгредієнт: у верстаті з ним нічого не скрафтиш. */
    @EventHandler
    public void onCraft(PrepareItemCraftEvent e) {
        for (ItemStack it : e.getInventory().getMatrix()) {
            if (glyphOf(it) != null || isTableItem(it)) {
                e.getInventory().setResult(null);
                return;
            }
        }
    }

    // ============================================================ бій: гліфи

    private static Player attacker(Entity damager) {
        if (damager instanceof Player p) {
            return p;
        }
        if (damager instanceof Projectile pr && pr.getShooter() instanceof Player p) {
            return p;
        }
        return null;
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onRaw(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player) {
            rawDamage.put(e, e.getDamage());
        }
    }

    /** Лють і запуск унікального удару зарядженої зброї. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onAttack(EntityDamageByEntityEvent e) {
        Player p = attacker(e.getDamager());
        if (p == null || !(e.getEntity() instanceof LivingEntity victim) || victim.equals(p)) {
            return;
        }
        double f = sumPct(weaponGlyphs(p), "fury", this::fury);
        if (f > 0) {
            e.setDamage(e.getDamage() * (1.0 + f / 100.0));
        }
        if (striking || !(e.getDamager() instanceof Player)) {
            return;
        }
        ItemStack hand = p.getInventory().getItemInMainHand();
        CustomItems.Item d = pl.customItems.itemOf(hand);
        if (d == null || d.charge <= 0 || chargeOf(hand) < d.charge || !airborne(p)) {
            return;
        }
        unleashed.add(e);
        setCharge(p, hand, d, 0);
        String strike = d.strike;
        Bukkit.getScheduler().runTask(pl, () -> unleash(p, victim, strike));
    }

    private static boolean airborne(Player p) {
        @SuppressWarnings("deprecation")
        boolean ground = ((Entity) p).isOnGround();
        return !ground && p.getFallDistance() > 0.0f && !p.isInWater() && !p.isClimbing() && !p.isInsideVehicle();
    }

    /** Вампіризм і накопичення заряду - від шкоди, яка реально пройшла. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onAttackDone(EntityDamageByEntityEvent e) {
        Player p = attacker(e.getDamager());
        if (p == null || !(e.getEntity() instanceof LivingEntity victim) || victim.equals(p)) {
            return;
        }
        double dealt = Math.max(0.0, e.getFinalDamage());
        if (dealt <= 0) {
            return;
        }
        double v = sumPct(weaponGlyphs(p), "vampire", this::vampire);
        if (v > 0 && !p.isDead()) {
            org.bukkit.attribute.AttributeInstance mh = p.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH);
            double max = mh == null ? 20.0 : mh.getValue();
            p.setHealth(Math.min(max, p.getHealth() + dealt * v / 100.0));
            victim.getWorld().spawnParticle(Particle.DAMAGE_INDICATOR, victim.getLocation().add(0, 1, 0), 3, 0.2, 0.3, 0.2, 0.05);
        }
        if (striking || unleashed.contains(e) || !(e.getDamager() instanceof Player)) {
            return;
        }
        ItemStack hand = p.getInventory().getItemInMainHand();
        CustomItems.Item d = pl.customItems.itemOf(hand);
        if (d == null || d.charge <= 0) {
            return;
        }
        double before = chargeOf(hand);
        if (before >= d.charge) {
            p.sendActionBar(pl.text("&6&l⚡ ЗАРЯДЖЕНО! &eУдар у стрибку: " + strikeName(d.strike)));
            return;
        }
        double now = Math.min(d.charge, before + dealt);
        setCharge(p, hand, d, now);
        if (now >= d.charge) {
            p.sendActionBar(pl.text("&6&l⚡ ЗАРЯДЖЕНО! &eУдар у стрибку: " + strikeName(d.strike)));
            p.playSound(p.getLocation(), Sound.BLOCK_BEACON_POWER_SELECT, 0.8f, 1.6f);
            p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 1.2f);
            p.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, p.getLocation().add(0, 1.2, 0), 25, 0.4, 0.5, 0.4, 0.1);
        } else {
            p.sendActionBar(pl.text("&e⚡ Заряд " + bar(now / d.charge) + " &7" + (int) now + "/" + d.charge));
        }
    }

    /** Камінна шкіра: менше шкоди (не більше ліміту). */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHurt(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p)) {
            return;
        }
        double cut = Math.min(cfg().getDouble("stoneskin-cap", 60), sumPct(armorGlyphs(p), "stoneskin", this::stoneskin));
        if (cut > 0) {
            e.setDamage(e.getDamage() * (1.0 - cut / 100.0));
        }
    }

    /** Шкала «Жар» трьох вогняних гліфів. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHurtDone(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p)) {
            return;
        }
        Map<String, List<Integer>> ag = armorGlyphs(p);
        boolean any = false;
        for (String k : FIRE) {
            any |= ag.containsKey(k);
        }
        if (!any) {
            return;
        }
        double fin = Math.max(0.0, e.getFinalDamage());
        double raw = rawDamage.getOrDefault(e, e.getDamage());
        long now = System.currentTimeMillis();
        long win = window() * 1000L;
        Map<String, Deque<double[]>> m = heat.computeIfAbsent(p.getUniqueId(), k -> new HashMap<>());
        double best = 0;
        String fire = null;
        for (String k : FIRE) {
            if (!ag.containsKey(k)) {
                continue;
            }
            double amount = switch (k) {
                case "wound_fire" -> fin;
                case "ash_shield" -> Math.max(0.0, raw - fin);
                default -> raw;
            };
            Deque<double[]> dq = m.computeIfAbsent(k, x -> new ArrayDeque<>());
            if (amount > 0) {
                dq.addLast(new double[]{now, amount});
            }
            while (!dq.isEmpty() && now - dq.peekFirst()[0] > win) {
                dq.pollFirst();
            }
            double sum = 0;
            for (double[] x : dq) {
                sum += x[1];
            }
            double frac = sum / fireThreshold(k);
            if (frac >= 1.0 && fire == null) {
                fire = k;
            }
            best = Math.max(best, frac);
        }
        long ready = fireReady.getOrDefault(p.getUniqueId(), 0L);
        if (fire != null && now >= ready) {
            fireReady.put(p.getUniqueId(), now + Math.max(0, cfg().getInt("fire.cooldown", 10)) * 1000L);
            m.clear();
            String k = fire;
            int lvl = maxLvl(ag, k);
            Bukkit.getScheduler().runTask(pl, () -> fireNova(p, k, lvl));
        } else if (best > 0) {
            boolean cd = now < ready;
            p.sendActionBar(pl.text((cd ? "&8Жар (перезарядка) " : "&6Жар ") + bar(Math.min(1.0, best))));
        }
    }

    private static String bar(double frac) {
        int n = (int) Math.round(Math.max(0, Math.min(1, frac)) * 10);
        return "&6" + "▮".repeat(n) + "&8" + "▯".repeat(10 - n);
    }

    private void fireNova(Player p, String type, int lvl) {
        if (!p.isOnline() || p.isDead()) {
            return;
        }
        double r = fireRadius(type, lvl);
        double dmg = fireDamage(type, lvl);
        Location c = p.getLocation();
        for (int i = 0; i < 48; i++) {
            double a = Math.PI * 2 * i / 48;
            for (double d = 1.0; d <= r; d += 1.0) {
                c.getWorld().spawnParticle(Particle.FLAME, c.clone().add(Math.cos(a) * d, 0.3, Math.sin(a) * d), 1, 0.05, 0.1, 0.05, 0.02);
            }
        }
        c.getWorld().spawnParticle(Particle.EXPLOSION, c.clone().add(0, 1, 0), 2, 0.3, 0.3, 0.3, 0);
        c.getWorld().spawnParticle(Particle.LAVA, c.clone().add(0, 1, 0), 12, 0.6, 0.4, 0.6, 0);
        c.getWorld().playSound(c, Sound.ENTITY_BLAZE_SHOOT, 1f, 0.7f);
        c.getWorld().playSound(c, Sound.ENTITY_GENERIC_EXPLODE, 0.6f, 1.3f);
        for (Entity en : p.getNearbyEntities(r, r, r)) {
            if (!pl.creatures.isFoe(en) || en.getLocation().distanceSquared(c) > r * r) {
                continue;
            }
            LivingEntity le = (LivingEntity) en;
            hurt(le, dmg, p);
            le.setFireTicks(Math.max(le.getFireTicks(), 80));
            Vector away = le.getLocation().toVector().subtract(c.toVector()).setY(0);
            if (away.lengthSquared() < 0.01) {
                away = new Vector(0, 0, 1);
            }
            le.setVelocity(away.normalize().multiply(0.9).setY(0.45));
        }
        Type t = TYPES.get(type);
        p.sendActionBar(pl.text(t.color() + "&l" + t.name() + "!"));
    }

    private void hurt(LivingEntity le, double dmg, Player p) {
        striking = true;
        try {
            le.damage(dmg, p);
        } finally {
            striking = false;
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        heat.remove(e.getPlayer().getUniqueId());
        fireReady.remove(e.getPlayer().getUniqueId());
    }

    // ============================================================ заряджена зброя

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

    private double chargeOf(ItemStack it) {
        if (it == null || !it.hasItemMeta()) {
            return 0;
        }
        return it.getItemMeta().getPersistentDataContainer().getOrDefault(keyCharge, PersistentDataType.DOUBLE, 0.0);
    }

    private void setCharge(Player p, ItemStack hand, CustomItems.Item d, double v) {
        ItemMeta m = hand.getItemMeta();
        m.getPersistentDataContainer().set(keyCharge, PersistentDataType.DOUBLE, v);
        if (v >= d.charge) {
            m.setEnchantmentGlintOverride(true);
        } else if (d.glow) {
            m.setEnchantmentGlintOverride(true);
        } else {
            m.setEnchantmentGlintOverride(null);
        }
        hand.setItemMeta(m);
        p.getInventory().setItemInMainHand(hand);
    }

    private void unleash(Player p, LivingEntity victim, String strike) {
        if (!p.isOnline() || p.isDead()) {
            return;
        }
        String[] a = strike.split(":");
        String type = a[0].trim().toLowerCase(Locale.ROOT);
        double dmg = 8;
        if (a.length > 1) {
            try {
                dmg = Math.max(1, Double.parseDouble(a[1].trim()));
            } catch (NumberFormatException ignored) {
            }
        }
        p.sendActionBar(pl.text("&6&l" + strikeName(type) + "!"));
        switch (type) {
            case "fire" -> fireSlash(p, victim, dmg);
            case "chain" -> chain(p, victim, dmg);
            case "blood" -> blood(p, victim, dmg);
            case "dash" -> dash(p, victim, dmg);
            default -> shockwave(p, victim, dmg);
        }
    }

    private List<LivingEntity> foesNear(Location c, double r) {
        List<LivingEntity> out = new ArrayList<>();
        for (Entity en : c.getWorld().getNearbyEntities(c, r, r, r)) {
            if (pl.creatures.isFoe(en) && en.getLocation().distanceSquared(c) <= r * r) {
                out.add((LivingEntity) en);
            }
        }
        return out;
    }

    private void shockwave(Player p, LivingEntity victim, double dmg) {
        Location c = p.getLocation();
        Set<LivingEntity> hit = new HashSet<>(foesNear(c, 4.0));
        if (victim.isValid()) {
            hit.add(victim);
        }
        for (LivingEntity le : hit) {
            hurt(le, dmg, p);
            Vector away = le.getLocation().toVector().subtract(c.toVector()).setY(0);
            if (away.lengthSquared() < 0.01) {
                away = new Vector(0, 0, 1);
            }
            le.setVelocity(away.normalize().multiply(0.6).setY(0.9));
        }
        for (int i = 0; i < 36; i++) {
            double ang = Math.PI * 2 * i / 36;
            c.getWorld().spawnParticle(Particle.CLOUD, c.clone().add(Math.cos(ang) * 3.5, 0.2, Math.sin(ang) * 3.5), 1, 0, 0, 0, 0.02);
        }
        c.getWorld().spawnParticle(Particle.EXPLOSION, c.clone().add(0, 0.5, 0), 3, 0.8, 0.2, 0.8, 0);
        c.getWorld().playSound(c, Sound.ENTITY_GENERIC_EXPLODE, 0.8f, 0.8f);
        c.getWorld().playSound(c, Sound.ITEM_MACE_SMASH_GROUND_HEAVY, 1f, 0.9f);
    }

    private void fireSlash(Player p, LivingEntity victim, double dmg) {
        Location eye = p.getEyeLocation();
        Vector dir = eye.getDirection().setY(0);
        if (dir.lengthSquared() < 0.01) {
            dir = new Vector(0, 0, 1);
        }
        dir.normalize();
        Location c = p.getLocation();
        Set<LivingEntity> hit = new HashSet<>();
        if (victim.isValid()) {
            hit.add(victim);
        }
        for (LivingEntity le : foesNear(c, 6.0)) {
            Vector to = le.getLocation().toVector().subtract(c.toVector()).setY(0);
            if (to.lengthSquared() < 0.01 || to.normalize().dot(dir) > 0.8) {
                hit.add(le);
            }
        }
        for (LivingEntity le : hit) {
            hurt(le, dmg, p);
            le.setFireTicks(Math.max(le.getFireTicks(), 80));
        }
        Vector side = new Vector(-dir.getZ(), 0, dir.getX());
        for (double d = 1.0; d <= 6.0; d += 0.5) {
            for (double w = -d * 0.6; w <= d * 0.6; w += 0.5) {
                Location at = c.clone().add(dir.clone().multiply(d)).add(side.clone().multiply(w)).add(0, 1.0, 0);
                c.getWorld().spawnParticle(Particle.FLAME, at, 1, 0.05, 0.1, 0.05, 0.01);
            }
        }
        c.getWorld().playSound(c, Sound.ITEM_FIRECHARGE_USE, 1f, 0.8f);
        c.getWorld().playSound(c, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1f, 0.7f);
    }

    private void chain(Player p, LivingEntity victim, double dmg) {
        Set<LivingEntity> done = new HashSet<>();
        LivingEntity cur = victim;
        double d = dmg;
        for (int i = 0; i < 4 && cur != null && cur.isValid(); i++) {
            done.add(cur);
            cur.getWorld().strikeLightningEffect(cur.getLocation());
            hurt(cur, d, p);
            d *= 0.8;
            LivingEntity next = null;
            double best = 36.0;
            for (LivingEntity le : foesNear(cur.getLocation(), 6.0)) {
                double ds = le.getLocation().distanceSquared(cur.getLocation());
                if (!done.contains(le) && ds < best) {
                    best = ds;
                    next = le;
                }
            }
            cur = next;
        }
    }

    private void blood(Player p, LivingEntity victim, double dmg) {
        if (!victim.isValid()) {
            return;
        }
        Vector to = victim.getLocation().toVector().subtract(p.getLocation().toVector());
        if (to.lengthSquared() > 0.01) {
            p.setVelocity(to.normalize().multiply(0.6).setY(0.15));
        }
        hurt(victim, dmg, p);
        org.bukkit.attribute.AttributeInstance mh = p.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH);
        double max = mh == null ? 20.0 : mh.getValue();
        p.setHealth(Math.min(max, p.getHealth() + dmg * 0.5));
        victim.getWorld().spawnParticle(Particle.DAMAGE_INDICATOR, victim.getLocation().add(0, 1, 0), 20, 0.4, 0.5, 0.4, 0.1);
        p.getWorld().spawnParticle(Particle.HEART, p.getLocation().add(0, 2, 0), 4, 0.3, 0.2, 0.3, 0);
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_PLAYER_ATTACK_CRIT, 1f, 0.6f);
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_WARDEN_HEARTBEAT, 1f, 1.2f);
    }

    private void dash(Player p, LivingEntity victim, double dmg) {
        Vector dir = p.getLocation().getDirection().setY(0);
        if (dir.lengthSquared() < 0.01) {
            dir = new Vector(0, 0, 1);
        }
        p.setVelocity(dir.normalize().multiply(1.6).setY(0.2));
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1f, 1.4f);
        Set<LivingEntity> hit = new HashSet<>();
        if (victim.isValid()) {
            hit.add(victim);
            hurt(victim, dmg, p);
        }
        final int[] ticks = {0};
        Bukkit.getScheduler().runTaskTimer(pl, task -> {
            if (++ticks[0] > 8 || !p.isOnline() || p.isDead()) {
                task.cancel();
                return;
            }
            Location c = p.getLocation();
            c.getWorld().spawnParticle(Particle.SWEEP_ATTACK, c.clone().add(0, 1, 0), 1, 0, 0, 0, 0);
            for (LivingEntity le : foesNear(c, 1.8)) {
                if (hit.add(le)) {
                    hurt(le, dmg, p);
                }
            }
        }, 1L, 1L);
    }
}
