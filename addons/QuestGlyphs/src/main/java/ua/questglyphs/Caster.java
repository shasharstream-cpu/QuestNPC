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
    record Plan(Spell main, Combo combo, int level, Map<Comp, Integer> comps, int cooldown) {
        String title() {
            return combo != null ? main.title + " + " + combo.mod.title : main.title;
        }
    }

    private static final class Cast {
        final Plan plan;
        final Focus focus;
        final int need;
        final long start;
        boolean readyRang;

        Cast(Plan plan, Focus focus, int need, long start) {
            this.plan = plan;
            this.focus = focus;
            this.need = need;
            this.start = start;
        }
    }

    private final Magic pl;
    private final Map<UUID, Cast> casting = new HashMap<>();
    private final Map<UUID, Map<Spell, Long>> cooldowns = new HashMap<>();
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
        if (focus == null) {
            return;
        }
        Player p = e.getPlayer();
        PlayerInventory inv = p.getInventory();
        ItemStack other = e.getHand() == EquipmentSlot.OFF_HAND ? inv.getItemInMainHand() : inv.getItemInOffHand();
        String fail = null;
        Plan plan = null;
        if (!pl.items.is(other, "parchment")) {
            fail = "&cПотрібен Пергамент з гліфами в іншій руці.";
        } else {
            List<Spell> list = pl.items.parchmentGlyphs(other);
            if (list.isEmpty()) {
                fail = "&cНа пергаменті немає жодного Гліфа Сили.";
            } else {
                plan = plan(list, focus);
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
            casting.put(p.getUniqueId(), new Cast(plan, focus, focus.castTicks, tick));
            if (focus != Focus.SILENCE) {
                p.getWorld().playSound(p.getLocation(), Sound.ENTITY_EVOKER_PREPARE_ATTACK, 0.5f, 1.4f);
            }
        }
    }

    Plan plan(List<Spell> list, Focus focus) {
        Combo combo = Combo.of(list);
        Spell main = combo != null ? combo.main : list.get(0);
        int level = combo != null ? Math.max(combo.main.level, combo.mod.level) : main.level;
        Map<Comp, Integer> comps = new EnumMap<>(Comp.class);
        for (Spell s : combo != null ? List.of(combo.main, combo.mod) : List.of(main)) {
            if (s.comp != null) {
                comps.merge(s.comp, s.compAmount, Integer::sum);
            }
        }
        int cd = combo != null ? Math.max(combo.main.cooldown, combo.mod.cooldown) : main.cooldown;
        if (main == Spell.SHADOW_STEP && focus == Focus.SILENCE) {
            cd = 0;
        }
        if (main == Spell.STEP_GATE && focus == Focus.WANDERER) {
            cd /= 2;
        }
        return new Plan(main, combo, level, comps, cd);
    }

    /** null - можна кастувати; інакше текст причини для actionbar. */
    private String check(Player p, Plan plan, Focus focus) {
        if (focus.slots(plan.level()) <= 0) {
            return "&c" + focus.title + " не тягне заклинання " + plan.level() + " рівня.";
        }
        long left = cooldownLeft(p, plan.main());
        if (left > 0) {
            return "&c" + plan.main().title + ": ще " + MagicItems.fmt((int) Math.ceil(left / 1000.0));
        }
        if (!freeByMaster(p, plan, focus, false) && used(p)[plan.level() - 1] >= focus.slots(plan.level())) {
            return "&cКомірки " + plan.level() + " рівня вичерпано. Відпочинь у ліжку.";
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
        for (Map.Entry<UUID, Cast> en : casting.entrySet()) {
            Player p = Bukkit.getPlayer(en.getKey());
            Cast c = en.getValue();
            if (p == null || !p.isOnline() || (tick - c.start > 2 && (p.getActiveItem() == null || p.getActiveItem().isEmpty()))) {
                gone.add(en.getKey());
                continue;
            }
            long held = tick - c.start;
            double prog = Math.min(1.0, held / (double) c.need);
            if (c.focus != Focus.SILENCE) {
                ring(p, c.plan.main(), held, prog);
                if (held % 8 == 0 && prog < 1.0) {
                    p.getWorld().playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.4f, (float) (0.6 + prog));
                }
            }
            if (prog >= 1.0 && !c.readyRang) {
                c.readyRang = true;
                p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 0.8f, 1.6f);
            }
            int bars = (int) Math.round(prog * 12);
            pl.actionbar(p, (prog >= 1.0 ? "&a" : "&d") + "▮".repeat(bars) + "&8" + "▮".repeat(12 - bars) + "  &f" + c.plan.title()
                    + (prog >= 1.0 ? " &a- відпускай!" : ""));
        }
        for (UUID u : gone) {
            casting.remove(u);
        }
    }

    private void ring(Player p, Spell s, long held, double prog) {
        Location c = p.getLocation().add(0, 0.1 + prog * 1.0, 0);
        double r = 1.1;
        org.bukkit.Particle.DustOptions dust = new org.bukkit.Particle.DustOptions(s.color(), 0.9f);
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
        // перевіряємо ще раз: за час касту могли зникнути компоненти чи комірки
        String fail = check(p, c.plan, c.focus);
        if (fail != null) {
            pl.actionbar(p, fail);
            fizzle(p);
            return;
        }
        boolean free = freeByMaster(p, c.plan, c.focus, true);
        if (!free) {
            int[] u = used(p);
            u[c.plan.level() - 1]++;
            setUsed(p, u);
        }
        for (Map.Entry<Comp, Integer> en : c.plan.comps().entrySet()) {
            takeComp(p, en.getKey(), en.getValue());
        }
        if (c.plan.cooldown() > 0) {
            cooldowns.computeIfAbsent(p.getUniqueId(), k -> new EnumMap<>(Spell.class))
                    .put(c.plan.main(), System.currentTimeMillis() + c.plan.cooldown() * 1000L);
        }
        pl.effects.cast(p, c.plan, c.focus);
        int[] u = used(p);
        int lvl = c.plan.level();
        pl.actionbar(p, "&d" + c.plan.title() + (free ? " &e(безкоштовно)" : "")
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

    long cooldownLeft(Player p, Spell s) {
        Map<Spell, Long> m = cooldowns.get(p.getUniqueId());
        if (m == null) {
            return 0;
        }
        Long until = m.get(s);
        return until == null ? 0 : Math.max(0, until - System.currentTimeMillis());
    }

    Map<Spell, Long> cooldowns(Player p) {
        return cooldowns.getOrDefault(p.getUniqueId(), Map.of());
    }

    private boolean freeByMaster(Player p, Plan plan, Focus focus, boolean consume) {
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
        int n = 0;
        for (ItemStack it : p.getInventory().getContents()) {
            if (pl.items.is(it, "pouch") && it.getItemMeta() instanceof BundleMeta bm) {
                for (ItemStack in : bm.getItems()) {
                    if (pl.items.compOf(in) == c) {
                        n += in.getAmount();
                    }
                }
            }
        }
        return n;
    }

    private void takeComp(Player p, Comp c, int amount) {
        PlayerInventory inv = p.getInventory();
        for (int slot = 0; slot < inv.getSize() && amount > 0; slot++) {
            ItemStack it = inv.getItem(slot);
            if (!pl.items.is(it, "pouch") || !(it.getItemMeta() instanceof BundleMeta bm)) {
                continue;
            }
            List<ItemStack> items = new ArrayList<>(bm.getItems());
            boolean changed = false;
            for (int i = 0; i < items.size() && amount > 0; i++) {
                ItemStack in = items.get(i);
                if (pl.items.compOf(in) != c) {
                    continue;
                }
                int take = Math.min(amount, in.getAmount());
                amount -= take;
                changed = true;
                if (take >= in.getAmount()) {
                    items.remove(i--);
                } else {
                    ItemStack cp = in.clone();
                    cp.setAmount(in.getAmount() - take);
                    items.set(i, cp);
                }
            }
            if (changed) {
                bm.setItems(items);
                it.setItemMeta(bm);
                inv.setItem(slot, it);
            }
        }
    }

    static Vector flat(Vector v) {
        return v.clone().setY(0).normalize();
    }
}
