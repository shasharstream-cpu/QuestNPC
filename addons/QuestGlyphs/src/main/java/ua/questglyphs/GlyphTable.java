package ua.questglyphs;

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
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * Стіл гліфів. Вкладка «Вставка»: предмет ліворуч, гліф праворуч, клік по гнізду; коштує енергію
 * (за замовчуванням чверть аметиста). Вкладка «Злиття»: 3 однакові гліфи I = гліф II;
 * 3 однакові гліфи II + Сяючий аметист = гліф III.
 */
final class GlyphTable implements Listener {

    // вставка
    private static final int EQUIP = 10;
    private static final int GLYPH = 12;
    private static final int[] SOCKETS = {14, 15, 16};
    // злиття
    private static final int[] FUSE = {10, 11, 12};
    private static final int CATALYST = 14;
    private static final int RESULT = 16;
    // спільне
    private static final int INFO = 22;
    private static final int TAB = 26;

    private final QuestGlyphs pl;

    GlyphTable(QuestGlyphs pl) {
        this.pl = pl;
    }

    static final class Table implements InventoryHolder {
        Inventory inv;
        Block block;
        boolean fusion;
        int armed = -1;
        long armedAt;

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
        return Math.max(0, pl.getConfig().getDouble("table.insert-cost", 25));
    }

    private long confirmMs() {
        return Math.max(1, pl.getConfig().getInt("table.confirm-seconds", 4)) * 1000L;
    }

    void open(Player p, Block b) {
        Table t = new Table();
        t.block = b;
        t.inv = Bukkit.createInventory(t, 27, pl.text("&5Стіл гліфів"));
        layout(t);
        p.openInventory(t.inv);
        p.playSound(p.getLocation(), Sound.BLOCK_ENCHANTMENT_TABLE_USE, 0.7f, 1.3f);
    }

    private void layout(Table t) {
        ItemStack fill = pl.stations.gui(Material.BLACK_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < 27; i++) {
            t.inv.setItem(i, fill);
        }
        if (t.fusion) {
            for (int s : FUSE) {
                t.inv.setItem(s, null);
            }
            t.inv.setItem(CATALYST, null);
        } else {
            t.inv.setItem(EQUIP, null);
            t.inv.setItem(GLYPH, null);
        }
        render(t);
    }

    private boolean isInput(Table t, int raw) {
        if (t.fusion) {
            return raw == FUSE[0] || raw == FUSE[1] || raw == FUSE[2] || raw == CATALYST;
        }
        return raw == EQUIP || raw == GLYPH;
    }

    private int[] inputs(Table t) {
        return t.fusion ? new int[]{FUSE[0], FUSE[1], FUSE[2], CATALYST} : new int[]{EQUIP, GLYPH};
    }

    private void render(Table t) {
        if (t.fusion) {
            renderFusion(t);
        } else {
            renderInsert(t);
        }
        t.inv.setItem(TAB, t.fusion
                ? pl.stations.gui(Material.SMITHING_TABLE, "&e← Вставка", "&7Вставити гліф у зброю чи броню.")
                : pl.stations.gui(Material.ECHO_SHARD, "&eЗлиття →", "&73 однакові гліфи I = гліф II,", "&73 однакові гліфи II + Сяючий аметист = III."));
    }

    private void renderInsert(Table t) {
        ItemStack eq = t.inv.getItem(EQUIP);
        Gear.Slot glyph = pl.gear.glyphOf(t.inv.getItem(GLYPH));
        Gear.Kind kind = pl.gear.kindOf(eq);
        Gear.Slot[] s = pl.gear.sockets(eq);
        ItemStack fill = pl.stations.gui(Material.BLACK_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < SOCKETS.length; i++) {
            int slot = SOCKETS[i];
            if (kind == Gear.Kind.NONE) {
                t.inv.setItem(slot, i == 0 ? pl.stations.gui(Material.BARRIER, "&8Поклади зброю, броню чи фокус", "&7у ліве віконце, а гліф поруч.") : fill);
                continue;
            }
            if (s.length == 0) {
                t.inv.setItem(slot, i == 0 ? pl.stations.gui(Material.BARRIER, "&cУ цьому предметі немає гнізд",
                        "&7Гнізда мають залізні, золоті, діамантові", "&7й незеритові речі, а найбільше - речі з підземель.") : fill);
                continue;
            }
            if (i >= s.length) {
                t.inv.setItem(slot, fill);
                continue;
            }
            List<String> lore = new ArrayList<>();
            String title;
            Material icon;
            if (s[i] == null) {
                title = "&7◇ Гніздо " + (i + 1) + ": порожнє";
                icon = Material.LIGHT_GRAY_DYE;
            } else {
                title = s[i].flow().color() + "◆ Гніздо " + (i + 1) + ": " + s[i].flow().title + " " + Flow.roman(s[i].lvl());
                icon = Material.AMETHYST_SHARD;
                lore.add("&7" + (kind == Gear.Kind.FOCUS ? Hallow.focusDescribe(s[i].flow(), s[i].lvl()) : s[i].flow().describe(s[i].lvl())));
            }
            if (glyph == null) {
                lore.add("&8Поклади гліф у праве віконце.");
            } else if (kind != Gear.Kind.FOCUS && glyph.flow().weapon != (kind == Gear.Kind.WEAPON)) {
                lore.add(glyph.flow().weapon ? "&cЦей гліф вставляється лише у зброю." : "&cЦей гліф вставляється лише в броню.");
            } else if (s[i] == null) {
                lore.add("&eНатисни, щоб вставити гліф.");
                lore.add("&8Ціна: " + Flow.f(cost()) + " енергії з аметистів.");
                icon = Material.LIME_DYE;
            } else if (t.armed == i && System.currentTimeMillis() - t.armedAt < confirmMs()) {
                title = "&c&lНатисни ще раз: старий гліф буде знищено";
                icon = Material.RED_DYE;
            } else {
                lore.add("&cНовий гліф знищить цей. Натисни, щоб замінити.");
                lore.add("&8Ціна: " + Flow.f(cost()) + " енергії з аметистів.");
            }
            t.inv.setItem(slot, pl.stations.gui(icon, title, lore.toArray(new String[0])));
        }
        t.inv.setItem(INFO, pl.stations.gui(Material.BOOK, "&dСтіл гліфів",
                "&7Ліворуч - зброя, броня чи фокус мага, праворуч - гліф.",
                "&7У фокус лягає будь-який гліф: він діє на заклинання.",
                "&7Натисни на гніздо, щоб вставити гліф.",
                "&7Вставка коштує " + Flow.f(cost()) + " енергії (з шкатулки чи аметистів).",
                "&cГліф не можна вийняти: новий знищує старий."));
    }

    // ============================================================ злиття

    /** Що вийде зі злиття, або null. */
    private Gear.Slot fusionResult(Table t) {
        Gear.Slot first = null;
        for (int s : FUSE) {
            ItemStack it = t.inv.getItem(s);
            Gear.Slot g = pl.gear.glyphOf(it);
            if (g == null || it.getAmount() != 1) {
                return null;
            }
            if (first == null) {
                first = g;
            } else if (first.flow() != g.flow() || first.lvl() != g.lvl()) {
                return null;
            }
        }
        if (first == null || first.lvl() >= 3) {
            return null;
        }
        if (first.lvl() == 2 && !pl.energy.isRadiant(t.inv.getItem(CATALYST))) {
            return null;
        }
        return new Gear.Slot(first.flow(), first.lvl() + 1);
    }

    private void renderFusion(Table t) {
        Gear.Slot res = fusionResult(t);
        if (res == null) {
            Gear.Slot g = pl.gear.glyphOf(t.inv.getItem(FUSE[0]));
            String hint = g != null && g.lvl() == 2 && !pl.energy.isRadiant(t.inv.getItem(CATALYST))
                    ? "&dДля III потрібен Сяючий аметист у віконці поруч." : "&7Поклади 3 однакові гліфи (по одному).";
            t.inv.setItem(RESULT, pl.stations.gui(Material.GRAY_DYE, "&8Злиття", hint));
        } else {
            ItemStack show = pl.gear.makeGlyph(res.flow(), res.lvl());
            ItemMeta m = show.getItemMeta();
            List<net.kyori.adventure.text.Component> lore = m.lore() == null ? new ArrayList<>() : new ArrayList<>(m.lore());
            lore.add(pl.text("&eНатисни, щоб злити."));
            m.lore(lore);
            m.getPersistentDataContainer().set(pl.keys.gui, PersistentDataType.BYTE, (byte) 1);
            show.setItemMeta(m);
            t.inv.setItem(RESULT, show);
        }
        t.inv.setItem(INFO, pl.stations.gui(Material.BOOK, "&dЗлиття гліфів",
                "&7Три однакові гліфи I стають одним гліфом II.",
                "&7Три однакові гліфи II + &dСяючий аметист &7- гліфом III.",
                "&7Сяючий аметист згорає повністю."));
    }

    private void fuse(Player p, Table t) {
        Gear.Slot res = fusionResult(t);
        if (res == null) {
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.6f);
            return;
        }
        for (int s : FUSE) {
            t.inv.setItem(s, null);
        }
        if (res.lvl() == 3) {
            t.inv.setItem(CATALYST, null);
        }
        ItemStack out = pl.gear.makeGlyph(res.flow(), res.lvl());
        p.getInventory().addItem(out).values().forEach(r -> p.getWorld().dropItemNaturally(p.getLocation(), r));
        ritual(t.block, out, res.flow());
        p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 1f, 0.8f);
        p.playSound(p.getLocation(), Sound.BLOCK_BEACON_POWER_SELECT, 0.7f, 1.6f);
        p.sendActionBar(pl.text(res.flow().color() + "Злиття: " + res.flow().title + " " + Flow.roman(res.lvl()) + "!"));
        render(t);
    }

    // ============================================================ кліки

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
                shiftIn(p, t, e);
            }
            return;
        }
        e.setCancelled(true);
        if (raw == TAB) {
            giveBack(p, t);
            t.fusion = !t.fusion;
            t.armed = -1;
            layout(t);
            p.playSound(p.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.8f, 1.0f);
            return;
        }
        if (isInput(t, raw)) {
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
                if (curN != null && !fits(t, raw, curN)) {
                    p.sendActionBar(pl.text(hint(t, raw)));
                    return;
                }
                if (curN != null && curN.getAmount() > 1 && (in == null || in.getType().isAir())) {
                    // кладемо по одному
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
            t.armed = -1;
            Bukkit.getScheduler().runTask(pl, () -> render(t));
            return;
        }
        if (t.fusion) {
            if (raw == RESULT) {
                fuse(p, t);
            }
            return;
        }
        for (int i = 0; i < SOCKETS.length; i++) {
            if (raw == SOCKETS[i]) {
                insert(p, t, i);
                return;
            }
        }
    }

    private boolean fits(Table t, int raw, ItemStack it) {
        if (t.fusion) {
            return raw == CATALYST ? pl.energy.isRadiant(it) : pl.gear.glyphOf(it) != null;
        }
        return raw == EQUIP ? pl.gear.kindOf(it) != Gear.Kind.NONE : pl.gear.glyphOf(it) != null;
    }

    private String hint(Table t, int raw) {
        if (t.fusion) {
            return raw == CATALYST ? "&cСюди кладеться Сяючий аметист." : "&cСюди кладеться гліф.";
        }
        return raw == EQUIP ? "&cСюди кладеться зброя чи броня (по одній)." : "&cСюди кладеться гліф.";
    }

    private void shiftIn(Player p, Table t, InventoryClickEvent e) {
        ItemStack it = e.getCurrentItem();
        if (it == null || it.getType().isAir()) {
            return;
        }
        for (int slot : inputs(t)) {
            ItemStack in = t.inv.getItem(slot);
            if ((in == null || in.getType().isAir()) && fits(t, slot, it)) {
                ItemStack one = it.clone();
                one.setAmount(1);
                t.inv.setItem(slot, one);
                it.setAmount(it.getAmount() - 1);
                e.setCurrentItem(it.getAmount() <= 0 ? null : it);
                t.armed = -1;
                Bukkit.getScheduler().runTask(pl, () -> render(t));
                return;
            }
        }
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

    private void insert(Player p, Table t, int idx) {
        ItemStack eq = t.inv.getItem(EQUIP);
        ItemStack gl = t.inv.getItem(GLYPH);
        Gear.Slot glyph = pl.gear.glyphOf(gl);
        Gear.Kind kind = pl.gear.kindOf(eq);
        if (kind == Gear.Kind.NONE || glyph == null) {
            return;
        }
        if (kind != Gear.Kind.FOCUS && glyph.flow().weapon != (kind == Gear.Kind.WEAPON)) {
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.6f);
            return;
        }
        Gear.Slot[] s = pl.gear.sockets(eq);
        if (idx >= s.length) {
            return;
        }
        long now = System.currentTimeMillis();
        if (s[idx] != null && !(t.armed == idx && now - t.armedAt < confirmMs())) {
            t.armed = idx;
            t.armedAt = now;
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, 0.5f);
            render(t);
            return;
        }
        if (!pl.energy.consume(p, cost())) {
            p.sendActionBar(pl.text("&cБракує енергії: потрібно " + Flow.f(cost()) + ", є " + Flow.f(Math.floor(pl.energy.available(p))) + "."));
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.6f);
            return;
        }
        Gear.Slot broken = s[idx];
        s[idx] = glyph;
        pl.gear.writeSockets(eq, s);
        t.inv.setItem(EQUIP, eq);
        t.inv.setItem(GLYPH, null);
        t.armed = -1;
        if (broken != null) {
            p.playSound(p.getLocation(), Sound.BLOCK_GLASS_BREAK, 0.9f, 0.8f);
            p.sendMessage(pl.text("&8Гліф " + broken.flow().title + " " + Flow.roman(broken.lvl()) + " тріснув і розсипався."));
        }
        ritual(t.block, gl, glyph.flow());
        if (pl.magic != null && pl.magic.guides != null) {
            pl.magic.guides.learn(p, "flow", glyph.flow().id);
        }
        p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 1f, 1.2f);
        p.playSound(p.getLocation(), Sound.BLOCK_SMITHING_TABLE_USE, 0.6f, 1.4f);
        p.sendActionBar(pl.text(glyph.flow().color() + "Гліф " + glyph.flow().title + " " + Flow.roman(glyph.lvl()) + " &7вставлено."));
        render(t);
    }

    /** Обряд над столом: гліф здіймається, крутиться, спалахує кольором Потоку й гасне. */
    void ritual(Block b, ItemStack glyphItem, Flow f) {
        if (b == null) {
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
            x.getPersistentDataContainer().set(pl.keys.holo, PersistentDataType.BYTE, (byte) 1);
        });
        Particle.DustOptions dust = new Particle.DustOptions(f.bukkitColor(), 1.1f);
        int[] tick = {0};
        Bukkit.getScheduler().runTaskTimer(pl, task -> {
            int n = ++tick[0];
            if (n > 40 || !d.isValid()) {
                d.remove();
                task.cancel();
                return;
            }
            float ang = n * 0.35f;
            float rise = Math.min(0.6f, n * 0.02f);
            d.setInterpolationDelay(0);
            d.setInterpolationDuration(2);
            d.setTransformation(new Transformation(new Vector3f(0, rise, 0), new AxisAngle4f(ang, 0, 1, 0),
                    new Vector3f(0.45f + (n > 30 ? (n - 30) * 0.04f : 0)), new AxisAngle4f()));
            Location at = c.clone().add(0, rise, 0);
            at.getWorld().spawnParticle(Particle.DUST, at, 3, 0.25, 0.25, 0.25, 0, dust);
            if (n % 8 == 0) {
                at.getWorld().spawnParticle(Particle.ENCHANT, at, 20, 0.4, 0.4, 0.4, 0.6);
            }
            if (n == 38) {
                at.getWorld().spawnParticle(Particle.ENCHANTED_HIT, at, 24, 0.3, 0.3, 0.3, 0.2);
                at.getWorld().spawnParticle(Particle.END_ROD, at, 16, 0.2, 0.2, 0.2, 0.08);
                at.getWorld().playSound(at, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 1.6f);
            }
        }, 1L, 1L);
    }

    private void giveBack(Player p, Table t) {
        for (int slot : inputs(t)) {
            ItemStack it = t.inv.getItem(slot);
            if (it != null && !it.getType().isAir() && !it.getItemMeta().getPersistentDataContainer().has(pl.keys.gui, PersistentDataType.BYTE)) {
                t.inv.setItem(slot, null);
                p.getInventory().addItem(it).values().forEach(r -> p.getWorld().dropItemNaturally(p.getLocation(), r));
            }
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (e.getInventory().getHolder() instanceof Table t && e.getPlayer() instanceof Player p) {
            giveBack(p, t);
        }
    }
}
