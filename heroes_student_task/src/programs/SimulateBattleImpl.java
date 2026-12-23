package programs;

import com.battle.heroes.army.Army;
import com.battle.heroes.army.Unit;
import com.battle.heroes.army.programs.PrintBattleLog;
import com.battle.heroes.army.programs.SimulateBattle;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Симуляция сражения по раундам.
 * <p>
 * <b>Правила.</b> Внутри раунда юниты ходят по очереди: игрок — компьютер — игрок — ..., в каждой армии очередь
 * сформирована по убыванию атаки (при равенстве — в порядке армии). Если у одной из армий ходы закончились, вторая
 * доигрывает раунд одна. Умерший до своего хода юнит просто пропускает ход, не передавая его никому. После каждой
 * атаки выводится пара (атакующий, цель). Сражение заканчивается, как только в одной из армий не остаётся
 * живых юнитов, либо когда за целый раунд ни один юнит одной из армий не смог сделать ход (каждый вернул
 * null или самого себя — встроенные программы возвращают {@code this.unit}, когда не нашли дорогу, — т.е.
 * «нет живых юнитов, способных сделать ход» по условию задания). Дополнительная страховка от зацикливания:
 * раунд без единого очка урона (программы вернули цели, но ничего не нанесли) тоже завершает сражение.
 * <p>
 * <b>Реализация.</b> В отличие от эталона, который заново строит кучу после каждой смерти, очередь на раунд
 * строится один раз: список живых юнитов каждой армии фильтруется ({@code removeIf}) и устойчиво сортируется по
 * атаке. Атака юнита во время боя не меняется (движок не вызывает {@code setBaseAttack}), порядок при фильтрации
 * сохраняется, поэтому список уже отсортирован и TimSort распознаёт это за один проход O(k); O(k log k)
 * стоит только первая сортировка боя. Принадлежность цели к армии определяется за O(1) по
 * {@link IdentityHashMap}, повторная смерть одного юнита не учитывается дважды.
 * <p>
 * <b>Сложность</b> на раунд: фильтрация O(k), сортировка O(k), подсчёт здоровья O(k), k обращений к
 * {@code attack()} и логированию, каждая смерть O(1), где k — число живых юнитов. Итого за всё сражение
 * O(n log n + Σ k<sub>r</sub>·(T + L + 1)) ≤ O(n log n + R·n·(T + L)), где R — число раундов, n — общее число
 * юнитов, T и L — стоимости атаки и логирования. Каждый раунд, кроме последнего, уменьшает суммарное здоровье
 * минимум на 1 (раунд без урона завершает бой), здоровья никто не восстанавливает, поэтому R = O(H), где H —
 * суммарное здоровье юнитов в начале боя (H ≤ 30·n в игре). При T = O(1) и L = O(1): O(R·n) = O(n²) в худшем
 * случае; промежуточных перестроек очереди при смертях нет вообще.
 */
public class SimulateBattleImpl implements SimulateBattle {

    /** Внедряется игрой через reflection: имя и тип поля должны совпадать с шаблоном. */
    private PrintBattleLog printBattleLog;

    /** Конструктор без аргументов — обязательен для загрузчика игры. */
    public SimulateBattleImpl() {
    }

    /** Конструктор для тестов: позволяет передать логгер напрямую. */
    public SimulateBattleImpl(PrintBattleLog printBattleLog) {
        this.printBattleLog = printBattleLog;
    }

    /** Убывание атаки; при равенстве — исходный порядок в армии (устойчивая сортировка). */
    private static final Comparator<Unit> TURN_ORDER = Comparator.comparingInt(Unit::getBaseAttack).reversed();

    @Override
    public void simulate(Army playerArmy, Army computerArmy) throws InterruptedException {
        List<Unit> players = aliveSnapshot(playerArmy);
        List<Unit> computers = aliveSnapshot(computerArmy);
        if (players.isEmpty() || computers.isEmpty()) {
            System.out.println("Battle is over! One of the armies has no alive units.");
            return;
        }

        Map<Unit, Boolean> isPlayer = new IdentityHashMap<>();
        Set<Unit> deathsCounted = Collections.newSetFromMap(new IdentityHashMap<>());
        classifyUnits(playerArmy, Boolean.TRUE, isPlayer, deathsCounted);
        classifyUnits(computerArmy, Boolean.FALSE, isPlayer, deathsCounted);
        int alivePlayers = players.size();
        int aliveComputers = computers.size();

        int round = 0;
        while (alivePlayers > 0 && aliveComputers > 0) {
            if (Thread.interrupted()) {
                throw new InterruptedException("Battle interrupted before round " + (round + 1));
            }
            round++;
            System.out.println("Round " + round + " is started!");

            // Очередь раунда: убрать умерших с прошлого раунда, устойчиво отсортировать по атаке.
            players.removeIf(unit -> !unit.isAlive());
            computers.removeIf(unit -> !unit.isAlive());
            if (players.isEmpty() || computers.isEmpty()) {
                System.out.println("Battle is over! It took " + round + " rounds. Player army: " + players.size()
                        + " alive units, computer army: " + computers.size() + " alive units.");
                return;
            }
            alivePlayers = players.size();
            aliveComputers = computers.size();
            players.sort(TURN_ORDER);
            computers.sort(TURN_ORDER);
            int healthBefore = totalHealth(players) + totalHealth(computers);

            int playerIndex = 0;
            int computerIndex = 0;
            boolean playerTurn = true;
            boolean playerActed = false; // сделал ли хоть один юнит армии ход (атака с найденной целью)
            boolean computerActed = false;
            while (playerIndex < players.size() || computerIndex < computers.size()) {
                if (playerTurn && playerIndex >= players.size()) {
                    playerTurn = false; // у игрока ходы закончились — компьютер доигрывает раунд один
                } else if (!playerTurn && computerIndex >= computers.size()) {
                    playerTurn = true;
                }
                boolean actsForPlayer = playerTurn;
                Unit actor = actsForPlayer ? players.get(playerIndex++) : computers.get(computerIndex++);
                playerTurn = !playerTurn;
                if (!actor.isAlive()) {
                    continue; // умер до своего хода — ход пропускается
                }

                Unit target = actor.getProgram() == null ? null : actor.getProgram().attack();
                if (printBattleLog != null) {
                    printBattleLog.printBattleLog(actor, target);
                }
                if (target == actor) { // «не смог найти дорогу и пропускает ход» — не атака
                    target = null;
                }
                if (target != null) { // ход сделан: цель найдена (даже если она не умерла)
                    if (actsForPlayer) {
                        playerActed = true;
                    } else {
                        computerActed = true;
                    }
                }
                if (target != null && !target.isAlive() && deathsCounted.add(target)) {
                    Boolean targetIsPlayer = isPlayer.get(target);
                    if (targetIsPlayer != null) {
                        if (targetIsPlayer) {
                            alivePlayers--;
                        } else {
                            aliveComputers--;
                        }
                    }
                    if (alivePlayers == 0 || aliveComputers == 0) {
                        System.out.println("Battle is over! It took " + round + " rounds. Player army: "
                                + alivePlayers + " alive units, computer army: " + aliveComputers + " alive units.");
                        return;
                    }
                }
            }

            System.out.println("Round " + round + " is over! Player army: " + alivePlayers
                    + " alive units, computer army: " + aliveComputers + " alive units.");
            if (!playerActed || !computerActed) {
                System.out.println("Battle is over! It took " + round + " rounds. The "
                        + (!playerActed ? "player" : "computer") + " army has no alive units able to attack.");
                return;
            }
            if (totalHealth(players) + totalHealth(computers) == healthBefore) {
                System.out.println("No damage was dealt during the round. Battle is over!");
                return;
            }
        }
    }

    /** Копия списка живых юнитов армии (null-элементы игнорируются). */
    private static List<Unit> aliveSnapshot(Army army) {
        List<Unit> alive = new ArrayList<>();
        if (army == null || army.getUnits() == null) {
            return alive;
        }
        for (Unit unit : army.getUnits()) {
            if (unit != null && unit.isAlive()) {
                alive.add(unit);
            }
        }
        return alive;
    }

    /** Запоминаем сторону каждого юнита; изначально мёртвые сразу помечаются как «учтённые». */
    private static void classifyUnits(Army army, Boolean side, Map<Unit, Boolean> isPlayer, Set<Unit> deathsCounted) {
        if (army == null || army.getUnits() == null) {
            return;
        }
        for (Unit unit : army.getUnits()) {
            if (unit == null) {
                continue;
            }
            isPlayer.put(unit, side);
            if (!unit.isAlive()) {
                deathsCounted.add(unit);
            }
        }
    }

    private static int totalHealth(List<Unit> units) {
        int total = 0;
        for (Unit unit : units) {
            if (unit.isAlive()) {
                total += unit.getHealth();
            }
        }
        return total;
    }
}
