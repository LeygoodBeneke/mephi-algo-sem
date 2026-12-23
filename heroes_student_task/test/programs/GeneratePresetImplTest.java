package programs;

import com.battle.heroes.army.Army;
import com.battle.heroes.army.Unit;
import com.battle.heroes.army.programs.Edge;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GeneratePresetImplTest {

    private static final int CAP = GeneratePresetImpl.MAX_UNITS_PER_TYPE;
    private static final int W = GeneratePresetImpl.FIELD_WIDTH;
    private static final int H = GeneratePresetImpl.FIELD_HEIGHT;
    private static final int ZONE_COLUMNS = GeneratePresetImpl.DEPLOYMENT_COLUMNS;

    private final GeneratePresetImpl generator = new GeneratePresetImpl();

    static Map<String, Long> countByType(List<Unit> units) {
        return units.stream().collect(Collectors.groupingBy(Unit::getUnitType, Collectors.counting()));
    }

    static int totalCost(List<Unit> units) {
        return units.stream().mapToInt(Unit::getCost).sum();
    }

    static int totalAttack(List<Unit> units) {
        return units.stream().mapToInt(Unit::getBaseAttack).sum();
    }

    static int totalHealth(List<Unit> units) {
        return units.stream().mapToInt(Unit::getHealth).sum();
    }

    /**
     * Оракул: ограниченный рюкзак, лексикографический максимум (суммарная атака, суммарное здоровье)
     * при суммарной стоимости ≤ budget и не более cap юнитов каждого типа. Сложность O(n · budget · cap).
     */
    static int[] knapsackOptimum(List<Unit> types, int budget, int cap) {
        final long SCALE = 1_000_000L; // attack * SCALE + health
        long[] best = new long[budget + 1];
        for (Unit type : types) {
            long value = (long) type.getBaseAttack() * SCALE + type.getHealth();
            for (int points = budget; points >= 0; points--) {
                for (int k = 1; k <= cap && k * type.getCost() <= points; k++) {
                    best[points] = Math.max(best[points], best[points - k * type.getCost()] + k * value);
                }
            }
        }
        long optimum = 0;
        for (long value : best) {
            optimum = Math.max(optimum, value);
        }
        return new int[]{(int) (optimum / SCALE), (int) (optimum % SCALE)};
    }

    private static String cell(Unit unit) {
        return unit.getxCoordinate() + ":" + unit.getyCoordinate();
    }

    private static void assertNoDuplicateCells(List<Unit> units) {
        Set<String> cells = new HashSet<>();
        for (Unit unit : units) {
            assertTrue(cells.add(cell(unit)), "duplicate cell " + cell(unit));
            assertTrue(unit.getxCoordinate() >= 0 && unit.getxCoordinate() < W, "x inside the field");
            assertTrue(unit.getyCoordinate() >= 0 && unit.getyCoordinate() < H, "y inside the field");
        }
    }

    @Test
    void gameBudgetGivesOptimalArmy() {
        Army army = generator.generate(TestUnits.gameTypes(), 1500);

        assertEquals(1500, army.getPoints());
        assertEquals(1500, totalCost(army.getUnits()));
        assertEquals(43, army.getUnits().size());
        assertEquals(Map.of("Knight", 11L, "Archer", 11L, "Pikeman", 11L, "Swordsman", 10L), countByType(army.getUnits()));

        int[] optimum = knapsackOptimum(TestUnits.gameTypes(), 1500, CAP);
        assertEquals(optimum[0], totalAttack(army.getUnits()), "total attack is maximal");
        assertEquals(optimum[1], totalHealth(army.getUnits()), "total health is maximal given the attack");
        assertNoDuplicateCells(army.getUnits());
    }

    @Test
    void respectsBudgetAndTypeCapOnRandomInputs() {
        Random random = new Random(7);
        for (int iteration = 0; iteration < 300; iteration++) {
            List<Unit> types = new ArrayList<>();
            int typeCount = 1 + random.nextInt(8);
            for (int t = 0; t < typeCount; t++) {
                types.add(TestUnits.prototype("Type" + t, 1 + random.nextInt(40), 1 + random.nextInt(10),
                        1 + random.nextInt(60)));
            }
            int budget = random.nextInt(2000);
            Army army = generator.generate(types, budget);

            assertTrue(army.getPoints() >= 0 && army.getPoints() <= budget);
            assertEquals(army.getPoints(), totalCost(army.getUnits()));
            for (Map.Entry<String, Long> entry : countByType(army.getUnits()).entrySet()) {
                assertTrue(entry.getValue() <= CAP, "at most " + CAP + " units of " + entry.getKey());
            }
            assertNoDuplicateCells(army.getUnits());
            if (army.getUnits().size() <= ZONE_COLUMNS * H) {
                for (Unit unit : army.getUnits()) {
                    assertTrue(unit.getxCoordinate() < ZONE_COLUMNS, "armies that fit must stay in the deployment zone");
                }
            }
        }
    }

    @Test
    void typeCapIsEnforcedEvenWithUnlimitedBudget() {
        Army army = generator.generate(TestUnits.gameTypes(), Integer.MAX_VALUE);
        assertEquals(4 * CAP, army.getUnits().size());
        assertEquals(Map.of("Knight", 11L, "Archer", 11L, "Pikeman", 11L, "Swordsman", 11L), countByType(army.getUnits()));
        assertEquals(1540, army.getPoints());
    }

    @Test
    void smallBudgetBuysOnlyAffordableUnits() {
        assertTrue(generator.generate(TestUnits.gameTypes(), 19).getUnits().isEmpty());
        Army one = generator.generate(TestUnits.gameTypes(), 20);
        assertEquals(List.of("Archer 1"), one.getUnits().stream().map(Unit::getName).collect(Collectors.toList()));
        assertEquals(20, one.getPoints());

        Army two = generator.generate(TestUnits.gameTypes(), 50);
        assertEquals(List.of("Knight 1"), two.getUnits().stream().map(Unit::getName).collect(Collectors.toList()));
        assertEquals(50, two.getPoints());

        Army three = generator.generate(TestUnits.gameTypes(), 60);
        assertEquals(List.of("Knight 1"), three.getUnits().stream().map(Unit::getName).collect(Collectors.toList()));
        assertEquals(50, three.getPoints(), "10 points remain unspent: nothing costs 10 or less");
    }

    @Test
    void orderingByAttackPerPointThenHealthPerPoint() {
        List<Unit> types = List.of(
                TestUnits.prototype("X", 10, 10, 10), // атака/цена 1.0
                TestUnits.prototype("Y", 30, 5, 10)); // атака/цена 0.5, здоровье/цена 3.0
        assertEquals(Map.of("X", 3L), countByType(generator.generate(types, 30).getUnits()));

        types = List.of(
                TestUnits.prototype("Y", 30, 5, 10), // атака/цена 0.5, здоровье/цена 3.0
                TestUnits.prototype("Z", 10, 5, 10)); // атака/цена 0.5, здоровье/цена 1.0
        assertEquals(Map.of("Y", 2L), countByType(generator.generate(types, 20).getUnits()));
    }

    @Test
    void equalRatiosPreferCheaperTypeAndOriginalOrder() {
        List<Unit> types = List.of(
                TestUnits.prototype("P", 10, 5, 10),  // такие же удельные показатели, но дешевле
                TestUnits.prototype("Q", 20, 5, 20));
        Army army = generator.generate(types, 30);
        assertEquals(Map.of("P", 3L), countByType(army.getUnits()));
        assertEquals(30, army.getPoints());

        // после исчерпания лимита P оставшиеся очки тратятся на Q
        types = List.of(
                TestUnits.prototype("Q", 20, 5, 20),
                TestUnits.prototype("P", 10, 5, 10));
        army = generator.generate(types, 150);
        assertEquals(Map.of("P", 11L, "Q", 2L), countByType(army.getUnits()));
        assertEquals(150, army.getPoints());
    }

    @Test
    void fractionalRatiosAreComparedExactly() {
        // 7/23 ≈ 0.3043 и 3/10 = 0.3: сравнение крест-накрест целых чисел, без деления
        List<Unit> types = List.of(
                TestUnits.prototype("A", 1, 3, 10),
                TestUnits.prototype("B", 1, 7, 23));
        assertEquals(Map.of("B", 1L), countByType(generator.generate(types, 23).getUnits()));
        assertEquals(Map.of("B", 1L), countByType(generator.generate(types, 29).getUnits()));
    }

    @Test
    void namesAreUniqueAndTyped() {
        Army army = generator.generate(TestUnits.gameTypes(), 1500);
        Set<String> names = new HashSet<>();
        for (Unit unit : army.getUnits()) {
            assertTrue(names.add(unit.getName()), "unique name: " + unit.getName());
            assertTrue(unit.getName().startsWith(unit.getUnitType() + " "), unit.getName());
        }
        List<String> knights = army.getUnits().stream().filter(u -> u.getUnitType().equals("Knight"))
                .map(Unit::getName).sorted().collect(Collectors.toList());
        assertEquals(List.of("Knight 1", "Knight 10", "Knight 11", "Knight 2", "Knight 3", "Knight 4", "Knight 5",
                "Knight 6", "Knight 7", "Knight 8", "Knight 9"), knights);
    }

    @Test
    void unitsAreIndependentCopiesOfPrototypes() {
        Map<String, Double> attackBonuses = new HashMap<>(Map.of("Archer", 1.5));
        Unit prototype = new Unit("Proto", "Knight", 30, 5, 50, "Close combat", attackBonuses, new HashMap<>(), 0, 0);
        Army army = generator.generate(List.of(prototype), 100);
        assertEquals(2, army.getUnits().size());
        for (Unit unit : army.getUnits()) {
            assertNotSame(prototype, unit);
            assertEquals(prototype.getHealth(), unit.getHealth());
            assertEquals(prototype.getBaseAttack(), unit.getBaseAttack());
            assertEquals(prototype.getCost(), unit.getCost());
            assertEquals(prototype.getAttackType(), unit.getAttackType());
            assertEquals(prototype.getAttackBonuses(), unit.getAttackBonuses());
            assertNotSame(prototype.getAttackBonuses(), unit.getAttackBonuses());
            assertTrue(unit.isAlive());
        }
        assertNotSame(army.getUnits().get(0).getAttackBonuses(), army.getUnits().get(1).getAttackBonuses());
    }

    @Test
    void emptyAndInvalidInputsGiveEmptyArmy() {
        assertTrue(generator.generate(null, 1500).getUnits().isEmpty());
        assertEquals(0, generator.generate(null, 1500).getPoints());
        assertTrue(generator.generate(List.of(), 1500).getUnits().isEmpty());
        assertTrue(generator.generate(TestUnits.gameTypes(), 0).getUnits().isEmpty());
        assertTrue(generator.generate(TestUnits.gameTypes(), -5).getUnits().isEmpty());

        List<Unit> withGarbage = new ArrayList<>();
        withGarbage.add(null);
        withGarbage.add(TestUnits.prototype("Free", 10, 1, 0));
        withGarbage.add(TestUnits.prototype("Negative", 10, 1, -5));
        withGarbage.add(TestUnits.prototype("Valid", 10, 1, 5));
        Army army = generator.generate(withGarbage, 10);
        assertEquals(Map.of("Valid", 2L), countByType(army.getUnits()));
    }

    @Test
    void placementIsBrickPatternWithToughestUnitsInFront() {
        Army army = generator.generate(TestUnits.gameTypes(), 1500);
        List<Unit> units = army.getUnits();

        for (Unit unit : units) {
            int x = unit.getxCoordinate();
            int y = unit.getyCoordinate();
            switch (unit.getUnitType()) {
                case "Knight":
                    assertEquals(2, x);
                    assertEquals(0, y % 2);
                    break;
                case "Swordsman":
                    assertEquals(1, x);
                    assertEquals(1, y % 2);
                    break;
                case "Pikeman":
                    assertEquals(1, x);
                    assertEquals(0, y % 2);
                    break;
                case "Archer":
                    assertEquals(0, x);
                    assertTrue(y % 2 == 1 || y == H / 2, "archers at odd y behind swordsmen, plus the centre cell");
                    break;
                default:
                    throw new AssertionError("unexpected type " + unit.getUnitType());
            }
        }

        // Под атаку ближнего боя противника доступны только рыцари и мечники — все остальные прикрыты.
        List<List<Unit>> rows = new ArrayList<>();
        for (int x = 0; x < ZONE_COLUMNS; x++) {
            int row = x;
            rows.add(units.stream().filter(u -> u.getxCoordinate() == row).collect(Collectors.toList()));
        }
        List<Unit> exposed = new SuitableForAttackUnitsFinderImpl().getSuitableUnits(rows, true);
        assertEquals(21, exposed.size());
        assertTrue(exposed.stream().allMatch(u -> u.getUnitType().equals("Knight") || u.getUnitType().equals("Swordsman")));
    }

    @Test
    void smallArmiesAreCentredOnTheFrontLine() {
        Army two = generator.generate(TestUnits.gameTypes(), 100);
        assertEquals(Set.of("2:10", "2:8"), two.getUnits().stream().map(GeneratePresetImplTest::cell).collect(Collectors.toSet()));
        Army three = generator.generate(TestUnits.gameTypes(), 150);
        assertEquals(Set.of("2:10", "2:8", "2:12"), three.getUnits().stream().map(GeneratePresetImplTest::cell).collect(Collectors.toSet()));
    }

    @Test
    void everyMeleeUnitCanLeaveTheFormation() {
        // Юниты возвращаются на свои клетки после атаки, поэтому у каждого бойца должна быть свободная клетка впереди.
        List<Unit> units = generator.generate(TestUnits.gameTypes(), 1500).getUnits();
        UnitTargetPathFinderImpl pathFinder = new UnitTargetPathFinderImpl();
        for (Unit unit : units) {
            if (unit.getUnitType().equals("Archer")) {
                continue;
            }
            Unit outside = TestUnits.at(W / 2, unit.getyCoordinate());
            List<Unit> everyone = new ArrayList<>(units);
            everyone.add(outside);
            List<Edge> path = pathFinder.getTargetPath(unit, outside, everyone);
            assertFalse(path.isEmpty(), unit.getName() + " at " + cell(unit) + " must be able to reach the field");
            for (int i = 1; i < path.size() - 1; i++) {
                Edge edge = path.get(i);
                for (Unit other : units) {
                    assertNotSame(cell(other), edge.getX() + ":" + edge.getY(), unit.getName() + " walks through " + other.getName());
                }
            }
        }
    }

    @Test
    void overflowBeyondDeploymentZoneStillHasDistinctCells() {
        List<Unit> types = new ArrayList<>();
        for (int t = 0; t < 8; t++) {
            types.add(TestUnits.prototype("Type" + t, 10 + t, 1 + t, 5 + t));
        }
        Army army = generator.generate(types, 10_000);
        assertEquals(8 * CAP, army.getUnits().size());
        assertNoDuplicateCells(army.getUnits());
    }

    @Test
    void generationIsDeterministic() {
        Army first = generator.generate(TestUnits.gameTypes(), 1500);
        Army second = generator.generate(TestUnits.gameTypes(), 1500);
        assertEquals(first.getPoints(), second.getPoints());
        assertEquals(first.getUnits().stream().map(GeneratePresetImplTest::cell).collect(Collectors.toList()),
                second.getUnits().stream().map(GeneratePresetImplTest::cell).collect(Collectors.toList()));
    }
}
