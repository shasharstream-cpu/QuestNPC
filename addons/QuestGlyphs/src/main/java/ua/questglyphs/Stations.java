package ua.questglyphs;

import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Entity;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.weather.LightningStrikeEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.event.world.EntitiesUnloadEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Три станції заряджання аметистів (меблі):
 * Концентраційна - повільно й без палива, 9 аметистів; Наповнювальна - швидко, палить редстоун і лазурит,
 * але лише до 75%; Ловець Блискавок - з громовідводом згори, блискавка робить аметист Сяючим.
 * Заряд у станціях не витікає. Час рахується за годинником, тож станції «працюють» і в незавантажених чанках.
 */
final class Stations implements Listener {

    private static final int INFO = 4;
    private static final int[] CONC = {9, 10, 11, 12, 13, 14, 15, 16, 17};
    private static final int[] INF = {10, 11, 12, 13};
    private static final int INF_FUEL = 16;
    private static final int[] CATCH = {12, 13, 14};
    private static final int ROD = 22;

    private final QuestGlyphs pl;
    private final Keys k;
    private final Map<UUID, Station> open = new HashMap<>();
    private final Set<UUID> loaded = new HashSet<>();
    private int tickNo;

    Stations(QuestGlyphs pl) {
        this.pl = pl;
        this.k = pl.keys;
    }

    static final class Station implements InventoryHolder {
        Inventory inv;
        UUID display;
        Furniture.Kind kind;
        double fuel;

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    void start() {
        for (World w : Bukkit.getWorlds()) {
            for (ItemDisplay d : w.getEntitiesByClass(ItemDisplay.class)) {
                track(d);
            }
        }
        Bukkit.getScheduler().runTaskTimer(pl, this::tick, 20L, 20L);
    }

    void stop() {
        for (Station s : new ArrayList<>(open.values())) {
            save(s);
            for (HumanEntity v : new ArrayList<>(s.inv.getViewers())) {
                v.closeInventory();
            }
        }
        open.clear();
    }

    private ConfigurationSection cfg(Furniture.Kind kind) {
        ConfigurationSection s = pl.getConfig().getConfigurationSection("stations." + kind.id);
        return s != null ? s : pl.getConfig().createSection("stations." + kind.id);
    }

    private static int[] slots(Furniture.Kind kind) {
        return switch (kind) {
            case CONCENTRATOR -> CONC;
            case INFUSER -> INF;
            default -> CATCH;
        };
    }

    private void track(Entity en) {
        if (en instanceof ItemDisplay d) {
            Furniture.Kind kind = pl.furniture.kindOf(d);
            if (kind != null && kind.station()) {
                loaded.add(d.getUniqueId());
            }
        }
    }

    @EventHandler
    public void onLoad(EntitiesLoadEvent e) {
        for (Entity en : e.getEntities()) {
            track(en);
        }
    }

    @EventHandler
    public void onUnload(EntitiesUnloadEvent e) {
        for (Entity en : e.getEntities()) {
            if (loaded.remove(en.getUniqueId())) {
                Station s = open.remove(en.getUniqueId());
                if (s != null) {
                    save(s);
                    for (HumanEntity v : new ArrayList<>(s.inv.getViewers())) {
                        v.closeInventory();
                    }
                }
            }
        }
    }

    // ============================================================ дані станції

    void onPlaced(ItemDisplay d, Furniture.Kind kind) {
        d.getPersistentDataContainer().set(k.last, PersistentDataType.LONG, System.currentTimeMillis());
        loaded.add(d.getUniqueId());
    }

    /** Вміст: аметисти в гніздах + (у Наповнювальної) паливо останнім. */
    private List<ItemStack> read(PersistentDataContainer pdc, int n) {
        List<ItemStack> out = new ArrayList<>();
        List<byte[]> raw = pdc.get(k.contents, PersistentDataType.LIST.byteArrays());
        for (int i = 0; i < n; i++) {
            byte[] b = raw != null && i < raw.size() ? raw.get(i) : null;
            ItemStack it = null;
            if (b != null && b.length > 0) {
                try {
                    it = ItemStack.deserializeBytes(b);
                } catch (RuntimeException ex) {
                    pl.getLogger().warning("Пошкоджений предмет у станції: " + ex.getMessage());
                }
            }
            out.add(it);
        }
        return out;
    }

    private void write(PersistentDataContainer pdc, List<ItemStack> items) {
        List<byte[]> raw = new ArrayList<>();
        for (ItemStack a : items) {
            raw.add(a == null || a.getType().isAir() ? new byte[0] : a.serializeAsBytes());
        }
        pdc.set(k.contents, PersistentDataType.LIST.byteArrays(), raw);
    }

    private int size(Furniture.Kind kind) {
        return slots(kind).length + (kind == Furniture.Kind.INFUSER ? 1 : 0);
    }

    private List<ItemStack> fromInv(Station s) {
        List<ItemStack> l = new ArrayList<>();
        for (int slot : slots(s.kind)) {
            l.add(s.inv.getItem(slot));
        }
        if (s.kind == Furniture.Kind.INFUSER) {
            l.add(s.inv.getItem(INF_FUEL));
        }
        return l;
    }

    private void toInv(Station s, List<ItemStack> l) {
        int[] sl = slots(s.kind);
        for (int i = 0; i < sl.length; i++) {
            s.inv.setItem(sl[i], l.get(i));
        }
        if (s.kind == Furniture.Kind.INFUSER) {
            s.inv.setItem(INF_FUEL, l.get(sl.length));
        }
    }

    private void save(Station s) {
        Entity en = Bukkit.getEntity(s.display);
        if (en instanceof ItemDisplay d && d.isValid()) {
            write(d.getPersistentDataContainer(), fromInv(s));
            d.getPersistentDataContainer().set(k.fuel, PersistentDataType.DOUBLE, s.fuel);
        }
    }

    List<ItemStack> onBroken(ItemDisplay d) {
        Station s = open.remove(d.getUniqueId());
        if (s != null) {
            save(s);
            for (HumanEntity v : new ArrayList<>(s.inv.getViewers())) {
                v.closeInventory();
            }
        }
        loaded.remove(d.getUniqueId());
        Furniture.Kind kind = pl.furniture.kindOf(d);
        List<ItemStack> out = new ArrayList<>();
        for (ItemStack it : read(d.getPersistentDataContainer(), size(kind))) {
            if (it != null && !it.getType().isAir()) {
                out.add(fresh(it));
            }
        }
        return out;
    }

    // ============================================================ робота

    private void tick() {
        tickNo++;
        long now = System.currentTimeMillis();
        for (UUID id : new ArrayList<>(loaded)) {
            Entity en = Bukkit.getEntity(id);
            if (!(en instanceof ItemDisplay d) || !d.isValid()) {
                loaded.remove(id);
                continue;
            }
            Station s = open.get(id);
            if (s == null && tickNo % 5 != 0) {
                continue; // закриті станції рахуємо раз на 5 с
            }
            Furniture.Kind kind = pl.furniture.kindOf(d);
            PersistentDataContainer pdc = d.getPersistentDataContainer();
            long last = pdc.getOrDefault(k.last, PersistentDataType.LONG, now);
            double dt = Math.max(0, Math.min(7 * 24 * 3600.0, (now - last) / 1000.0));
            pdc.set(k.last, PersistentDataType.LONG, now);
            if (dt <= 0 || kind == Furniture.Kind.CATCHER) {
                if (s != null) {
                    render(s, d);
                }
                continue;
            }
            List<ItemStack> items = s != null ? fromInv(s) : read(pdc, size(kind));
            double fuel = s != null ? s.fuel : pdc.getOrDefault(k.fuel, PersistentDataType.DOUBLE, 0.0);
            boolean worked;
            if (kind == Furniture.Kind.CONCENTRATOR) {
                // «життя» поступово згасає до нуля (половина за life.half-life-minutes)
                double life = pdc.getOrDefault(lifeKey(), PersistentDataType.DOUBLE, 0.0);
                if (life != 0) {
                    double half = Math.max(1, lifeCfg("half-life-minutes", 20)) * 60;
                    life *= Math.pow(0.5, dt / half);
                    pdc.set(lifeKey(), PersistentDataType.DOUBLE, Math.abs(life) < 0.005 ? 0.0 : life);
                }
                worked = concentrate(items, dt, lifeMul(d));
            } else {
                double[] f = {fuel};
                worked = infuse(items, dt, f);
                fuel = f[0];
            }
            if (s != null) {
                s.fuel = fuel;
                toInv(s, items);
                render(s, d);
            } else if (worked) {
                write(pdc, items);
                pdc.set(k.fuel, PersistentDataType.DOUBLE, fuel);
            }
            if (worked) {
                fx(d, kind);
            }
        }
    }

    private NamespacedKey strikeKey() {
        return new NamespacedKey(pl, "catcher_last_strike");
    }

    private NamespacedKey lifeKey() {
        return new NamespacedKey(pl, "conc_life");
    }

    /** Множник Концентраційної: життя довкола (поля, приплід) прискорює, смерті гальмують. */
    double lifeMul(ItemDisplay d) {
        double life = d.getPersistentDataContainer().getOrDefault(lifeKey(), PersistentDataType.DOUBLE, 0.0);
        return Math.max(0.25, 1.0 + life);
    }

    /** Змінює «життя» всіх Концентраційних поруч з подією. */
    private void life(Location at, double delta) {
        ConfigurationSection c = cfg(Furniture.Kind.CONCENTRATOR).getConfigurationSection("life");
        if (c != null && !c.getBoolean("enabled", true)) {
            return;
        }
        double r = c != null ? c.getDouble("radius", 8) : 8;
        double max = c != null ? c.getDouble("max", 2.0) : 2.0;
        double min = c != null ? c.getDouble("min", -0.75) : -0.75;
        for (UUID id : loaded) {
            Entity en = Bukkit.getEntity(id);
            if (!(en instanceof ItemDisplay d) || !d.getWorld().equals(at.getWorld())
                    || d.getLocation().distanceSquared(at) > r * r || pl.furniture.kindOf(d) != Furniture.Kind.CONCENTRATOR) {
                continue;
            }
            PersistentDataContainer pdc = d.getPersistentDataContainer();
            double v = pdc.getOrDefault(lifeKey(), PersistentDataType.DOUBLE, 0.0) + delta;
            pdc.set(lifeKey(), PersistentDataType.DOUBLE, Math.max(min, Math.min(max, v)));
            if (delta > 0) {
                d.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, d.getLocation().add(0, 0.8, 0), 2, 0.2, 0.2, 0.2, 0);
                lifeStream(at.clone().add(0.5, 0.6, 0.5), d.getLocation().add(0, 0.9, 0));
            } else {
                d.getWorld().spawnParticle(Particle.SMOKE, d.getLocation().add(0, 0.8, 0), 6, 0.2, 0.2, 0.2, 0.01);
            }
        }
    }

    /** Іскорка життя летить від рослини чи тварини до Концентраційної: видно, що зарядка йде. */
    private void lifeStream(Location from, Location to) {
        if (from.getWorld() != to.getWorld() || from.distanceSquared(to) < 0.5) {
            return;
        }
        final Location pos = from.clone();
        final org.bukkit.util.Vector step = to.toVector().subtract(from.toVector()).multiply(1.0 / 16);
        final Particle.DustTransition dust = new Particle.DustTransition(org.bukkit.Color.fromRGB(0x7cf08a),
                org.bukkit.Color.fromRGB(0xc890ff), 0.9f);
        final int[] n = {0};
        Bukkit.getScheduler().runTaskTimer(pl, task -> {
            if (n[0]++ >= 16) {
                to.getWorld().spawnParticle(Particle.END_ROD, to, 3, 0.1, 0.1, 0.1, 0.01);
                task.cancel();
                return;
            }
            pos.add(step);
            double lift = Math.sin(Math.PI * n[0] / 16.0) * 0.6;
            pos.getWorld().spawnParticle(Particle.DUST_COLOR_TRANSITION, pos.clone().add(0, lift, 0), 2, 0.03, 0.03, 0.03, 0, dust);
        }, 0L, 1L);
    }

    private double lifeCfg(String key, double def) {
        return cfg(Furniture.Kind.CONCENTRATOR).getDouble("life." + key, def);
    }

    @EventHandler(ignoreCancelled = true)
    public void onGrow(org.bukkit.event.block.BlockGrowEvent e) {
        if (!loaded.isEmpty()) {
            life(e.getBlock().getLocation(), lifeCfg("crop", 0.04));
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onTree(org.bukkit.event.world.StructureGrowEvent e) {
        if (!loaded.isEmpty()) {
            life(e.getLocation(), lifeCfg("tree", 0.1));
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onBreed(org.bukkit.event.entity.EntityBreedEvent e) {
        if (!loaded.isEmpty()) {
            life(e.getEntity().getLocation(), lifeCfg("breed", 0.25));
        }
    }

    @EventHandler
    public void onDeath(org.bukkit.event.entity.EntityDeathEvent e) {
        if (!loaded.isEmpty()) {
            life(e.getEntity().getLocation(), e.getEntity() instanceof org.bukkit.entity.Player
                    ? lifeCfg("player-death", -0.5) : lifeCfg("death", -0.15));
        }
    }

    private boolean concentrate(List<ItemStack> items, double dt) {
        return concentrate(items, dt, 1.0);
    }

    private boolean concentrate(List<ItemStack> items, double dt, double mul) {
        double rate = mul * Math.max(0, cfg(Furniture.Kind.CONCENTRATOR).getDouble("per-hour", 18)) / 3600.0;
        double cap = pl.energy.capacity();
        boolean worked = false;
        for (ItemStack a : items) {
            if (!pl.energy.isAmethyst(a)) {
                continue;
            }
            double c = pl.energy.rawCharge(a);
            double nc = Math.min(cap, c + rate * dt);
            if (nc > c + 1e-9) {
                worked = true;
                pl.energy.markSource(a, "conc");
            }
            pl.energy.setCharge(a, nc);
        }
        return worked;
    }

    private double fuelValue(Material m) {
        ConfigurationSection f = cfg(Furniture.Kind.INFUSER).getConfigurationSection("fuel");
        double def = switch (m) {
            case REDSTONE -> 4;
            case LAPIS_LAZULI -> 6;
            case REDSTONE_BLOCK -> 36;
            case LAPIS_BLOCK -> 54;
            default -> 0;
        };
        return f == null ? def : f.getDouble(m.name(), def);
    }

    private boolean infuse(List<ItemStack> items, double dt, double[] pool) {
        ConfigurationSection c = cfg(Furniture.Kind.INFUSER);
        double cap = pl.energy.capacity() * Math.max(1, Math.min(100, c.getDouble("cap-percent", 75))) / 100.0;
        double speed = Math.max(0.01, c.getDouble("per-second", 2));
        int fuelIdx = items.size() - 1;
        boolean worked = false;
        for (int i = 0; i < fuelIdx; i++) {
            ItemStack a = items.get(i);
            if (!pl.energy.isAmethyst(a)) {
                continue;
            }
            double ch = pl.energy.rawCharge(a);
            double want = Math.min(cap - ch, speed * dt);
            if (want <= 1e-9) {
                pl.energy.setCharge(a, ch);
                continue;
            }
            while (pool[0] < want) {
                ItemStack fuel = items.get(fuelIdx);
                double v = fuel == null ? 0 : fuelValue(fuel.getType());
                if (v <= 0) {
                    break;
                }
                pool[0] += v;
                fuel.setAmount(fuel.getAmount() - 1);
                items.set(fuelIdx, fuel.getAmount() <= 0 ? null : fuel);
            }
            double got = Math.min(want, pool[0]);
            pool[0] -= got;
            pl.energy.setCharge(a, ch + got);
            if (got > 1e-9) {
                pl.energy.markSource(a, "inf");
            }
            worked |= got > 1e-9;
        }
        return worked;
    }

    private void fx(ItemDisplay d, Furniture.Kind kind) {
        Location c = d.getLocation().add(0, 0.6, 0);
        if (kind == Furniture.Kind.CONCENTRATOR) {
            c.getWorld().spawnParticle(Particle.PORTAL, c, 6, 0.25, 0.2, 0.25, 0.3);
        } else {
            c.getWorld().spawnParticle(Particle.DUST, c, 3, 0.25, 0.2, 0.25, 0, new Particle.DustOptions(Color.fromRGB(0xff3a3a), 0.8f));
            c.getWorld().spawnParticle(Particle.DUST, c, 3, 0.25, 0.2, 0.25, 0, new Particle.DustOptions(Color.fromRGB(0x3a6aff), 0.8f));
        }
    }

    // ============================================================ Ловець Блискавок

    static boolean isRod(Block b) {
        return b != null && b.getType().name().endsWith("LIGHTNING_ROD");
    }

    @EventHandler(ignoreCancelled = true)
    public void onLightning(LightningStrikeEvent e) {
        // блискавка з тризуба з Каналізацією - на замовлення, тож за замовчуванням не рахується
        if (e.getCause() == LightningStrikeEvent.Cause.TRIDENT
                && !cfg(Furniture.Kind.CATCHER).getBoolean("allow-trident", false)) {
            return;
        }
        Block at = e.getLightning().getLocation().getBlock();
        for (int dy = 0; dy >= -2; dy--) {
            Block rod = at.getRelative(0, dy, 0);
            if (!isRod(rod)) {
                continue;
            }
            ItemDisplay d = pl.furniture.displayAt(rod.getRelative(0, -1, 0));
            if (pl.furniture.kindOf(d) == Furniture.Kind.CATCHER) {
                struck(d);
            }
            return;
        }
    }

    private void struck(ItemDisplay d) {
        long now = System.currentTimeMillis();
        long cd = (long) (Math.max(0, cfg(Furniture.Kind.CATCHER).getDouble("cooldown-minutes", 10)) * 60_000);
        long last = d.getPersistentDataContainer().getOrDefault(strikeKey(), PersistentDataType.LONG, 0L);
        if (now - last < cd) {
            return;
        }
        d.getPersistentDataContainer().set(strikeKey(), PersistentDataType.LONG, now);
        Station s = open.get(d.getUniqueId());
        List<ItemStack> items = s != null ? fromInv(s) : read(d.getPersistentDataContainer(), size(Furniture.Kind.CATCHER));
        int per = Math.max(1, cfg(Furniture.Kind.CATCHER).getInt("per-strike", 1));
        int done = 0;
        for (int i = 0; i < items.size() && done < per; i++) {
            ItemStack a = items.get(i);
            if (pl.energy.isAmethyst(a) && !pl.energy.isRadiant(a)) {
                items.set(i, pl.energy.make(true, pl.energy.capacity()));
                done++;
            } else if (pl.magic != null && pl.magic.items.isStylus(a)) {
                int max = Math.max(1, pl.magic.getConfig().getInt("stylus.thunder-charges", 4));
                if (pl.magic.items.chargesOf(a) < max) {
                    pl.magic.items.setCharges(a, max);
                    items.set(i, a);
                    done++;
                }
            }
        }
        Location c = d.getLocation().add(0, 0.6, 0);
        if (done > 0) {
            c.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, c, 60, 0.4, 0.5, 0.4, 0.3);
            c.getWorld().spawnParticle(Particle.END_ROD, c, 25, 0.3, 0.5, 0.3, 0.08);
            c.getWorld().playSound(c, Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 1.5f, 0.6f);
            c.getWorld().playSound(c, Sound.BLOCK_BEACON_POWER_SELECT, 1.2f, 1.4f);
        }
        if (s != null) {
            toInv(s, items);
            render(s, d);
        } else {
            write(d.getPersistentDataContainer(), items);
        }
    }

    // ============================================================ вікно

    void open(Player p, ItemDisplay d, Furniture.Kind kind) {
        Station s = open.get(d.getUniqueId());
        if (s == null) {
            s = new Station();
            s.display = d.getUniqueId();
            s.kind = kind;
            String title = switch (kind) {
                case CONCENTRATOR -> "&5Концентраційна станція";
                case INFUSER -> "&4Наповнювальна станція";
                default -> "&6Ловець Блискавок";
            };
            s.inv = Bukkit.createInventory(s, 27, pl.text(title));
            ItemStack fill = pane();
            for (int i = 0; i < 27; i++) {
                s.inv.setItem(i, fill);
            }
            s.fuel = d.getPersistentDataContainer().getOrDefault(k.fuel, PersistentDataType.DOUBLE, 0.0);
            List<ItemStack> items = read(d.getPersistentDataContainer(), size(kind));
            toInv(s, items);
            open.put(d.getUniqueId(), s);
            render(s, d);
        }
        p.openInventory(s.inv);
        p.playSound(d.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.8f, 1.0f);
    }

    private ItemStack pane() {
        return gui(Material.BLACK_STAINED_GLASS_PANE, " ");
    }

    ItemStack gui(Material m, String name, String... lore) {
        ItemStack st = new ItemStack(m);
        ItemMeta meta = st.getItemMeta();
        meta.displayName(pl.text(name));
        List<net.kyori.adventure.text.Component> l = new ArrayList<>();
        for (String s : lore) {
            l.add(pl.text(s));
        }
        if (!l.isEmpty()) {
            meta.lore(l);
        }
        meta.getPersistentDataContainer().set(k.gui, PersistentDataType.BYTE, (byte) 1);
        st.setItemMeta(meta);
        return st;
    }

    private void render(Station s, ItemDisplay d) {
        switch (s.kind) {
            case CONCENTRATOR -> s.inv.setItem(INFO, gui(Material.AMETHYST_CLUSTER, "&dКонцентраційна станція",
                    "&7Поклади до 9 аметистів (звичайні осколки теж).",
                    "&7Заряджає сама, без палива: +" + Flow.f(cfg(s.kind).getDouble("per-hour", 18) * lifeMul(d)) + " за годину.",
                    "&7Життя довкола: &f×" + Flow.f(lifeMul(d)) + " &8(поля й приплід прискорюють, смерті гальмують)",
                    "&7Поки аметист тут, заряд не витікає."));
            case INFUSER -> s.inv.setItem(INFO, gui(Material.REDSTONE, "&cНаповнювальна станція",
                    "&7Ліворуч до 4 аметистів, праворуч паливо:",
                    "&7редстоун, лазурит або їхні блоки.",
                    "&7Швидко, але лише до " + Flow.f(cfg(s.kind).getDouble("cap-percent", 75)) + "% заряду.",
                    "&7Запас палива: &f" + Flow.f(Math.floor(s.fuel))));
            default -> {
                boolean rod = isRod(Furniture.blockOf(d).getRelative(0, 1, 0));
                s.inv.setItem(INFO, gui(Material.LIGHTNING_ROD, "&eЛовець Блискавок",
                        "&7Постав громовідвід прямо згори.",
                        "&7Природна блискавка в нього робить аметист &dСяючим&7",
                        "&7(не частіше ніж раз на " + Flow.f(cfg(s.kind).getDouble("cooldown-minutes", 10)) + " хв):",
                        "&7повний заряд і витікає лише 1% за годину.",
                        "&7Стилус блискавка робить &bГромовим&7 на " + (pl.magic != null ? pl.magic.getConfig().getInt("stylus.thunder-charges", 4) : 4) + " сувої."));
                s.inv.setItem(ROD, rod ? gui(Material.LIME_DYE, "&aГромовідвід на місці", "&7Чекай на грозу.")
                        : gui(Material.GRAY_DYE, "&cНемає громовідводу", "&7Постав його на станцію згори."));
            }
        }
    }

    private boolean isSlot(Station s, int raw) {
        for (int x : slots(s.kind)) {
            if (x == raw) {
                return true;
            }
        }
        return false;
    }

    /** Аметист виходить зі станції: заряд, що станція тримала, стає точкою відліку витікання. */
    private ItemStack fresh(ItemStack a) {
        if (pl.energy.isAmethyst(a)) {
            pl.energy.setCharge(a, pl.energy.rawCharge(a));
        }
        return a;
    }

    /** Один предмет у гніздо: заряджений аметист як є, звичайний осколок стає порожнім зарядженим. */
    private ItemStack asStationAmethyst(ItemStack one, Furniture.Kind kind) {
        if (kind == Furniture.Kind.CATCHER && pl.magic != null && pl.magic.items.isStylus(one)) {
            return one;
        }
        if (pl.energy.isAmethyst(one)) {
            return one;
        }
        if (Energy.isPlainShard(one)) {
            return pl.energy.make(false, 0);
        }
        return null;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Station s) || !(e.getWhoClicked() instanceof Player p)) {
            return;
        }
        int raw = e.getRawSlot();
        if (raw >= 27) {
            if (e.isShiftClick()) {
                e.setCancelled(true);
                ItemStack it = e.getCurrentItem();
                if (it == null || it.getType().isAir()) {
                    return;
                }
                if (s.kind == Furniture.Kind.INFUSER && fuelValue(it.getType()) > 0) {
                    ItemStack f = s.inv.getItem(INF_FUEL);
                    if (f == null || f.getType().isAir()) {
                        s.inv.setItem(INF_FUEL, it.clone());
                        e.setCurrentItem(null);
                    } else if (f.isSimilar(it)) {
                        int move = Math.min(it.getAmount(), f.getMaxStackSize() - f.getAmount());
                        f.setAmount(f.getAmount() + move);
                        it.setAmount(it.getAmount() - move);
                        e.setCurrentItem(it.getAmount() <= 0 ? null : it);
                    }
                    return;
                }
                for (int slot : slots(s.kind)) {
                    ItemStack in = s.inv.getItem(slot);
                    if (in == null || in.getType().isAir()) {
                        ItemStack one = it.clone();
                        one.setAmount(1);
                        ItemStack conv = asStationAmethyst(one, s.kind);
                        if (conv != null) {
                            s.inv.setItem(slot, conv);
                            it.setAmount(it.getAmount() - 1);
                            e.setCurrentItem(it.getAmount() <= 0 ? null : it);
                        }
                        return;
                    }
                }
            } else if (e.getClick() == ClickType.DOUBLE_CLICK) {
                e.setCancelled(true);
            }
            return;
        }
        e.setCancelled(true);
        ItemStack cur = e.getCursor();
        boolean curEmpty = cur == null || cur.getType().isAir();
        if (s.kind == Furniture.Kind.INFUSER && raw == INF_FUEL) {
            ItemStack f = s.inv.getItem(INF_FUEL);
            boolean fEmpty = f == null || f.getType().isAir();
            if (e.isShiftClick() && !fEmpty) {
                p.getInventory().addItem(f).values().forEach(r -> p.getWorld().dropItemNaturally(p.getLocation(), r));
                s.inv.setItem(INF_FUEL, null);
            } else if (curEmpty && !fEmpty) {
                p.setItemOnCursor(f);
                s.inv.setItem(INF_FUEL, null);
            } else if (!curEmpty && fuelValue(cur.getType()) > 0) {
                int n = e.getClick() == ClickType.RIGHT ? 1 : cur.getAmount();
                if (fEmpty) {
                    ItemStack put = cur.clone();
                    put.setAmount(n);
                    s.inv.setItem(INF_FUEL, put);
                    cur.setAmount(cur.getAmount() - n);
                } else if (f.isSimilar(cur)) {
                    int move = Math.min(n, f.getMaxStackSize() - f.getAmount());
                    f.setAmount(f.getAmount() + move);
                    cur.setAmount(cur.getAmount() - move);
                }
                p.setItemOnCursor(cur.getAmount() <= 0 ? null : cur);
            }
            return;
        }
        if (!isSlot(s, raw)) {
            return;
        }
        ItemStack in = s.inv.getItem(raw);
        boolean inEmpty = in == null || in.getType().isAir();
        if (!inEmpty) {
            in = fresh(in);
        }
        if (e.isShiftClick() && !inEmpty) {
            p.getInventory().addItem(in).values().forEach(r -> p.getWorld().dropItemNaturally(p.getLocation(), r));
            s.inv.setItem(raw, null);
        } else if (curEmpty && !inEmpty) {
            p.setItemOnCursor(in);
            s.inv.setItem(raw, null);
        } else if (!curEmpty) {
            ItemStack one = cur.clone();
            one.setAmount(1);
            ItemStack conv = asStationAmethyst(one, s.kind);
            if (conv == null) {
                p.sendActionBar(pl.text(s.kind == Furniture.Kind.CATCHER ? "&cСюди кладуться аметисти або стилус." : "&cСюди кладуться аметисти."));
                return;
            }
            if (inEmpty) {
                s.inv.setItem(raw, conv);
                cur.setAmount(cur.getAmount() - 1);
                p.setItemOnCursor(cur.getAmount() <= 0 ? null : cur);
            } else if (cur.getAmount() == 1 && (pl.energy.isAmethyst(cur) || pl.magic != null && pl.magic.items.isStylus(cur))) {
                s.inv.setItem(raw, cur);
                p.setItemOnCursor(in);
            }
        }
        p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_HIT, 0.6f, 1.3f);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Station)) {
            return;
        }
        for (int s : e.getRawSlots()) {
            if (s < 27) {
                e.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getInventory().getHolder() instanceof Station s)) {
            return;
        }
        save(s);
        if (s.inv.getViewers().size() <= 1) {
            open.remove(s.display);
        }
    }
}
