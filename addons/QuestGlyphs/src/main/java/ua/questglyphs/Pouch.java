package ua.questglyphs;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.BundleMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

/**
 * Сумочка компонентів: власне сховище (PDC), а не ванільний мішечок. Кожен компонент має своє гніздо
 * з лічильником (до magic.pouch.capacity штук). ПКМ у руці - меню; ПКМ компонентом по сумочці в інвентарі - вкласти;
 * автозбір піднятих компонентів. Старі сумочки-мішечки перетворюються самі.
 */
final class Pouch implements Listener {
    /** Три ряди під компоненти (до 27 видів), четвертий - кнопки. */
    private static final int SIZE = 36;
    private static final int[] SLOTS = java.util.stream.IntStream.range(0, 27).toArray();
    private static final int INFO = 27;
    private static final int STORE_ALL = 31;
    private static final int AUTO = 35;

    private final Magic pl;
    private final NamespacedKey data;
    private final NamespacedKey auto;

    Pouch(Magic pl) {
        this.pl = pl;
        this.data = new NamespacedKey(pl.plugin, "magic_pouch");
        this.auto = new NamespacedKey(pl.plugin, "magic_pouch_auto");
    }

    int capacity() {
        return Math.max(1, pl.getConfig().getInt("pouch.capacity", 256));
    }

    boolean isPouch(ItemStack it) {
        return pl.items.is(it, "pouch");
    }

    // ================================================================== вміст

    /** Вміст сумочки; стара (мішечок) читається з BundleMeta. */
    Map<Comp, Integer> contents(ItemStack it) {
        Map<Comp, Integer> out = new EnumMap<>(Comp.class);
        if (!isPouch(it)) {
            return out;
        }
        ItemMeta meta = it.getItemMeta();
        if (meta instanceof BundleMeta bm) {
            for (ItemStack in : bm.getItems()) {
                Comp c = pl.items.compOf(in);
                if (c != null) {
                    out.merge(c, in.getAmount(), Integer::sum);
                }
            }
            return out;
        }
        String raw = meta.getPersistentDataContainer().get(data, PersistentDataType.STRING);
        if (raw == null || raw.isEmpty()) {
            return out;
        }
        for (String part : raw.split(",")) {
            int i = part.indexOf(':');
            if (i <= 0) {
                continue;
            }
            Comp c = Comp.of(part.substring(0, i));
            try {
                int n = Integer.parseInt(part.substring(i + 1));
                if (c != null && n > 0) {
                    out.put(c, n);
                }
            } catch (NumberFormatException ignored) {
                // пропускаємо зіпсований запис
            }
        }
        return out;
    }

    /** Записує вміст; стару сумочку-мішечок перетворює на нову. Повертає предмет, який треба покласти у слот. */
    ItemStack write(ItemStack it, Map<Comp, Integer> map) {
        boolean on = autoOn(it);
        ItemStack target = it.getType() == Material.BUNDLE ? pl.items.pouch() : it;
        ItemMeta meta = target.getItemMeta();
        StringBuilder sb = new StringBuilder();
        int total = 0;
        for (Comp c : Comp.values()) {
            int n = map.getOrDefault(c, 0);
            if (n > 0) {
                if (!sb.isEmpty()) {
                    sb.append(',');
                }
                sb.append(c.id).append(':').append(n);
                total += n;
            }
        }
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        pdc.set(data, PersistentDataType.STRING, sb.toString());
        pdc.set(auto, PersistentDataType.BYTE, (byte) (on ? 1 : 0));
        List<net.kyori.adventure.text.Component> lore = new ArrayList<>();
        lore.add(MagicItems.text("&7ПКМ - відкрити. Компонент на сумочку (ПКМ) - вкласти."));
        lore.add(MagicItems.text("&7Автозбір: " + (on ? "&aувімкнено" : "&cвимкнено")));
        if (total == 0) {
            lore.add(MagicItems.text("&8Порожньо."));
        } else {
            lore.add(MagicItems.text(""));
            for (Comp c : Comp.values()) {
                int n = map.getOrDefault(c, 0);
                if (n > 0) {
                    lore.add(MagicItems.text(c.color + c.title + " &7×" + n));
                }
            }
        }
        meta.lore(lore);
        if (pl.getConfig().getBoolean("use-item-models", true)) {
            meta.setItemModel(new NamespacedKey("questmagic", total > 0 ? "pouch_full" : "pouch"));
        }
        target.setItemMeta(meta);
        return target;
    }

    boolean autoOn(ItemStack it) {
        if (!isPouch(it) || it.getItemMeta() instanceof BundleMeta) {
            return true;
        }
        return it.getItemMeta().getPersistentDataContainer().getOrDefault(auto, PersistentDataType.BYTE, (byte) 1) == 1;
    }

    /** Вкладає скільки влізе; повертає, скільки вклала. */
    private int add(Map<Comp, Integer> map, Comp c, int n) {
        int have = map.getOrDefault(c, 0);
        int put = Math.max(0, Math.min(n, capacity() - have));
        if (put > 0) {
            map.put(c, have + put);
        }
        return put;
    }

    /** Повна сумочка для адмін-меню й тестового набору. */
    ItemStack full(int each) {
        Map<Comp, Integer> map = new EnumMap<>(Comp.class);
        for (Comp c : Comp.values()) {
            map.put(c, each);
        }
        return write(pl.items.pouch(), map);
    }

    // ================================================================== для каста

    int count(PlayerInventory inv, Comp c) {
        int n = 0;
        for (ItemStack it : inv.getContents()) {
            if (isPouch(it)) {
                n += contents(it).getOrDefault(c, 0);
            }
        }
        return n;
    }

    /** Забирає з сумочок; повертає, скільки ще бракує. */
    int take(PlayerInventory inv, Comp c, int amount) {
        for (int slot = 0; slot < inv.getSize() && amount > 0; slot++) {
            ItemStack it = inv.getItem(slot);
            if (!isPouch(it)) {
                continue;
            }
            Map<Comp, Integer> map = contents(it);
            int have = map.getOrDefault(c, 0);
            if (have <= 0) {
                continue;
            }
            int t = Math.min(have, amount);
            amount -= t;
            if (have - t > 0) {
                map.put(c, have - t);
            } else {
                map.remove(c);
            }
            inv.setItem(slot, write(it, map));
        }
        return amount;
    }

    // ================================================================== меню

    static final class Menu implements InventoryHolder {
        Inventory inv;
        int slot;

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    void open(Player p, int slot) {
        Menu m = new Menu();
        m.slot = slot;
        m.inv = Bukkit.createInventory(m, SIZE, MagicItems.text("&6Сумочка компонентів"));
        render(p, m);
        p.openInventory(m.inv);
        p.playSound(p.getLocation(), Sound.ITEM_BUNDLE_DROP_CONTENTS, 0.6f, 1.2f);
    }

    private ItemStack pouchOf(Player p, Menu m) {
        ItemStack it = p.getInventory().getItem(m.slot);
        return isPouch(it) ? it : null;
    }

    private void render(Player p, Menu m) {
        ItemStack pouch = pouchOf(p, m);
        if (pouch == null) {
            p.closeInventory();
            return;
        }
        Map<Comp, Integer> map = contents(pouch);
        ItemStack fill = pl.plugin.stations.gui(Material.BROWN_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < SIZE; i++) {
            m.inv.setItem(i, fill);
        }
        Comp[] all = Comp.values();
        for (int i = 0; i < all.length && i < SLOTS.length; i++) {
            Comp c = all[i];
            int n = map.getOrDefault(c, 0);
            ItemStack icon;
            if (n > 0) {
                icon = pl.items.comp(c, Math.min(64, n));
                icon.setAmount(Math.max(1, Math.min(99, n)));
            } else {
                icon = pl.plugin.stations.gui(Material.LIGHT_GRAY_STAINED_GLASS_PANE, "&8" + c.title);
            }
            ItemMeta meta = icon.getItemMeta();
            meta.setMaxStackSize(99);
            meta.displayName(MagicItems.text(c.color + c.title + " &7" + n + "&8/" + capacity()));
            meta.lore(List.of(
                    MagicItems.text(n > 0 ? "&7ЛКМ - взяти стос, ПКМ - взяти один." : "&8Порожньо."),
                    MagicItems.text("&7Покласти: компонент на гніздо, або Шифт+ЛКМ в інвентарі.")));
            icon.setItemMeta(meta);
            if (n > 0) {
                icon.setAmount(Math.max(1, Math.min(99, n)));
            }
            m.inv.setItem(SLOTS[i], icon);
        }
        int total = map.values().stream().mapToInt(Integer::intValue).sum();
        m.inv.setItem(INFO, pl.plugin.stations.gui(Material.BOOK, "&6Сумочка компонентів",
                "&7Усього: &f" + total, "&7Кожен компонент - до &f" + capacity() + "&7 штук.",
                "&7Заклинання беруть компоненти спершу звідси."));
        m.inv.setItem(STORE_ALL, pl.plugin.stations.gui(Material.HOPPER, "&eСкласти все",
                "&7Перекласти всі компоненти з інвентаря в сумочку."));
        boolean on = autoOn(pouch);
        m.inv.setItem(AUTO, pl.plugin.stations.gui(on ? Material.LIME_DYE : Material.GRAY_DYE,
                "&7Автозбір: " + (on ? "&aувімкнено" : "&cвимкнено"),
                "&7Підняті з землі компоненти самі", "&7падають у сумочку. Клік - перемкнути."));
    }

    private Comp compAt(int raw) {
        Comp[] all = Comp.values();
        for (int i = 0; i < SLOTS.length && i < all.length; i++) {
            if (SLOTS[i] == raw) {
                return all[i];
            }
        }
        return null;
    }

    @EventHandler
    public void onMenuClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Menu m) || !(e.getWhoClicked() instanceof Player p)) {
            return;
        }
        e.setCancelled(true);
        ItemStack pouch = pouchOf(p, m);
        if (pouch == null) {
            p.closeInventory();
            return;
        }
        Map<Comp, Integer> map = contents(pouch);
        int raw = e.getRawSlot();
        PlayerInventory inv = p.getInventory();
        boolean changed = false;
        if (raw >= SIZE) {
            // інвентар гравця: Шифт+ЛКМ по компоненту - покласти стос
            ItemStack cur = e.getCurrentItem();
            Comp c = pl.items.compOf(cur);
            if (e.isShiftClick() && c != null) {
                int put = add(map, c, cur.getAmount());
                if (put == 0) {
                    pl.actionbar(p, "&cДля цього компонента місця більше немає.");
                    return;
                }
                cur.setAmount(cur.getAmount() - put);
                e.setCurrentItem(cur.getAmount() <= 0 ? null : cur);
                changed = true;
            }
        } else if (raw == STORE_ALL) {
            for (int s = 0; s < inv.getSize(); s++) {
                ItemStack it = inv.getItem(s);
                Comp c = pl.items.compOf(it);
                if (c == null) {
                    continue;
                }
                int put = add(map, c, it.getAmount());
                if (put > 0) {
                    it.setAmount(it.getAmount() - put);
                    inv.setItem(s, it.getAmount() <= 0 ? null : it);
                    changed = true;
                }
            }
        } else if (raw == AUTO) {
            ItemMeta meta = pouch.getItemMeta();
            meta.getPersistentDataContainer().set(auto, PersistentDataType.BYTE, (byte) (autoOn(pouch) ? 0 : 1));
            pouch.setItemMeta(meta);
            changed = true;
        } else {
            Comp c = compAt(raw);
            if (c == null) {
                return;
            }
            ItemStack cursor = e.getCursor();
            Comp onCursor = pl.items.compOf(cursor);
            if (onCursor != null) {
                // компонент на курсорі - покласти (ПКМ - один)
                int want = e.getClick() == ClickType.RIGHT ? 1 : cursor.getAmount();
                int put = add(map, onCursor, want);
                if (put > 0) {
                    cursor.setAmount(cursor.getAmount() - put);
                    p.setItemOnCursor(cursor.getAmount() <= 0 ? null : cursor);
                    changed = true;
                }
            } else if (cursor == null || cursor.isEmpty()) {
                int have = map.getOrDefault(c, 0);
                if (have <= 0) {
                    return;
                }
                ItemStack proto = pl.items.comp(c, 1);
                int n = e.getClick() == ClickType.RIGHT ? 1 : Math.min(have, proto.getMaxStackSize());
                ItemStack out = pl.items.comp(c, n);
                out.setAmount(n);
                if (e.isShiftClick()) {
                    int left = 0;
                    for (ItemStack l : inv.addItem(out).values()) {
                        left += l.getAmount();
                    }
                    n -= left;
                } else {
                    p.setItemOnCursor(out);
                }
                if (n > 0) {
                    if (have - n > 0) {
                        map.put(c, have - n);
                    } else {
                        map.remove(c);
                    }
                    changed = true;
                }
            }
        }
        if (changed) {
            inv.setItem(m.slot, write(pouchOf(p, m), map));
            p.playSound(p.getLocation(), Sound.ITEM_BUNDLE_INSERT, 0.6f, 1.0f);
            render(p, m);
        }
    }

    @EventHandler
    public void onMenuDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Menu) {
            e.setCancelled(true);
        }
    }

    /** ПКМ сумочкою в руці - відкрити. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onUse(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK)) {
            return;
        }
        Player p = e.getPlayer();
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (!isPouch(hand)) {
            return;
        }
        if (e.getAction() == Action.RIGHT_CLICK_BLOCK && e.getClickedBlock() != null
                && e.getClickedBlock().getType().isInteractable() && !p.isSneaking()) {
            return; // скрині, двері тощо працюють як завжди
        }
        e.setCancelled(true);
        int slot = p.getInventory().getHeldItemSlot();
        if (hand.getType() == Material.BUNDLE) {
            p.getInventory().setItem(slot, write(hand, contents(hand)));
        }
        open(p, slot);
    }

    /** ПКМ компонентом по сумочці в інвентарі - вкласти; ПКМ сумочкою по компоненту - теж. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onInvClick(InventoryClickEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Menu || !(e.getWhoClicked() instanceof Player p)
                || e.getClick() != ClickType.RIGHT) {
            return;
        }
        ItemStack cur = e.getCurrentItem();
        ItemStack cursor = e.getCursor();
        if (isPouch(cur) && pl.items.compOf(cursor) != null) {
            Map<Comp, Integer> map = contents(cur);
            int put = add(map, pl.items.compOf(cursor), cursor.getAmount());
            e.setCancelled(true);
            if (put > 0) {
                cursor.setAmount(cursor.getAmount() - put);
                p.setItemOnCursor(cursor.getAmount() <= 0 ? null : cursor);
                e.setCurrentItem(write(cur, map));
                p.playSound(p.getLocation(), Sound.ITEM_BUNDLE_INSERT, 0.6f, 1.0f);
            } else {
                pl.actionbar(p, "&cДля цього компонента місця більше немає.");
            }
        } else if (isPouch(cursor) && pl.items.compOf(cur) != null) {
            Map<Comp, Integer> map = contents(cursor);
            int put = add(map, pl.items.compOf(cur), cur.getAmount());
            e.setCancelled(true);
            if (put > 0) {
                cur.setAmount(cur.getAmount() - put);
                e.setCurrentItem(cur.getAmount() <= 0 ? null : cur);
                p.setItemOnCursor(write(cursor, map));
                p.playSound(p.getLocation(), Sound.ITEM_BUNDLE_INSERT, 0.6f, 1.0f);
            }
        } else if (isPouch(cur) || isPouch(cursor)) {
            // інше на сумочку ПКМ - нічого (не ванільний мішечок)
            if (cur != null && cur.getType() == Material.BUNDLE || cursor != null && cursor.getType() == Material.BUNDLE) {
                e.setCancelled(true);
            }
        }
    }

    /** Автозбір: піднятий компонент іде в першу сумочку з увімкненим автозбором. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent e) {
        if (!(e.getEntity() instanceof Player p)) {
            return;
        }
        Item drop = e.getItem();
        ItemStack st = drop.getItemStack();
        Comp c = pl.items.compOf(st);
        if (c == null) {
            return;
        }
        PlayerInventory inv = p.getInventory();
        int left = st.getAmount();
        for (int slot = 0; slot < inv.getSize() && left > 0; slot++) {
            ItemStack it = inv.getItem(slot);
            if (!isPouch(it) || !autoOn(it)) {
                continue;
            }
            Map<Comp, Integer> map = contents(it);
            int put = add(map, c, left);
            if (put > 0) {
                left -= put;
                inv.setItem(slot, write(it, map));
            }
        }
        if (left == st.getAmount()) {
            return;
        }
        e.setCancelled(true);
        p.playSound(p.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.3f, 1.4f);
        p.playSound(p.getLocation(), Sound.ITEM_BUNDLE_INSERT, 0.4f, 1.1f);
        if (left <= 0) {
            drop.remove();
        } else {
            st.setAmount(left);
            drop.setItemStack(st);
        }
    }

    /** Старі сумочки-мішечки перетворюються при вході гравця. */
    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        PlayerInventory inv = e.getPlayer().getInventory();
        for (int slot = 0; slot < inv.getSize(); slot++) {
            ItemStack it = inv.getItem(slot);
            if (isPouch(it) && it.getType() == Material.BUNDLE) {
                inv.setItem(slot, write(it, contents(it)));
            }
        }
    }
}
