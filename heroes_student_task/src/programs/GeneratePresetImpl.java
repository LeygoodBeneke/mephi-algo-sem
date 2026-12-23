package programs;

import com.battle.heroes.army.Army;
import com.battle.heroes.army.Unit;
import com.battle.heroes.army.programs.GeneratePreset;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Генератор армии компьютера (жадный набор по удельной эффективности + продуманная расстановка).
 * <p>
 * <b>Состав.</b> Типы сортируются по lexicographic убыванию пары
 * (атака / стоимость, здоровье / стоимость) — целочисленным сравнением перекрёстных произведений, без деления и
 * потери точности. Дальше юниты набираются жадно: пока бюджет не исчерпан, берём следующий юнит самого
 * эффективного типа, для которого не исчерпан лимит ({@link #MAX_UNITS_PER_TYPE}) и хватает очков.
 * Указатель по списку типов двигается только вперёд: остаток бюджета не увеличивается, поэтому тип, который
 * стал «не по карману» или исчерпал лимит, позже уже не станет доступным — повторно проверять его не нужно.
 * При равных удельных показателях предпочитается более дешёвый тип (при той же суммарной атаке и здоровье он даёт
 * больше юнитов, а значит больше ходов за раунд), при полной равности — прежний порядок в списке.
 * <p>
 * Для стартовых параметров игры (1500 очков, лимит 11) это даёт 11 Рыцарей, 11 Лучников, 11 Копейщиков,
 * 10 Мечников — 43 юнита, бюджет использован без остатка, суммарные атака и здоровье максимальны.
 * <p>
 * <b>Расстановка.</b> Юниты размещаются в порядке убывания живучести (здоровье, затем атака) по заранее
 * вычисленному порядку клеток зоны развёртывания — «кирпичная» раскладка из шахматно смещённых рядов
 * (та же идея, что в пресете самой игры):
 * <pre>
 *   x=2:  ▓ ▓ ▓ ▓ ▓ ▓ ▓ ▓ ▓ ▓ ▓      A — передняя линия (чётные y)
 *   x=1:  ▓ ▓ ▓ ▓ ▓ ▓ ▓ ▓ ▓ ▓   B — вторая линия (нечётные y)   ▓ ▓ ▓ ▓ ▓ ▓ ▓ ▓ ▓ ▓ ▓  C — прикрыт рядом A
 *   x=0:  ▓ ▓ ▓ ▓ ▓ ▓ ▓ ▓ ▓ ▓   D — прикрыт рядом B               ▓  E — прикрыт рядом C
 * </pre>
 * Юнит ряда x &lt; 2 прикрыт (недоступен для атак ближнего боя противника, см.
 * {@link SuitableForAttackUnitsFinderImpl}) тогда и только тогда, когда клетка (x + 1, y) занята живым юнитом.
 * Клетки рядов A и B заполняются первыми, поэтому под ударом остаются только самые «толстые» юниты, а все
 * остальные прикрыты. При этом у каждого юнита линий A, B, C есть свободная клетка по диагонали впереди
 * (юниты в игре ходят «туда-обратно», оставаясь на своих клетках, поэтому мобильность должна обеспечиваться
 * самим построением): лучники — самые хрупкие — попадают в задние ряды D, E, где мобильность не нужна.
 * Внешние клетки (ряд F и столбцы x ≥ 3) используются только при переполнении зоны (более 63 юнитов)
 * и в игре не встречаются.
 * <p>
 * <b>Сложность.</b> Отбор типов O(n), сортировка O(n log n), жадный набор O(n + m), расстановка O(m),
 * где n — число типов, m — число юнитов в армии. Итог: O(n log n + m) = O(n log n) при m ≤ 11·n.
 */
public class GeneratePresetImpl implements GeneratePreset {

    /** Ограничение из задания: не более 11 юнитов каждого типа. */
    static final int MAX_UNITS_PER_TYPE = 11;

    /** Размеры поля из движка игры (см. {@link UnitTargetPathFinderImpl}). */
    static final int FIELD_WIDTH = 27;
    static final int FIELD_HEIGHT = 21;

    /** Зона развёртывания армии компьютера — три левых столбца поля (x = 0..2). */
    static final int DEPLOYMENT_COLUMNS = 3;

    /** Клетки в порядке заполнения: передний ряд первым, внутри ряда — от центра поля к краям. */
    private static final List<int[]> DEPLOYMENT_CELLS = buildDeploymentCells();

    @Override
    public Army generate(List<Unit> unitList, int maxPoints) {
        Army army = new Army();
        army.setUnits(new ArrayList<>());
        if (unitList == null || unitList.isEmpty() || maxPoints <= 0) {
            return army;
        }

        // Этап 1: отбираем пригодные типы (null и неположительная цена недопустимы) — O(n)
        List<Unit> types = new ArrayList<>(unitList.size());
        for (Unit unit : unitList) {
            if (unit != null && unit.getCost() > 0) {
                types.add(unit);
            }
        }

        // Этап 2: порядок типов по убыванию удельной эффективности — O(n log n)
        Integer[] byRatio = indices(types.size());
        Arrays.sort(byRatio, ratioOrder(types));

        // Этап 3: жадный набор с монотонным указателем — O(n + m)
        int[] count = new int[types.size()];
        int remaining = maxPoints;
        int armySize = 0;
        for (int k = 0; k < byRatio.length && remaining > 0; ) {
            int type = byRatio[k];
            if (count[type] >= MAX_UNITS_PER_TYPE || types.get(type).getCost() > remaining) {
                k++; // лимит исчерпан / не хватает очков — этот тип больше не рассматриваем
            } else {
                count[type]++;
                remaining -= types.get(type).getCost();
                armySize++;
            }
        }

        // Этап 4: порядок размещения — по убыванию живучести — O(n log n)
        Integer[] byDurability = indices(types.size());
        Arrays.sort(byDurability, durabilityOrder(types));

        // Этап 5: создаём юнитов в порядке размещения — O(m)
        List<Unit> units = new ArrayList<>(armySize);
        int cell = 0;
        for (int type : byDurability) {
            Unit proto = types.get(type);
            Map<String, Double> attackBonuses = copyOf(proto.getAttackBonuses());
            Map<String, Double> defenceBonuses = copyOf(proto.getDefenceBonuses());
            for (int serial = 1; serial <= count[type]; serial++) {
                int[] xy = DEPLOYMENT_CELLS.get(cell++ % DEPLOYMENT_CELLS.size());
                units.add(new Unit(proto.getUnitType() + " " + serial, proto.getUnitType(), proto.getHealth(),
                        proto.getBaseAttack(), proto.getCost(), proto.getAttackType(),
                        new HashMap<>(attackBonuses), new HashMap<>(defenceBonuses), xy[0], xy[1]));
            }
        }

        army.setUnits(units);
        army.setPoints(maxPoints - remaining);
        return army;
    }

    /** Атака/стоимость по убыванию, затем здоровье/стоимость по убыванию, затем дешёвый, затем исходный порядок. */
    private static Comparator<Integer> ratioOrder(List<Unit> types) {
        return (ia, ib) -> {
            Unit a = types.get(ia);
            Unit b = types.get(ib);
            // a.attack / a.cost  >  b.attack / b.cost  <=>  a.attack * b.cost > b.attack * a.cost  (cost > 0)
            int cmp = Long.compare((long) b.getBaseAttack() * a.getCost(), (long) a.getBaseAttack() * b.getCost());
            if (cmp != 0) {
                return cmp;
            }
            cmp = Long.compare((long) b.getHealth() * a.getCost(), (long) a.getHealth() * b.getCost());
            if (cmp != 0) {
                return cmp;
            }
            cmp = Integer.compare(a.getCost(), b.getCost());
            if (cmp != 0) {
                return cmp;
            }
            return Integer.compare(ia, ib);
        };
    }

    /** Здоровье по убыванию, атака по убыванию, цена по убыванию, затем исходный порядок. */
    private static Comparator<Integer> durabilityOrder(List<Unit> types) {
        return (ia, ib) -> {
            Unit a = types.get(ia);
            Unit b = types.get(ib);
            int cmp = Integer.compare(b.getHealth(), a.getHealth());
            if (cmp != 0) {
                return cmp;
            }
            cmp = Integer.compare(b.getBaseAttack(), a.getBaseAttack());
            if (cmp != 0) {
                return cmp;
            }
            cmp = Integer.compare(b.getCost(), a.getCost());
            if (cmp != 0) {
                return cmp;
            }
            return Integer.compare(ia, ib);
        };
    }

    private static Integer[] indices(int n) {
        Integer[] indices = new Integer[n];
        for (int i = 0; i < n; i++) {
            indices[i] = i;
        }
        return indices;
    }

    private static Map<String, Double> copyOf(Map<String, Double> source) {
        return source == null ? new HashMap<>() : new HashMap<>(source);
    }

    /**
     * Порядок клеток зоны развёртывания: «кирпичная» раскладка (см. комментарий класса), внутри ряда — от центра
     * поля к краям; при переполнении — ряд F и столбцы за зоной развёртывания.
     */
    private static List<int[]> buildDeploymentCells() {
        int center = FIELD_HEIGHT / 2;
        Integer[] rows = new Integer[FIELD_HEIGHT];
        for (int y = 0; y < FIELD_HEIGHT; y++) {
            rows[y] = y;
        }
        Arrays.sort(rows, Comparator.<Integer>comparingInt(y -> Math.abs(y - center)).thenComparingInt(y -> y));

        List<int[]> cells = new ArrayList<>();
        addLine(cells, 2, 0, rows); // A: передняя линия, чётные y
        addLine(cells, 1, 1, rows); // B: вторая линия, нечётные y (шахматно смещена относительно A)
        addLine(cells, 1, 0, rows); // C: прикрыт линией A
        addLine(cells, 0, 1, rows); // D: прикрыт линией B
        addLine(cells, 0, 0, rows); // E: прикрыт линией C
        addLine(cells, 2, 1, rows); // F: переполнение
        for (int x = DEPLOYMENT_COLUMNS; x < FIELD_WIDTH / 2; x++) { // переполнение: столбцы x = 3..12
            addLine(cells, x, 0, rows);
            addLine(cells, x, 1, rows);
        }
        return cells;
    }

    /** Клетки столбца x с заданной чётностью y в порядке {@code rows} (от центра к краям). */
    private static void addLine(List<int[]> cells, int x, int parity, Integer[] rows) {
        for (int y : rows) {
            if (Math.floorMod(y, 2) == parity) {
                cells.add(new int[]{x, y});
            }
        }
    }
}
