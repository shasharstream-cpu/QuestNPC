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
    private final NamespacedKey offer;     // мітка ритуалу пробудження: принесені дари "id;id"
    private final NamespacedKey gift;      // дар, що висить біля стовбура
    private final Random rnd = new Random();
    private BukkitTask task;
    private long tickNo;
    /** Коли гравцю почала звучати пісня вістерії (мс). */
    private final java.util.Map<UUID, Long> music = new java.util.HashMap<>();
    static final String SONG = "questmagic:wisteria.ambient";

    Wisteria(Magic pl) {
        this.pl = pl;
        this.item = new NamespacedKey(pl.plugin, "wisteria_item");
        this.cluster = new NamespacedKey(pl.plugin, "wisteria_cluster");
        this.regrow = new NamespacedKey(pl.plugin, "wisteria_regrow");
        this.core = new NamespacedKey(pl.plugin, "wisteria_core");
        this.hung = new NamespacedKey(pl.plugin, "wisteria_hung");
        this.saplings = new NamespacedKey(pl.plugin, "wisteria_saplings");
        this.offer = new NamespacedKey(pl.plugin, "wisteria_offer");
        this.gift = new NamespacedKey(pl.plugin, "wisteria_gift");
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

    boolean isPetals(ItemStack it) {
        return "petals".equals(kindOf(it));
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

    /** Блоки дерева (можна замінити в конфігу, напр. на перефарбований набір). */
    private Material mat(String key, Material def) {
        Material m = Material.matchMaterial(cfg().getString("blocks." + key, def.name()));
        return m == null || !m.isBlock() ? def : m;
    }

    /**
     * Вирощує гліцинію з основою в base: кілька стовбурів, що спіраллю обвивають один одного, коріння над землею,
     * широкі арки-гілки з плескатими шапками листя і довгі завіси гронів під ними.
     */
    void grow(Block base, boolean awakened, long seed) {
        Random r = new Random(seed);
        World w = base.getWorld();
        Material wood = mat("wood", Material.DARK_OAK_WOOD);
        Material log = mat("log", Material.DARK_OAK_LOG);
        int bx = base.getX(), by = base.getY(), bz = base.getZ();
        int trunks = awakened ? 3 : 2 + r.nextInt(2);
        int height = awakened ? 7 + r.nextInt(2) : 5 + r.nextInt(2);
        double twist = (r.nextBoolean() ? 1 : -1) * (0.55 + r.nextDouble() * 0.3);
        double a0 = r.nextDouble() * Math.PI * 2;
        List<int[]> tops = new ArrayList<>();
        // переплетені стовбури
        for (int t = 0; t < trunks; t++) {
            double a = a0 + t * Math.PI * 2 / trunks;
            int px = Integer.MIN_VALUE, pz = 0;
            for (int y = 0; y < height; y++) {
                double rr = 0.55 + 0.35 * Math.sin(y * 0.7 + t);
                int x = bx + (int) Math.round(Math.cos(a + y * twist) * rr);
                int z = bz + (int) Math.round(Math.sin(a + y * twist) * rr);
                if (px != Integer.MIN_VALUE && Math.abs(x - px) + Math.abs(z - pz) > 1) {
                    setLog(w.getBlockAt(x, by + y, pz), wood, null); // зʼєднання по діагоналі
                }
                setLog(w.getBlockAt(x, by + y, z), y == 0 ? wood : (y % 3 == 1 ? log : wood), null);
                px = x;
                pz = z;
            }
            tops.add(new int[]{px, by + height - 1, pz});
        }
        // коріння, що виступає з землі
        int roots = awakened ? 6 : 4;
        for (int i = 0; i < roots; i++) {
            double a = a0 + i * Math.PI * 2 / roots + r.nextDouble() * 0.5;
            int len = 2 + r.nextInt(awakened ? 3 : 2);
            for (int s = 1; s <= len; s++) {
                int x = bx + (int) Math.round(Math.cos(a) * s);
                int z = bz + (int) Math.round(Math.sin(a) * s);
                int y = by - (s > len / 2 + 1 ? 1 : 0);
                Block b = w.getBlockAt(x, y, z);
                if (y < by && (b.getType() == Material.GRASS_BLOCK || b.getType() == Material.DIRT || b.getType() == Material.PODZOL)) {
                    b.setType(Material.ROOTED_DIRT, false);
                } else {
                    setLog(b, wood, null);
                }
            }
        }
        // арки-гілки: спершу вгору й назовні, далі схиляються
        int branches = awakened ? 6 + r.nextInt(2) : 4 + r.nextInt(2);
        List<int[]> ends = new ArrayList<>();
        List<int[]> mids = new ArrayList<>();
        int cy = by + height - 1;
        for (int i = 0; i < branches; i++) {
            int[] from = tops.get(i % tops.size());
            double a = a0 + i * Math.PI * 2 / branches + (r.nextDouble() - 0.5) * 0.6;
            double len = (awakened ? 5 : 3.5) + r.nextDouble() * 2;
            double rise = 1.5 + r.nextDouble() * 1.5;
            int lx = Integer.MIN_VALUE, ly = 0, lz = 0;
            for (double s = 0; s <= 1.0001; s += 0.08) {
                double d = len * s;
                double y = from[1] + rise * Math.sin(Math.PI * s * 0.8) - (s > 0.75 ? (s - 0.75) * 4 : 0);
                int x = (int) Math.round(from[0] + Math.cos(a) * d);
                int z = (int) Math.round(from[2] + Math.sin(a) * d);
                int yy = (int) Math.round(y);
                if (x == lx && yy == ly && z == lz) {
                    continue;
                }
                org.bukkit.Axis ax = Math.abs(Math.cos(a)) > Math.abs(Math.sin(a)) ? org.bukkit.Axis.X : org.bukkit.Axis.Z;
                setLog(w.getBlockAt(x, yy, z), s < 0.5 ? wood : log, s < 0.5 ? null : ax);
                if (Math.abs(s - 0.48) < 0.04) {
                    mids.add(new int[]{x, yy, z});
                }
                lx = x;
                ly = yy;
                lz = z;
            }
            ends.add(new int[]{lx, ly, lz});
        }
        // горбисті шапки листя: на кінці кожної гілки, на її вигині і над стовбурами
        List<double[]> blobs = new ArrayList<>();
        for (int[] e : ends) {
            blobs.add(new double[]{e[0], e[1], e[2], 2.1 + r.nextDouble() * (awakened ? 1.1 : 0.7)});
        }
        for (int[] m : mids) {
            blobs.add(new double[]{m[0], m[1], m[2], 1.5 + r.nextDouble() * 0.7});
        }
        blobs.add(new double[]{bx, cy + 1, bz, 2.0});
        double flower = awakened ? 0.5 : 0.3;
        for (double[] e : blobs) {
            double rad = e[3];
            for (int xx = -4; xx <= 4; xx++) {
                for (int zz = -4; zz <= 4; zz++) {
                    for (int yy = 0; yy <= 2; yy++) {
                        double dd = (xx * xx + zz * zz) / (rad * rad) + yy * 0.38;
                        if (dd > 1.0 + r.nextDouble() * 0.2) {
                            continue;
                        }
                        Block bl = w.getBlockAt((int) e[0] + xx, (int) e[1] + yy, (int) e[2] + zz);
                        if (bl.getType().isAir() || bl.isReplaceable()) {
                            bl.setType(r.nextDouble() < flower ? Material.FLOWERING_AZALEA_LEAVES : Material.AZALEA_LEAVES, false);
                            if (bl.getBlockData() instanceof Leaves lv) {
                                lv.setPersistent(true);
                                bl.setBlockData(lv, false);
                            }
                        }
                    }
                }
            }
        }
        if (awakened) {
            for (int[] e : ends) {
                Block bl = w.getBlockAt(e[0], e[1] + 1, e[2]);
                if (isLeaf(bl) && r.nextBoolean()) {
                    bl.setType(Material.SHROOMLIGHT, false);
                }
            }
        }
        // завіси гронів: під кожним нижнім листком, довші ближче до краю
        double chance = awakened ? 0.8 : 0.6;
        int reach = awakened ? 11 : 9;
        for (int xx = -reach; xx <= reach; xx++) {
            for (int zz = -reach; zz <= reach; zz++) {
                for (int yy = cy + 7; yy >= cy - 4; yy--) {
                    Block leaf = w.getBlockAt(bx + xx, yy, bz + zz);
                    if (!isLeaf(leaf)) {
                        if (!leaf.getType().isAir()) {
                            break;
                        }
                        continue;
                    }
                    if (leaf.getRelative(BlockFace.DOWN).getType().isAir() && r.nextDouble() < chance) {
                        double edge = Math.sqrt(xx * xx + zz * zz) / reach;
                        int segs = 1 + (r.nextDouble() < 0.3 + edge * 0.6 ? 1 : 0) + (awakened && r.nextDouble() < edge * 0.5 ? 1 : 0);
                        spawnCluster(leaf, awakened, r, segs);
                    }
                    break;
                }
            }
        }
        if (awakened) {
            Location c = w.getBlockAt(bx, by, bz).getLocation().add(0.5, 0.5, 0.5);
            if (!w.getBlockAt(bx, by, bz).getType().name().endsWith("_LOG") && !w.getBlockAt(bx, by, bz).getType().name().endsWith("_WOOD")) {
                w.getBlockAt(bx, by, bz).setType(wood, false);
            }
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

    /** Грона з segs ланок (кожна ~2 блоки) під листком; ланки нижче - лише в повітрі. */
    private void spawnCluster(Block leaf, boolean glow, Random r, int segs) {
        float scale = 0.8f + r.nextFloat() * 0.3f;
        float yaw = r.nextFloat() * 360f;
        String key = leaf.getX() + "," + leaf.getY() + "," + leaf.getZ();
        double top = 0;
        for (int s = 0; s < segs; s++) {
            Block below = leaf.getWorld().getBlockAt(leaf.getX(), (int) Math.floor(leaf.getY() - top - 2 * scale), leaf.getZ());
            if (s > 0 && !below.getType().isAir()) {
                break;
            }
            Location at = leaf.getLocation().add(0.5, -0.5 - top, 0.5);
            float sc = s == segs - 1 && s > 0 ? scale * 0.85f : scale;
            final float fyaw = yaw + s * 40;
            leaf.getWorld().spawn(at, ItemDisplay.class, d -> {
                d.setItemStack(clusterItem());
                d.setPersistent(true);
                d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
                d.setRotation(fyaw, 0);
                d.setTransformation(new Transformation(new Vector3f(0, (1 - sc) * 0.5f, 0), new AxisAngle4f(),
                        new Vector3f(sc), new AxisAngle4f()));
                d.setViewRange(1.2f);
                if (glow) {
                    d.setBrightness(new Display.Brightness(15, 15));
                }
                d.getPersistentDataContainer().set(cluster, PersistentDataType.STRING, key);
            });
            top += 2 * sc - 0.15;
        }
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
            int ripe = 0;
            for (ItemDisplay d : clustersAt(b)) {
                if (d.getItemStack() != null && !d.getItemStack().isEmpty()) {
                    ripe++;
                }
                d.remove();
            }
            if (ripe > 0 && e.getPlayer().getGameMode() != GameMode.CREATIVE) {
                b.getWorld().dropItemNaturally(b.getLocation().add(0.5, -0.5, 0.5), petals(ripe + rnd.nextInt(2)));
            }
        }
    }

    /** Усі ланки грона під цим листком. */
    private List<ItemDisplay> clustersAt(Block leaf) {
        String key = posKey(leaf);
        List<ItemDisplay> out = new ArrayList<>();
        for (Entity en : leaf.getWorld().getNearbyEntities(leaf.getLocation().add(0.5, -3.5, 0.5), 0.3, 3.2, 0.3)) {
            if (en instanceof ItemDisplay d && key.equals(d.getPersistentDataContainer().get(cluster, PersistentDataType.STRING))) {
                out.add(d);
            }
        }
        return out;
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
            List<ItemDisplay> list = clustersAt(b);
            list.removeIf(d -> d.getItemStack() == null || d.getItemStack().isEmpty());
            if (list.isEmpty()) {
                return;
            }
            e.setCancelled(true);
            long mins = (long) Math.max(1, cfg().getDouble("regrow-minutes", 15));
            for (ItemDisplay d : list) {
                d.setItemStack(new ItemStack(Material.AIR));
                d.getPersistentDataContainer().set(regrow, PersistentDataType.LONG, System.currentTimeMillis() + mins * 60_000);
            }
            Location at = b.getLocation().add(0.5, -0.6, 0.5);
            b.getWorld().dropItemNaturally(at, petals(1 + list.size() + rnd.nextInt(2)));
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
        if (!b.getType().name().endsWith("_LOG") && !b.getType().name().endsWith("_WOOD")) {
            return;
        }
        ItemDisplay heart = coreNear(b.getLocation());
        if (heart == null) {
            awakening(e, p, b, hand);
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

    // ================================================================== ритуал пробудження

    List<String> offeringIds() {
        return offerings();
    }

    /** Чи стоїть поруч уже пробуджена вістерія (серце в межах кількох блоків від стовбура). */
    boolean awakenedNear(Location tree) {
        Block base = trunkNear(tree);
        return base != null && coreNear(base.getLocation()) != null;
    }

    private List<String> offerings() {
        List<String> l = cfg().getStringList("awakening.offerings");
        return l.isEmpty() ? List.of("nether_star", "glyph:light", "sigil:berkano", "sigil:ingwaz") : l;
    }

    /** Чим є предмет як дар: nether_star, glyph:<потік>, sigil:<id>, або назва ванільного матеріалу. */
    String offerId(ItemStack it) {
        if (it == null || it.isEmpty()) {
            return null;
        }
        Gear.Slot g = pl.plugin.gear.glyphOf(it);
        if (g != null) {
            return "glyph:" + g.flow().id;
        }
        Sigil sg = pl.items.sigilOf(it);
        if (sg != null) {
            return "sigil:" + sg.id;
        }
        if (it.hasItemMeta() && !it.getItemMeta().getPersistentDataContainer().isEmpty()) {
            return null;
        }
        return it.getType().name().toLowerCase(java.util.Locale.ROOT);
    }

    private String offerTitle(String id) {
        if (id.startsWith("glyph:")) {
            Flow f = Flow.of(id.substring(6));
            return f != null ? "гліф «" + f.title + "»" : id;
        }
        if (id.startsWith("sigil:")) {
            Sigil sg = Sigil.of(id.substring(6));
            return sg != null ? "Сигіл " + sg.title : id;
        }
        return id.equals("nether_star") ? "Зірка Незеру" : id;
    }

    /** Чи це стовбур гліцинії: поруч висять її грона. */
    private boolean isWisteria(Block trunk) {
        for (Entity en : trunk.getWorld().getNearbyEntities(trunk.getLocation(), 9, 9, 9)) {
            if (en instanceof ItemDisplay d && d.getPersistentDataContainer().has(cluster, PersistentDataType.STRING)) {
                return true;
            }
        }
        return false;
    }

    boolean isCluster(ItemDisplay d) {
        return d.getPersistentDataContainer().has(cluster, PersistentDataType.STRING);
    }

    private static boolean isTrunk(Block b) {
        String n = b.getType().name();
        return n.endsWith("_LOG") || n.endsWith("_WOOD");
    }

    private ItemDisplay offerNear(Location l) {
        for (Entity en : l.getWorld().getNearbyEntities(l, 3, 9, 3)) {
            if (en instanceof ItemDisplay d && d.getPersistentDataContainer().has(offer, PersistentDataType.STRING)) {
                return d;
            }
        }
        return null;
    }

    private List<String> offered(ItemDisplay mark) {
        String raw = mark.getPersistentDataContainer().get(offer, PersistentDataType.STRING);
        List<String> out = new ArrayList<>();
        if (raw != null && !raw.isEmpty()) {
            out.addAll(List.of(raw.split(";")));
        }
        return out;
    }

    /**
     * Звичайна гліцинія: ПКМ дарами по стовбуру. Коли принесено все (Зірка Незеру, гліф броні «Світло»,
     * Сигіл Беркана, Сигіл Інгваз), уночі дерево пробуджується. Шифт+ПКМ порожньою рукою - забрати дари.
     */
    private void awakening(PlayerInteractEvent e, Player p, Block b, ItemStack hand) {
        if (!isWisteria(b) || !hand.getType().isAir()) {
            return;
        }
        e.setCancelled(true);
        Block base = b;
        while (isTrunk(base.getRelative(BlockFace.DOWN))) {
            base = base.getRelative(BlockFace.DOWN);
        }
        ItemDisplay mark = offerNear(base.getLocation());
        if (mark != null && p.isSneaking()) {
            // старі дари, принесені до стовбура, повертаються
            for (Entity en : mark.getWorld().getNearbyEntities(mark.getLocation(), 2.5, 3, 2.5)) {
                if (en instanceof ItemDisplay d && d.getPersistentDataContainer().has(gift, PersistentDataType.BYTE)) {
                    for (ItemStack l : p.getInventory().addItem(d.getItemStack()).values()) {
                        p.getWorld().dropItemNaturally(p.getLocation(), l);
                    }
                    d.remove();
                }
            }
            mark.remove();
            return;
        }
        p.sendMessage(MagicItems.text("&#c8a0ffГліцинія дрімає. &7Щоб пробудити її, постав поруч Ритуальний Вівтар і розклади на ньому:"));
        p.sendMessage(MagicItems.text("&f" + String.join("&7, &f", offerings().stream().map(this::offerTitle).toList())
                + "&7. Потім уночі - ПКМ стилусом по вівтарю."));
    }

    /** Пробудження: грона світяться, у кроні зʼявляється світло, біля коріння - серце для ритуалу аметистів. */
    private void awaken(ItemDisplay mark) {
        if (!mark.isValid()) {
            return;
        }
        World w = mark.getWorld();
        Location c = mark.getLocation();
        for (Entity en : w.getNearbyEntities(c, 2.5, 3, 2.5)) {
            if (en instanceof ItemDisplay d && d.getPersistentDataContainer().has(gift, PersistentDataType.BYTE)) {
                w.spawnParticle(Particle.END_ROD, d.getLocation(), 10, 0.1, 0.1, 0.1, 0.05);
                d.remove();
            }
        }
        mark.remove();
        awakenTree(c.getBlock());
    }

    /**
     * Перетворення на Пробуджену вістерію: листя розквітає, грона світяться й густішають, у кроні - світло,
     * біля коріння - серце для ритуалу аметистів, і звучить її пісня.
     */
    void awakenTree(Block base) {
        World w = base.getWorld();
        Location c = base.getLocation().add(0.5, 0.5, 0.5);
        Random r = new Random();
        Set<String> withCluster = new HashSet<>();
        for (Entity en : w.getNearbyEntities(c.clone().add(0, 5, 0), 12, 9, 12)) {
            if (en instanceof ItemDisplay d && isCluster(d)) {
                d.setBrightness(new Display.Brightness(15, 15));
                withCluster.add(d.getPersistentDataContainer().get(cluster, PersistentDataType.STRING));
            }
        }
        int lights = 0;
        for (int x = -11; x <= 11; x++) {
            for (int z = -11; z <= 11; z++) {
                for (int y = 1; y <= 14; y++) {
                    Block leaf = base.getRelative(x, y, z);
                    if (!isLeaf(leaf)) {
                        continue;
                    }
                    if (r.nextDouble() < 0.6) {
                        leaf.setType(Material.FLOWERING_AZALEA_LEAVES, false);
                        if (leaf.getBlockData() instanceof Leaves lv) {
                            lv.setPersistent(true);
                            leaf.setBlockData(lv, false);
                        }
                    }
                    boolean airBelow = leaf.getRelative(BlockFace.DOWN).getType().isAir();
                    if (airBelow && !withCluster.contains(posKey(leaf)) && r.nextDouble() < 0.5) {
                        spawnCluster(leaf, true, r, 1 + r.nextInt(2));
                    } else if (!airBelow && lights < 6 && r.nextInt(14) == 0) {
                        leaf.setType(Material.SHROOMLIGHT, false);
                        lights++;
                    }
                }
            }
        }
        if (!isTrunk(base)) {
            base.setType(mat("wood", Material.DARK_OAK_WOOD), false);
        }
        w.spawn(c, ItemDisplay.class, d -> {
            d.setPersistent(true);
            d.getPersistentDataContainer().set(core, PersistentDataType.BYTE, (byte) 1);
        });
        w.strikeLightningEffect(c.clone().add(0, 6, 0));
        w.spawnParticle(Particle.DUST, c.clone().add(0, 4, 0), 160, 5, 2.5, 5, 0, new Particle.DustOptions(Color.fromRGB(0xC8A0FF), 1.4f));
        w.spawnParticle(Particle.END_ROD, c.clone().add(0, 3, 0), 80, 3, 2, 3, 0.05);
        w.playSound(c, Sound.BLOCK_BEACON_ACTIVATE, 1.5f, 0.8f);
        w.playSound(c, Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 1.5f, 0.6f);
        for (Player pp : w.getPlayers()) {
            if (pp.getLocation().distanceSquared(c) < 48 * 48) {
                pp.sendMessage(MagicItems.text("&#c8a0ffГліцинія розплющила очі. &7Тепер це Пробуджена вістерія: підвісь на її гілки аметист."));
                music.remove(pp.getUniqueId()); // пісня почнеться одразу
            }
        }
    }

    /** Знаходить основу стовбура гліцинії біля точки (колона з найбільшою кількістю деревини). */
    Block trunkNear(Location at) {
        Block best = null;
        int bestN = 0;
        Block o = at.getBlock();
        for (int x = -6; x <= 6; x++) {
            for (int z = -6; z <= 6; z++) {
                int n = 0;
                Block low = null;
                for (int y = -12; y <= 4; y++) {
                    Block b = o.getRelative(x, y, z);
                    if (isTrunk(b)) {
                        n++;
                        if (low == null) {
                            low = b;
                        }
                    }
                }
                if (n > bestN) {
                    bestN = n;
                    best = low;
                }
            }
        }
        return bestN >= 3 ? best : null;
    }

    /** Перший обряд Вівтаря: дари збігаються - найближча гліцинія прокидається. */
    /** 0 - це не дари пробудження; 1 - дари, але не вийшло (повідомлено); 2 - гліцинія прокинулась. */
    int altarAwaken(Player p, Location tree, List<ItemStack> on) {
        List<String> need = new ArrayList<>(offerings());
        if (on.size() != need.size()) {
            return 0;
        }
        for (ItemStack it : on) {
            if (it.getAmount() != 1 || !need.remove(offerId(it))) {
                return 0;
            }
        }
        Block base = trunkNear(tree);
        if (base == null) {
            pl.actionbar(p, "&cНе вдалося знайти стовбур гліцинії поруч.");
            return 1;
        }
        if (coreNear(base.getLocation()) != null) {
            pl.actionbar(p, "&7Ця гліцинія вже пробуджена.");
            return 1;
        }
        if (!night(base.getWorld())) {
            pl.actionbar(p, "&7Гліцинія спить міцно: обряд пробудження можливий лише вночі.");
            return 1;
        }
        if (!pl.table.payStylus(p, p.getInventory().getItemInMainHand(), cfg().getDouble("awakening.energy", 50))) {
            return 1;
        }
        awakenTree(base);
        return 2;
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
        for (Entity en : heart.getWorld().getNearbyEntities(heart.getLocation().clone().add(0, 2, 0), 2.5, 3, 2.5)) {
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
        song();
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
                } else if (pdc.has(offer, PersistentDataType.STRING) && night(d.getWorld())
                        && offered(d).containsAll(offerings())) {
                    awaken(d);
                }
            }
        }
    }

    /** Пісня Пробудженої вістерії: петля, поки гравець поруч із серцем; стихає, коли відходить. */
    private void song() {
        if (!cfg().getBoolean("music.enabled", true)) {
            return;
        }
        double near = cfg().getDouble("music.radius", 24);
        long len = (long) (cfg().getDouble("music.length-seconds", 48) * 1000);
        long now = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) {
            ItemDisplay heart = null;
            for (Entity en : p.getNearbyEntities(near, near, near)) {
                if (en instanceof ItemDisplay d && d.getPersistentDataContainer().has(core, PersistentDataType.BYTE)) {
                    heart = d;
                    break;
                }
            }
            Long started = music.get(p.getUniqueId());
            if (heart == null) {
                if (started != null) {
                    p.stopSound(SONG, org.bukkit.SoundCategory.AMBIENT);
                    music.remove(p.getUniqueId());
                }
                continue;
            }
            if (started == null || now - started >= len) {
                p.playSound(heart.getLocation().clone().add(0, 3, 0), SONG, org.bukkit.SoundCategory.AMBIENT,
                        (float) Math.max(0.1, cfg().getDouble("music.volume", 1.5)), 1f);
                music.put(p.getUniqueId(), now);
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
        if (!base.getType().name().endsWith("_LOG") && !base.getType().name().endsWith("_WOOD")) {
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
        for (int i = 0; i < 10; i++) {
            if (!base.getRelative(0, i, 0).getType().isAir() && !base.getRelative(0, i, 0).isReplaceable()) {
                return;
            }
        }
        boolean awakened = rnd.nextDouble() * 100 < cfg().getDouble("natural.awakened-chance", 8);
        grow(base, awakened, rnd.nextLong());
    }
}
