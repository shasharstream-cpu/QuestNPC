package ua.questglyphs;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Шкатулка аметистів: 9 гнізд лише для заряджених аметистів (без вкладення шкатулок).
 * У руці Шифт+ПКМ відкриває її; ПКМ по блоку ставить її як меблі, і тоді вона відкривається як скриня.
 */
final class Casket implements Listener {

    static final int SIZE = 9;

    private final QuestGlyphs pl;
    private final Keys k;
    private final Map<UUID, Placed> placedOpen = new HashMap<>();

    Casket(QuestGlyphs pl) {
        this.pl = pl;
        this.k = pl.keys;
    }

    /** Відкрита шкатулка з руки: гніздо хотбара й її id. */
    static final class Held implements InventoryHolder {
        Inventory inv;
        int slot;
        String id;

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    /** Відкрита поставлена шкатулка: одна спільна на всіх глядачів. */
    static final class Placed implements InventoryHolder {
        Inventory inv;
        UUID display;

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    void stop() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            InventoryHolder h = p.getOpenInventory().getTopInventory().getHolder();
            if (h instanceof Held || h instanceof Placed) {
                p.closeInventory();
            }
        }
    }

    // ============================================================ предмет і вміст

    boolean isCasket(ItemStack it) {
        return pl.furniture.kindOfItem(it) == Furniture.Kind.CASKET;
    }

    ItemStack makeItem(List<ItemStack> contents) {
        ItemStack st = new ItemStack(Material.PAPER);
        ItemMeta m = st.getItemMeta();
        m.setMaxStackSize(1);
        m.getPersistentDataContainer().set(k.furniture, PersistentDataType.STRING, Furniture.Kind.CASKET.id);
        m.getPersistentDataContainer().set(k.casketId, PersistentDataType.STRING, UUID.randomUUID().toString());
        st.setItemMeta(m);
        store(st, contents);
        return st;
    }

    List<ItemStack> contents(ItemStack it) {
        return it == null || !it.hasItemMeta() ? empty() : read(it.getItemMeta().getPersistentDataContainer());
    }

    boolean hasAny(ItemStack it) {
        for (ItemStack a : contents(it)) {
            if (a != null && !a.getType().isAir()) {
                return true;
            }
        }
        return false;
    }

    private static List<ItemStack> empty() {
        List<ItemStack> l = new ArrayList<>();
        for (int i = 0; i < SIZE; i++) {
            l.add(null);
        }
        return l;
    }

    private List<ItemStack> read(PersistentDataContainer pdc) {
        List<ItemStack> out = empty();
        List<byte[]> raw = pdc.get(k.contents, PersistentDataType.LIST.byteArrays());
        if (raw == null) {
            return out;
        }
        for (int i = 0; i < SIZE && i < raw.size(); i++) {
            byte[] b = raw.get(i);
            if (b != null && b.length > 0) {
                try {
                    out.set(i, ItemStack.deserializeBytes(b));
                } catch (RuntimeException ex) {
                    pl.getLogger().warning("Пошкоджений предмет у шкатулці: " + ex.getMessage());
                }
            }
        }
        return out;
    }

    private void write(PersistentDataContainer pdc, List<ItemStack> items) {
        List<byte[]> raw = new ArrayList<>();
        for (int i = 0; i < SIZE; i++) {
            ItemStack a = i < items.size() ? items.get(i) : null;
            raw.add(a == null || a.getType().isAir() ? new byte[0] : a.serializeAsBytes());
        }
        pdc.set(k.contents, PersistentDataType.LIST.byteArrays(), raw);
    }

    /** Вигляд за вмістом: порожня, з аметистами, із Сяючим. */
    private String state(List<ItemStack> items) {
        boolean any = false;
        for (ItemStack a : items) {
            if (pl.energy.isRadiant(a)) {
                return "casket_radiant";
            }
            any |= pl.energy.isAmethyst(a);
        }
        return any ? "casket_charged" : "casket";
    }

    /** Записує вміст у предмет-шкатулку й оновлює опис та модель. */
    void store(ItemStack it, List<ItemStack> items) {
        ItemMeta m = it.getItemMeta();
        write(m.getPersistentDataContainer(), items);
        int n = 0;
        int rad = 0;
        double sum = 0;
        for (ItemStack a : items) {
            if (pl.energy.isAmethyst(a)) {
                n++;
                sum += pl.energy.charge(a);
                if (pl.energy.isRadiant(a)) {
                    rad++;
                }
            }
        }
        m.displayName(pl.text(Furniture.Kind.CASKET.title));
        List<Component> lore = new ArrayList<>();
        lore.add(pl.text("&7Аметистів: &f" + n + "/" + SIZE + (rad > 0 ? " &d(Сяючих: " + rad + ")" : "")));
        lore.add(pl.text("&7Енергії: &f" + Flow.f(Math.floor(sum))));
        lore.add(pl.text("&8Гліфи беруть енергію спершу звідси."));
        for (String l : Furniture.Kind.CASKET.lore) {
            lore.add(pl.text(l));
        }
        m.lore(lore);
        m.setItemModel(pl.furniture.model(state(items)));
        it.setItemMeta(m);
    }

    private String idOf(ItemStack it) {
        return it == null || !it.hasItemMeta() ? null : it.getItemMeta().getPersistentDataContainer().get(k.casketId, PersistentDataType.STRING);
    }

    // ============================================================ шкатулка в руці

    void openHeld(Player p) {
        int slot = p.getInventory().getHeldItemSlot();
        ItemStack it = p.getInventory().getItem(slot);
        if (!isCasket(it)) {
            return;
        }
        String id = idOf(it);
        if (id == null) {
            // стара шкатулка без id: даємо id
            ItemMeta m = it.getItemMeta();
            id = UUID.randomUUID().toString();
            m.getPersistentDataContainer().set(k.casketId, PersistentDataType.STRING, id);
            it.setItemMeta(m);
            p.getInventory().setItem(slot, it);
        }
        Held h = new Held();
        h.slot = slot;
        h.id = id;
        h.inv = Bukkit.createInventory(h, SIZE, pl.text("&5Шкатулка аметистів"));
        List<ItemStack> c = contents(it);
        for (int i = 0; i < SIZE; i++) {
            ItemStack a = c.get(i);
            if (a != null) {
                pl.energy.refreshItem(a);
            }
            h.inv.setItem(i, a);
        }
        p.openInventory(h.inv);
        p.playSound(p.getLocation(), Sound.BLOCK_CHEST_OPEN, 0.6f, 1.4f);
        p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.6f, 1.2f);
    }

    private void saveHeld(Player p, Held h) {
        ItemStack it = p.getInventory().getItem(h.slot);
        if (!isCasket(it) || !h.id.equals(idOf(it))) {
            return;
        }
        List<ItemStack> l = new ArrayList<>();
        for (int i = 0; i < SIZE; i++) {
            l.add(h.inv.getItem(i));
        }
        store(it, l);
        p.getInventory().setItem(h.slot, it);
    }

    // ============================================================ поставлена шкатулка

    void onPlaced(ItemDisplay d, ItemStack src) {
        List<ItemStack> c = contents(src);
        write(d.getPersistentDataContainer(), c);
        pl.furniture.setModel(d, state(c));
    }

    void openPlaced(Player p, ItemDisplay d) {
        Placed h = placedOpen.get(d.getUniqueId());
        if (h == null) {
            h = new Placed();
            h.display = d.getUniqueId();
            h.inv = Bukkit.createInventory(h, SIZE, pl.text("&5Шкатулка аметистів"));
            List<ItemStack> c = read(d.getPersistentDataContainer());
            for (int i = 0; i < SIZE; i++) {
                ItemStack a = c.get(i);
                if (a != null) {
                    pl.energy.refreshItem(a);
                }
                h.inv.setItem(i, a);
            }
            placedOpen.put(d.getUniqueId(), h);
        }
        p.openInventory(h.inv);
        p.playSound(d.getLocation(), Sound.BLOCK_CHEST_OPEN, 0.6f, 1.4f);
    }

    private void savePlaced(Placed h) {
        Entity en = Bukkit.getEntity(h.display);
        if (!(en instanceof ItemDisplay d) || !d.isValid()) {
            return;
        }
        List<ItemStack> l = new ArrayList<>();
        for (int i = 0; i < SIZE; i++) {
            l.add(h.inv.getItem(i));
        }
        write(d.getPersistentDataContainer(), l);
        pl.furniture.setModel(d, state(l));
    }

    /** Шкатулку зламали: вміст їде разом із нею. */
    ItemStack onBroken(ItemDisplay d) {
        Placed h = placedOpen.remove(d.getUniqueId());
        if (h != null) {
            savePlaced(h);
            for (HumanEntity v : new ArrayList<>(h.inv.getViewers())) {
                v.closeInventory();
            }
        }
        return makeItem(read(d.getPersistentDataContainer()));
    }

    // ============================================================ обмеження вікна

    private boolean allowed(ItemStack it) {
        return it == null || it.getType().isAir() || pl.energy.isAmethyst(it);
    }

    @EventHandler(ignoreCancelled = true)
    public void onClick(InventoryClickEvent e) {
        InventoryHolder holder = e.getView().getTopInventory().getHolder();
        if (!(holder instanceof Held) && !(holder instanceof Placed) || !(e.getWhoClicked() instanceof Player p)) {
            return;
        }
        if (holder instanceof Held h) {
            // саму шкатулку не можна чіпати, поки вона відкрита
            if (e.getClickedInventory() == p.getInventory() && e.getSlot() == h.slot
                    || e.getClick() == ClickType.NUMBER_KEY && e.getHotbarButton() == h.slot
                    || e.getClick() == ClickType.SWAP_OFFHAND) {
                e.setCancelled(true);
                return;
            }
        }
        if (e.getAction() == InventoryAction.COLLECT_TO_CURSOR) {
            e.setCancelled(true);
            return;
        }
        boolean top = e.getRawSlot() < SIZE;
        if (top) {
            ItemStack put = e.getClick() == ClickType.NUMBER_KEY ? p.getInventory().getItem(e.getHotbarButton()) : e.getCursor();
            if (!allowed(put)) {
                e.setCancelled(true);
                p.sendActionBar(pl.text("&cУ шкатулку кладуться лише заряджені аметисти."));
                return;
            }
        } else if (e.isShiftClick() && !allowed(e.getCurrentItem())) {
            e.setCancelled(true);
            p.sendActionBar(pl.text("&cУ шкатулку кладуться лише заряджені аметисти."));
            return;
        }
        Bukkit.getScheduler().runTask(pl, () -> save(p, holder));
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrag(InventoryDragEvent e) {
        InventoryHolder holder = e.getView().getTopInventory().getHolder();
        if (!(holder instanceof Held) && !(holder instanceof Placed)) {
            return;
        }
        for (int s : e.getRawSlots()) {
            if (s < SIZE && !allowed(e.getOldCursor())) {
                e.setCancelled(true);
                return;
            }
        }
        if (e.getWhoClicked() instanceof Player p) {
            Bukkit.getScheduler().runTask(pl, () -> save(p, holder));
        }
    }

    private void save(Player p, InventoryHolder holder) {
        if (holder instanceof Held h) {
            saveHeld(p, h);
        } else if (holder instanceof Placed h) {
            savePlaced(h);
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        InventoryHolder holder = e.getInventory().getHolder();
        if (holder instanceof Held h && e.getPlayer() instanceof Player p) {
            saveHeld(p, h);
            p.playSound(p.getLocation(), Sound.BLOCK_CHEST_CLOSE, 0.5f, 1.4f);
        } else if (holder instanceof Placed h) {
            savePlaced(h);
            if (h.inv.getViewers().size() <= 1) {
                placedOpen.remove(h.display);
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent e) {
        if (e.getPlayer().getOpenInventory().getTopInventory().getHolder() instanceof Held h
                && h.id.equals(idOf(e.getItemDrop().getItemStack()))) {
            e.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onSwap(PlayerSwapHandItemsEvent e) {
        if (e.getPlayer().getOpenInventory().getTopInventory().getHolder() instanceof Held) {
            e.setCancelled(true);
        }
    }
}
