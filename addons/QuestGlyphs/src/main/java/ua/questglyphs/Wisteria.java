package ua.questglyphs;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Orientable;
import org.bukkit.block.data.type.Leaves;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.StructureGrowEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapelessRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

/**
 * Гліцинія: дерево з ванільних блоків (кручений стовбур, листя азалії) і звисаючих гронів (ItemDisplay з моделлю).
 * Росте із саджанця, зрідка трапляється в лісах і на луках. Ножиці по листю над гроном - пелюстки (і зрідка саджанець).
 * Пробуджена вістерія - рідкісна стара гліцинія, що світиться: аметисти, підвішені на її гілки (ПКМ аметистом по стовбуру),
 * вночі заряджаються, на повню вдвічі швидше. ПКМ порожньою рукою по стовбуру - забрати свої.
 */
final class Wisteria implements Listener {
    private final Magic pl;
    private final NamespacedKey item;      // тип предмета: sapling / petals
    private final NamespacedKey cluster;   // грону: "x,y,z" листка-якоря
    private final NamespacedKey regrow;    // час, коли грона відростуть після ножиць
    private final NamespacedKey core;      // серце пробудженої вістерії (1)
    private final NamespacedKey hung;      // підвішений аметист: власник
    private final NamespacedKey saplings;  // PDC чанка: посаджені саджанці "x,y,z;..."
    private final Random rnd = new Random();
    private BukkitTask task;
    private long tickNo;

    Wisteria(Magic pl) {
        this.pl = pl;
        this.item = new NamespacedKey(pl.plugin, "wisteria_item");
        this.cluster = new NamespacedKey(pl.plugin, "wisteria_cluster");
        this.regrow = new NamespacedKey(pl.plugin, "wisteria_regrow");
        this.core = new NamespacedKey(pl.plugin, "wisteria_core");
        this.hung = new NamespacedKey(pl.plugin, "wisteria_hung");
        this.saplings = new NamespacedKey(pl.plugin, "wisteria_saplings");
    }

    private org.bukkit.configuration.ConfigurationSection cfg() {
        org.bukkit.configuration.ConfigurationSection s = pl.getConfig().getConfigurationSection("wisteria");
        return s != null ? s : pl.getConfig().createSection("wisteria");
    }

    void start() {
        task = Bukkit.getScheduler().runTaskTimer(pl.plugin, this::tick, 40L, 40L);
        NamespacedKey key = new NamespacedKey(pl.plugin, "magic_wisteria_dye");
        Bukkit.removeRecipe(key);
        ShapelessRecipe dye = new ShapelessRecipe(key, new ItemStack(Material.PURPLE_DYE, 2));
        dye.addIngredient(new org.bukkit.inventory.RecipeChoice.ExactChoice(petals(1)));
        Bukkit.addRecipe(dye);
    }

    void stop() {
        if (task != null) {
            task.cancel();
        }
    }

    // ================================================================== предмети

    private ItemStack custom(Material m, String kind, String model, String name, List<String> lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(MagicItems.text(name));
        List<net.kyori.adventure.text.Component> l = new ArrayList<>();
        for (String s : lore) {
            l.add(MagicItems.text(s));
        }
        meta.lore(l);
        if (pl.getConfig().getBoolean("use-item-models", true)) {
            meta.setItemModel(new NamespacedKey("questmagic", model));
        }
        meta.getPersistentDataContainer().set(item, PersistentDataType.STRING, kind);
        it.setItemMeta(meta);
        return it;
    }

    ItemStack sapling() {
        return custom(Material.CHERRY_SAPLING, "sapling", "wisteria_sapling", "&#c8a0ffСаджанець гліцинії",
                List.of("&7Посади на траву чи землю. Росте, як звичайне дерево,", "&7кістяне борошно пришвидшує."));
    }

    ItemStack petals(int n) {
        ItemStack it = custom(Material.PAPER, "petals", "wisteria_petals", "&#b48cffПелюстки гліцинії",
                List.of("&7Зрізані ножицями з грона.", "&8З них виходить фіолетовий барвник."));
        it.setAmount(Math.max(1, n));
        return it;
    }

    private String kindOf(ItemStack it) {
        if (it == null || it.isEmpty() || !it.hasItemMeta()) {
            return null;
        }
        return it.getItemMeta().getPersistentDataContainer().get(item, PersistentDataType.STRING);
    }

    private ItemStack clusterItem() {
        ItemStack it = new ItemStack(Material.PAPER);
        ItemMeta meta = it.getItemMeta();
        meta.setItemModel(new NamespacedKey("questmagic", "wisteria_cluster"));
        it.setItemMeta(meta);
        return it;
    }

    // ================================================================== ріст

    /** Вирощує гліцинію з основою стовбура в base (блок над землею). */
    void grow(Block base, boolean awakened, long seed) {
        Random r = new Random(seed);
        World w = base.getWorld();
        int height = awakened ? 6 + r.nextInt(2) : 4 + r.nextInt(2);
        int rad = awakened ? 4 : 3;
        Material log = Material.DARK_OAK_LOG;
        // кручений стовбур: зміщується на 1 блок на середині
        int x = base.getX(), z = base.getZ();
        int y0 = base.getY();
        int dx = r.nextInt(3) - 1, dz = r.nextInt(3) - 1;
        int top = y0;
        for (int i = 0; i < height; i++) {
            if (i == height / 2 && (dx != 0 || dz != 0)) {
                setLog(w.getBlockAt(x, y0 + i, z), log, null);
                x += dx;
                z += dz;
            }
            setLog(w.getBlockAt(x, y0 + i, z), log, null);
            top = y0 + i;
        }
        int cx = x, cz = z, cy = top;
        // гілки в 2-4 боки
        BlockFace[] faces = {BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST};
        int branches = 2 + r.nextInt(awakened ? 3 : 2);
        for (int b = 0; b < branches; b++) {
            BlockFace f = faces[r.nextInt(4)];
            int len = 1 + r.nextInt(2);
            for (int i = 1; i <= len; i++) {
                setLog(w.getBlockAt(cx + f.getModX() * i, cy - (i == len ? 0 : 1) + (b % 2), cz + f.getModZ() * i), log,
                        f.getModX() != 0 ? org.bukkit.Axis.X : org.bukkit.Axis.Z);
            }
        }
        // приплюснута крона-парасоля
        for (int yy = -1; yy <= 1; yy++) {
            int rr = yy == 1 ? rad - 1 : rad;
            for (int xx = -rr; xx <= rr; xx++) {
                for (int zz = -rr; zz <= rr; zz++) {
                    double d = (xx * xx + zz * zz) / (double) (rr * rr) + (yy == -1 ? 0.25 : 0);
                    if (d > 1.0 + r.nextDouble() * 0.25) {
                        continue;
                    }
                    Block bl = w.getBlockAt(cx + xx, cy + 1 + yy, cz + zz);
                    if (bl.getType().isAir() || bl.isReplaceable()) {
                        Material leaf = r.nextDouble() < (awakened ? 0.5 : 0.3) ? Material.FLOWERING_AZALEA_LEAVES : Material.AZALEA_LEAVES;
                        bl.setType(leaf, false);
                        if (bl.getBlockData() instanceof Leaves lv) {
                            lv.setPersistent(true);
                            bl.setBlockData(lv, false);
                        }
                    }
                }
            }
        }
        if (awakened) {
            // світло всередині крони
            for (int i = 0; i < 3; i++) {
                Block bl = w.getBlockAt(cx + r.nextInt(5) - 2, cy + 1, cz + r.nextInt(5) - 2);
                if (bl.getType().name().endsWith("_LEAVES")) {
                    bl.setType(Material.SHROOMLIGHT, false);
                }
            }
        }
        // грона під нижнім шаром листя
        double chance = awakened ? 0.75 : 0.55;
        for (int xx = -rad - 1; xx <= rad + 1; xx++) {
            for (int zz = -rad - 1; zz <= rad + 1; zz++) {
                for (int yy = 2; yy >= -1; yy--) {
                    Block leaf = w.getBlockAt(cx + xx, cy + yy, cz + zz);
                    if (!isLeaf(leaf)) {
                        continue;
                    }
                    Block below = leaf.getRelative(BlockFace.DOWN);
                    if (below.getType().isAir() && r.nextDouble() < chance) {
                        spawnCluster(leaf, awakened, r);
                    }
                    break;
                }
            }
        }
        if (awakened) {
            Location c = w.getBlockAt(base.getX(), y0, base.getZ()).getLocation().add(0.5, 0.5, 0.5);
            w.spawn(c, ItemDisplay.class, d -> {
                d.setPersistent(true);
                d.getPersistentDataContainer().set(core, PersistentDataType.BYTE, (byte) 1);
            });
        }
        w.playSound(base.getLocation(), Sound.BLOCK_AZALEA_LEAVES_PLACE, 1f, 0.8f);
    }

    private void setLog(Block b, Material log, org.bukkit.Axis axis) {
        if (!(b.getType().isAir() || b.isReplaceable() || b.getType().name().endsWith("_LEAVES") || b.getType() == Material.CHERRY_SAPLING)) {
            return;
        }
        b.setType(log, false);
        if (axis != null && b.getBlockData() instanceof Orientable o) {
            o.setAxis(axis);
            b.setBlockData(o, false);
        }
    }

    private static boolean isLeaf(Block b) {
        Material m = b.getType();
        return m == Material.AZALEA_LEAVES || m == Material.FLOWERING_AZALEA_LEAVES;
    }

    private void spawnCluster(Block leaf, boolean glow, Random r) {
        Location at = leaf.getLocation().add(0.5, -0.5, 0.5);
        float scale = 0.8f + r.nextFloat() * 0.35f;
        float yaw = r.nextFloat() * 360f;
        leaf.getWorld().spawn(at, ItemDisplay.class, d -> {
            d.setItemStack(clusterItem());
            d.setPersistent(true);
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            d.setRotation(yaw, 0);
            d.setTransformation(new Transformation(new Vector3f(0, (1 - scale) * 0.5f, 0), new AxisAngle4f(),
                    new Vector3f(scale), new AxisAngle4f()));
            d.setViewRange(1.2f);
            if (glow) {
                d.setBrightness(new Display.Brightness(15, 15));
            }
            d.getPersistentDataContainer().set(cluster, PersistentDataType.STRING, leaf.getX() + "," + leaf.getY() + "," + leaf.getZ());
        });
    }

    // ================================================================== саджанці

    private String posKey(Block b) {
        return b.getX() + "," + b.getY() + "," + b.getZ();
    }

    private Set<String> planted(Chunk c) {
        String raw = c.getPersistentDataContainer().get(saplings, PersistentDataType.STRING);
        Set<String> out = new HashSet<>();
        if (raw != null && !raw.isEmpty()) {
            out.addAll(List.of(raw.split(";")));
        }
        return out;
    }

    private void savePlanted(Chunk c, Set<String> set) {
        if (set.isEmpty()) {
            c.getPersistentDataContainer().remove(saplings);
        } else {
            c.getPersistentDataContainer().set(saplings, PersistentDataType.STRING, String.join(";", set));
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (!"sapling".equals(kindOf(e.getItemInHand()))) {
            return;
        }
        Chunk c = e.getBlockPlaced().getChunk();
        Set<String> set = planted(c);
        set.add(posKey(e.getBlockPlaced()));
        savePlanted(c, set);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onGrow(StructureGrowEvent e) {
        Block b = e.getLocation().getBlock();
        Chunk c = b.getChunk();
        Set<String> set = planted(c);
        if (!set.remove(posKey(b))) {
            return;
        }
        e.setCancelled(true);
        savePlanted(c, set);
        b.setType(Material.AIR, false);
        boolean awakened = rnd.nextDouble() * 100 < cfg().getDouble("planted-awakened-chance", 0);
        grow(b, awakened, rnd.nextLong());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        Block b = e.getBlock();
        if (b.getType() == Material.CHERRY_SAPLING) {
            Chunk c = b.getChunk();
            Set<String> set = planted(c);
            if (set.remove(posKey(b))) {
                savePlanted(c, set);
                e.setDropItems(false);
                if (e.getPlayer().getGameMode() != GameMode.CREATIVE) {
                    b.getWorld().dropItemNaturally(b.getLocation().add(0.5, 0.3, 0.5), sapling());
                }
            }
            return;
        }
        if (isLeaf(b)) {
            ItemDisplay d = clusterAt(b);
            if (d != null) {
                boolean ripe = d.getItemStack() != null && !d.getItemStack().isEmpty();
                d.remove();
                if (ripe && e.getPlayer().getGameMode() != GameMode.CREATIVE) {
                    b.getWorld().dropItemNaturally(b.getLocation().add(0.5, -0.5, 0.5), petals(1 + rnd.nextInt(2)));
                }
            }
        }
    }

    private ItemDisplay clusterAt(Block leaf) {
        String key = posKey(leaf);
        for (Entity en : leaf.getWorld().getNearbyEntities(leaf.getLocation().add(0.5, -0.5, 0.5), 0.3, 0.3, 0.3)) {
            if (en instanceof ItemDisplay d && key.equals(d.getPersistentDataContainer().get(cluster, PersistentDataType.STRING))) {
                return d;
            }
        }
        return null;
    }

    // ================================================================== ножиці й пробуджена вістерія

    @EventHandler(priority = EventPriority.HIGH)
    public void onUse(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getClickedBlock() == null) {
            return;
        }
        Player p = e.getPlayer();
        Block b = e.getClickedBlock();
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (hand.getType() == Material.SHEARS && isLeaf(b)) {
            ItemDisplay d = clusterAt(b);
            if (d == null || d.getItemStack() == null || d.getItemStack().isEmpty()) {
                return;
            }
            e.setCancelled(true);
            d.setItemStack(new ItemStack(Material.AIR));
            long mins = (long) Math.max(1, cfg().getDouble("regrow-minutes", 15));
            d.getPersistentDataContainer().set(regrow, PersistentDataType.LONG, System.currentTimeMillis() + mins * 60_000);
            Location at = b.getLocation().add(0.5, -0.6, 0.5);
            b.getWorld().dropItemNaturally(at, petals(2 + rnd.nextInt(2)));
            if (rnd.nextDouble() * 100 < cfg().getDouble("sapling-chance", 8)) {
                b.getWorld().dropItemNaturally(at, sapling());
            }
            b.getWorld().spawnParticle(Particle.DUST, at, 14, 0.2, 0.5, 0.2, 0, new Particle.DustOptions(Color.fromRGB(0xB48CFF), 1f));
            b.getWorld().playSound(at, Sound.ENTITY_SHEEP_SHEAR, 0.8f, 1.3f);
            if (p.getGameMode() != GameMode.CREATIVE) {
                hand.damage(1, p);
            }
            return;
        }
        if (!b.getType().name().endsWith("_LOG")) {
            return;
        }
        ItemDisplay heart = coreNear(b.getLocation());
        if (heart == null) {
            return;
        }
        List<ItemDisplay> mine = hungNear(heart);
        boolean amethyst = pl.plugin.energy.isAmethyst(hand) || Energy.isPlainShard(hand);
        if (amethyst) {
            e.setCancelled(true);
            if (mine.size() >= Math.max(1, cfg().getInt("ritual.slots", 4))) {
                pl.actionbar(p, "&cНа гілках уже немає вільного місця.");
                return;
            }
            ItemStack one = hand.clone();
            one.setAmount(1);
            if (Energy.isPlainShard(one)) {
                one = pl.plugin.energy.make(false, 0);
            }
            hang(heart, one, p, mine.size());
            if (p.getGameMode() != GameMode.CREATIVE) {
                hand.setAmount(hand.getAmount() - 1);
            }
            p.swingMainHand();
            return;
        }
        if (hand.getType().isAir()) {
            e.setCancelled(true);
            int got = 0;
            for (ItemDisplay d : mine) {
                String owner = d.getPersistentDataContainer().get(hung, PersistentDataType.STRING);
                if (!p.getUniqueId().toString().equals(owner) && !p.hasPermission("questmagic.admin")) {
                    continue;
                }
                ItemStack it = d.getItemStack();
                pl.plugin.energy.setCharge(it, pl.plugin.energy.rawCharge(it));
                for (ItemStack left : p.getInventory().addItem(it).values()) {
                    p.getWorld().dropItemNaturally(p.getLocation(), left);
                }
                d.remove();
                got++;
            }
            if (got > 0) {
                p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 1.2f);
            } else {
                status(p, heart, mine);
            }
        } else {
            status(p, heart, mine);
        }
    }

    private void status(Player p, ItemDisplay heart, List<ItemDisplay> mine) {
        World w = heart.getWorld();
        StringBuilder sb = new StringBuilder("&#c8a0ffПробуджена вістерія&7: ");
        sb.append(night(w) ? (fullMoon(w) ? "&eповня, співає на повну" : "&dніч, співає") : "&7день, мовчить");
        sb.append(" &8| &7аметистів: &f").append(mine.size()).append("/").append(cfg().getInt("ritual.slots", 4));
        pl.actionbar(p, sb.toString());
        if (mine.isEmpty()) {
            p.sendMessage(MagicItems.text("&7Підвісь на її гілки аметист (ПКМ аметистом по стовбуру): вночі вона зарядить його."
                    + " Порожньою рукою - забрати свої."));
        }
    }

    private void hang(ItemDisplay heart, ItemStack am, Player owner, int index) {
        double ang = index * Math.PI / 2 + Math.PI / 4;
        Location at = heart.getLocation().clone().add(Math.cos(ang) * 1.3, 2.2 + (index % 2) * 0.4, Math.sin(ang) * 1.3);
        heart.getWorld().spawn(at, ItemDisplay.class, d -> {
            d.setItemStack(am);
            d.setPersistent(true);
            d.setBillboard(Display.Billboard.VERTICAL);
            d.setBrightness(new Display.Brightness(15, 15));
            d.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(0.5f), new AxisAngle4f()));
            d.getPersistentDataContainer().set(hung, PersistentDataType.STRING, owner.getUniqueId().toString());
        });
        heart.getWorld().playSound(at, Sound.BLOCK_AMETHYST_BLOCK_PLACE, 1f, 1.1f);
        heart.getWorld().spawnParticle(Particle.END_ROD, at, 8, 0.15, 0.15, 0.15, 0.02);
    }

    private ItemDisplay coreNear(Location l) {
        for (Entity en : l.getWorld().getNearbyEntities(l, 3, 9, 3)) {
            if (en instanceof ItemDisplay d && d.getPersistentDataContainer().has(core, PersistentDataType.BYTE)) {
                return d;
            }
        }
        return null;
    }

    private List<ItemDisplay> hungNear(ItemDisplay heart) {
        List<ItemDisplay> out = new ArrayList<>();
        for (Entity en : heart.getWorld().getNearbyEntities(heart.getLocation(), 2.5, 4, 2.5)) {
            if (en instanceof ItemDisplay d && d.getPersistentDataContainer().has(hung, PersistentDataType.STRING)) {
                out.add(d);
            }
        }
        return out;
    }

    private static boolean night(World w) {
        long t = w.getTime() % 24000;
        return t >= 13000 && t <= 23000;
    }

    private static boolean fullMoon(World w) {
        return (w.getFullTime() / 24000) % 8 == 0;
    }

    // ================================================================== тік: гойдання, відростання, ритуал

    private void tick() {
        tickNo++;
        Set<UUID> seen = new HashSet<>();
        double perMin = Math.max(0, cfg().getDouble("ritual.night-charge-per-minute", 6));
        for (Player p : Bukkit.getOnlinePlayers()) {
            for (Entity en : p.getWorld().getNearbyEntities(p.getLocation(), 48, 32, 48, x -> x instanceof ItemDisplay)) {
                if (!seen.add(en.getUniqueId())) {
                    continue;
                }
                ItemDisplay d = (ItemDisplay) en;
                PersistentDataContainer pdc = d.getPersistentDataContainer();
                String anchor = pdc.get(cluster, PersistentDataType.STRING);
                if (anchor != null) {
                    tickCluster(d, anchor, pdc);
                } else if (pdc.has(core, PersistentDataType.BYTE)) {
                    tickCore(d, perMin);
                }
            }
        }
    }

    private void tickCluster(ItemDisplay d, String anchor, PersistentDataContainer pdc) {
        String[] xyz = anchor.split(",");
        Block leaf = d.getWorld().getBlockAt(Integer.parseInt(xyz[0]), Integer.parseInt(xyz[1]), Integer.parseInt(xyz[2]));
        if (!isLeaf(leaf)) {
            d.remove();
            return;
        }
        Long at = pdc.get(regrow, PersistentDataType.LONG);
        if (at != null && System.currentTimeMillis() >= at) {
            pdc.remove(regrow);
            d.setItemStack(clusterItem());
        }
        // легке гойдання на вітрі
        Transformation t = d.getTransformation();
        float phase = (float) Math.sin((tickNo + (d.getUniqueId().hashCode() & 7)) * 0.9) * 0.06f;
        d.setInterpolationDelay(0);
        d.setInterpolationDuration(40);
        d.setTransformation(new Transformation(t.getTranslation(), new AxisAngle4f(phase, 1, 0, 0), t.getScale(), new AxisAngle4f()));
    }

    private void tickCore(ItemDisplay heart, double perMin) {
        Block base = heart.getLocation().getBlock();
        if (!base.getType().name().endsWith("_LOG")) {
            // вістерію зрубали: аметисти падають
            for (ItemDisplay d : hungNear(heart)) {
                heart.getWorld().dropItemNaturally(d.getLocation(), d.getItemStack());
                d.remove();
            }
            heart.remove();
            return;
        }
        World w = heart.getWorld();
        Location c = heart.getLocation().clone().add(0, 3.5, 0);
        if (!night(w)) {
            return;
        }
        // нічні вогники, що падають з крони
        w.spawnParticle(Particle.DUST, c, 6, 2.5, 0.6, 2.5, 0, new Particle.DustOptions(Color.fromRGB(0xC8A0FF), 1.2f));
        w.spawnParticle(Particle.END_ROD, c, 1, 2, 0.5, 2, 0.01);
        double add = perMin * 2 / 60.0 * (fullMoon(w) ? 2 : 1);
        double cap = pl.plugin.energy.capacity();
        for (ItemDisplay d : hungNear(heart)) {
            ItemStack it = d.getItemStack();
            if (!pl.plugin.energy.isAmethyst(it)) {
                continue;
            }
            double ch = pl.plugin.energy.rawCharge(it);
            if (ch >= cap) {
                continue;
            }
            pl.plugin.energy.setCharge(it, Math.min(cap, ch + add));
            d.setItemStack(it);
            // струмінь від крони до аметиста
            Vector v = d.getLocation().toVector().subtract(c.toVector());
            for (double s = 0; s <= 1; s += 0.2) {
                w.spawnParticle(Particle.DUST, c.clone().add(v.clone().multiply(s)), 1, 0, 0, 0, 0,
                        new Particle.DustOptions(Color.fromRGB(0xB48CFF), 0.8f));
            }
            if (rnd.nextInt(6) == 0) {
                w.playSound(d.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 0.4f, 1.4f);
            }
        }
    }

    // ================================================================== природна поява

    @EventHandler
    public void onChunk(ChunkLoadEvent e) {
        if (!e.isNewChunk() || e.getWorld().getEnvironment() != World.Environment.NORMAL) {
            return;
        }
        Chunk ch = e.getChunk();
        Bukkit.getScheduler().runTask(pl.plugin, () -> natural(ch));
    }

    private void natural(Chunk ch) {
        if (!ch.isLoaded()) {
            return;
        }
        World w = ch.getWorld();
        int x = (ch.getX() << 4) + 4 + rnd.nextInt(8);
        int z = (ch.getZ() << 4) + 4 + rnd.nextInt(8);
        Block ground = w.getHighestBlockAt(x, z);
        if (ground.getType() != Material.GRASS_BLOCK && ground.getType() != Material.DIRT && ground.getType() != Material.PODZOL) {
            return;
        }
        String biome = ground.getBiome().getKey().getKey().toLowerCase(java.util.Locale.ROOT);
        double chance;
        if (biome.contains("flower") || biome.contains("cherry") || biome.contains("meadow") || biome.contains("blossom")
                || biome.contains("lavender") || biome.contains("bloom")) {
            chance = cfg().getDouble("natural.flower-chance", 3);
        } else if (biome.contains("forest") || biome.contains("birch") || biome.contains("grove") || biome.contains("plains")
                || biome.contains("woods")) {
            chance = cfg().getDouble("natural.forest-chance", 0.4);
        } else {
            return;
        }
        if (rnd.nextDouble() * 100 >= chance) {
            return;
        }
        Block base = ground.getRelative(BlockFace.UP);
        for (int i = 0; i < 8; i++) {
            if (!base.getRelative(0, i, 0).getType().isAir() && !base.getRelative(0, i, 0).isReplaceable()) {
                return;
            }
        }
        boolean awakened = rnd.nextDouble() * 100 < cfg().getDouble("natural.awakened-chance", 8);
        grow(base, awakened, rnd.nextLong());
    }
}
