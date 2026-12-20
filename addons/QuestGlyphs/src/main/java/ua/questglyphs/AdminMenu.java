package ua.questglyphs;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Адмін-меню /glyphs menu: усі предмети аддона на чотирьох вкладках (зброя, броня, аметисти, магія). ЛКМ - взяти один, Шифт+ЛКМ - 16
 * (для гліфів), кнопка «Тестовий набір» видає готове спорядження, щоб одразу спробувати систему.
 */
final class AdminMenu implements Listener {

    private static final int TAB_WEAPON = 45;
    private static final int TAB_ARMOR = 46;
    private static final int TAB_ITEMS = 47;
    private static final int TAB_MAGIC = 48;
    private static final int KIT = 49;
    private static final int CLOSE = 53;

    private final QuestGlyphs pl;

    AdminMenu(QuestGlyphs pl) {
        this.pl = pl;
    }

    static final class Menu implements InventoryHolder {
        Inventory inv;
        int tab;
        final Map<Integer, ItemStack> give = new HashMap<>();

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    void open(Player p, int tab) {
        Menu m = new Menu();
        m.tab = tab;
        m.inv = Bukkit.createInventory(m, 54, pl.text("&5QuestGlyphs: предмети"));
        fill(m);
        p.openInventory(m.inv);
        p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.7f, 1.2f);
    }

    private void fill(Menu m) {
        m.inv.clear();
        m.give.clear();
        ItemStack pane = pl.stations.gui(Material.GRAY_STAINED_GLASS_PANE, " ");
        for (int i = 45; i < 54; i++) {
            m.inv.setItem(i, pane);
        }
        if (m.tab == 0 || m.tab == 1) {
            // стовпчик - Потік, рядок - рівень I..III
            int col = 0;
            for (Flow f : Flow.values()) {
                if (f.weapon != (m.tab == 0)) {
                    continue;
                }
                for (int lvl = 1; lvl <= 3; lvl++) {
                    put(m, (lvl - 1) * 9 + col, pl.gear.makeGlyph(f, lvl));
                }
                col++;
            }
            m.inv.setItem(36, pl.stations.gui(Material.BOOK, "&7Рядки: рівні I, II, III",
                    "&7ЛКМ - взяти гліф, Шифт+ЛКМ - 16 штук."));
        } else if (m.tab == 3) {
            fillMagic(m);
        } else {
            int s = 0;
            put(m, s++, pl.energy.make(false, pl.energy.capacity()));
            put(m, s++, pl.energy.make(false, pl.energy.capacity() * 0.5));
            put(m, s++, pl.energy.make(false, 0));
            put(m, s++, pl.energy.make(true, pl.energy.capacity()));
            put(m, s++, pl.casket.makeItem(List.of()));
            put(m, s++, fullCasket());
            s = 9;
            for (Furniture.Kind k : Furniture.Kind.values()) {
                if (k != Furniture.Kind.CASKET) {
                    put(m, s++, pl.furniture.makeItem(k));
                }
            }
            put(m, 18, new ItemStack(Material.AMETHYST_SHARD, 16));
            put(m, 19, new ItemStack(Material.REDSTONE_BLOCK, 16));
            put(m, 20, new ItemStack(Material.LAPIS_BLOCK, 16));
            put(m, 21, new ItemStack(Material.LIGHTNING_ROD, 4));
            int ss = 27;
            for (Seals.Def d : Seals.ALL) {
                put(m, ss++, pl.magic.seals.item(d.id()));
            }
            List<String> sb = new ArrayList<>();
            sb.add("&7Розклади на Ритуальному Вівтарі біля гліцинії");
            sb.add("&7точно ці предмети й ударь стилусом:");
            for (Seals.Def d : Seals.ALL) {
                sb.add(d.color() + d.title() + "&8: &7" + Seals.recipeText(d));
            }
            m.inv.setItem(37, pl.stations.gui(Material.WRITABLE_BOOK, "&dРецепти печаток", sb.toArray(new String[0])));
            m.inv.setItem(36, pl.stations.gui(Material.BOOK, "&7Аметисти, шкатулки й станції",
                    "&7Ряд 1: аметисти (повний, 50%, порожній, Сяючий),", "&7порожня й повна шкатулка.",
                    "&7Ряд 2: столи, станції й Ритуальний Вівтар.", "&7Ряд 3: сировина для станцій.",
                    "&7Ряд 4: дев'ять печаток."));
        }
        m.inv.setItem(TAB_WEAPON, tab(Material.IRON_SWORD, "&cГліфи зброї", m.tab == 0));
        m.inv.setItem(TAB_ARMOR, tab(Material.IRON_CHESTPLATE, "&bГліфи броні", m.tab == 1));
        m.inv.setItem(TAB_ITEMS, tab(Material.AMETHYST_SHARD, "&dАметисти й станції", m.tab == 2));
        m.inv.setItem(TAB_MAGIC, tab(Material.BLAZE_ROD, "&#b07affГліфи Сили (магія)", m.tab == 3));
        if (m.tab == 3) {
            m.inv.setItem(KIT, pl.stations.gui(Material.CHEST, "&6&lТестовий набір магії",
                    "&7Стіл Заклинача, фокус Майстра, 3 пергаменти, стилуси,", "&7сумочка з компонентами і всі 24 сигіли."));
        } else {
            m.inv.setItem(KIT, pl.stations.gui(Material.CHEST, "&6&lТестовий набір",
                    "&7Незеритовий меч (2 гнізда), незеритова броня,", "&7повна шкатулка, Стіл гліфів і по гліфу",
                    "&7кожного Потоку рівня II."));
        }
        m.inv.setItem(CLOSE, pl.stations.gui(Material.BARRIER, "&cЗакрити"));
    }

    /** Вкладка магії: ряди - Стихії, Форми, Сили; праворуч пергамент, сумочка, стіл; далі фокуси й компоненти. */
    private void fillMagic(Menu m) {
        MagicItems items = pl.magic.items;
        int[] row = new int[3];
        for (Sigil g : Sigil.values()) {
            int r = g.role.ordinal();
            put(m, r * 9 + row[r]++, items.sigil(g));
        }
        put(m, 8, items.parchment());
        put(m, 17, pl.magic.fullPouch(8));
        put(m, 26, pl.furniture.makeItem(Furniture.Kind.SPELL_TABLE));
        int s = 27;
        for (Focus f : Focus.values()) {
            put(m, s++, items.focus(f));
        }
        s = 37;
        List<String> elem = new ArrayList<>();
        elem.add("&7Звичайні ванільні предмети: з Сумочки або з інвентаря.");
        for (Sigil g : Sigil.values()) {
            if (g.role == Sigil.Role.ELEMENT) {
                elem.add(g.tag() + g.title + " &8- " + g.comp.color + g.comp.title);
            }
        }
        elem.add("&8Усі заклинання 2+ рівня: " + Comp.AMETHYST.color + Comp.AMETHYST.title);
        elem.add("&8Сильний призов (Уруз): " + Comp.VEX_WING.color + Comp.VEX_WING.title);
        for (Comp c : Comp.values()) {
            if (c.trophy()) {
                put(m, s++, items.comp(c, 8));
            }
        }
        put(m, 43, items.stylus());
        put(m, 50, items.thunderStylus(Math.max(1, pl.magic.getConfig().getInt("stylus.thunder-charges", 4))));
        put(m, 51, pl.magic.wisteria.sapling());
        put(m, 52, pl.magic.wisteria.petals(16));
        m.inv.setItem(44, pl.stations.gui(Material.BLAZE_POWDER, "&6Стихійні компоненти", elem.toArray(new String[0])));
        List<String> book = new ArrayList<>();
        book.add("&7Секретні поєднання сигілів:");
        for (Spell sp : Spell.values()) {
            book.add("&" + sp.hex + sp.title + " &8= &7" + sp.recipeText());
        }
        book.add("");
        book.add("&7Отала + Стихія = призов духа (з Урузом - сильного).");
        book.add("");
        book.add("&8Ряд 1: Стихії, ряд 2: Форми, ряд 3: Сили.");
        book.add("&8Праворуч: пергамент, сумочка, Стіл Заклинача.");
        book.add("&8Ряд 4: фокуси, ряд 5: компоненти і стилус;");
        book.add("&8внизу: громовий стилус, саджанець і пелюстки гліцинії.");
        book.add("&8ЛКМ - взяти, Шифт+ЛКМ - 16 штук.");
        m.inv.setItem(36, pl.stations.gui(Material.ENCHANTED_BOOK, "&dІменні заклинання", book.toArray(new String[0])));
    }

    private ItemStack tab(Material mat, String name, boolean active) {
        ItemStack it = pl.stations.gui(mat, (active ? "&l▶ " : "") + name);
        ItemMeta m = it.getItemMeta();
        m.setEnchantmentGlintOverride(active);
        it.setItemMeta(m);
        return it;
    }

    private void put(Menu m, int slot, ItemStack it) {
        m.give.put(slot, it.clone());
        m.inv.setItem(slot, it);
    }

    private ItemStack fullCasket() {
        List<ItemStack> c = new ArrayList<>();
        for (int i = 0; i < Casket.SIZE; i++) {
            c.add(pl.energy.make(i == Casket.SIZE - 1, pl.energy.capacity()));
        }
        return pl.casket.makeItem(c);
    }

    private void give(Player p, ItemStack it) {
        p.getInventory().addItem(it).values().forEach(r -> p.getWorld().dropItemNaturally(p.getLocation(), r));
    }

    private void kit(Player p) {
        give(p, new ItemStack(Material.NETHERITE_SWORD));
        give(p, new ItemStack(Material.NETHERITE_HELMET));
        give(p, new ItemStack(Material.NETHERITE_CHESTPLATE));
        give(p, new ItemStack(Material.NETHERITE_LEGGINGS));
        give(p, new ItemStack(Material.NETHERITE_BOOTS));
        give(p, fullCasket());
        give(p, pl.furniture.makeItem(Furniture.Kind.GLYPH_TABLE));
        for (Flow f : Flow.values()) {
            give(p, pl.gear.makeGlyph(f, 2));
        }
        p.sendMessage(pl.text("&aТестовий набір видано. Постав Стіл гліфів і встав гліфи у спорядження."));
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Menu m) || !(e.getWhoClicked() instanceof Player p)) {
            return;
        }
        e.setCancelled(true);
        int raw = e.getRawSlot();
        if (raw < 0 || raw >= 54 || !p.hasPermission("questglyphs.admin")) {
            return;
        }
        switch (raw) {
            case TAB_WEAPON, TAB_ARMOR, TAB_ITEMS -> {
                m.tab = raw - TAB_WEAPON;
                fill(m);
                p.playSound(p.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.8f, 1f);
                return;
            }
            case TAB_MAGIC -> {
                m.tab = 3;
                fill(m);
                p.playSound(p.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.8f, 1f);
                return;
            }
            case KIT -> {
                if (m.tab == 3) {
                    pl.magic.kit().forEach(it -> give(p, it));
                    p.sendMessage(pl.text("&aНабір магії видано. Постав Стіл Заклинача і впиши сигіли в пергамент."));
                } else {
                    kit(p);
                }
                p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.6f, 1.4f);
                return;
            }
            case CLOSE -> {
                p.closeInventory();
                return;
            }
            default -> {
            }
        }
        ItemStack it = m.give.get(raw);
        if (it == null) {
            return;
        }
        ItemStack out = it.clone();
        if (e.isShiftClick() && out.getMaxStackSize() > 1) {
            out.setAmount(Math.min(out.getMaxStackSize(), Math.max(16, out.getAmount())));
        }
        if (pl.casket.isCasket(out)) {
            // кожна шкатулка - окрема, з власним id
            out = pl.casket.makeItem(pl.casket.contents(out));
        }
        out.editMeta(mm -> mm.getPersistentDataContainer().remove(pl.keys.gui));
        give(p, out);
        p.playSound(p.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.5f, 1.4f);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Menu) {
            e.setCancelled(true);
        }
    }

    static boolean isMenuItem(ItemStack it) {
        return it != null && it.hasItemMeta() && it.getItemMeta().getPersistentDataContainer().has(QuestGlyphs.get().keys.gui, PersistentDataType.BYTE);
    }
}
