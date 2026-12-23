package programs;

import com.battle.heroes.army.Army;
import com.battle.heroes.army.Unit;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/** Общие фабрики юнитов для тестов. */
final class TestUnits {
    private TestUnits() {
    }

    static final String KNIGHT = "Knight";
    static final String SWORDSMAN = "Swordsman";
    static final String PIKEMAN = "Pikeman";
    static final String ARCHER = "Archer";
    static final String CLOSE_COMBAT = "Close combat";
    static final String RANGED_COMBAT = "Ranged combat";

    /** Прототипы типов с параметрами игры (ArmyCreationScreen.createAvailableUnits). */
    static List<Unit> gameTypes() {
        return List.of(
                prototype(KNIGHT, 30, 5, 50),
                prototype(SWORDSMAN, 20, 4, 40),
                prototype(PIKEMAN, 15, 3, 30),
                prototype(ARCHER, 10, 2, 20, RANGED_COMBAT));
    }

    static Unit prototype(String type, int health, int attack, int cost) {
        return prototype(type, health, attack, cost, CLOSE_COMBAT);
    }

    static Unit prototype(String type, int health, int attack, int cost, String attackType) {
        return unit(type, health, attack, cost, attackType, 0, 0);
    }

    static Unit unit(String type, int health, int attack, int cost, String attackType, int x, int y) {
        return new Unit(type, type, health, attack, cost, attackType, new HashMap<>(), new HashMap<>(), x, y);
    }

    /** Простой живой юнит-«препятствие» на клетке (x, y). */
    static Unit at(int x, int y) {
        return unit("Dummy", 10, 1, 1, CLOSE_COMBAT, x, y);
    }

    static Unit dead(int x, int y) {
        Unit unit = at(x, y);
        unit.setAlive(false);
        return unit;
    }

    static Army army(List<Unit> units) {
        Army army = new Army(new ArrayList<>(units));
        army.setPoints(units.stream().mapToInt(Unit::getCost).sum());
        return army;
    }

    static boolean sameCell(Unit unit, int x, int y) {
        return unit.getxCoordinate() == x && unit.getyCoordinate() == y;
    }
}
