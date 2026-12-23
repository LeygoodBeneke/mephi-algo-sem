package programs;

import com.battle.heroes.army.Unit;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SuitableForAttackUnitsFinderImplTest {

    private final SuitableForAttackUnitsFinderImpl finder = new SuitableForAttackUnitsFinderImpl();

    /** Наивный оракул: юнит доступен, если он жив и в ряду непосредственно перед ним нет живого юнита с тем же y. */
    static Set<Unit> bruteForce(List<List<Unit>> rows, boolean isLeftArmyTarget) {
        Set<Unit> suitable = new HashSet<>();
        for (int row = 0; row < rows.size(); row++) {
            int coverRow = isLeftArmyTarget ? row + 1 : row - 1;
            for (Unit unit : rows.get(row)) {
                if (!unit.isAlive()) {
                    continue;
                }
                boolean covered = false;
                if (coverRow >= 0 && coverRow < rows.size()) {
                    for (Unit cover : rows.get(coverRow)) {
                        if (cover.isAlive() && cover.getyCoordinate() == unit.getyCoordinate()) {
                            covered = true;
                        }
                    }
                }
                if (!covered) {
                    suitable.add(unit);
                }
            }
        }
        return suitable;
    }

    @Test
    void onlyFrontRowIsSuitableWhenEveryoneIsCovered() {
        Unit back = TestUnits.at(0, 5);
        Unit middle = TestUnits.at(1, 5);
        Unit front = TestUnits.at(2, 5);
        List<List<Unit>> rows = List.of(List.of(back), List.of(middle), List.of(front));

        assertEquals(List.of(front), finder.getSuitableUnits(rows, true));
        assertEquals(List.of(back), finder.getSuitableUnits(rows, false));
    }

    @Test
    void unitBehindDeadNeighbourIsExposed() {
        Unit back = TestUnits.at(0, 5);
        Unit middle = TestUnits.at(1, 5);
        Unit front = TestUnits.at(2, 5);
        List<List<Unit>> rows = List.of(List.of(back), List.of(middle), List.of(front));

        middle.setAlive(false);
        assertEquals(List.of(front, back), finder.getSuitableUnits(rows, true));
    }

    @Test
    void deadUnitsAreNeverSuitable() {
        Unit frontAlive = TestUnits.at(2, 1);
        Unit frontDead = TestUnits.dead(2, 3);
        Unit behindDead = TestUnits.at(1, 3);
        List<List<Unit>> rows = List.of(List.of(), List.of(behindDead), List.of(frontAlive, frontDead));

        List<Unit> suitable = finder.getSuitableUnits(rows, true);
        assertEquals(2, suitable.size());
        assertTrue(suitable.contains(frontAlive));
        assertTrue(suitable.contains(behindDead));
        assertTrue(suitable.stream().noneMatch(unit -> !unit.isAlive()));
    }

    @Test
    void resultIsOrderedFrontToBack() {
        Unit front = TestUnits.at(2, 0);
        Unit middleA = TestUnits.at(1, 1);
        Unit middleB = TestUnits.at(1, 2);
        Unit back = TestUnits.at(0, 3);
        List<List<Unit>> rows = List.of(List.of(back), List.of(middleA, middleB), List.of(front));

        assertEquals(List.of(front, middleA, middleB, back), finder.getSuitableUnits(rows, true));
        assertEquals(List.of(back, middleA, middleB, front), finder.getSuitableUnits(rows, false));
    }

    @Test
    void coveringWorksOnlyForSameColumn() {
        Unit front = TestUnits.at(2, 1);
        Unit shifted = TestUnits.at(1, 2); // сосед по диагонали не прикрывает
        Unit covered = TestUnits.at(1, 1);
        List<List<Unit>> rows = List.of(List.of(), List.of(shifted, covered), List.of(front));

        assertEquals(List.of(front, shifted), finder.getSuitableUnits(rows, true));
    }

    @Test
    void emptyAndDegenerateInputsGiveEmptyMutableList() {
        assertTrue(finder.getSuitableUnits(null, true).isEmpty());
        assertTrue(finder.getSuitableUnits(List.of(), false).isEmpty());
        assertTrue(finder.getSuitableUnits(List.of(List.of(), List.of()), true).isEmpty());

        List<Unit> withNulls = new ArrayList<>();
        withNulls.add(null);
        withNulls.add(TestUnits.dead(2, 0));
        List<Unit> suitable = finder.getSuitableUnits(List.of(withNulls, new ArrayList<>()), true);
        assertTrue(suitable.isEmpty());
        suitable.add(TestUnits.at(0, 0)); // список можно изменять — игра перемешивает его shuffle'ом
        assertEquals(1, suitable.size());
    }

    @Test
    void nullRowIsTreatedAsEmptyAndCoversNothing() {
        Unit front = TestUnits.at(2, 5);
        Unit rear = TestUnits.at(0, 5);

        List<Unit> suitable = finder.getSuitableUnits(Arrays.asList(List.of(rear), null, List.of(front)), true);

        // Передний ряд доступен; null-ряд ничего не прикрывает, поэтому задний юнит с тем же y тоже доступен.
        assertEquals(List.of(front, rear), suitable);
    }

    @Test
    void randomizedAgainstBruteForce() {
        Random random = new Random(12345);
        for (int iteration = 0; iteration < 2000; iteration++) {
            int rowCount = 1 + random.nextInt(5);
            List<List<Unit>> rows = new ArrayList<>();
            List<Unit> all = new ArrayList<>();
            for (int row = 0; row < rowCount; row++) {
                List<Unit> units = new ArrayList<>();
                int size = random.nextInt(5);
                for (int i = 0; i < size; i++) {
                    Unit unit = TestUnits.at(row, random.nextInt(4));
                    if (random.nextInt(4) == 0) {
                        unit.setAlive(false);
                    }
                    units.add(unit);
                    all.add(unit);
                }
                rows.add(units);
            }
            for (boolean isLeftArmyTarget : new boolean[]{true, false}) {
                Set<Unit> expected = bruteForce(rows, isLeftArmyTarget);
                List<Unit> actual = finder.getSuitableUnits(rows, isLeftArmyTarget);
                assertEquals(expected, new HashSet<>(actual));
                assertEquals(expected.size(), actual.size()); // без дубликатов
            }
        }
    }
}
