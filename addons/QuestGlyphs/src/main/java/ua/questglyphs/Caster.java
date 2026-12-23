package ua.questglyphs;

import io.papermc.paper.event.player.PlayerDeepSleepEvent;
import io.papermc.paper.event.player.PlayerStopUsingItemEvent;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerBedLeaveEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.BundleMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

/** Каст: пергамент + фокус, утримання ПКМ, комірки заклинань, компоненти з сумочки, кулдауни, відпочинок. */
final class Caster implements Listener {

    /** Що саме кастуємо з пергаменту. */
    private static final class Cast {
        final Incant plan;
        final Focus focus;
        final int need;
        final long start;
        boolean readyRang;
        /** Bedrock: каст пергаментом в основній руці (фокус у лівій), без утримання - триває, поки пергамент у руці. */
        boolean auto;
        ItemStack focusItem;
        /** Сувій, з якого кастуємо (для освячень). */
        ItemStack parch;

        Cast(Incant plan, Focus focus, int need, long start) {
            this.plan = plan;
            this.focus = focus;
            this.need = need;
            this.start = start;
        }
    }

    private final Magic pl;
    private final Map<UUID, Cast> casting = new HashMap<>();
    private final Map<UUID, Map<String, Long>> cooldowns = new HashMap<>();
    private final Map<UUID, Long> masterFree = new HashMap<>();
    private final org.bukkit.NamespacedKey usedKey;
    private BukkitTask task;
    private long tick;

    Caster(Magic pl) {
        this.pl = pl;
        this.usedKey = new org.bukkit.NamespacedKey(pl.plugin, "magic_slots_used");
    }

    void start() {
        task = Bukkit.getScheduler().runTaskTimer(pl.plugin, this::tickAll, 1L, 1L);
    }

    void stop() {
        if (task != null) {
            task.cancel();
        }
        casting.clear();
    }

    // ================================================================== початок касту

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        ItemStack item = e.getItem();
        Focus focus = pl.items.focusOf(item);
        if (focus == null && e.getHand() == EquipmentSlot.HAND && pl.items.is(item, "parchment")
                && pl.plugin.bedrock.isBedrock(e.getPlayer())
                && (e.getClickedBlock() == null || pl.plugin.furniture.displayAt(e.getClickedBlock()) == null)) {
            // клік пергаментом по столу чи вівтарю - це покласти його туди, а не каст
            bedrockCast(e, item);
            return;
        }
        if (focus == null) {
            return;
        }
        Player p = e.getPlayer();
        PlayerInventory inv = p.getInventory();
        ItemStack other = e.getHand() == EquipmentSlot.OFF_HAND ? inv.getItemInMainHand() : inv.getItemInOffHand();
        if (!pl.items.is(other, "parchment") && pl.plugin.bedrock.isBedrock(p)) {
            // Bedrock: друга рука незручна, тож пергамент береться з хотбару (перший із сигілами)
            for (int i = 0; i < 9; i++) {
                ItemStack h = inv.getItem(i);
                if (pl.items.is(h, "parchment") && !pl.items.parchmentSigils(h).isEmpty()) {
                    other = h;
                    break;
                }
            }
        }
        String fail = null;
        Incant plan = null;
        if (!pl.items.is(other, "parchment")) {
            fail = pl.plugin.bedrock.isBedrock(p) ? "&cПотрібен пергамент із сигілами в хотбарі."
                    : "&cПотрібен пергамент із сигілами в іншій руці.";
        } else {
            List<Sigil> list = pl.items.parchmentSigils(other);
            if (list.isEmpty()) {
                fail = "&cНа пергаменті немає жодного сигіла.";
            } else {
                plan = Incant.of(list, focus);
                fail = check(p, plan, focus);
            }
        }
        if (fail != null) {
            e.setUseItemInHand(Event.Result.DENY);
            pl.actionbar(p, fail);
            p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_HIT, 0.6f, 0.6f);
            return;
        }
        if (!casting.containsKey(p.getUniqueId())) {
            Cast nc = new Cast(plan, focus, Math.max(6, (int) Math.round(focus.castTicks * plan.castMul() * pl.hallow.castMul(p))), tick);
            nc.parch = other;
            casting.put(p.getUniqueId(), nc);
            if (focus != Focus.SILENCE) {
                p.getWorld().playSound(p.getLocation(), Sound.ENTITY_EVOKER_PREPARE_ATTACK, 0.5f, 1.4f);
            }
        }
    }

    /**
     * Bedrock не вміє «використовувати» предмет у лівій руці, тож там каст як на Java навпаки не працює:
     * пергамент в основній руці, фокус у лівій (або в хотбарі). Клік запускає каст, він набирається сам,
     * поки пергамент у руці, і злітає, щойно набрався. Прибрав пергамент з руки - зрив.
     */
    private void bedrockCast(PlayerInteractEvent e, ItemStack parch) {
        Player p = e.getPlayer();
        e.setCancelled(true);
        if (casting.containsKey(p.getUniqueId())) {
            return;
        }
        PlayerInventory inv = p.getInventory();
        ItemStack focusItem = inv.getItemInOffHand();
        Focus focus = pl.items.focusOf(focusItem);
        for (int i = 0; focus == null && i < 9; i++) {
            if (pl.items.focusOf(inv.getItem(i)) != null) {
                focusItem = inv.getItem(i);
                focus = pl.items.focusOf(focusItem);
            }
        }
        String fail;
        Incant plan = null;
        List<Sigil> list = pl.items.parchmentSigils(parch);
        if (focus == null) {
            fail = "&cПотрібен фокус у лівій руці (або в хотбарі).";
        } else if (list.isEmpty()) {
            fail = "&cНа пергаменті немає жодного сигіла.";
        } else {
            plan = Incant.of(list, focus);
            fail = check(p, plan, focus);
        }
        if (fail != null) {
            pl.actionbar(p, fail);
            p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_HIT, 0.6f, 0.6f);
            return;
        }
        Cast c = new Cast(plan, focus, Math.max(6, (int) Math.round(focus.castTicks * plan.castMul() * pl.hallow.castMul(p))), tick);
        c.parch = p.getInventory().getItemInMainHand();
        c.auto = true;
        c.focusItem = focusItem;
        casting.put(p.getUniqueId(), c);
        if (focus != Focus.SILENCE) {
            p.getWorld().playSound(p.getLocation(), Sound.ENTITY_EVOKER_PREPARE_ATTACK, 0.5f, 1.4f);
        }
    }

    /** null - можна кастувати; інакше текст причини для actionbar. */
    private String check(Player p, Incant plan, Focus focus) {
        if (plan.problem() != null) {
            return plan.problem();
        }
        String mind = pl.concentration == null ? null : pl.concentration.broken(p);
        if (mind != null) {
            return mind;
        }
        if (focus.slots(plan.level()) <= 0) {
            return "&c" + focus.title + " не тягне заклинання " + plan.level() + " рівня.";
        }
        long left = cooldownLeft(p, plan.title());
        if (left > 0) {
            return "&c" + plan.title() + ": ще " + MagicItems.fmt((int) Math.ceil(left / 1000.0));
        }
        if (plan.bloodCost()) {
            if (p.getHealth() <= pl.perks.bloodCost(p) + 0.5) {
                return "&cНаутіз вимагає крові, а в тебе замало здоровʼя.";
            }
        } else if (slotsGone(p, plan, focus)) {
            double cost = amethystCost(plan.level());
            if (cost <= 0 || pl.plugin.energy.available(p) < cost) {
                return "&cКомірки " + plan.level() + " рівня вичерпано, а енергії аметистів замало (треба "
                        + Flow.f(cost) + "). Відпочинь у ліжку.";
            }
        }
        for (Map.Entry<Comp, Integer> c : plan.comps().entrySet()) {
            int have = countComp(p, c.getKey());
            if (have < c.getValue()) {
                return "&cБракує: " + c.getKey().color + c.getKey().title + " ×" + (c.getValue() - have) + " &7(у Сумочці компонентів)";
            }
        }
        return null;
    }

    // ================================================================== утримання й відпускання

    private void tickAll() {
        tick++;
        if (casting.isEmpty()) {
            return;
        }
        List<UUID> gone = new ArrayList<>();
        List<Player> auto = new ArrayList<>();
        for (Map.Entry<UUID, Cast> en : casting.entrySet()) {
            Player p = Bukkit.getPlayer(en.getKey());
            Cast c = en.getValue();
            if (p == null || !p.isOnline()) {
                gone.add(en.getKey());
                continue;
            }
            if (c.auto ? !pl.items.is(p.getInventory().getItemInMainHand(), "parchment")
                    : tick - c.start > 2 && (p.getActiveItem() == null || p.getActiveItem().isEmpty())) {
                gone.add(en.getKey());
                if (c.auto) {
                    fizzle(p);
                }
                continue;
            }
            long held = tick - c.start;
            double prog = Math.min(1.0, held / (double) c.need);
            if (c.focus != Focus.SILENCE) {
                ring(p, !c.plan.bloodCost() && slotsGone(p, c.plan, c.focus) ? org.bukkit.Color.fromRGB(0x40e0d0) : c.plan.color(), held, prog);
                if (held % 8 == 0 && prog < 1.0) {
                    p.getWorld().playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.4f, (float) (0.6 + prog));
                }
            }
            if (prog >= 1.0 && !c.readyRang) {
                c.readyRang = true;
                p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 0.8f, 1.6f);
            }
            if (prog >= 1.0 && pl.plugin.bedrock.isBedrock(p)) {
                // Bedrock не завжди повідомляє, що кнопку відпущено: закляття злітає саме, щойно набралося
                auto.add(p);
                continue;
            }
            int bars = (int) Math.round(prog * 12);
            pl.actionbar(p, (prog >= 1.0 ? "&a" : "&d") + "▮".repeat(bars) + "&8" + "▮".repeat(12 - bars) + "  &f" + c.plan.title()
                    + (prog >= 1.0 ? " &a- відпускай!" : ""));
        }
        for (UUID u : gone) {
            casting.remove(u);
        }
        for (Player p : auto) {
            Cast c = casting.remove(p.getUniqueId());
            ItemStack focus = c != null && c.focusItem != null ? c.focusItem : p.getActiveItem();
            if (focus == null || pl.items.focusOf(focus) == null) {
                focus = p.getInventory().getItemInMainHand();
            }
            if (c != null && !c.auto) {
                p.clearActiveItem();
            }
            if (c != null) {
                finish(p, c, focus);
            }
        }
    }

    private void ring(Player p, org.bukkit.Color col, long held, double prog) {
        Location c = p.getLocation().add(0, 0.1 + prog * 1.0, 0);
        double r = 1.1;
        org.bukkit.Particle.DustOptions dust = new org.bukkit.Particle.DustOptions(col, 0.9f);
        for (int i = 0; i < 6; i++) {
            double a = held * 0.25 + i * Math.PI / 3;
            p.getWorld().spawnParticle(Particle.DUST, c.clone().add(Math.cos(a) * r, 0, Math.sin(a) * r), 1, 0, 0, 0, 0, dust);
        }
        if (prog >= 1.0 && held % 4 == 0) {
            p.getWorld().spawnParticle(Particle.ENCHANT, p.getLocation().add(0, 1.2, 0), 6, 0.4, 0.4, 0.4, 0.6);
        }
    }

    @EventHandler
    public void onRelease(PlayerStopUsingItemEvent e) {
        Player p = e.getPlayer();
        Cast c = casting.remove(p.getUniqueId());
        if (c == null || pl.items.focusOf(e.getItem()) == null) {
            return;
        }
        if (e.getTicksHeldFor() < c.need) {
            fizzle(p);
            return;
        }
        finish(p, c, e.getItem());
    }

    /** Закляття набралося: перевірити ще раз, заплатити й випустити. */
    private void finish(Player p, Cast c, ItemStack focusItem) {
        // перевіряємо ще раз: за час касту могли зникнути компоненти чи комірки
        String fail = check(p, c.plan, c.focus);
        if (fail != null) {
            pl.actionbar(p, fail);
            fizzle(p);
            return;
        }
        boolean fromAmethyst = !c.plan.bloodCost() && slotsGone(p, c.plan, c.focus);
        boolean free = !c.plan.bloodCost() && !fromAmethyst && freeByMaster(p, c.plan, c.focus, true);
        double cost = amethystCost(c.plan.level());
        if (c.plan.bloodCost()) {
            p.damage(pl.perks.bloodCost(p));
            p.getWorld().spawnParticle(Particle.DAMAGE_INDICATOR, p.getLocation().add(0, 1.2, 0), 6, 0.3, 0.3, 0.3, 0.1);
        } else if (fromAmethyst) {
            if (!pl.plugin.energy.consume(p, cost)) {
                pl.actionbar(p, "&cЕнергії аметистів замало.");
                fizzle(p);
                return;
            }
            p.getWorld().spawnParticle(Particle.DUST, p.getLocation().add(0, 1.2, 0), 25, 0.4, 0.6, 0.4, 0,
                    new Particle.DustOptions(org.bukkit.Color.fromRGB(0x40e0d0), 1.2f));
            p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_CLUSTER_BREAK, 0.8f, 1.4f);
        } else if (!free) {
            int[] u = used(p);
            u[c.plan.level() - 1]++;
            setUsed(p, u);
        }
        for (Map.Entry<Comp, Integer> en : c.plan.comps().entrySet()) {
            takeComp(p, en.getKey(), en.getValue());
        }
        if (c.plan.cooldown() > 0) {
            cooldowns.computeIfAbsent(p.getUniqueId(), k -> new HashMap<>())
                    .put(c.plan.title(), System.currentTimeMillis() + c.plan.cooldown() * 1000L);
        }
        pl.hallow.begin(p, focusItem, c.parch);
        pl.effects.cast(p, c.plan, c.focus);
        pl.perks.afterCast(p, focusItem, c.focus);
        int[] u = used(p);
        int lvl = c.plan.level();
        pl.actionbar(p, "&d" + c.plan.title() + (free ? " &e(безкоштовно)" : "")
                + (fromAmethyst ? " &#40e0d0(з аметистів, -" + Flow.f(cost) + " енергії)" : "")
                + " &8| &7комірки " + lvl + " рів.: &f" + Math.max(0, c.focus.slots(lvl) - u[lvl - 1]) + "/" + c.focus.slots(lvl));
    }

    private void fizzle(Player p) {
        Location l = p.getEyeLocation().add(p.getLocation().getDirection().multiply(0.6));
        p.getWorld().spawnParticle(Particle.SMOKE, l, 12, 0.15, 0.15, 0.15, 0.02);
        p.getWorld().playSound(l, Sound.BLOCK_FIRE_EXTINGUISH, 0.5f, 1.6f);
        pl.actionbar(p, "&7Заклинання зірвалось.");
    }

    // ================================================================== комірки

    int[] used(Player p) {
        String raw = p.getPersistentDataContainer().get(usedKey, PersistentDataType.STRING);
        int[] out = new int[3];
        if (raw != null) {
            String[] parts = raw.split(",");
            for (int i = 0; i < Math.min(3, parts.length); i++) {
                try {
                    out[i] = Integer.parseInt(parts[i].trim());
                } catch (NumberFormatException ignored) {
                    // пошкоджене значення - вважаємо 0
                }
            }
        }
        return out;
    }

    void setUsed(Player p, int[] u) {
        p.getPersistentDataContainer().set(usedKey, PersistentDataType.STRING, u[0] + "," + u[1] + "," + u[2]);
    }

    void rest(Player p, boolean announce) {
        setUsed(p, new int[3]);
        if (announce) {
            pl.msg(p, "&dТи відпочив. Комірки заклинань відновлено.");
            p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 0.8f, 1.2f);
        }
    }

    @EventHandler
    public void onBedLeave(PlayerBedLeaveEvent e) {
        if (!pl.getConfig().getBoolean("rest-requires-morning", true)) {
            return;
        }
        long t = e.getPlayer().getWorld().getTime();
        if (t < 1000) {
            rest(e.getPlayer(), true);
        }
    }

    @EventHandler
    public void onDeepSleep(PlayerDeepSleepEvent e) {
        if (!pl.getConfig().getBoolean("rest-requires-morning", true)) {
            rest(e.getPlayer(), true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        casting.remove(e.getPlayer().getUniqueId());
    }

    // ================================================================== кулдауни й перк Майстра

    long cooldownLeft(Player p, String s) {
        Map<String, Long> m = cooldowns.get(p.getUniqueId());
        if (m == null) {
            return 0;
        }
        Long until = m.get(s);
        return until == null ? 0 : Math.max(0, until - System.currentTimeMillis());
    }

    Map<String, Long> cooldowns(Player p) {
        return cooldowns.getOrDefault(p.getUniqueId(), Map.of());
    }

    /** Комірки потрібного рівня вичерпано (і Майстер не дає безкоштовного касту). */
    private boolean slotsGone(Player p, Incant plan, Focus focus) {
        return !freeByMaster(p, plan, focus, false) && used(p)[plan.level() - 1] >= focus.slots(plan.level());
    }

    /** Скільки енергії заряджених аметистів замінює комірку цього рівня (0 - не можна). */
    double amethystCost(int level) {
        List<Double> costs = pl.getConfig().getDoubleList("amethyst-slot-cost");
        if (costs.isEmpty()) {
            costs = List.of(35.0, 70.0, 120.0);
        }
        return level - 1 < costs.size() ? costs.get(level - 1) : 0;
    }

    private boolean freeByMaster(Player p, Incant plan, Focus focus, boolean consume) {
        if (focus != Focus.MASTER || plan.level() != 1) {
            return false;
        }
        long now = System.currentTimeMillis();
        Long last = masterFree.get(p.getUniqueId());
        if (last != null && now - last < 60_000L) {
            return false;
        }
        if (consume) {
            masterFree.put(p.getUniqueId(), now);
        }
        return true;
    }

    // ================================================================== компоненти в сумочці

    int countComp(Player p, Comp c) {
        int n = pl.pouch.count(p.getInventory(), c);
        for (ItemStack it : p.getInventory().getContents()) {
            if (pl.items.compOf(it) == c) {
                n += it.getAmount();
            }
        }
        return n;
    }

    /** Спершу з Сумочок, потім з інвентаря. */
    private void takeComp(Player p, Comp c, int amount) {
        PlayerInventory inv = p.getInventory();
        amount = pl.pouch.take(inv, c, amount);
        for (int slot = 0; slot < inv.getSize() && amount > 0; slot++) {
            ItemStack it = inv.getItem(slot);
            if (pl.items.compOf(it) != c) {
                continue;
            }
            int take = Math.min(amount, it.getAmount());
            amount -= take;
            it.setAmount(it.getAmount() - take);
            inv.setItem(slot, it.getAmount() > 0 ? it : null);
        }
    }

    static Vector flat(Vector v) {
        return v.clone().setY(0).normalize();
    }
}
