package ua.questglyphs;

import java.util.List;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.plugin.RegisteredListener;

/**
 * Чи можна зараз шкодити цьому гравцеві: питаємо PvP-плагіни (PvPManager, WorldGuard...) так, ніби б'ємо рукою.
 * Пробна подія йде лише до їхніх обробників (не до наших гліфів і не на MONITOR, щоб нікого не мітило боєм),
 * тому PvP вимкнене в гравця, захист новачка, безпечна зона - і заклинання не зачепить його навіть ефектами.
 */
final class PvpGuard {
    private PvpGuard() {
    }

    static boolean allowed(QuestGlyphs pl, Player attacker, Player victim) {
        if (attacker.equals(victim)) {
            return false;
        }
        List<String> guards = pl.getConfig().getStringList("magic.pvp-guard-plugins");
        if (guards.isEmpty()) {
            guards = List.of("PvPManager", "WorldGuard", "GriefPrevention", "Towny", "Factions");
        }
        EntityDamageByEntityEvent probe;
        try {
            DamageSource src = DamageSource.builder(DamageType.PLAYER_ATTACK).withCausingEntity(attacker).withDirectEntity(attacker).build();
            probe = new EntityDamageByEntityEvent(attacker, victim, EntityDamageEvent.DamageCause.ENTITY_ATTACK, src, 1.0);
        } catch (RuntimeException ex) {
            return true;
        }
        for (RegisteredListener rl : EntityDamageByEntityEvent.getHandlerList().getRegisteredListeners()) {
            if (rl.getPriority() == EventPriority.MONITOR || !guards.contains(rl.getPlugin().getName()) || !rl.getPlugin().isEnabled()) {
                continue;
            }
            if (probe.isCancelled() && rl.isIgnoringCancelled()) {
                continue;
            }
            try {
                rl.callEvent(probe);
            } catch (Throwable ignored) {
                // чужий плагін упав на пробній події - не заважаємо PvP через це
            }
        }
        return !probe.isCancelled();
    }
}
