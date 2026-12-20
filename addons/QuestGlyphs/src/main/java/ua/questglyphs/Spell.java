package ua.questglyphs;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;
import org.bukkit.Color;

/** Іменні заклинання: секретні поєднання сигілів з власною анімацією. Числа ефектів - у {@link Effects}. */
enum Spell {
    SHADOW_STEP("shadow_step", "Крок Тіні", "#b07aff", null, 0, 5, Sigil.PERTHRO, Sigil.EHWAZ),
    LIGHT("light", "Світоч", "#fff4a0", null, 0, 0, Sigil.SOWILO, Sigil.MANNAZ),
    MEND("mend", "Відновлення", "#7cf08a", null, 0, 10, Sigil.LAGUZ, Sigil.MANNAZ),
    WEB("web", "Павутина", "#e8e8e8", null, 0, 8, Sigil.PERTHRO, Sigil.JERA),
    ECHO("echo", "Відлуння", "#3aa0ff", null, 0, 30, Sigil.SOWILO, Sigil.EIHWAZ),
    FROST_GRIP("frost_grip", "Крижана хватка", "#8fe0ff", Comp.BLUE_ICE, 1, 20, Sigil.ISA, Sigil.EIHWAZ),
    BARRIER("barrier", "Барʼєр", "#d0a8ff", Comp.AMETHYST, 1, 20, Sigil.ALGIZ, Sigil.MANNAZ),
    FIRE_WALL("fire_wall", "Стіна полумʼя", "#ff6a2a", Comp.BLAZE, 2, 30, Sigil.KENAZ, Sigil.INGWAZ),
    STONE_SKIN("stone_skin", "Камʼяна шкіра", "#a8a090", Comp.RAVAGER_HORN, 1, 60, Sigil.ALGIZ, Sigil.MANNAZ, Sigil.URUZ),
    CHAIN_LIGHTNING("chain_lightning", "Ланцюгова блискавка", "#fff06a", Comp.VINDICATOR_BLOOD, 1, 20, Sigil.THURISAZ, Sigil.TIWAZ, Sigil.WUNJO),
    FIREBALL("fireball", "Вогняна куля", "#ff4a1a", Comp.VINDICATOR_BLOOD, 1, 120, Sigil.KENAZ, Sigil.ANSUZ, Sigil.URUZ),
    STORM_CALL("storm_call", "Поклик бурі", "#fff8b0", Comp.VINDICATOR_BLOOD, 1, 180, Sigil.THURISAZ, Sigil.EIHWAZ, Sigil.WUNJO),
    STARFALL("starfall", "Зорепад", "#fffbe0", Comp.WITCH_BREW, 1, 180, Sigil.SOWILO, Sigil.EIHWAZ, Sigil.WUNJO),
    SPEAR_RAIN("spear_rain", "Град списів", "#bfefff", Comp.BANNER_SHRED, 1, 120, Sigil.ISA, Sigil.JERA, Sigil.WUNJO),
    SLAM("slam", "Кидок Тверді", "#d8ccb0", Comp.RAVAGER_HORN, 1, 45, Sigil.ALGIZ, Sigil.TIWAZ, Sigil.HAGALAZ),
    REPULSE("repulse", "Вихор відкидання", "#d8f4ff", Comp.BANNER_SHRED, 1, 30, Sigil.RAIDHO, Sigil.EIHWAZ, Sigil.HAGALAZ),
    TIME_RIFT("time_rift", "Розлом часу", "#ff9a50", Comp.EVOKER_FANG, 1, 300, Sigil.PERTHRO, Sigil.EIHWAZ, Sigil.BERKANO),
    GUARDIAN("guardian", "Залізний Вартовий", "#c8d0d8", Comp.RAVAGER_HORN, 1, 300, Sigil.ALGIZ, Sigil.OTHALA, Sigil.URUZ),
    STEP_GATE("step_gate", "Ворота Кроку", "#6a8cff", Comp.EVOKER_FANG, 1, 600, Sigil.RAIDHO, Sigil.EHWAZ, Sigil.URUZ);

    final String id;
    final String title;
    final int level;
    final String hex;
    final Comp comp;
    final int compAmount;
    final int cooldown;
    final Set<Sigil> recipe;

    Spell(String id, String title, String hex, Comp comp, int compAmount, int cooldown, Sigil... recipe) {
        this.id = id;
        this.title = title;
        this.level = recipe.length;
        this.hex = hex;
        this.comp = comp;
        this.compAmount = compAmount;
        this.cooldown = cooldown;
        this.recipe = EnumSet.copyOf(java.util.Arrays.asList(recipe));
    }

    /** Іменне заклинання, якщо набір сигілів точно збігається з рецептом. */
    static Spell match(java.util.Collection<Sigil> sigils) {
        if (sigils.isEmpty()) {
            return null;
        }
        Set<Sigil> set = EnumSet.copyOf(sigils);
        for (Spell s : values()) {
            if (s.recipe.equals(set) && s.recipe.size() == sigils.size()) {
                return s;
            }
        }
        return null;
    }

    Color color() {
        int rgb = Integer.parseInt(hex.substring(1), 16);
        return Color.fromRGB(rgb);
    }

    String tag() {
        return "&" + hex;
    }

    static Spell of(String id) {
        if (id == null) {
            return null;
        }
        String k = id.trim().toLowerCase(Locale.ROOT);
        for (Spell s : values()) {
            if (s.id.equals(k)) {
                return s;
            }
        }
        return null;
    }

    String describe() {
        return switch (this) {
            case SHADOW_STEP -> "Миттєвий стрибок на 8 блоків туди, куди дивишся.";
            case LIGHT -> "Куля світла над тобою на 5 хв, нежить поруч горить.";
            case MEND -> "Лікує тебе або гравця в погляді на 6 сердечок.";
            case WEB -> "Обплутує ціль павутиною на 3 с.";
            case ECHO -> "Підсвічує всіх істот у радіусі 20 блоків на 10 с.";
            case FROST_GRIP -> "Сковує ворогів у радіусі 4 блоків на 3 с.";
            case BARRIER -> "Щит, що поглинає 10 шкоди за 10 с.";
            case FIRE_WALL -> "Стіна вогню на 9 блоків, горить 10 с.";
            case STONE_SKIN -> "Опір II на 20 с.";
            case CHAIN_LIGHTNING -> "Блискавка в ціль і ще в 3 ворогів, по 6 шкоди.";
            case FIREBALL -> "Вибух радіусом 5 блоків, 14 шкоди, блоки не ламає.";
            case STORM_CALL -> "5 блискавок у ворогів навколо за 4 с.";
            case STARFALL -> "З неба 3 с падають зорі, кожна вибухає світлом.";
            case SPEAR_RAIN -> "Град крижаних списів на точку, куди дивишся.";
            case SLAM -> "Ціль злітає вгору й гепається об землю, ударна хвиля.";
            case REPULSE -> "Вибух вітру розкидає всіх навколо на 8 блоків.";
            case TIME_RIFT -> "Вороги в радіусі 8 блоків сповільнені на 6 с.";
            case GUARDIAN -> "Залізний Вартовий бʼється за тебе 30 с.";
            case STEP_GATE -> "Портал на 30 блоків, 10 с ним може пройти вся партія.";
        };
    }

    String recipeText() {
        StringBuilder sb = new StringBuilder();
        for (Sigil g : recipe) {
            sb.append(sb.isEmpty() ? "" : " + ").append(g.title);
        }
        return sb.toString();
    }
}
