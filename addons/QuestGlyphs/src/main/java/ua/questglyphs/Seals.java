package ua.questglyphs;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.UseCooldown;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.function.Consumer;
import net.kyori.adventure.key.Key;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Ageable;
import org.bukkit.entity.Animals;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Snowball;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

/**
 * Печаті: багаторазові талісмани з кулдауном, що народжуються на Ритуальному Вівтарі біля гліцинії.
 * Назви - за сигілами, з яких їх складають. Частина печаток діє на власника, а «ширяючі» (Турисаз, Перто,
 * Іса, Інгваз) зависають у повітрі й працюють, поки висять: довкола видно коло їхньої дії.
 * На Java ширяючу печать малює ItemDisplay, Bedrock-гравцям (Geyser не показує дисплеї) - завислий предмет.
 */
final class Seals implements Listener {
    record Recipe(String seal, double energy) {
    }

    /** Печать: id, назва, колір, міф, що робить, кулдаун (с) за замовчуванням, чи ширяє, рецепт на вівтарі. */
    record Def(String id, String title, String color, int rgb, String myth, String does, int cooldown, boolean hangs,
               Map<String, Integer> recipe) {
    }

    static final List<Def> ALL = new ArrayList<>();

    private static Map<String, Integer> r(Object... kv) {
        Map<String, Integer> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], (Integer) kv[i + 1]);
        }
        return m;
    }

    static {
        ALL.add(new Def("thurisaz", "Печать Турисаз", "&#7aa0ff", 0x7AA0FF, "Руна велетнів і грому кличе небесний вогонь.",
                "ПКМ по громовідводу: печать зависає над ним, і за мить туди б'є блискавка (зарядить Ловця під ним).", 1200, true,
                r("paper", 1, "petals", 2, "sigil:thurisaz", 1, "lightning_rod", 1, "copper_block", 1, "gold_ingot", 2)));
        ALL.add(new Def("raidho", "Печать Райдо", "&#b48cff", 0xB48CFF, "Руна дороги завжди веде додому.",
                "ПКМ: запам'ятати місце, за 10 с повернешся туди.", 300, false,
                r("paper", 1, "petals", 2, "sigil:raidho", 1, "feather", 4, "ender_pearl", 2, "ink_sac", 1)));
        ALL.add(new Def("perthro", "Печать Перто", "&#c8a0ff", 0xC8A0FF, "Руна таємниці навіює сон, глибокий, як доля.",
                "ПКМ: печать зависає на 10 с, моби в колі засинають. Удар будить.", 180, true,
                r("paper", 1, "petals", 4, "sigil:perthro", 1, "sweet_berries", 4, "phantom_membrane", 1)));
        ALL.add(new Def("algiz", "Печать Альгіз", "&#9a9aaa", 0x9A9AAA, "Руна захисту ховає від чужих очей.",
                "ПКМ: 30 с моби тебе не помічають, доки не нападеш.", 600, false,
                r("paper", 1, "petals", 2, "sigil:algiz", 1, "black_wool", 2, "sculk", 2)));
        ALL.add(new Def("wisteria", "Печать Вістерії", "&#8ec85a", 0x8EC85A, "Корені пробудженої вістерії тримають, як мати.",
                "ПКМ: на 8 с вростаєш у землю: не зрушити, регенерація, але й сам стоїш.", 120, false,
                r("paper", 1, "petals", 3, "sigil:berkano", 1, "rooted_dirt", 2, "hanging_roots", 2, "moss_block", 1)));
        ALL.add(new Def("isa", "Печать Іси", "&#5ab0ff", 0x5AB0FF, "Руна льоду: подих порожнечі, де вода застигла в повітрі.",
                "ПКМ: печать зависає на 4 с, моби в колі спливають, а потім падають.", 240, true,
                r("paper", 1, "petals", 2, "sigil:isa", 1, "sigil:kenaz", 1, "phantom_membrane", 2, "feather", 2)));
        ALL.add(new Def("ehwaz", "Печать Ехваз", "&#e05a6a", 0xE05A6A, "Руна коня й побратимства: двоє міняються місцями.",
                "ПКМ: кинути. Міняєшся місцями з істотою, у яку влучить.", 60, false,
                r("paper", 1, "petals", 2, "sigil:ehwaz", 1, "ender_pearl", 2, "fermented_spider_eye", 1)));
        ALL.add(new Def("jera", "Печать Йери", "&#ff9ad0", 0xFF9AD0, "Руна року: де ступаєш, настає весна.",
                "ПКМ: 2 хв під ногами проростають квіти, тварини йдуть за тобою.", 600, false,
                r("paper", 1, "petals", 4, "sigil:jera", 1, "bone_meal", 8, "wheat_seeds", 4)));
        ALL.add(new Def("ingwaz", "Печать Інгваз", "&#8ed04a", 0x8ED04A, "Руна насіння: усе, що посаджене, поспішає рости.",
                "ПКМ по землі: печать зависає на 2 хв, рослини в колі ростуть набагато швидше.", 900, true,
                r("paper", 1, "petals", 3, "sigil:ingwaz", 1, "bone_meal", 16, "moss_block", 2, "glow_berries", 2)));
        ALL.add(new Def("rose", "Печать Виклику Дівчати Трояндового Куща", "&#ff4a5e", 0xFF4A5E,
                "Ліс поглинув дівчину з мечем і заплів її трояндами. Печать не приручає її, а будить.",
                "ПКМ по землі: виростає трояндовий кущ, колючки замикають арену, і з бутона виходить Дівча. Бос для 2-4 гравців.", 1, false,
                r("paper", 1, "petals", 4, "sigil:algiz", 1, "rose_bush", 3, "iron_sword", 1)));
    }

    /** Печаті виклику: одноразові, згоряють, щойно покличуть. */
    static boolean summon(Def d) {
        return d.id.equals("rose");
    }

    /** Ширяюча печать. */
    private static final class Hung {
        Def d;
        Location at;
        double radius;
        long until;
        ItemDisplay disp;
        Item drop;
        BukkitTask task;
        int ticks;
    }

    private final Magic m;
    private final NamespacedKey cd;
    private final NamespacedKey asleep;
    private final NamespacedKey woke;
    private final NamespacedKey lokiKey;
    private final NamespacedKey rootMod;
    private final Map<UUID, Long> hidden = new HashMap<>();
    private final List<Hung> hung = new ArrayList<>();
    private final Random rnd = new Random();

    Seals(Magic m) {
        this.m = m;
        this.cd = new NamespacedKey(m.plugin, "seal_ready_at");
        this.asleep = new NamespacedKey(m.plugin, "seal_asleep_until");
        this.woke = new NamespacedKey(m.plugin, "seal_woke_until");
        this.lokiKey = new NamespacedKey(m.plugin, "seal_ehwaz");
        this.rootMod = new NamespacedKey(m.plugin, "seal_root");
    }

    static Def def(String id) {
        for (Def d : ALL) {
            if (d.id.equals(id)) {
                return d;
            }
        }
        return null;
    }

    private org.bukkit.configuration.ConfigurationSection cfg() {
        org.bukkit.configuration.ConfigurationSection s = m.getConfig().getConfigurationSection("seals");
        return s != null ? s : m.getConfig().createSection("seals");
    }

    int cooldown(Def d) {
        return Math.max(1, cfg().getInt(d.id + ".cooldown", d.cooldown));
    }

    void stop() {
        for (Hung h : new ArrayList<>(hung)) {
            unhang(h);
        }
    }

    // ================================================================== предмет

    ItemStack item(String id) {
        Def d = def(id);
        if (d == null) {
            return new ItemStack(Material.PAPER);
        }
        ItemStack it = m.items.seal(d.id, d.color + d.title, lore(d, 0));
        it.setData(DataComponentTypes.USE_COOLDOWN, UseCooldown.useCooldown(1f).cooldownGroup(group(d)).build());
        return it;
    }

    private static Key group(Def d) {
        return Key.key("questmagic", "seal_" + d.id);
    }

    private List<String> lore(Def d, long readyAt) {
        List<String> l = new ArrayList<>();
        l.add("&8&o" + d.myth);
        l.add("&7" + d.does);
        if (summon(d)) {
            l.add("&8Одноразова: згорає, щойно покличе.");
            return l;
        }
        l.add("&7Відновлення: &f" + MagicItems.fmt(cooldown(d)));
        long left = readyAt - System.currentTimeMillis();
        l.add(left > 0 ? "&cВигоріла: ще " + MagicItems.fmt((int) Math.ceil(left / 1000.0)) : "&aГотова.");
        l.add("&8Багаторазова: після дії лише відпочиває.");
        return l;
    }

    Def defOf(ItemStack it) {
        return m.items.is(it, "seal") ? def(m.items.idOf(it)) : null;
    }

    /** Перевіряє кулдаун; якщо печать готова, запалює його. */
    private boolean fire(Player p, ItemStack it, Def d) {
        ItemMeta meta = it.getItemMeta();
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        long now = System.currentTimeMillis();
        long ready = pdc.getOrDefault(cd, PersistentDataType.LONG, 0L);
        if (ready > now && p.getGameMode() != GameMode.CREATIVE) {
            m.actionbar(p, "&7" + d.title + " ще відпочиває: " + MagicItems.fmt((int) Math.ceil((ready - now) / 1000.0)));
            p.setCooldown(group(d), (int) ((ready - now) / 50));
            return false;
        }
        long until = now + cooldown(d) * 1000L;
        pdc.set(cd, PersistentDataType.LONG, until);
        List<net.kyori.adventure.text.Component> l = new ArrayList<>();
        for (String s : lore(d, until)) {
            l.add(MagicItems.text(s));
        }
        meta.lore(l);
        it.setItemMeta(meta);
        p.setCooldown(group(d), cooldown(d) * 20);
        p.swingMainHand();
        return true;
    }

    // ================================================================== рецепти вівтаря

    private String ingId(ItemStack it) {
        Sigil sg = m.items.sigilOf(it);
        if (sg != null) {
            return "sigil:" + sg.id;
        }
        if (m.wisteria.isPetals(it)) {
            return "petals";
        }
        if (it.hasItemMeta() && !it.getItemMeta().getPersistentDataContainer().isEmpty()) {
            return null;
        }
        return it.getType().name().toLowerCase(Locale.ROOT);
    }

    /** Рецепт, що точно збігається з розкладеним на вівтарі (види й кількості), або null. */
    Recipe match(List<ItemStack> on) {
        Map<String, Integer> have = new HashMap<>();
        for (ItemStack it : on) {
            String id = ingId(it);
            if (id == null) {
                return null;
            }
            have.merge(id, it.getAmount(), Integer::sum);
        }
        for (Def d : ALL) {
            if (d.recipe.equals(have)) {
                return new Recipe(d.id, cfg().getDouble("energy", 75));
            }
        }
        return null;
    }

    private static String ingName(String k) {
        if (k.equals("petals")) {
            return "пелюстки вістерії";
        }
        if (k.startsWith("sigil:")) {
            Sigil sg = Sigil.of(k.substring(6));
            return "сигіл " + (sg == null ? k.substring(6) : sg.title);
        }
        return k.replace('_', ' ');
    }

    /**
     * Підказка, коли рецепт не впізнано: найближча печать і чого бракує чи що зайве.
     * Чужі предмети (з даними інших плагінів) називає окремо - вони рецепт не складуть.
     */
    String hint(List<ItemStack> on) {
        Map<String, Integer> have = new HashMap<>();
        List<String> foreign = new ArrayList<>();
        for (ItemStack it : on) {
            String id = ingId(it);
            if (id == null) {
                foreign.add(it.getType().name().toLowerCase(Locale.ROOT).replace('_', ' '));
                continue;
            }
            have.merge(id, it.getAmount(), Integer::sum);
        }
        Def best = null;
        int bestScore = Integer.MIN_VALUE;
        for (Def d : ALL) {
            int score = 0;
            for (Map.Entry<String, Integer> e : d.recipe.entrySet()) {
                if (have.containsKey(e.getKey())) {
                    score += e.getKey().startsWith("sigil:") ? 5 : 2;
                }
            }
            for (String k : have.keySet()) {
                if (!d.recipe.containsKey(k)) {
                    score -= 1;
                }
            }
            if (score > bestScore) {
                bestScore = score;
                best = d;
            }
        }
        StringBuilder sb = new StringBuilder();
        if (!foreign.isEmpty()) {
            sb.append("&cНе підходять (предмети з даними інших плагінів): &f").append(String.join(", ", foreign)).append(". ");
        }
        if (best != null && bestScore > 0) {
            List<String> miss = new ArrayList<>();
            List<String> extra = new ArrayList<>();
            for (Map.Entry<String, Integer> e : best.recipe.entrySet()) {
                int h = have.getOrDefault(e.getKey(), 0);
                if (h < e.getValue()) {
                    miss.add(ingName(e.getKey()) + " ×" + (e.getValue() - h));
                } else if (h > e.getValue()) {
                    extra.add(ingName(e.getKey()) + " ×" + (h - e.getValue()));
                }
            }
            for (Map.Entry<String, Integer> e : have.entrySet()) {
                if (!best.recipe.containsKey(e.getKey())) {
                    extra.add(ingName(e.getKey()) + " ×" + e.getValue());
                }
            }
            sb.append("&7Схоже на ").append(best.color()).append(best.title()).append("&7.");
            if (!miss.isEmpty()) {
                sb.append(" &7Бракує: &f").append(String.join(", ", miss)).append("&7.");
            }
            if (!extra.isEmpty()) {
                sb.append(" &7Зайве: &f").append(String.join(", ", extra)).append("&7.");
            }
        }
        return sb.toString();
    }

    /** Рецепт для довідки: «Папір ×1, Пелюстки ×2, ...». */
    static String recipeText(Def d) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Integer> e : d.recipe.entrySet()) {
            if (!sb.isEmpty()) {
                sb.append(", ");
            }
            String k = e.getKey();
            String n = k.equals("petals") ? "пелюстки" : k.startsWith("sigil:") ? "сигіл " + Sigil.of(k.substring(6)).title : k;
            sb.append(n).append(" ×").append(e.getValue());
        }
        return sb.toString();
    }

    // ================================================================== використання

    @EventHandler(priority = EventPriority.HIGH)
    public void onUse(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK)) {
            return;
        }
        Player p = e.getPlayer();
        ItemStack it = p.getInventory().getItemInMainHand();
        Def d = defOf(it);
        if (d == null) {
            return;
        }
        e.setCancelled(true);
        Block b = e.getClickedBlock();
        if (d.id.equals("thurisaz")) {
            if (b == null || !Stations.isRod(b)) {
                m.actionbar(p, "&7Печать Турисаз вішають над громовідводом: ПКМ по ньому.");
                return;
            }
            if (fire(p, it, d)) {
                thurisaz(b);
            }
            return;
        }
        if (summon(d)) {
            summonUse(p, it, d, b);
            return;
        }
        if (d.id.equals("ingwaz") && b == null) {
            m.actionbar(p, "&7Печать Інгваз вішають над землею: ПКМ по блоку.");
            return;
        }
        if (!fire(p, it, d)) {
            return;
        }
        switch (d.id) {
            case "raidho" -> raidho(p);
            case "perthro" -> perthro(p, spot(p, b, e.getBlockFace()));
            case "algiz" -> algiz(p);
            case "wisteria" -> root(p);
            case "isa" -> isa(p, spot(p, b, e.getBlockFace()));
            case "ehwaz" -> ehwaz(p);
            case "jera" -> jera(p);
            case "ingwaz" -> ingwaz(spot(p, b, e.getBlockFace()));
            default -> {
            }
        }
    }

    /** Печать виклику: QuestNPC вирощує кущ і арену, а печать згорає. */
    private void summonUse(Player p, ItemStack it, Def d, Block b) {
        if (b == null || !b.getType().isSolid()) {
            m.actionbar(p, "&7Печать виклику кладуть на землю: ПКМ по твердому блоку.");
            return;
        }
        if (Bukkit.getPluginManager().getPlugin("QuestNPC") == null) {
            m.actionbar(p, "&cБез QuestNPC печать мовчить.");
            return;
        }
        Location at = b.getRelative(BlockFace.UP).getLocation();
        NamespacedKey def = new NamespacedKey("questnpc", "creature");
        for (Entity en : at.getWorld().getNearbyEntities(at, 40, 24, 40)) {
            String id = en.getPersistentDataContainer().get(def, PersistentDataType.STRING);
            if ("rose_lady".equals(id) || "rose_bush".equals(id)) {
                m.actionbar(p, "&7Тут уже росте трояндовий кущ. Спершу розберіться з Дівчам.");
                return;
            }
        }
        String cmd = "mizkoprav rose " + at.getBlockX() + " " + at.getBlockY() + " " + at.getBlockZ() + " " + at.getWorld().getName() + " " + p.getName();
        if (!Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd)) {
            m.actionbar(p, "&cПечать не відгукнулася.");
            return;
        }
        if (p.getGameMode() != GameMode.CREATIVE) {
            it.setAmount(it.getAmount() - 1);
        }
        p.swingMainHand();
        at.getWorld().playSound(at, Sound.BLOCK_SWEET_BERRY_BUSH_PLACE, 1.2f, 0.6f);
    }

    /** Де зависне печать: над блоком, по якому клікнули, або над гравцем. */
    private Location spot(Player p, Block b, BlockFace face) {
        if (b != null) {
            Block on = face == BlockFace.UP || face == null ? b.getRelative(BlockFace.UP) : b.getRelative(face);
            return on.getLocation().add(0.5, 1.4, 0.5);
        }
        return p.getLocation().add(p.getLocation().getDirection().setY(0).normalize().multiply(1.5)).add(0, 2.2, 0);
    }

    // ================================================================== ширяння

    /** Повісити печать у повітрі: вона крутиться й світиться, довкола коло дії; кожні 10 тіків - pulse. */
    private Hung hang(Def d, Location at, int seconds, double radius, Consumer<Hung> pulse, Runnable end) {
        Hung h = new Hung();
        h.d = d;
        h.at = at.clone();
        h.radius = radius;
        h.until = System.currentTimeMillis() + seconds * 1000L;
        ItemStack show = item(d.id);
        h.disp = at.getWorld().spawn(at, ItemDisplay.class, x -> {
            x.setItemStack(show);
            x.setPersistent(false);
            x.setBillboard(Display.Billboard.FIXED);
            x.setBrightness(new Display.Brightness(15, 15));
            x.setGlowing(true);
            x.setGlowColorOverride(Color.fromRGB(d.rgb));
            x.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(0.9f, 0.9f, 0.9f), new AxisAngle4f()));
        });
        // Bedrock не бачить ItemDisplay: показуємо їм завислий предмет, а Java-гравцям він схований
        h.drop = at.getWorld().dropItem(at, show, x -> {
            x.setVisibleByDefault(false);
            x.setGravity(false);
            x.setVelocity(new org.bukkit.util.Vector());
            x.setCanPlayerPickup(false);
            x.setCanMobPickup(false);
            x.setUnlimitedLifetime(true);
            x.setInvulnerable(true);
            x.setPersistent(false);
        });
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (m.plugin.bedrock.isBedrock(p)) {
                p.showEntity(m.plugin, h.drop);
            }
        }
        hung.add(h);
        at.getWorld().playSound(at, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 0.6f);
        at.getWorld().playSound(at, Sound.ITEM_BOOK_PAGE_TURN, 1f, 0.8f);
        h.task = Bukkit.getScheduler().runTaskTimer(m.plugin, () -> {
            if (System.currentTimeMillis() >= h.until || !h.disp.isValid()) {
                unhang(h);
                if (end != null) {
                    end.run();
                }
                return;
            }
            h.ticks += 10;
            if (h.drop != null && h.drop.isValid() && h.drop.getLocation().distanceSquared(h.at) > 0.01) {
                h.drop.teleport(h.at);
                h.drop.setVelocity(new org.bukkit.util.Vector());
            }
            // повільне кружляння й погойдування
            float yaw = (float) Math.toRadians(h.ticks * 4.5);
            float bob = (float) (Math.sin(h.ticks / 20.0 * Math.PI) * 0.08);
            h.disp.setInterpolationDelay(0);
            h.disp.setInterpolationDuration(10);
            h.disp.setTransformation(new Transformation(new Vector3f(0, bob, 0), new AxisAngle4f(yaw, 0, 1, 0),
                    new Vector3f(0.9f, 0.9f, 0.9f), new AxisAngle4f()));
            Particle.DustOptions dust = new Particle.DustOptions(Color.fromRGB(d.rgb), 1.0f);
            at.getWorld().spawnParticle(Particle.DUST, at, 3, 0.15, 0.25, 0.15, 0, dust);
            if (h.ticks % 20 == 0 && radius > 0) {
                ring(h, dust);
            }
            if (pulse != null) {
                pulse.accept(h);
            }
        }, 10L, 10L);
        return h;
    }

    /** Коло дії на землі під печаттю. */
    private void ring(Hung h, Particle.DustOptions dust) {
        int n = (int) Math.max(16, h.radius * 5);
        double off = (h.ticks / 20.0) * 0.15;
        for (int i = 0; i < n; i++) {
            double a = off + i * Math.PI * 2 / n;
            Location l = h.at.clone().add(Math.cos(a) * h.radius, 0, Math.sin(a) * h.radius);
            Block top = l.getBlock();
            for (int k = 0; k < 4 && top.getType().isAir(); k++) {
                top = top.getRelative(BlockFace.DOWN);
            }
            l.setY(top.getY() + 1.1);
            h.at.getWorld().spawnParticle(Particle.DUST, l, 1, 0, 0, 0, 0, dust);
        }
    }

    private void unhang(Hung h) {
        hung.remove(h);
        if (h.task != null) {
            h.task.cancel();
        }
        if (h.disp != null && h.disp.isValid()) {
            h.at.getWorld().spawnParticle(Particle.END_ROD, h.at, 12, 0.2, 0.3, 0.2, 0.03);
            h.disp.remove();
        }
        if (h.drop != null && h.drop.isValid()) {
            h.drop.remove();
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        if (!m.plugin.bedrock.isBedrock(e.getPlayer())) {
            return;
        }
        for (Hung h : hung) {
            if (h.drop != null && h.drop.isValid()) {
                e.getPlayer().showEntity(m.plugin, h.drop);
            }
        }
    }

    // ================================================================== печаті

    private void thurisaz(Block rod) {
        Location at = rod.getLocation().add(0.5, 1.6, 0.5);
        rod.getWorld().playSound(at, Sound.ITEM_TRIDENT_THUNDER, 0.6f, 0.6f);
        int delay = Math.max(1, cfg().getInt("thurisaz.seconds", 3));
        hang(def("thurisaz"), at, delay, 0, h -> h.at.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, h.at, 6 + h.ticks / 4, 0.25, 0.5, 0.25, 0.1),
                () -> {
                    if (Stations.isRod(rod)) {
                        rod.getWorld().strikeLightning(rod.getLocation().add(0.5, 1, 0.5));
                    }
                });
    }

    private void raidho(Player p) {
        Location back = p.getLocation().clone();
        Particle.DustOptions dark = new Particle.DustOptions(Color.fromRGB(0x2A2040), 1.2f);
        p.getWorld().spawnParticle(Particle.DUST, back.clone().add(0, 1, 0), 30, 0.3, 0.6, 0.3, 0, dark);
        p.getWorld().playSound(back, Sound.ENTITY_PARROT_IMITATE_PHANTOM, 0.8f, 0.6f);
        m.actionbar(p, "&#b48cffРайдо запам'ятала дорогу. Повернення за 10 с.");
        for (int s = 1; s <= 9; s++) {
            int left = 10 - s;
            Bukkit.getScheduler().runTaskLater(m.plugin, () -> {
                if (p.isOnline() && !p.isDead()) {
                    back.getWorld().spawnParticle(Particle.DUST, back.clone().add(0, 1, 0), 6, 0.2, 0.5, 0.2, 0,
                            new Particle.DustOptions(Color.fromRGB(0x5A3A8A), 1f));
                    if (left <= 3) {
                        m.actionbar(p, "&#b48cffДорога кличе: " + left + "…");
                    }
                }
            }, s * 20L);
        }
        Bukkit.getScheduler().runTaskLater(m.plugin, () -> {
            if (!p.isOnline() || p.isDead() || !p.getWorld().equals(back.getWorld())) {
                return;
            }
            p.getWorld().spawnParticle(Particle.DUST, p.getLocation().add(0, 1, 0), 30, 0.3, 0.6, 0.3, 0, dark);
            p.teleport(back);
            p.setFallDistance(0);
            p.getWorld().playSound(back, Sound.ENTITY_ENDERMAN_TELEPORT, 0.8f, 1.2f);
            p.getWorld().playSound(back, Sound.ENTITY_PARROT_FLY, 1f, 0.7f);
        }, 200L);
    }

    private List<Mob> mobsIn(Location c, double r) {
        List<Mob> out = new ArrayList<>();
        for (Entity en : c.getWorld().getNearbyEntities(c, r, 4, r)) {
            if (en instanceof Mob mob && !en.isInvulnerable()
                    && Math.hypot(en.getX() - c.getX(), en.getZ() - c.getZ()) <= r) {
                out.add(mob);
            }
        }
        return out;
    }

    private void perthro(Player p, Location at) {
        int sec = cfg().getInt("perthro.seconds", 10);
        double r = cfg().getDouble("perthro.radius", 8);
        hang(def("perthro"), at, sec, r, h -> {
            long now = System.currentTimeMillis();
            for (Mob mob : mobsIn(h.at, h.radius)) {
                PersistentDataContainer pdc = mob.getPersistentDataContainer();
                if (pdc.getOrDefault(woke, PersistentDataType.LONG, 0L) > now) {
                    continue;
                }
                if (!sleeping(mob)) {
                    mob.getWorld().playSound(mob.getLocation(), Sound.BLOCK_AZALEA_LEAVES_FALL, 0.6f, 0.5f);
                }
                pdc.set(asleep, PersistentDataType.LONG, h.until + 1000);
                mob.setTarget(null);
                mob.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 30, 10, false, false));
                mob.getWorld().spawnParticle(Particle.DUST, mob.getEyeLocation().add(0, 0.6, 0), 2, 0.25, 0.1, 0.25, 0,
                        new Particle.DustOptions(Color.fromRGB(0xC8A0FF), 0.9f));
            }
            if (h.ticks % 20 == 0) {
                h.at.getWorld().spawnParticle(Particle.CHERRY_LEAVES, h.at, 8, h.radius / 2, 0.5, h.radius / 2, 0);
            }
        }, null);
        m.actionbar(p, "&#c8a0ffПерто навіює сон усім у колі.");
    }

    private boolean sleeping(Entity en) {
        Long u = en.getPersistentDataContainer().get(asleep, PersistentDataType.LONG);
        return u != null && u > System.currentTimeMillis();
    }

    private void wake(Entity en) {
        PersistentDataContainer pdc = en.getPersistentDataContainer();
        if (pdc.has(asleep, PersistentDataType.LONG)) {
            pdc.set(woke, PersistentDataType.LONG, pdc.get(asleep, PersistentDataType.LONG));
            pdc.remove(asleep);
            if (en instanceof LivingEntity le) {
                le.removePotionEffect(PotionEffectType.SLOWNESS);
            }
        }
    }

    private void algiz(Player p) {
        int sec = cfg().getInt("algiz.seconds", 30);
        hidden.put(p.getUniqueId(), System.currentTimeMillis() + sec * 1000L);
        for (Entity en : p.getNearbyEntities(32, 16, 32)) {
            if (en instanceof Mob mob && p.equals(mob.getTarget())) {
                mob.setTarget(null);
            }
        }
        p.getWorld().spawnParticle(Particle.SMOKE, p.getLocation().add(0, 1, 0), 30, 0.3, 0.6, 0.3, 0.01);
        p.playSound(p.getLocation(), Sound.BLOCK_SCULK_SENSOR_CLICKING_STOP, 1f, 0.5f);
        m.actionbar(p, "&#9a9aaaАльгіз укрила тебе тишею на " + sec + " с.");
    }

    private boolean isHidden(Player p) {
        Long u = hidden.get(p.getUniqueId());
        return u != null && u > System.currentTimeMillis();
    }

    private void root(Player p) {
        int sec = cfg().getInt("wisteria.seconds", 8);
        p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, sec * 20, 255, false, false));
        p.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, sec * 20, 200, false, false)); // 200+ - стрибок вимкнено
        p.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, sec * 20, 1, false, true));
        AttributeInstance kb = p.getAttribute(Attribute.KNOCKBACK_RESISTANCE);
        if (kb != null) {
            kb.removeModifier(rootMod);
            kb.addModifier(new AttributeModifier(rootMod, 1.0, AttributeModifier.Operation.ADD_NUMBER));
        }
        org.bukkit.block.data.BlockData roots = Material.ROOTED_DIRT.createBlockData();
        for (int t = 0; t < sec; t++) {
            Bukkit.getScheduler().runTaskLater(m.plugin, () -> {
                if (p.isOnline()) {
                    p.getWorld().spawnParticle(Particle.BLOCK, p.getLocation(), 14, 0.4, 0.1, 0.4, 0, roots);
                    p.getWorld().spawnParticle(Particle.DUST, p.getLocation().add(0, 0.3, 0), 5, 0.4, 0.2, 0.4, 0,
                            new Particle.DustOptions(Color.fromRGB(0xB48CFF), 0.8f));
                }
            }, t * 20L);
        }
        Bukkit.getScheduler().runTaskLater(m.plugin, () -> {
            AttributeInstance a = p.getAttribute(Attribute.KNOCKBACK_RESISTANCE);
            if (a != null) {
                a.removeModifier(rootMod);
            }
        }, sec * 20L);
        p.getWorld().playSound(p.getLocation(), Sound.BLOCK_ROOTED_DIRT_PLACE, 1f, 0.6f);
        m.actionbar(p, "&#8ec85aКорені вістерії тримають тебе.");
    }

    private void isa(Player p, Location at) {
        int sec = cfg().getInt("isa.seconds", 4);
        double r = cfg().getDouble("isa.radius", 7);
        hang(def("isa"), at, sec, r, h -> {
            for (Mob mob : mobsIn(h.at, h.radius)) {
                mob.addPotionEffect(new PotionEffect(PotionEffectType.LEVITATION, 15, 0, false, false));
                mob.getWorld().spawnParticle(Particle.SNOWFLAKE, mob.getLocation(), 3, 0.3, 0.1, 0.3, 0.01);
            }
            h.at.getWorld().spawnParticle(Particle.REVERSE_PORTAL, h.at, 10, 0.4, 0.4, 0.4, 0.05);
        }, null);
        at.getWorld().playSound(at, Sound.BLOCK_BEACON_DEACTIVATE, 1f, 0.5f);
        m.actionbar(p, "&#5ab0ffІса розчиняє вагу всього в колі.");
    }

    private void ehwaz(Player p) {
        Snowball s = p.launchProjectile(Snowball.class);
        s.setItem(item("ehwaz"));
        s.getPersistentDataContainer().set(lokiKey, PersistentDataType.STRING, p.getUniqueId().toString());
        // слід частинок: Bedrock не малює кинутий предмет печаті, а так політ видно всім
        Particle.DustOptions trail = new Particle.DustOptions(Color.fromRGB(0xE05A6A), 1.3f);
        Bukkit.getScheduler().runTaskTimer(m.plugin, task -> {
            if (!s.isValid()) {
                task.cancel();
                return;
            }
            s.getWorld().spawnParticle(Particle.DUST, s.getLocation(), 4, 0.08, 0.08, 0.08, 0, trail);
            s.getWorld().spawnParticle(Particle.ENCHANT, s.getLocation(), 2, 0.1, 0.1, 0.1, 0.2);
        }, 1L, 1L);
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_EVOKER_CAST_SPELL, 0.8f, 1.6f);
    }

    @EventHandler
    public void onSwapHit(ProjectileHitEvent e) {
        String owner = e.getEntity().getPersistentDataContainer().get(lokiKey, PersistentDataType.STRING);
        if (owner == null) {
            return;
        }
        Player p = Bukkit.getPlayer(UUID.fromString(owner));
        if (p == null) {
            return;
        }
        boolean players = cfg().getBoolean("ehwaz.swap-players", false);
        if (!(e.getHitEntity() instanceof LivingEntity target) || target.equals(p) || (target instanceof Player && !players)
                || !target.getWorld().equals(p.getWorld())) {
            m.actionbar(p, "&7Печать Ехваз не знайшла, з ким помінятися.");
            return;
        }
        Location a = p.getLocation().clone();
        Location b = target.getLocation().clone();
        b.setYaw(a.getYaw());
        b.setPitch(a.getPitch());
        target.teleport(a);
        p.teleport(b);
        p.setFallDistance(0);
        for (Location l : List.of(a, b)) {
            l.getWorld().spawnParticle(Particle.DUST, l.clone().add(0, 1, 0), 25, 0.3, 0.6, 0.3, 0, new Particle.DustOptions(Color.fromRGB(0xE05A6A), 1.1f));
        }
        p.getWorld().playSound(b, Sound.ENTITY_ILLUSIONER_MIRROR_MOVE, 1f, 1f);
    }

    private void jera(Player p) {
        Material[] flowers = {Material.POPPY, Material.DANDELION, Material.CORNFLOWER, Material.ALLIUM, Material.AZURE_BLUET,
                Material.OXEYE_DAISY, Material.PINK_TULIP, Material.LILY_OF_THE_VALLEY};
        int seconds = cfg().getInt("jera.seconds", 120);
        int[] t = {0};
        Bukkit.getScheduler().runTaskTimer(m.plugin, task -> {
            if (!p.isOnline() || p.isDead() || ++t[0] > seconds * 2) {
                task.cancel();
                return;
            }
            Block feet = p.getLocation().getBlock();
            Block below = feet.getRelative(BlockFace.DOWN);
            if (feet.getType().isAir() && below.getType() == Material.GRASS_BLOCK && rnd.nextInt(2) == 0) {
                feet.setType(flowers[rnd.nextInt(flowers.length)]);
                p.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, feet.getLocation().add(0.5, 0.3, 0.5), 3, 0.2, 0.1, 0.2, 0);
            }
            if (t[0] % 4 == 0) {
                for (Entity en : p.getNearbyEntities(10, 5, 10)) {
                    if (en instanceof Animals an && an.getLocation().distanceSquared(p.getLocation()) > 4) {
                        an.getPathfinder().moveTo(p, 1.1);
                    }
                }
            }
        }, 0L, 10L);
        p.getWorld().playSound(p.getLocation(), Sound.BLOCK_FLOWERING_AZALEA_PLACE, 1f, 1.2f);
        m.actionbar(p, "&#ff9ad0Йера йде поруч: земля квітне під твоїми кроками.");
    }

    /** Що Інгваз пришвидшує: посіви, саджанці, очерет, кактуси, бамбук, ягоди, лози, водорості... */
    private static boolean grows(Block b) {
        Material t = b.getType();
        if (t == Material.FIRE || t == Material.FROSTED_ICE) {
            return false;
        }
        return b.getBlockData() instanceof Ageable || Tag.SAPLINGS.isTagged(t) || t == Material.BAMBOO_SAPLING
                || t == Material.MOSS_BLOCK || t == Material.BROWN_MUSHROOM || t == Material.RED_MUSHROOM;
    }

    private void ingwaz(Location at) {
        int sec = cfg().getInt("ingwaz.seconds", 120);
        double r = cfg().getDouble("ingwaz.radius", 8);
        double speed = Math.max(1, cfg().getDouble("ingwaz.speed", 10));
        // ванільний блок отримує ~3 випадкові тіки на 4096 блоків за тік; додаємо (speed-1) разів стільки
        double chance = Math.min(1, (speed - 1) * 3 * 20 / 4096.0);
        hang(def("ingwaz"), at, sec, r, h -> {
            if (h.ticks % 20 != 0) {
                return;
            }
            int ri = (int) Math.ceil(h.radius);
            Block c = h.at.getBlock();
            for (int dx = -ri; dx <= ri; dx++) {
                for (int dz = -ri; dz <= ri; dz++) {
                    if (dx * dx + dz * dz > h.radius * h.radius) {
                        continue;
                    }
                    for (int dy = -5; dy <= 2; dy++) {
                        Block b = c.getRelative(dx, dy, dz);
                        if (rnd.nextDouble() >= chance || !grows(b)) {
                            continue;
                        }
                        b.randomTick();
                        if (rnd.nextInt(3) == 0) {
                            b.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, b.getLocation().add(0.5, 0.6, 0.5), 2, 0.2, 0.2, 0.2, 0);
                        }
                    }
                }
            }
            h.at.getWorld().spawnParticle(Particle.FALLING_SPORE_BLOSSOM, h.at, 4, h.radius / 2, 0.3, h.radius / 2, 0);
        }, null);
        at.getWorld().playSound(at, Sound.BLOCK_GROWING_PLANT_CROP, 1f, 0.8f);
    }

    // ================================================================== сон і тиша: правила

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTarget(EntityTargetEvent e) {
        if (e.getTarget() == null) {
            return;
        }
        if (sleeping(e.getEntity())) {
            e.setCancelled(true);
            return;
        }
        if (e.getTarget() instanceof Player p && isHidden(p) && e.getEntity() instanceof Monster
                && e.getReason() != EntityTargetEvent.TargetReason.TARGET_ATTACKED_ENTITY) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        Entity dmg = e.getDamager();
        if (dmg instanceof Projectile pr && pr.getShooter() instanceof Entity sh) {
            dmg = sh;
        }
        if (sleeping(dmg)) {
            e.setCancelled(true);
            return;
        }
        if (dmg instanceof Player p) {
            Long was = hidden.remove(p.getUniqueId());
            if (was != null && was > System.currentTimeMillis()) {
                m.actionbar(p, "&7Тиша Альгіз розвіялась.");
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHurt(EntityDamageEvent e) {
        if (sleeping(e.getEntity())) {
            wake(e.getEntity());
        }
    }
}
