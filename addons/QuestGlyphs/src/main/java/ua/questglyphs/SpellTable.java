package ua.questglyphs;

import java.util.ArrayList;
import java.util.List;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

/**
 * Стіл Заклинача: пергамент ліворуч, Гліф Сили праворуч, клік по гнізду - вписати (коштує енергію).
 * Клік по зайнятому гнізду без гліфа - вийняти гліф назад (безкоштовно, гліф не губиться).
 */
final class SpellTable implements Listener {
    private static final int PARCH = 10;
    private static final int GLYPH = 12;
    private static final int[] SOCKETS = {14, 15, 16};
    private static final int INFO = 22;

    private final Magic m;

    SpellTable(Magic m) {
        this.m = m;
    }

    static final class Table implements InventoryHolder {
        Inventory inv;
        Block block;

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    void stop() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getOpenInventory().getTopInventory().getHolder() instanceof Table) {
                p.closeInventory();
            }
        }
    }

    private double cost() {
        return Math.max(0, m.getConfig().getDouble("inscribe-cost", 25));
    }

    void open(Player p, Block b) {
        Table t = new Table();
        t.block = b;
        t.inv = Bukkit.createInventory(t, 27, m.plugin.text("&5Стіл Заклинача"));
        ItemStack fill = m.plugin.stations.gui(Material.BLACK_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < 27; i++) {
            t.inv.setItem(i, fill);
        }
        t.inv.setItem(PARCH, null);
        t.inv.setItem(GLYPH, null);
        render(t);
        p.openInventory(t.inv);
        p.playSound(p.getLocation(), Sound.BLOCK_ENCHANTMENT_TABLE_USE, 0.7f, 0.9f);
    }

    private void render(Table t) {
        ItemStack parch = t.inv.getItem(PARCH);
        boolean hasParch = m.items.is(parch, "parchment");
        List<Spell> list = hasParch ? m.items.parchmentGlyphs(parch) : List.of();
        Spell glyph = m.items.spellOf(t.inv.getItem(GLYPH));
        ItemStack fill = m.plugin.stations.gui(Material.BLACK_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < SOCKETS.length; i++) {
            int slot = SOCKETS[i];
            if (!hasParch) {
                t.inv.setItem(slot, i == 0 ? m.plugin.stations.gui(Material.BARRIER, "&8Поклади пергамент",
                        "&7у ліве віконце, а Гліф Сили поруч.") : fill);
                continue;
            }
            if (i < list.size()) {
                Spell s = list.get(i);
                ItemStack show = m.items.glyph(s);
                var meta = show.getItemMeta();
                List<net.kyori.adventure.text.Component> lore = new ArrayList<>(meta.lore() == null ? List.of() : meta.lore());
                lore.add(m.plugin.text(""));
                lore.add(m.plugin.text(glyph == null ? "&eНатисни, щоб вийняти гліф." : "&eНатисни, щоб замінити (старий повернеться тобі)."));
                meta.lore(lore);
                meta.getPersistentDataContainer().set(m.plugin.keys.gui, PersistentDataType.BYTE, (byte) 1);
                show.setItemMeta(meta);
                t.inv.setItem(slot, show);
            } else if (i == list.size()) {
                if (glyph == null) {
                    t.inv.setItem(slot, m.plugin.stations.gui(Material.LIGHT_GRAY_DYE, "&7◇ Гніздо " + (i + 1) + ": порожнє",
                            "&8Поклади Гліф Сили в праве віконце."));
                } else if (list.contains(glyph)) {
                    t.inv.setItem(slot, m.plugin.stations.gui(Material.GRAY_DYE, "&cЦей гліф уже вписано", "&7Один гліф - один раз на пергамент."));
                } else {
                    t.inv.setItem(slot, m.plugin.stations.gui(Material.LIME_DYE, "&eВписати: " + glyph.tag() + glyph.title,
                            "&8Ціна: " + Flow.f(cost()) + " енергії з аметистів."));
                }
            } else {
                t.inv.setItem(slot, m.plugin.stations.gui(Material.LIGHT_GRAY_DYE, "&8◇ Гніздо " + (i + 1)));
            }
        }
        List<String> info = new ArrayList<>(List.of(
                "&7Ліворуч - Пергамент з гліфами, праворуч - Гліф Сили.",
                "&7Натисни на гніздо, щоб вписати гліф (" + Flow.f(cost()) + " енергії).",
                "&7Натисни на вписаний гліф, щоб вийняти його.",
                "&7Перший гліф - заклинання, інші - модифікатори."));
        if (hasParch && !list.isEmpty()) {
            Combo c = Combo.of(list);
            info.add("");
            info.add(c != null ? "&dКомбінація: &f" + c.describe : "&7Заклинання: &f" + list.get(0).title);
        }
        t.inv.setItem(INFO, m.plugin.stations.gui(Material.WRITABLE_BOOK, "&dСтіл Заклинача", info.toArray(new String[0])));
    }

    @EventHandler(ignoreCancelled = true)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Table t) || !(e.getWhoClicked() instanceof Player p)) {
            return;
        }
        if (e.getAction() == InventoryAction.COLLECT_TO_CURSOR) {
            e.setCancelled(true);
            return;
        }
        int raw = e.getRawSlot();
        if (raw >= t.inv.getSize()) {
            if (e.isShiftClick()) {
                e.setCancelled(true);
                shiftIn(t, e);
            }
            return;
        }
        e.setCancelled(true);
        if (raw == PARCH || raw == GLYPH) {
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
                if (curN != null && !fits(raw, curN)) {
                    p.sendActionBar(m.plugin.text(raw == PARCH ? "&cСюди кладеться Пергамент з гліфами." : "&cСюди кладеться Гліф Сили."));
                    return;
                }
                if (curN != null && curN.getAmount() > 1 && (in == null || in.getType().isAir())) {
                    ItemStack one = curN.clone();
                    one.setAmount(1);
                    t.inv.setItem(raw, one);
                    curN.setAmount(curN.getAmount() - 1);
                    p.setItemOnCursor(curN);
                } else if (curN == null || curN.getAmount() == 1) {
                    t.inv.setItem(raw, curN);
                    p.setItemOnCursor(in);
                }
            }
            Bukkit.getScheduler().runTask(m.plugin, () -> render(t));
            return;
        }
        for (int i = 0; i < SOCKETS.length; i++) {
            if (raw == SOCKETS[i]) {
                socket(p, t, i);
                return;
            }
        }
    }

    private boolean fits(int raw, ItemStack it) {
        return raw == PARCH ? m.items.is(it, "parchment") : m.items.spellOf(it) != null;
    }

    private void shiftIn(Table t, InventoryClickEvent e) {
        ItemStack it = e.getCurrentItem();
        if (it == null || it.getType().isAir()) {
            return;
        }
        for (int slot : new int[]{PARCH, GLYPH}) {
            ItemStack in = t.inv.getItem(slot);
            if ((in == null || in.getType().isAir()) && fits(slot, it)) {
                ItemStack one = it.clone();
                one.setAmount(1);
                t.inv.setItem(slot, one);
                it.setAmount(it.getAmount() - 1);
                e.setCurrentItem(it.getAmount() <= 0 ? null : it);
                Bukkit.getScheduler().runTask(m.plugin, () -> render(t));
                return;
            }
        }
    }

    private void socket(Player p, Table t, int idx) {
        ItemStack parch = t.inv.getItem(PARCH);
        if (!m.items.is(parch, "parchment")) {
            return;
        }
        List<Spell> list = new ArrayList<>(m.items.parchmentGlyphs(parch));
        ItemStack gl = t.inv.getItem(GLYPH);
        Spell glyph = m.items.spellOf(gl);
        if (idx < list.size()) {
            Spell old = list.get(idx);
            if (glyph != null) {
                if (list.contains(glyph)) {
                    p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.6f);
                    return;
                }
                if (!pay(p)) {
                    return;
                }
                list.set(idx, glyph);
                t.inv.setItem(GLYPH, null);
                ritual(t.block, gl, glyph);
            } else {
                list.remove(idx);
                p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_BREAK, 0.8f, 1.2f);
            }
            p.getInventory().addItem(m.items.glyph(old)).values().forEach(r -> p.getWorld().dropItemNaturally(p.getLocation(), r));
        } else if (idx == list.size() && glyph != null && !list.contains(glyph)) {
            if (!pay(p)) {
                return;
            }
            list.add(glyph);
            t.inv.setItem(GLYPH, null);
            ritual(t.block, gl, glyph);
            p.sendActionBar(m.plugin.text(glyph.tag() + glyph.title + " &7вписано в пергамент."));
        } else {
            return;
        }
        m.items.writeParchment(parch, list);
        t.inv.setItem(PARCH, parch);
        render(t);
    }

    private boolean pay(Player p) {
        if (!m.plugin.energy.consume(p, cost())) {
            p.sendActionBar(m.plugin.text("&cБракує енергії: потрібно " + Flow.f(cost()) + ", є " + Flow.f(Math.floor(m.plugin.energy.available(p))) + "."));
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.6f);
            return false;
        }
        p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 1f, 1.0f);
        p.playSound(p.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.8f, 0.8f);
        return true;
    }

    /** Гліф здіймається над столом, крутиться й розсипається кольором заклинання. */
    private void ritual(Block b, ItemStack glyphItem, Spell s) {
        if (b == null || glyphItem == null) {
            return;
        }
        Location c = b.getLocation().add(0.5, 1.15, 0.5);
        ItemStack show = glyphItem.clone();
        show.setAmount(1);
        ItemDisplay d = c.getWorld().spawn(c, ItemDisplay.class, x -> {
            x.setItemStack(show);
            x.setPersistent(false);
            x.setBillboard(Display.Billboard.FIXED);
            x.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(0.45f), new AxisAngle4f()));
            x.getPersistentDataContainer().set(m.plugin.keys.holo, PersistentDataType.BYTE, (byte) 1);
        });
        Particle.DustOptions dust = new Particle.DustOptions(s.color(), 1.1f);
        int[] tick = {0};
        Bukkit.getScheduler().runTaskTimer(m.plugin, task -> {
            int n = ++tick[0];
            if (n > 36 || !d.isValid()) {
                d.remove();
                task.cancel();
                return;
            }
            float rise = Math.min(0.6f, n * 0.02f);
            d.setInterpolationDelay(0);
            d.setInterpolationDuration(2);
            d.setTransformation(new Transformation(new Vector3f(0, rise, 0), new AxisAngle4f(n * 0.35f, 0, 1, 0),
                    new Vector3f(0.45f), new AxisAngle4f()));
            Location at = c.clone().add(0, rise, 0);
            at.getWorld().spawnParticle(Particle.DUST, at, 3, 0.25, 0.25, 0.25, 0, dust);
            if (n % 8 == 0) {
                at.getWorld().spawnParticle(Particle.ENCHANT, at, 20, 0.4, 0.4, 0.4, 0.6);
            }
            if (n == 34) {
                at.getWorld().spawnParticle(Particle.END_ROD, at, 16, 0.2, 0.2, 0.2, 0.08);
                at.getWorld().playSound(at, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 1.6f);
            }
        }, 1L, 1L);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrag(InventoryDragEvent e) {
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

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (e.getInventory().getHolder() instanceof Table t && e.getPlayer() instanceof Player p) {
            for (int slot : new int[]{PARCH, GLYPH}) {
                ItemStack it = t.inv.getItem(slot);
                if (it != null && !it.getType().isAir()) {
                    t.inv.setItem(slot, null);
                    p.getInventory().addItem(it).values().forEach(r -> p.getWorld().dropItemNaturally(p.getLocation(), r));
                }
            }
        }
    }
}
