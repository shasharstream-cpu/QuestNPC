package ua.questglyphs;

import org.bukkit.Color;
import org.bukkit.configuration.ConfigurationSection;

import java.util.List;
import java.util.Locale;

/**
 * 17 Потоків. 8 вставляються у зброю (діють, поки вона в основній руці), 9 у броню (поки вдягнена).
 * Числа для рівнів I, II, III беруться з config.yml (flows.&lt;id&gt;), тут лише значення за замовчуванням.
 */
enum Flow {
    // ---------------------------------------------------------------- зброя
    ENTROPY("entropy", "Ентропія", true, "#ff6a3a", 0.2, new double[]{10, 20, 30}),
    PROGRESSION("progression", "Прогресія", true, "#ff3d6e", 0.2, new double[]{5, 10, 15}),
    GRAVITY("gravity", "Гравітація", true, "#b07aff", 0.4, new double[]{0.6, 0.8, 1.0}),
    REGRESSION("regression", "Регресія", true, "#9ccf6a", 0.3, new double[]{2, 3, 4}),
    STORM("storm", "Буря", true, "#fff06a", 2.0, new double[]{8, 12, 16}),
    FROST("frost", "Іній", true, "#8fe0ff", 0.3, new double[]{2, 2, 3}),
    GLIDE("glide", "Ковзання", true, "#5cf0d8", 1.0, new double[]{10, 20, 30}),
    JOURNEY("journey", "Подорож", true, "#6a8cff", 2.0, new double[]{8, 12, 16}),
    // ---------------------------------------------------------------- броня
    ADHESION("adhesion", "Зчеплення", false, "#9cd6f0", 0.2, new double[]{8, 15, 22}),
    DETONATION("detonation", "Детонація", false, "#ffb23a", 3.0, new double[]{4, 6, 8}),
    IMPULSE("impulse", "Імпульс", false, "#ffc04a", 3.0, new double[]{0, 4, 6}),
    ECHO("echo", "Луна", false, "#3aa0ff", 3.0, new double[]{30, 45, 60}),
    LIGHTNESS("lightness", "Легкість", false, "#c4e4ff", 0.5, new double[]{30, 60, 100}),
    CURRENT("current", "Течія", false, "#3ad0f0", 1.0, new double[]{1, 2, 3}),
    LIGHT("light", "Світло", false, "#f4f4e0", 0.5, new double[]{3, 5, 8}),
    SHADOW("shadow", "Тінь", false, "#a060e0", 1.0, new double[]{2, 3, 4}),
    TIME("time", "Час", false, "#ff9a50", 0.1, new double[]{10, 20, 30});

    final String id;
    final String title;
    final boolean weapon;
    final String hex;
    private final double defCost;
    private final double[] defValues;

    Flow(String id, String title, boolean weapon, String hex, double defCost, double[] defValues) {
        this.id = id;
        this.title = title;
        this.weapon = weapon;
        this.hex = hex;
        this.defCost = defCost;
        this.defValues = defValues;
    }

    static Flow of(String id) {
        if (id == null) {
            return null;
        }
        String k = id.trim().toLowerCase(Locale.ROOT);
        for (Flow f : values()) {
            if (f.id.equals(k)) {
                return f;
            }
        }
        return null;
    }

    /** &#rrggbb для тексту. */
    String color() {
        return "&" + hex;
    }

    Color bukkitColor() {
        return Color.fromRGB(Integer.parseInt(hex.substring(1), 16));
    }

    private ConfigurationSection sec() {
        return QuestGlyphs.get().getConfig().getConfigurationSection("flows." + id);
    }

    /** Головне число Потоку для рівня (flows.&lt;id&gt;.values). */
    double v(int lvl) {
        return lvl(sec(), "values", lvl, defValues);
    }

    /** Додаткове число (flows.&lt;id&gt;.&lt;key&gt;). */
    double x(String key, int lvl, double... def) {
        return lvl(sec(), key, lvl, def);
    }

    double num(String key, double def) {
        ConfigurationSection s = sec();
        return s == null ? def : s.getDouble(key, def);
    }

    /** Скільки енергії бере одне спрацювання (або хвилина постійної дії). */
    double cost() {
        return Math.max(0.0, num("cost", defCost));
    }

    static double lvl(ConfigurationSection s, String path, int lvl, double[] def) {
        List<Double> l = s == null ? List.of() : s.getDoubleList(path);
        int i = Math.max(0, Math.min(2, lvl - 1));
        if (l.size() > i) {
            return l.get(i);
        }
        if (def == null || def.length == 0) {
            return 0;
        }
        return def[Math.min(i, def.length - 1)];
    }

    /** Опис дії для лору й вікна столу. */
    String describe(int lvl) {
        QuestGlyphs pl = QuestGlyphs.get();
        int win = pl.heatWindow();
        return switch (this) {
            case ENTROPY -> "+" + f(v(lvl)) + "% шкоди.";
            case PROGRESSION -> "лікує " + f(v(lvl)) + "% завданої шкоди.";
            case GRAVITY -> "удар притягує ціль до тебе"
                    + (lvl >= 2 ? ", сповільнення на " + f(x("slow-seconds", lvl, 0, 2, 2)) + " с" : "")
                    + (lvl >= 3 ? "; кожен " + (int) num("every", 5) + "-й удар стягує ворогів у радіусі " + f(num("radius", 3)) + " бл. до цілі" : "") + ".";
            case REGRESSION -> "іссушення цілі на " + f(v(lvl)) + " с" + (lvl >= 3 ? ", ціль бере +" + f(num("vulnerable", 10)) + "% шкоди" : "") + ".";
            case STORM -> f(v(lvl)) + "% шанс блискавки в ціль (" + f(x("damage", lvl, 4, 5, 6)) + " шкоди)" + (lvl >= 3 ? "; під грозою шанс подвійний" : "") + ".";
            case FROST -> lvl >= 3 ? "сповільнення II; три удари поспіль заморожують ціль на " + f(num("freeze-seconds", 1)) + " с."
                    : "сповільнення " + (lvl >= 2 ? "II" : "I") + " на " + f(v(lvl)) + " с.";
            case GLIDE -> "+" + f(v(lvl)) + "% швидкості атаки" + (lvl >= 3 ? " і ривок уперед при вбивстві" : "") + ".";
            case JOURNEY -> f(v(lvl)) + "% шанс телепорту за спину цілі" + (lvl >= 3 ? ", наступний удар критичний" : "") + ".";
            case ADHESION -> "-" + f(v(lvl)) + "% отриманої шкоди (разом не більше " + f(pl.getConfig().getDouble("flows.adhesion.cap", 60)) + "%).";
            case DETONATION -> "вся шкода, що прилітає: " + f(num("threshold", 25)) + " за " + win + " с = вогняне кільце "
                    + f(v(lvl)) + " шкоди, радіус " + f(x("radius", lvl, 3, 4, 5)) + " бл.";
            case IMPULSE -> "шкода, яку поглинула броня: " + f(num("threshold", 15)) + " за " + win + " с = ударна хвиля, що відкидає"
                    + (v(lvl) > 0 ? " (+" + f(v(lvl)) + " шкоди)" : "") + (lvl >= 3 ? " і оглушує на 1 с" : "") + ".";
            case ECHO -> "шкода крізь броню: " + f(num("threshold", 12)) + " за " + win + " с = " + f(v(lvl)) + "% повертається нападникам"
                    + (lvl >= 3 ? "; відчуваєш істот у радіусі " + f(num("sense-radius", 12)) + " бл." : "") + ".";
            case LIGHTNESS -> v(lvl) >= 100 ? "без шкоди від падіння" + (lvl >= 3 ? " і подвійний стрибок" : "") + "."
                    : "-" + f(v(lvl)) + "% шкоди від падіння.";
            case CURRENT -> "швидше плавання" + (lvl >= 2 ? ", дихання під водою" : "") + (lvl >= 3 ? ", грація дельфіна" : "") + ".";
            case LIGHT -> "нападник світиться " + f(v(lvl)) + " с" + (lvl >= 3 ? " і сліпне на 2 с" : "") + ".";
            case SHADOW -> "після вбивства невидимість на " + f(v(lvl)) + " с" + (lvl >= 3 ? " і швидкість II" : "") + ".";
            case TIME -> "заряд зброї набирається на " + f(v(lvl)) + "% швидше.";
        };
    }

    static String f(double d) {
        return d == Math.rint(d) ? String.valueOf((long) d) : String.format(Locale.ROOT, "%.1f", d);
    }

    static String roman(int lvl) {
        return switch (Math.max(1, Math.min(3, lvl))) {
            case 1 -> "I";
            case 2 -> "II";
            default -> "III";
        };
    }
}
