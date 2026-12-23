package ua.questglyphs;

import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.inventory.PrepareSmithingEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ArmorMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.components.CustomModelDataComponent;
import org.bukkit.inventory.meta.trim.ArmorTrim;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Гліфи як предмети, гнізда у спорядженні, лор і вигляд (руна на іконці, обробка броні). */
final class Gear implements Listener {

    enum Kind { NONE, WEAPON, ARMOR, FOCUS }

    private final QuestGlyphs pl;
    private final Keys k;

    Gear(QuestGlyphs pl) {
        this.pl = pl;
        this.k = pl.keys;
    }

    // ============================================================ гліф як предмет

    ItemStack makeGlyph(Flow f, int lvl) {
        ItemStack st = new ItemStack(Material.ECHO_SHARD);
        ItemMeta m = st.getItemMeta();
        m.displayName(pl.text(f.color() + "Гліф: " + f.title + " " + Flow.roman(lvl)));
        List<Component> lore = new ArrayList<>();
        lore.add(pl.text("&7" + f.describe(lvl)));
        lore.add(pl.text(f.weapon ? "&8Вставляється у зброю." : "&8Вставляється в броню."));
        lore.add(pl.text("&8Встав на Столі гліфів. Вийняти не можна:"));
        lore.add(pl.text("&8новий гліф знищить старий. Працює, поки є"));
        lore.add(pl.text("&8заряд у твоїх аметистах."));
        m.lore(lore);
        m.setItemModel(new NamespacedKey(pl, "glyph_" + f.id + "_" + lvl));
        m.setEnchantmentGlintOverride(true);
        m.getPersistentDataContainer().set(k.glyph, PersistentDataType.STRING, f.id + ":" + lvl);
        st.setItemMeta(m);
        return st;
    }

    /** Гліф у руці: Потік і рівень, або null. */
    Slot glyphOf(ItemStack it) {
        if (it == null || it.getType() != Material.ECHO_SHARD || !it.hasItemMeta()) {
            return null;
        }
        return Slot.parse(it.getItemMeta().getPersistentDataContainer().get(k.glyph, PersistentDataType.STRING));
    }

    /** Вставлений гліф: Потік + рівень. */
    record Slot(Flow flow, int lvl) {
        static Slot parse(String s) {
            if (s == null || s.isEmpty()) {
                return null;
            }
            String[] a = s.split(":");
            Flow f = Flow.of(a[0]);
            if (f == null) {
                return null;
            }
            int l = 1;
            try {
                l = a.length > 1 ? Integer.parseInt(a[1].trim()) : 1;
            } catch (NumberFormatException ignored) {
            }
            return new Slot(f, Math.max(1, Math.min(3, l)));
        }

        String raw() {
            return flow.id + ":" + lvl;
        }
    }

    // ============================================================ якість і гнізда

    Kind kindOf(ItemStack it) {
        if (it == null || it.getType().isAir() || it.getAmount() != 1) {
            return Kind.NONE;
        }
        String fid = focusId(it);
        if (fid != null) {
            return Kind.FOCUS;
        }
        String n = it.getType().name();
        if (n.endsWith("_HELMET") || n.endsWith("_CHESTPLATE") || n.endsWith("_LEGGINGS") || n.endsWith("_BOOTS")) {
            return Kind.ARMOR;
        }
        if (n.endsWith("_SWORD") || n.endsWith("_AXE") || n.endsWith("_SPEAR") || n.equals("MACE") || n.equals("TRIDENT")
                || n.equals("BOW") || n.equals("CROSSBOW")) {
            return Kind.WEAPON;
        }
        if (it.hasItemMeta() && it.getItemMeta().getPersistentDataContainer().has(k.qChargeMax, PersistentDataType.INTEGER)) {
            return Kind.WEAPON;
        }
        return Kind.NONE;
    }

    private final org.bukkit.NamespacedKey magicType = new org.bukkit.NamespacedKey("questglyphs", "magic_type");
    private final org.bukkit.NamespacedKey magicId = new org.bukkit.NamespacedKey("questglyphs", "magic_id");

    /** id фокуса мага (wood, master...) або null. */
    String focusId(ItemStack it) {
        if (it == null || !it.hasItemMeta()) {
            return null;
        }
        PersistentDataContainer c = it.getItemMeta().getPersistentDataContainer();
        return "focus".equals(c.get(magicType, PersistentDataType.STRING)) ? c.get(magicId, PersistentDataType.STRING) : null;
    }

    /** Гліфи у фокусі: зброї - на влучання заклинанням, броні - захист мага після касту. */
    List<Slot> focusGlyphs(ItemStack focus) {
        List<Slot> out = new ArrayList<>();
        if (kindOf(focus) == Kind.FOCUS) {
            for (Slot g : sockets(focus)) {
                if (g != null) {
                    out.add(g);
                }
            }
        }
        return out;
    }

    boolean isDungeonItem(ItemStack it) {
        return it != null && it.hasItemMeta() && it.getItemMeta().getPersistentDataContainer().has(k.qCustomItem, PersistentDataType.STRING);
    }

    /** Кількість гнізд за якістю предмета (config sockets.*). */
    int socketCount(ItemStack it) {
        Kind kind = kindOf(it);
        if (kind == Kind.NONE) {
            return 0;
        }
        if (kind == Kind.FOCUS) {
            // фокус мага: 1 гніздо, Гримуар Заклинателя - 2; гліф зброї чи броні, будь-який
            boolean master = "master".equals(focusId(it));
            int v = pl.getConfig().getInt(master ? "sockets.focus.master" : "sockets.focus.default", master ? 2 : 1);
            return Math.max(0, Math.min(3, v));
        }
        String tier;
        String n = it.getType().name();
        if (isDungeonItem(it)) {
            tier = "dungeon";
        } else if (n.startsWith("NETHERITE_") || n.startsWith("DIAMOND_") || n.equals("MACE") || n.equals("TRIDENT")) {
            tier = "diamond";
        } else if (n.startsWith("IRON_") || n.startsWith("GOLDEN_") || n.equals("BOW") || n.equals("CROSSBOW")) {
            tier = "iron";
        } else {
            tier = "basic";
        }
        ConfigurationSection s = pl.getConfig().getConfigurationSection("sockets." + tier);
        int def = switch (tier) {
            case "dungeon" -> kind == Kind.WEAPON ? 3 : 2;
            case "diamond" -> kind == Kind.WEAPON ? 2 : 1;
            case "iron" -> 1;
            default -> 0;
        };
        int v = s == null ? def : s.getInt(kind == Kind.WEAPON ? "weapon" : "armor", def);
        return Math.max(0, Math.min(3, v));
    }

    /** Гнізда предмета; порожнє = null. */
    Slot[] sockets(ItemStack it) {
        int n = socketCount(it);
        Slot[] out = new Slot[n];
        if (n == 0 || !it.hasItemMeta()) {
            return out;
        }
        String raw = it.getItemMeta().getPersistentDataContainer().get(k.sockets, PersistentDataType.STRING);
        if (raw != null) {
            String[] p = raw.split("\\|", -1);
            for (int i = 0; i < n && i < p.length; i++) {
                out[i] = Slot.parse(p[i]);
            }
        }
        return out;
    }

    void writeSockets(ItemStack it, Slot[] s) {
        ItemMeta m = it.getItemMeta();
        PersistentDataContainer pdc = m.getPersistentDataContainer();
        String[] raw = new String[s.length];
        for (int i = 0; i < s.length; i++) {
            raw[i] = s[i] == null ? "" : s[i].raw();
        }
        pdc.set(k.sockets, PersistentDataType.STRING, String.join("|", raw));
        // лор: прибираємо свій старий блок у кінці й пишемо новий
        List<Component> lore = m.hasLore() && m.lore() != null ? new ArrayList<>(m.lore()) : new ArrayList<>();
        int old = pdc.getOrDefault(k.loreN, PersistentDataType.INTEGER, 0);
        for (int i = 0; i < old && !lore.isEmpty(); i++) {
            lore.remove(lore.size() - 1);
        }
        List<Component> add = new ArrayList<>();
        add.add(pl.text("&8── Гнізда гліфів ──"));
        for (Slot g : s) {
            if (g == null) {
                add.add(pl.text("&8◇ порожнє гніздо"));
            } else {
                add.add(pl.text(g.flow().color() + "◆ " + g.flow().title + " " + Flow.roman(g.lvl()) + "&7: "
                        + (kindOf(it) == Kind.FOCUS ? Hallow.focusDescribe(g.flow(), g.lvl()) : g.flow().describe(g.lvl()))));
            }
        }
        lore.addAll(add);
        pdc.set(k.loreN, PersistentDataType.INTEGER, add.size());
        m.lore(lore);
        if (kindOf(it) != Kind.FOCUS) {
            applyLook(m, it.getType(), s);
        }
        it.setItemMeta(m);
        applyLayer(it, s);
    }

    /** Руни на іконці зброї (custom_model_data, ресурс-пак). На броні візерунків немає. */
    private void applyLook(ItemMeta m, Material type, Slot[] s) {
        List<String> runes = new ArrayList<>();
        for (Slot g : s) {
            if (g != null && runes.size() < 2) {
                runes.add(g.flow().id);
            }
        }
        if (pl.getConfig().getBoolean("icon-runes", true)) {
            CustomModelDataComponent c = m.getCustomModelDataComponent();
            c.setStrings(runes);
            m.setCustomModelDataComponent(c);
        }
        // v1.0.2: руна більше не обробка. Свою стару обробку-руну знімаємо, обробку гравця не чіпаємо.
        if (m instanceof ArmorMeta am && am.hasTrim() && isGlyphTrim(am.getTrim())) {
            am.setTrim(null);
            am.removeItemFlags(ItemFlag.HIDE_ARMOR_TRIM);
        }
    }

    static boolean isGlyphTrim(ArmorTrim t) {
        try {
            if (t == null) {
                return false;
            }
            NamespacedKey key = io.papermc.paper.registry.RegistryAccess.registryAccess()
                    .getRegistry(io.papermc.paper.registry.RegistryKey.TRIM_PATTERN).getKey(t.getPattern());
            return key != null && "questglyphs".equals(key.getNamespace());
        } catch (RuntimeException ex) {
            return false;
        }
    }

    /**
     * v1.0.2: візерунків рун на броні немає. Броня з гліфами виглядає як звичайна, ковальські обробки гравця працюють.
     * Тут лише прибираємо слід тестової версії (asset_id questglyphs:...), щоб броня не стала невидимою.
     */
    void applyLayer(ItemStack it, Slot[] s) {
        if (it == null || !(it.getItemMeta() instanceof ArmorMeta)) {
            return;
        }
        io.papermc.paper.datacomponent.item.Equippable cur = it.getData(io.papermc.paper.datacomponent.DataComponentTypes.EQUIPPABLE);
        io.papermc.paper.datacomponent.item.Equippable proto = it.getType().getDefaultData(io.papermc.paper.datacomponent.DataComponentTypes.EQUIPPABLE);
        if (cur == null || proto == null || cur.assetId() == null || !"questglyphs".equals(cur.assetId().namespace())) {
            return;
        }
        it.setData(io.papermc.paper.datacomponent.DataComponentTypes.EQUIPPABLE, cur.toBuilder().assetId(proto.assetId()).build());
    }

    /** Броня з гліфами: при вході гравця знімаємо стару обробку-руну 1.0.1 і тестовий шар. */
    @EventHandler
    public void onJoinTrims(PlayerJoinEvent e) {
        for (ItemStack it : e.getPlayer().getInventory().getContents()) {
            if (it == null || !(it.getItemMeta() instanceof ArmorMeta am)) {
                continue;
            }
            if (!am.getPersistentDataContainer().has(k.sockets, PersistentDataType.STRING) && !(am.hasTrim() && isGlyphTrim(am.getTrim()))) {
                continue;
            }
            writeSockets(it, sockets(it));
        }
    }


    // ============================================================ що на гравці

    /** Гліфи зброї в основній руці. */
    Map<Flow, List<Integer>> weapon(Player p) {
        Map<Flow, List<Integer>> out = new EnumMap<>(Flow.class);
        ItemStack h = p.getInventory().getItemInMainHand();
        if (kindOf(h) == Kind.WEAPON) {
            collect(h, out, true);
        }
        return out;
    }

    /** Гліфи з усіх частин броні на гравці. */
    Map<Flow, List<Integer>> armor(Player p) {
        Map<Flow, List<Integer>> out = new EnumMap<>(Flow.class);
        for (ItemStack a : p.getInventory().getArmorContents()) {
            if (kindOf(a) == Kind.ARMOR) {
                collect(a, out, false);
            }
        }
        return out;
    }

    private void collect(ItemStack it, Map<Flow, List<Integer>> out, boolean weapon) {
        for (Slot g : sockets(it)) {
            if (g != null && g.flow().weapon == weapon) {
                out.computeIfAbsent(g.flow(), x -> new ArrayList<>()).add(g.lvl());
            }
        }
    }

    /** Числові Потоки (Ентропія, Прогресія, Зчеплення, Легкість, Час, Ковзання) складаються. */
    static double sum(Map<Flow, List<Integer>> m, Flow f) {
        double s = 0;
        for (int lvl : m.getOrDefault(f, List.of())) {
            s += f.v(lvl);
        }
        return s;
    }

    /** Решта: діє найвищий рівень. */
    static int max(Map<Flow, List<Integer>> m, Flow f) {
        int best = 0;
        for (int lvl : m.getOrDefault(f, List.of())) {
            best = Math.max(best, lvl);
        }
        return best;
    }

    // ============================================================ гліфи й аметисти - не інгредієнти

    @EventHandler
    public void onCraft(PrepareItemCraftEvent e) {
        for (ItemStack it : e.getInventory().getMatrix()) {
            if (glyphOf(it) != null || pl.energy.isAmethyst(it) || pl.furniture.kindOfItem(it) != null) {
                e.getInventory().setResult(null);
                return;
            }
        }
    }

    /** Ковальський стіл: обробки гравця дозволені на броні з гліфами. */
    @EventHandler
    public void onSmith(PrepareSmithingEvent e) {
        ItemStack res = e.getResult();
        if (res != null && res.hasItemMeta() && res.getItemMeta().getPersistentDataContainer().has(k.sockets, PersistentDataType.STRING)) {
            ItemStack copy = res.clone();
            applyLayer(copy, sockets(copy));
            e.setResult(copy);
        }
    }

    @EventHandler
    public void onAnvil(PrepareAnvilEvent e) {
        ItemStack first = e.getInventory().getFirstItem();
        ItemStack second = e.getInventory().getSecondItem();
        if (glyphOf(second) != null || pl.energy.isAmethyst(second) || pl.energy.isAmethyst(first)) {
            e.setResult(null);
        }
    }

    /** Точило не «ремонтує» аметисти (у них смужка заряду, а не міцності). */
    @EventHandler
    public void onGrind(org.bukkit.event.inventory.PrepareGrindstoneEvent e) {
        for (ItemStack it : new ItemStack[]{e.getInventory().getUpperItem(), e.getInventory().getLowerItem()}) {
            if (pl.energy.isAmethyst(it) || glyphOf(it) != null) {
                e.setResult(null);
                return;
            }
        }
    }

    static Slot[] copy(Slot[] s) {
        return Arrays.copyOf(s, s.length);
    }
}
