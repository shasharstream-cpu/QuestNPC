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
                "&7Постав громовідвід згори. Блискавка в нього", "&7перетворює аметист на Сяючий.");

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
        return null;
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
            if (hit(p, b, kind)) {
                breakAt(p, b, d, kind);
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
        BlockState before = target.getState();
        target.setType(base(), false);
        BlockPlaceEvent ev = new BlockPlaceEvent(target, before, clicked, hand, p, true, EquipmentSlot.HAND);
        Bukkit.getPluginManager().callEvent(ev);
        if (ev.isCancelled()) {
            before.update(true, false);
            return;
        }
        float yaw = Math.round((p.getLocation().getYaw() + 180f) / 90f) * 90f;
        ItemStack src = hand.clone();
        ItemDisplay d = target.getWorld().spawn(c, ItemDisplay.class, x -> {
            x.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            x.setRotation(yaw, 0f);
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

    /** Скільки ударів уже по блоку: гравець -> (блок, удари, час останнього удару). */
    private final java.util.Map<java.util.UUID, long[]> hits = new java.util.HashMap<>();

    /** Дерев'яні меблі краще рубати сокирою, станції - кайлом. */
    private static boolean rightTool(Kind kind, Material tool) {
        String n = tool.name();
        boolean wooden = kind == Kind.GLYPH_TABLE || kind == Kind.SPELL_TABLE || kind == Kind.CASKET;
        return wooden ? n.endsWith("_AXE") : n.endsWith("_PICKAXE");
    }

    /**
     * Один удар по меблям. Ламаються не з першого кліку: furniture.break-hits ударів (з правильним
     * інструментом furniture.tool-hits), між ударами не довше furniture.hit-gap-seconds. true - зламано.
     */
    private boolean hit(Player p, Block b, Kind kind) {
        if (p.getGameMode() == GameMode.CREATIVE) {
            return true;
        }
        long now = System.currentTimeMillis();
        long pos = b.getBlockKey();
        long gap = (long) (Math.max(0.2, pl.getConfig().getDouble("furniture.hit-gap-seconds", 1.5)) * 1000);
        int need = rightTool(kind, p.getInventory().getItemInMainHand().getType())
                ? pl.getConfig().getInt("furniture.tool-hits", 3) : pl.getConfig().getInt("furniture.break-hits", 7);
        if (need <= 1) {
            return true;
        }
        long[] h = hits.get(p.getUniqueId());
        if (h == null || h[0] != pos || now - h[2] > gap) {
            h = new long[]{pos, 0, now};
            hits.put(p.getUniqueId(), h);
        }
        h[1]++;
        h[2] = now;
        Location c = b.getLocation().add(0.5, 0.5, 0.5);
        if (h[1] >= need) {
            hits.remove(p.getUniqueId());
            p.sendBlockDamage(b.getLocation(), 0f);
            return true;
        }
        p.sendBlockDamage(b.getLocation(), Math.min(0.95f, (float) h[1] / need));
        p.swingMainHand();
        c.getWorld().spawnParticle(Particle.BLOCK, c, 6, 0.3, 0.3, 0.3, 0, kind.breakParticle.createBlockData());
        c.getWorld().playSound(c, kind.breakParticle.createBlockData().getSoundGroup().getHitSound(), 0.8f, 0.8f);
        long[] mine = h;
        Bukkit.getScheduler().runTaskLater(pl, () -> {
            // ніхто не бив далі: тріщини зникають
            if (hits.get(p.getUniqueId()) == mine && System.currentTimeMillis() - mine[2] >= gap && p.isOnline()) {
                hits.remove(p.getUniqueId());
                p.sendBlockDamage(b.getLocation(), 0f);
            }
        }, gap / 50 + 2);
        return false;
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
            default -> {
                drops.addAll(pl.stations.onBroken(d));
                drops.add(makeItem(kind));
            }
        }
        pl.bedrock.untrack(d);
        d.remove();
        b.setType(Material.AIR);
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
