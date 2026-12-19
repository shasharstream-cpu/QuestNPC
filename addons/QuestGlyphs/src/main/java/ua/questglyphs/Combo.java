package ua.questglyphs;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** Комбінації двох Гліфів Сили на одному пергаменті. Порядок гліфів не важливий. */
enum Combo {
    SPARK_STEP(Spell.SHADOW_STEP, Spell.SPARK, "Крок Тіні лишає вибухову пастку на місці старту."),
    BARRIER_FROST(Spell.BARRIER, Spell.FROST_GRIP, "Хто вдарить Барʼєр, замерзає."),
    MEND_LIGHT(Spell.MEND, Spell.LIGHT, "Відновлення лікує всіх гравців поруч."),
    FIRE_STORM(Spell.FIREBALL, Spell.STORM_CALL, "Після вибуху в епіцентр бʼє блискавка.");

    final Spell main;
    final Spell mod;
    final String describe;

    Combo(Spell main, Spell mod, String describe) {
        this.main = main;
        this.mod = mod;
        this.describe = describe;
    }

    static Combo of(List<Spell> list) {
        Set<Spell> set = list.isEmpty() ? EnumSet.noneOf(Spell.class) : EnumSet.copyOf(list);
        for (Combo c : values()) {
            if (set.contains(c.main) && set.contains(c.mod)) {
                return c;
            }
        }
        return null;
    }
}
