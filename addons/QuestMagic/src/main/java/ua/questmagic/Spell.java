package ua.questmagic;

import java.util.Locale;
import org.bukkit.Color;

/** Гліфи Сили: рівень, колір, цінний компонент і кулдаун. Числа ефектів - у {@link Effects}. */
enum Spell {
    SPARK("spark", "Іскра", 1, "#ff7a2a", null, 0, 0),
    SHADOW_STEP("shadow_step", "Крок Тіні", 1, "#b07aff", null, 0, 5),
    LIGHT("light", "Світоч", 1, "#fff4a0", null, 0, 0),
    MEND("mend", "Відновлення", 1, "#7cf08a", null, 0, 10),
    WIND("wind", "Вітряний поштовх", 1, "#d8f4ff", null, 0, 5),
    WEB("web", "Павутина", 1, "#e8e8e8", null, 0, 8),
    ECHO("echo", "Відлуння", 1, "#3aa0ff", null, 0, 30),
    FROST_GRIP("frost_grip", "Крижана хватка", 2, "#8fe0ff", Comp.FROST_HEART, 1, 20),
    BARRIER("barrier", "Барʼєр", 2, "#d0a8ff", Comp.AMETHYST_DUST, 1, 20),
    STONE_SKIN("stone_skin", "Камʼяна шкіра", 2, "#a8a090", Comp.STONE_CORE, 1, 60),
    CHAIN_LIGHTNING("chain_lightning", "Ланцюгова блискавка", 2, "#fff06a", Comp.RIFT_DUST, 1, 20),
    FIREBALL("fireball", "Вогняна куля", 3, "#ff4a1a", Comp.PHOENIX_ASH, 1, 300),
    STORM_CALL("storm_call", "Поклик бурі", 3, "#fff8b0", Comp.RIFT_DUST, 2, 300),
    TIME_RIFT("time_rift", "Розлом часу", 3, "#ff9a50", Comp.TIME_SAND, 1, 300),
    GUARDIAN("guardian", "Заклик Стража", 3, "#c8d0d8", Comp.GUARDIAN_HEART, 1, 600),
    STEP_GATE("step_gate", "Ворота Кроку", 3, "#6a8cff", Comp.VOID_FEATHER, 1, 600);

    final String id;
    final String title;
    final int level;
    final String hex;
    final Comp comp;
    final int compAmount;
    final int cooldown;

    Spell(String id, String title, int level, String hex, Comp comp, int compAmount, int cooldown) {
        this.id = id;
        this.title = title;
        this.level = level;
        this.hex = hex;
        this.comp = comp;
        this.compAmount = compAmount;
        this.cooldown = cooldown;
    }

    Color color() {
        int rgb = Integer.parseInt(hex.substring(1), 16);
        return Color.fromRGB(rgb);
    }

    String tag() {
        return "<" + hex + ">";
    }

    String rim() {
        return switch (level) {
            case 1 -> "&6";
            case 2 -> "&7";
            default -> "&e";
        };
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
            case SPARK -> "Вогняний снаряд на 20 блоків, 4 шкоди, підпалює ціль.";
            case SHADOW_STEP -> "Миттєвий стрибок на 8 блоків туди, куди дивишся.";
            case LIGHT -> "Куля світла над тобою на 5 хв, нежить поруч горить.";
            case MEND -> "Лікує тебе або гравця в погляді на 6 сердечок.";
            case WIND -> "Конус вітру відкидає ворогів на 6 блоків.";
            case WEB -> "Обплутує ціль павутиною на 3 с.";
            case ECHO -> "Підсвічує всіх істот у радіусі 20 блоків на 10 с.";
            case FROST_GRIP -> "Сковує ворогів у радіусі 4 блоків на 3 с.";
            case BARRIER -> "Щит, що поглинає 10 шкоди за 10 с.";
            case STONE_SKIN -> "Опір II на 20 с.";
            case CHAIN_LIGHTNING -> "Блискавка в ціль і ще в 3 ворогів, по 6 шкоди.";
            case FIREBALL -> "Вибух радіусом 5 блоків, 14 шкоди, блоки не ламає.";
            case STORM_CALL -> "5 блискавок у ворогів навколо за 4 с.";
            case TIME_RIFT -> "Вороги в радіусі 8 блоків сповільнені на 6 с.";
            case GUARDIAN -> "Дух-страж бʼється за тебе 30 с.";
            case STEP_GATE -> "Портал на 30 блоків, 10 с ним може пройти вся партія.";
        };
    }
}
