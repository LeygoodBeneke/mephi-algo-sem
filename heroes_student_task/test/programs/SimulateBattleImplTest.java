package programs;

import com.battle.heroes.army.Army;
import com.battle.heroes.army.Unit;
import com.battle.heroes.army.programs.PrintBattleLog;
import com.battle.heroes.army.programs.Program;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SimulateBattleImplTest {

    /** Программа, которая при каждом вызове attack() бьёт следующую цель из списка на фиксированный урон. */
    static class ScriptedProgram extends Program {
        final Deque<Unit> targets;
        final int damage;
        private final List<Unit> actors;

        ScriptedProgram(Unit unit, List<Unit> targets, int damage, List<Unit> actors) {
            super(unit, null, null, null);
            this.targets = new ArrayDeque<>(targets);
            this.damage = damage;
            this.actors = actors;
        }

        @Override
        public Unit attack() throws InterruptedException {
            actors.add(unit);
            Unit target = targets.poll();
            hit(target, damage);
            return target;
        }
    }

    static void hit(Unit target, int damage) {
        if (target != null) {
            target.setHealth(target.getHealth() - damage);
            if (target.getHealth() <= 0) {
                target.setAlive(false);
            }
        }
    }

    static final class RecordingLog implements PrintBattleLog {
        final List<Unit> attackers = new ArrayList<>();
        final List<Unit> targets = new ArrayList<>();

        @Override
        public void printBattleLog(Unit attacker, Unit target) {
            attackers.add(attacker);
            targets.add(target);
        }
    }

    private final RecordingLog log = new RecordingLog();
    private final SimulateBattleImpl simulator = new SimulateBattleImpl(log);
    private final List<Unit> actors = new ArrayList<>();

    private Unit soldier(String name, int attack, int health, int damage, Unit... targets) {
        Unit unit = TestUnits.unit(name, health, attack, 1, TestUnits.CLOSE_COMBAT, 0, 0);
        unit.setProgram(new ScriptedProgram(unit, List.of(targets), damage, actors));
        return unit;
    }

    private static List<String> names(List<Unit> units) {
        List<String> names = new ArrayList<>();
        for (Unit unit : units) {
            names.add(unit == null ? null : unit.getName());
        }
        return names;
    }

    @Test
    void playersAndComputersAlternateInOrderOfDecreasingAttack() throws InterruptedException {
        Unit pKnight = soldier("P-Knight", 5, 30, 1);
        Unit pSwordsman = soldier("P-Swordsman", 4, 30, 1);
        Unit pArcher = soldier("P-Archer", 2, 30, 1);
        Unit cKnight = soldier("C-Knight", 5, 30, 1);
        Unit cArcher = soldier("C-Archer", 2, 30, 1);

        simulator.simulate(TestUnits.army(List.of(pArcher, pSwordsman, pKnight)), TestUnits.army(List.of(cArcher, cKnight)));

        assertEquals(List.of("P-Knight", "C-Knight", "P-Swordsman", "C-Archer", "P-Archer"), names(actors));
        assertEquals(actors, log.attackers);
    }

    @Test
    void equalAttackKeepsArmyOrder() throws InterruptedException {
        Unit a = soldier("a", 3, 30, 1);
        Unit b = soldier("b", 3, 30, 1);
        Unit c = soldier("c", 3, 30, 1);

        simulator.simulate(TestUnits.army(List.of(a, b)), TestUnits.army(List.of(c)));

        assertEquals(List.of("a", "c", "b"), names(actors));
    }

    @Test
    void unitThatDiesBeforeItsTurnSkipsItWithoutPassingTheTurn() throws InterruptedException {
        Unit c1 = soldier("C1", 7, 30, 1);
        Unit c2 = soldier("C2", 6, 30, 1);
        Unit p1 = soldier("P1", 9, 30, 100, c1);
        Unit p2 = soldier("P2", 5, 30, 100, c2);

        simulator.simulate(TestUnits.army(List.of(p1, p2)), TestUnits.army(List.of(c1, c2)));

        // P1 убивает C1 до его хода; C1 пропускает ход (в лог не попадает), очередь не переходит к P2.
        // Если бы пропуск «передавал» ход, после P1 действовал бы C2 — но P2 действует сразу после P1.
        assertEquals(List.of("P1", "P2"), names(actors));
        assertEquals(List.of("P1", "P2"), names(log.attackers));
        assertSame(c1, log.targets.get(0));
        assertSame(c2, log.targets.get(1));
        assertFalse(c1.isAlive());
        assertFalse(c2.isAlive());
    }

    @Test
    void battleEndsImmediatelyWhenAnArmyIsWipedOut() throws InterruptedException {
        Unit p1 = soldier("P1", 9, 30, 100);
        Unit p2 = soldier("P2", 5, 30, 1);
        Unit c1 = soldier("C1", 7, 30, 1);
        p1.setProgram(new ScriptedProgram(p1, List.of(c1), 100, actors));

        simulator.simulate(TestUnits.army(List.of(p1, p2)), TestUnits.army(List.of(c1)));

        assertEquals(List.of("P1"), names(actors), "P2 must not act after the computer army is destroyed");
        assertEquals(1, log.attackers.size());
        assertSame(c1, log.targets.get(0));
    }

    @Test
    void armyWithMoreUnitsFinishesRoundAlone() throws InterruptedException {
        Unit p1 = soldier("P1", 5, 30, 1);
        Unit c1 = soldier("C1", 5, 30, 1);
        Unit c2 = soldier("C2", 4, 30, 1);
        Unit c3 = soldier("C3", 3, 30, 1);

        simulator.simulate(TestUnits.army(List.of(p1)), TestUnits.army(List.of(c1, c2, c3)));

        assertEquals(List.of("P1", "C1", "C2", "C3"), names(actors));
        assertTrue(log.targets.stream().allMatch(t -> t == null), "no targets were scripted");
    }

    @Test
    void damageWithoutDeathsContinuesUntilSomeoneDies() throws InterruptedException {
        Unit c1 = soldier("C1", 5, 3, 0);
        Unit p1 = soldier("P1", 5, 30, 1, c1, c1, c1);
        c1.setProgram(new ScriptedProgram(c1, List.of(p1, p1, p1), 0, actors)); // цель есть, урона нет

        simulator.simulate(TestUnits.army(List.of(p1)), TestUnits.army(List.of(c1)));

        // Раунд 1: C1 hp 2, раунд 2: hp 1, раунд 3: hp 0 — смерть, сражение завершено.
        assertEquals(List.of("P1", "C1", "P1", "C1", "P1"), names(actors));
        assertEquals(names(actors), names(log.attackers));
        assertSame(c1, log.targets.get(0));
        assertSame(p1, log.targets.get(1));
        assertFalse(c1.isAlive());
    }

    @Test
    void roundWithoutDamageEndsBattle() throws InterruptedException {
        Unit p1 = soldier("P1", 5, 30, 0);
        Unit c1 = soldier("C1", 5, 30, 0, p1);
        p1.setProgram(new ScriptedProgram(p1, List.of(c1), 0, actors)); // цели есть, урона нет

        simulator.simulate(TestUnits.army(List.of(p1)), TestUnits.army(List.of(c1)));

        assertEquals(List.of("P1", "C1"), names(actors));
        assertSame(c1, log.targets.get(0));
        assertSame(p1, log.targets.get(1));
        assertEquals(30, p1.getHealth());
        assertEquals(30, c1.getHealth());
    }

    @Test
    void armyWhereNobodyCouldActEndsBattleAfterTheRound() throws InterruptedException {
        Unit c1 = soldier("C1", 5, 30, 0); // целей нет — attack() возвращает null
        Unit p1 = soldier("P1", 5, 30, 1, c1, c1, c1);

        simulator.simulate(TestUnits.army(List.of(p1)), TestUnits.army(List.of(c1)));

        // Раунд доигрывается до конца, но у армии компьютера не осталось юнитов, способных сделать ход.
        assertEquals(List.of("P1", "C1"), names(actors));
        assertSame(c1, log.targets.get(0));
        assertNull(log.targets.get(1));
        assertEquals(29, c1.getHealth(), "the helpless unit is not finished off");
        assertTrue(c1.isAlive());
    }

    @Test
    void armyWithoutAliveUnitsEndsBattleBeforeAnyAttack() throws InterruptedException {
        Unit p1 = soldier("P1", 5, 30, 1);
        Unit c1 = soldier("C1", 5, 30, 1);
        c1.setAlive(false);

        simulator.simulate(TestUnits.army(List.of(p1)), TestUnits.army(List.of(c1)));
        simulator.simulate(TestUnits.army(List.of()), TestUnits.army(List.of(c1)));
        simulator.simulate(null, TestUnits.army(List.of(c1)));

        assertTrue(actors.isEmpty());
        assertTrue(log.attackers.isEmpty());
    }

    @Test
    void multipleDeathsFromOneAttackAreHandled() throws InterruptedException {
        Unit c1 = soldier("C1", 5, 30, 0);
        Unit c2 = soldier("C2", 4, 30, 0);
        Unit p1 = soldier("P1", 9, 30, 0);
        p1.setProgram(new ScriptedProgram(p1, List.of(c1), 100, actors) {
            @Override
            public Unit attack() {
                actors.add(unit);
                hit(c1, 100);
                hit(c2, 100); // «массовая» атака: гибнут двое, возвращается только c1
                return c1;
            }
        });

        simulator.simulate(TestUnits.army(List.of(p1)), TestUnits.army(List.of(c1, c2)));

        assertFalse(c1.isAlive());
        assertFalse(c2.isAlive());
        assertEquals(List.of("P1"), names(actors), "dead units never act, battle is over after the round");
    }

    @Test
    void foreignTargetDoesNotBreakAccounting() throws InterruptedException {
        Unit stranger = TestUnits.at(0, 0);
        Unit p1 = soldier("P1", 9, 30, 100);
        Unit c1 = soldier("C1", 5, 3, 1, p1, p1);
        Unit c2 = soldier("C2", 4, 3, 0);
        // Два раунда P1 «убивает» юнита, не принадлежащего ни одной армии, на третий — уничтожает обе цели.
        p1.setProgram(new ScriptedProgram(p1, List.of(stranger, stranger), 100, actors) {
            @Override
            public Unit attack() {
                actors.add(unit);
                Unit target = targets.poll();
                if (target != null) {
                    hit(target, damage);
                    return target;
                }
                hit(c1, damage);
                hit(c2, damage);
                return c1;
            }
        });

        simulator.simulate(TestUnits.army(List.of(p1)), TestUnits.army(List.of(c1, c2)));

        assertEquals(List.of("P1", "C1", "C2", "P1", "C1", "C2", "P1"), names(actors));
        assertFalse(c1.isAlive());
        assertFalse(c2.isAlive());
    }

    @Test
    void unitReturningItselfCountsAsSkippedTurn() throws InterruptedException {
        // Встроенные программы при отсутствии пути возвращают самого атакующего — игра печатает «пропускает ход».
        Unit c1 = soldier("C1", 5, 30, 0);
        Unit p1 = soldier("P1", 5, 30, 1, c1, c1);
        c1.setProgram(new ScriptedProgram(c1, List.of(), 0, actors) {
            @Override
            public Unit attack() {
                actors.add(unit);
                return unit;
            }
        });

        simulator.simulate(TestUnits.army(List.of(p1)), TestUnits.army(List.of(c1)));

        assertSame(c1, log.targets.get(1), "the logger still receives the raw program result");
        assertEquals(List.of("P1", "C1"), names(actors), "computer army could not act — battle over after the round");
        assertTrue(c1.isAlive());
        assertEquals(29, c1.getHealth(), "one round only");
    }

    @Test
    void unitWithoutProgramSkipsItsTurn() throws InterruptedException {
        Unit p1 = TestUnits.unit("P1", 30, 5, 1, TestUnits.CLOSE_COMBAT, 0, 0);
        Unit c1 = soldier("C1", 5, 30, 0);

        simulator.simulate(TestUnits.army(List.of(p1)), TestUnits.army(List.of(c1)));

        assertEquals(2, log.attackers.size());
        assertSame(p1, log.attackers.get(0));
        assertNull(log.targets.get(0));
    }

    @Test
    void interruptionIsPropagated() throws InterruptedException {
        Unit p1 = soldier("P1", 5, 30, 0);
        p1.setProgram(new ScriptedProgram(p1, List.of(), 0, actors) {
            @Override
            public Unit attack() throws InterruptedException {
                throw new InterruptedException("stop");
            }
        });
        Unit c1 = soldier("C1", 5, 30, 0);

        assertThrows(InterruptedException.class, () -> simulator.simulate(TestUnits.army(List.of(p1)), TestUnits.army(List.of(c1))));

        Thread.currentThread().interrupt();
        try {
            assertThrows(InterruptedException.class, () -> simulator.simulate(TestUnits.army(List.of(p1)), TestUnits.army(List.of(c1))));
        } finally {
            Thread.interrupted(); // на случай если флаг остался установленным
        }
    }

    @Test
    void logIsWrittenAfterEveryAttack() throws InterruptedException {
        Unit c1 = soldier("C1", 5, 30, 0);
        Unit c2 = soldier("C2", 4, 30, 0);
        Unit p1 = soldier("P1", 9, 30, 50, c1, c2, c2);
        Unit p2 = soldier("P2", 3, 30, 1, c1);
        c2.setProgram(new ScriptedProgram(c2, List.of(p2), 0, actors)); // цель есть, урона нет — раунд не «пустой»

        simulator.simulate(TestUnits.army(List.of(p1, p2)), TestUnits.army(List.of(c1, c2)));

        // Раунд 1: P1 → C1 (мёртв), C1 пропускает ход, P2 → C1 (уже мёртв), C2 → P2.
        // Раунд 2: P1 → C2 (мёртв) — сражение завершено.
        assertEquals(List.of("P1", "P2", "C2", "P1"), names(actors));
        assertEquals(names(actors), names(log.attackers));
        assertEquals(Arrays.asList("C1", "C1", "P2", "C2"), names(log.targets));
        assertEquals(4, log.attackers.size());
    }

    @Test
    void largeArmiesAreSimulatedQuickly() throws InterruptedException {
        int n = 5000;
        List<Unit> players = new ArrayList<>();
        List<Unit> computers = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            Unit computer = soldier("C" + i, 2, 2, 1);
            Unit player = soldier("P" + i, 2, 2, 1, computer, computer);
            computer.setProgram(new ScriptedProgram(computer, List.of(player), 1, actors));
            players.add(player);
            computers.add(computer);
        }
        long started = System.nanoTime();
        simulator.simulate(TestUnits.army(players), TestUnits.army(computers));
        long elapsedMs = (System.nanoTime() - started) / 1_000_000;

        assertTrue(computers.stream().noneMatch(Unit::isAlive));
        assertTrue(players.stream().allMatch(Unit::isAlive));
        assertEquals(3 * n, actors.size(), "round 1: 2n attacks, round 2: n attacks before the computer army is gone");
        assertEquals(3 * n, log.attackers.size());
        assertTrue(elapsedMs < 10_000, "15k attacks should take milliseconds, took " + elapsedMs + " ms");
    }
}
