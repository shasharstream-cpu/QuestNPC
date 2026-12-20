package ua.questglyphs;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * «Нові блоки» аддона: модель з ресурс-пака (ItemDisplay) над невидимою твердою основою (бар'єр).
 * Ставляться й ламаються як блоки; для плагінів захисту викликаються BlockPlaceEvent і BlockBreakEvent.
 */
final class Furniture implements Listener {

    enum Kind {
        GLYPH_TABLE("glyph_table", "&dСтіл гліфів", Material.DARK_OAK_PLANKS,
                "&7ПКМ: вставити гліф у зброю чи броню", "&7або злити три гліфи в один сильніший."),
        SPELL_TABLE("spell_table", "&#b07affСтіл Заклинача", Material.DARK_OAK_PLANKS,
                "&7ПКМ: вписати Гліфи Сили в пергамент", "&7або вийняти їх назад."),
        CASKET("casket", "&#c890ffШкатулка аметистів", Material.DARK_OAK_PLANKS,
                "&7Шифт+ПКМ у руці: відкрити (9 аметистів).", "&7ПКМ по блоку: поставити, як скриню."),
        CONCENTRATOR("concentrator", "&#b48cffКонцентраційна станція", Material.AMETHYST_BLOCK,
                "&7Повільно заряджає до 9 аметистів сама,", "&7без палива. Не дає їм витікати."),
        INFUSER("infuser", "&#ff6a8aНаповнювальна станція", Material.REDSTONE_BLOCK,
                "&7Швидко заряджає 4 аметисти, спалюючи", "&7редстоун і лазурит (до 75%)."),
        CATCHER("lightning_catcher", "&#fff06aЛовець Блискавок", Material.COPPER_BLOCK,
                "&7Постав громовідвід згори. Блискавка в нього", "&7перетворює аметист на Сяючий."),
        RITUAL_ALTAR("ritual_altar", "&#c8a0ffРитуальний Вівтар", Material.MOSSY_COBBLESTONE,
                "&7Живе лише поруч із гліцинією (до 10 блоків).", "&7Розклади компоненти, потім ПКМ стилусом - печать.");

        final String id;
        final String title;
        final Material breakParticle;
        final String[] lore;

        Kind(String id, String title, Material breakParticle, String... lore) {
            this.id = id;
            this.title = title;
            this.breakParticle = breakParticle;
            this.lore = lore;
        }

        static Kind of(String id) {
            if (id == null) {
                return null;
            }
            String k = id.toLowerCase(Locale.ROOT);
            for (Kind x : values()) {
                if (x.id.equals(k)) {
                    return x;
                }
            }
            return null;
        }

        boolean station() {
            return this == CONCENTRATOR || this == INFUSER || this == CATCHER;
        }

        /** Великі меблі 2x2: займають блок і сусідів на +X, +Z, +X+Z. */
        boolean big() {
            return this == RITUAL_ALTAR;
        }
    }

    private final QuestGlyphs pl;
    private final Keys k;

    Furniture(QuestGlyphs pl) {
        this.pl = pl;
        this.k = pl.keys;
    }

    Material base() {
        Material m = Material.matchMaterial(pl.getConfig().getString("furniture.base", "BARRIER"));
        return m == null || !m.isBlock() || !m.isSolid() ? Material.BARRIER : m;
    }

    NamespacedKey model(String name) {
        return new NamespacedKey(pl, name);
    }

    // ============================================================ предмет

    ItemStack makeItem(Kind kind) {
        if (kind == Kind.CASKET) {
            return pl.casket.makeItem(List.of());
        }
        ItemStack st = new ItemStack(Material.PAPER);
        ItemMeta m = st.getItemMeta();
        m.displayName(pl.text(kind.title));
        List<Component> lore = new ArrayList<>();
        for (String l : kind.lore) {
            lore.add(pl.text(l));
        }
        m.lore(lore);
        m.setItemModel(model(kind.id));
        m.setMaxStackSize(16);
        m.getPersistentDataContainer().set(k.furniture, PersistentDataType.STRING, kind.id);
        st.setItemMeta(m);
        return st;
    }

    Kind kindOfItem(ItemStack it) {
        if (it == null || it.getType().isAir() || !it.hasItemMeta()) {
            return null;
        }
        return Kind.of(it.getItemMeta().getPersistentDataContainer().get(k.furniture, PersistentDataType.STRING));
    }

    // ============================================================ у світі

    ItemDisplay displayAt(Block b) {
        if (b == null || b.getType() != base()) {
            return null;
        }
        Location c = b.getLocation().add(0.5, 0.5, 0.5);
        for (Entity en : b.getWorld().getNearbyEntities(c, 0.45, 0.45, 0.45)) {
            if (en instanceof ItemDisplay d && d.getPersistentDataContainer().has(k.furniture, PersistentDataType.STRING)) {
                return d;
            }
        }
        // частина великих меблів 2x2: модель стоїть у блоці на -X / -Z
        for (int[] o : new int[][]{{-1, 0}, {0, -1}, {-1, -1}}) {
            Block origin = b.getRelative(o[0], 0, o[1]);
            Location oc = origin.getLocation().add(0.5, 0.5, 0.5);
            for (Entity en : b.getWorld().getNearbyEntities(oc, 0.45, 0.45, 0.45)) {
                if (en instanceof ItemDisplay d && kindOf(d) != null && kindOf(d).big()) {
                    return d;
                }
            }
        }
        return null;
    }

    /** Блоки, які займають меблі. */
    List<Block> footprint(ItemDisplay d, Kind kind) {
        Block o = blockOf(d);
        if (kind == null || !kind.big()) {
            return List.of(o);
        }
        return List.of(o, o.getRelative(1, 0, 0), o.getRelative(0, 0, 1), o.getRelative(1, 0, 1));
    }

    Kind kindOf(ItemDisplay d) {
        return d == null ? null : Kind.of(d.getPersistentDataContainer().get(k.furniture, PersistentDataType.STRING));
    }

    /** Блок під моделлю. */
    static Block blockOf(ItemDisplay d) {
        return d.getLocation().getBlock();
    }

    void setModel(ItemDisplay d, String name) {
        ItemStack it = new ItemStack(Material.PAPER);
        ItemMeta m = it.getItemMeta();
        m.setItemModel(model(name));
        it.setItemMeta(m);
        d.setItemStack(it);
        if (pl.bedrock != null) {
            pl.bedrock.update(d);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Player p = e.getPlayer();
        ItemStack hand = p.getInventory().getItemInMainHand();
        Kind inHand = kindOfItem(hand);
        // шкатулка: Шифт+ПКМ у руці відкриває її
        if (inHand == Kind.CASKET && p.isSneaking() && (e.getAction() == Action.RIGHT_CLICK_AIR || e.getAction() == Action.RIGHT_CLICK_BLOCK)) {
            e.setCancelled(true);
            pl.casket.openHeld(p);
            return;
        }
        Block b = e.getClickedBlock();
        if (b == null) {
            return;
        }
        ItemDisplay d = displayAt(b);
        Kind kind = kindOf(d);
        if (e.getAction() == Action.LEFT_CLICK_BLOCK && kind != null) {
            e.setCancelled(true);
            if (p.getGameMode() == GameMode.CREATIVE) {
                breakAt(p, b, d, kind);
            } else {
                startDig(p, b, d, kind);
            }
            return;
        }
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        if (kind == Kind.SPELL_TABLE) {
            e.setCancelled(true);
            pl.magic.table.use(p, b, d);
            return;
        }
        if (kind == Kind.RITUAL_ALTAR) {
            e.setCancelled(true);
            pl.magic.altar.use(p, blockOf(d), d);
            return;
        }
        if (kind != null && !(p.isSneaking() && !hand.getType().isAir())) {
            e.setCancelled(true);
            switch (kind) {
                case GLYPH_TABLE -> pl.table.open(p, b);
                case CASKET -> pl.casket.openPlaced(p, d);
                default -> pl.stations.open(p, d, kind);
            }
            return;
        }
        if (inHand != null && (p.isSneaking() || !b.getType().isInteractable() || kind != null)) {
            e.setCancelled(true);
            place(p, b, e.getBlockFace(), hand, inHand);
        }
    }

    private void place(Player p, Block clicked, BlockFace face, ItemStack hand, Kind kind) {
        Block target = clicked.isReplaceable() ? clicked : clicked.getRelative(face);
        if (!target.isReplaceable() || target.getY() >= target.getWorld().getMaxHeight()) {
            return;
        }
        Location c = target.getLocation().add(0.5, 0.5, 0.5);
        if (!target.getWorld().getNearbyEntities(c, 0.5, 0.5, 0.5, en -> en instanceof LivingEntity).isEmpty()) {
            return;
        }
        List<Block> extra = new ArrayList<>();
        if (kind.big()) {
            for (int[] o : new int[][]{{1, 0}, {0, 1}, {1, 1}}) {
                Block x = target.getRelative(o[0], 0, o[1]);
                Location xc = x.getLocation().add(0.5, 0.5, 0.5);
                if (!x.isReplaceable() || !x.getWorld().getNearbyEntities(xc, 0.5, 0.5, 0.5, en -> en instanceof LivingEntity).isEmpty()) {
                    p.sendActionBar(pl.text("&cТут замало місця: потрібно 2×2 вільних блоки."));
                    return;
                }
                extra.add(x);
            }
        }
        BlockState before = target.getState();
        target.setType(base(), false);
        BlockPlaceEvent ev = new BlockPlaceEvent(target, before, clicked, hand, p, true, EquipmentSlot.HAND);
        Bukkit.getPluginManager().callEvent(ev);
        if (ev.isCancelled()) {
            before.update(true, false);
            return;
        }
        for (Block x : extra) {
            x.setType(base(), false);
        }
        float yaw = kind.big() ? 0f : Math.round((p.getLocation().getYaw() + 180f) / 90f) * 90f;
        ItemStack src = hand.clone();
        ItemDisplay d = target.getWorld().spawn(c, ItemDisplay.class, x -> {
            x.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            x.setRotation(yaw, 0f);
            if (kind.big()) {
                // модель удвічі більша і зсунута в центр квадрата 2x2, низом на підлогу
                x.setTransformation(new org.bukkit.util.Transformation(new org.joml.Vector3f(0.5f, 0.5f, 0.5f),
                        new org.joml.AxisAngle4f(), new org.joml.Vector3f(2f), new org.joml.AxisAngle4f()));
            }
            x.setPersistent(true);
            x.getPersistentDataContainer().set(k.furniture, PersistentDataType.STRING, kind.id);
        });
        setModel(d, kind.id);
        if (kind == Kind.CASKET) {
            pl.casket.onPlaced(d, src);
        } else if (kind.station()) {
            pl.stations.onPlaced(d, kind);
        }
        if (p.getGameMode() != GameMode.CREATIVE) {
            hand.setAmount(hand.getAmount() - 1);
        }
        p.swingMainHand();
        target.getWorld().playSound(c, kind == Kind.CATCHER ? Sound.BLOCK_COPPER_PLACE : Sound.BLOCK_WOOD_PLACE, 1f, 0.9f);
        target.getWorld().playSound(c, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.8f, 1.2f);
    }

    /** Хто що копає: гравець -> {блок, прогрес 0..1, задача}. Ламається, як звичайний блок, з затиснутою кнопкою. */
    private final java.util.Map<java.util.UUID, Dig> digs = new java.util.HashMap<>();

    private static final class Dig {
        Block block;
        float progress;
        org.bukkit.scheduler.BukkitTask task;
    }

    /** Дерев'яні меблі - сокирою, станції - кайлом. */
    private static boolean rightTool(Kind kind, Material tool) {
        String n = tool.name();
        boolean wooden = kind == Kind.GLYPH_TABLE || kind == Kind.SPELL_TABLE || kind == Kind.CASKET;
        return wooden ? n.endsWith("_AXE") : n.endsWith("_PICKAXE");
    }

    /** Швидкість інструмента, як у ванілі: рука 1, дерево 2, камінь 4, залізо 6, діамант 8, незерит 9, золото 12. */
    private static float toolSpeed(Kind kind, ItemStack tool) {
        if (tool == null || !rightTool(kind, tool.getType())) {
            return 1f;
        }
        String n = tool.getType().name();
        float sp = n.startsWith("WOODEN") ? 2 : n.startsWith("STONE") ? 4 : n.startsWith("IRON") ? 6
                : n.startsWith("DIAMOND") ? 8 : n.startsWith("NETHERITE") ? 9 : n.startsWith("GOLDEN") ? 12 : n.startsWith("COPPER") ? 5 : 2;
        int eff = tool.getEnchantmentLevel(org.bukkit.enchantments.Enchantment.EFFICIENCY);
        return eff > 0 ? sp + eff * eff + 1 : sp;
    }

    /** Твердість: столи й шкатулка як верстак, станції як мідний блок (furniture.hardness-wood / hardness-station). */
    private float hardness(Kind kind) {
        boolean wooden = kind == Kind.GLYPH_TABLE || kind == Kind.SPELL_TABLE || kind == Kind.CASKET;
        return (float) Math.max(0.05, pl.getConfig().getDouble(wooden ? "furniture.hardness-wood" : "furniture.hardness-station", wooden ? 2.5 : 3.5));
    }

    /** Початок копання: доки гравець тримає кнопку й дивиться на блок, тріщини ростуть, як на звичайному блоці. */
    private void startDig(Player p, Block b, ItemDisplay d, Kind kind) {
        Dig old = digs.get(p.getUniqueId());
        if (old != null) {
            if (old.block.equals(b)) {
                return;
            }
            stopDig(p);
        }
        Dig dig = new Dig();
        dig.block = b;
        digs.put(p.getUniqueId(), dig);
        Location c = b.getLocation().add(0.5, 0.5, 0.5);
        org.bukkit.block.data.BlockData look = kind.breakParticle.createBlockData();
        int[] tick = {0};
        dig.task = Bukkit.getScheduler().runTaskTimer(pl, () -> {
            Block target = p.isOnline() ? p.getTargetBlockExact(6) : null;
            if (!b.equals(target) || !d.isValid() || b.getType() != base()) {
                stopDig(p);
                return;
            }
            float per = toolSpeed(kind, p.getInventory().getItemInMainHand()) / hardness(kind) / 30f;
            if (!p.isOnGround()) {
                per /= 5f;
            }
            dig.progress += per;
            if (dig.progress >= 1f) {
                stopDig(p);
                breakAt(p, b, d, kind);
                return;
            }
            p.sendBlockDamage(b.getLocation(), Math.min(0.99f, dig.progress));
            if (tick[0]++ % 4 == 0) {
                c.getWorld().playSound(c, look.getSoundGroup().getHitSound(), 0.5f, 0.6f);
                c.getWorld().spawnParticle(Particle.BLOCK, c, 3, 0.3, 0.3, 0.3, 0, look);
            }
        }, 0L, 1L);
    }

    private void stopDig(Player p) {
        Dig dig = digs.remove(p.getUniqueId());
        if (dig != null) {
            dig.task.cancel();
            if (p.isOnline()) {
                p.sendBlockDamage(dig.block.getLocation(), 0f);
            }
        }
    }

    @EventHandler
    public void onAbort(org.bukkit.event.block.BlockDamageAbortEvent e) {
        Dig dig = digs.get(e.getPlayer().getUniqueId());
        if (dig != null && dig.block.equals(e.getBlock())) {
            stopDig(e.getPlayer());
        }
    }

    @EventHandler
    public void onQuit(org.bukkit.event.player.PlayerQuitEvent e) {
        stopDig(e.getPlayer());
    }

    private void breakAt(Player p, Block b, ItemDisplay d, Kind kind) {
        BlockBreakEvent ev = new BlockBreakEvent(b, p);
        ev.setDropItems(false);
        Bukkit.getPluginManager().callEvent(ev);
        if (ev.isCancelled()) {
            return;
        }
        Location c = b.getLocation().add(0.5, 0.5, 0.5);
        List<ItemStack> drops = new ArrayList<>();
        switch (kind) {
            case CASKET -> drops.add(pl.casket.onBroken(d));
            case GLYPH_TABLE -> drops.add(makeItem(kind));
            case SPELL_TABLE -> {
                drops.addAll(pl.magic.table.onBroken(d));
                drops.add(makeItem(kind));
            }
            case RITUAL_ALTAR -> {
                drops.addAll(pl.magic.altar.onBroken(blockOf(d), d));
                drops.add(makeItem(kind));
            }
            default -> {
                drops.addAll(pl.stations.onBroken(d));
                drops.add(makeItem(kind));
            }
        }
        pl.bedrock.untrack(d);
        List<Block> foot = footprint(d, kind);
        d.remove();
        b.setType(Material.AIR);
        for (Block x : foot) {
            if (x.getType() == base()) {
                x.setType(Material.AIR);
            }
        }
        c.getWorld().spawnParticle(Particle.BLOCK, c, 30, 0.3, 0.3, 0.3, 0, kind.breakParticle.createBlockData());
        c.getWorld().spawnParticle(Particle.ENCHANT, c, 20, 0.3, 0.4, 0.3, 0.5);
        c.getWorld().playSound(c, Sound.BLOCK_WOOD_BREAK, 1f, 0.9f);
        boolean creative = p.getGameMode() == GameMode.CREATIVE;
        for (ItemStack it : drops) {
            if (it == null || it.getType().isAir()) {
                continue;
            }
            // у творчому не випадає сам блок, але вміст (аметисти, паливо) - завжди
            if (creative && kindOfItem(it) != null && !(kind == Kind.CASKET && pl.casket.hasAny(it))) {
                continue;
            }
            c.getWorld().dropItemNaturally(c, it);
        }
    }
}
