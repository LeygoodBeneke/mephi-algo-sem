package programs;

import com.battle.heroes.army.Unit;
import com.battle.heroes.army.programs.Edge;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UnitTargetPathFinderImplTest {

    private static final int W = UnitTargetPathFinderImpl.WIDTH;
    private static final int H = UnitTargetPathFinderImpl.HEIGHT;
    private static final int[] DX = {1, 1, 1, 0, 0, -1, -1, -1};
    private static final int[] DY = {-1, 0, 1, -1, 1, -1, 0, 1};

    private final UnitTargetPathFinderImpl finder = new UnitTargetPathFinderImpl();

    /** BFS-оракул по тем же правилам: {длина пути в рёбрах или -1, число посещённых клеток}. */
    static int[] bfs(Unit from, Unit to, List<Unit> units) {
        boolean[] blocked = new boolean[W * H];
        for (Unit unit : units) {
            if (unit != from && unit != to && unit.isAlive()) {
                blocked[unit.getyCoordinate() * W + unit.getxCoordinate()] = true;
            }
        }
        int start = from.getyCoordinate() * W + from.getxCoordinate();
        int goal = to.getyCoordinate() * W + to.getxCoordinate();
        blocked[start] = false; // клетки концов пути всегда проходимы — как в реализации
        blocked[goal] = false;
        int[] dist = new int[W * H];
        Arrays.fill(dist, -1);
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        dist[start] = 0;
        queue.add(start);
        int visited = 0;
        while (!queue.isEmpty()) {
            int cell = queue.poll();
            visited++;
            if (cell == goal) {
                return new int[]{dist[cell], visited};
            }
            int cx = cell % W;
            int cy = cell / W;
            for (int d = 0; d < 8; d++) {
                int nx = cx + DX[d];
                int ny = cy + DY[d];
                if (nx < 0 || nx >= W || ny < 0 || ny >= H) {
                    continue;
                }
                int next = ny * W + nx;
                if (blocked[next] || dist[next] >= 0) {
                    continue;
                }
                dist[next] = dist[cell] + 1;
                queue.add(next);
            }
        }
        return new int[]{-1, visited};
    }

    /** Путь начинается в клетке атакующего, заканчивается в клетке цели, каждый шаг — соседняя клетка, длина кратчайшая. */
    private void assertValidPath(List<Edge> path, Unit from, Unit to, List<Unit> units) {
        assertFalse(path.isEmpty(), "path should exist");
        int[] expected = bfs(from, to, units);
        assertTrue(expected[0] >= 0, "oracle: path should exist");
        assertEquals(expected[0] + 1, path.size(), "path length (edges + start cell)");
        assertEquals(from.getxCoordinate(), path.get(0).getX());
        assertEquals(from.getyCoordinate(), path.get(0).getY());
        assertEquals(to.getxCoordinate(), path.get(path.size() - 1).getX());
        assertEquals(to.getyCoordinate(), path.get(path.size() - 1).getY());
        for (int i = 1; i < path.size(); i++) {
            int dx = Math.abs(path.get(i).getX() - path.get(i - 1).getX());
            int dy = Math.abs(path.get(i).getY() - path.get(i - 1).getY());
            assertTrue(Math.max(dx, dy) == 1, "each step must be a move to a neighbouring cell");
            Edge edge = path.get(i);
            assertTrue(edge.getX() >= 0 && edge.getX() < W && edge.getY() >= 0 && edge.getY() < H);
        }
        for (int i = 1; i < path.size() - 1; i++) {
            Edge edge = path.get(i);
            for (Unit unit : units) {
                assertFalse(unit != from && unit != to && unit.isAlive() && TestUnits.sameCell(unit, edge.getX(), edge.getY()),
                        "path must not pass through alive units");
            }
        }
    }

    private static String pathToString(List<Edge> path) {
        StringBuilder sb = new StringBuilder("[");
        for (Edge edge : path) {
            sb.append('(').append(edge.getX()).append(',').append(edge.getY()).append(") ");
        }
        return sb.append(']').toString();
    }

    @Test
    void sameCellReturnsSingleEdge() {
        Unit unit = TestUnits.at(5, 7);
        List<Edge> path = finder.getTargetPath(unit, unit, List.of(unit));
        assertEquals(1, path.size());
        assertEquals(5, path.get(0).getX());
        assertEquals(7, path.get(0).getY());
    }

    @Test
    void straightLineAndDiagonal() {
        Unit from = TestUnits.at(24, 10);
        Unit to = TestUnits.at(26, 10);
        List<Edge> path = finder.getTargetPath(from, to, List.of(from, to));
        assertEquals("[(24,10) (25,10) (26,10) ]", pathToString(path));

        from = TestUnits.at(2, 2);
        to = TestUnits.at(4, 4);
        path = finder.getTargetPath(from, to, List.of());
        assertEquals(3, path.size());
        assertValidPath(path, from, to, List.of());
    }

    @Test
    void exampleFromTaskStatement() {
        // Пример из задания: путь от (1, 2) до (0, 0) — [(1, 2), (0, 1), (0, 0)]
        Unit from = TestUnits.at(1, 2);
        Unit to = TestUnits.at(0, 0);
        List<Edge> path = finder.getTargetPath(from, to, List.of());
        assertEquals("[(1,2) (0,1) (0,0) ]", pathToString(path));
    }

    @Test
    void pathAlongFieldBorder() {
        Unit from = TestUnits.at(0, 0);
        Unit to = TestUnits.at(W - 1, H - 1);
        List<Edge> path = finder.getTargetPath(from, to, List.of());
        assertEquals(W, path.size());
        assertValidPath(path, from, to, List.of());
    }

    @Test
    void unobstructedPathHasChebyshevLength() {
        Random random = new Random(42);
        for (int i = 0; i < 1000; i++) {
            Unit from = TestUnits.at(random.nextInt(W), random.nextInt(H));
            Unit to = TestUnits.at(random.nextInt(W), random.nextInt(H));
            List<Unit> units = List.of(from, to);
            List<Edge> path = finder.getTargetPath(from, to, units);
            int distance = Math.max(Math.abs(from.getxCoordinate() - to.getxCoordinate()),
                    Math.abs(from.getyCoordinate() - to.getyCoordinate()));
            assertEquals(distance + 1, path.size());
            assertValidPath(path, from, to, units);
        }
    }

    @Test
    void detoursAroundObstacleWallWithGap() {
        Unit from = TestUnits.at(5, 10);
        Unit to = TestUnits.at(15, 10);
        List<Unit> units = new ArrayList<>(List.of(from, to));
        for (int y = 1; y < H; y++) { // стена в столбце x = 10 с единственным проходом в (10, 0)
            units.add(TestUnits.at(10, y));
        }
        List<Edge> path = finder.getTargetPath(from, to, units);
        assertEquals(21, path.size(), pathToString(path));
        assertValidPath(path, from, to, units);
        assertTrue(path.stream().anyMatch(e -> e.getX() == 10 && e.getY() == 0), "must pass through the gap");
    }

    @Test
    void unreachableTargetGivesEmptyPath() {
        Unit from = TestUnits.at(10, 10);
        Unit to = TestUnits.at(15, 10);
        List<Unit> units = new ArrayList<>(List.of(from, to));
        for (int d = 0; d < 8; d++) { // цель окружена восемью живыми юнитами
            units.add(TestUnits.at(15 + DX[d], 10 + DY[d]));
        }
        List<Edge> path = finder.getTargetPath(from, to, units);
        assertTrue(path.isEmpty());
        assertEquals(-1, bfs(from, to, units)[0]);
    }

    @Test
    void deadUnitsDoNotBlock() {
        Unit from = TestUnits.at(5, 5);
        Unit to = TestUnits.at(7, 5);
        List<Unit> units = List.of(from, to, TestUnits.dead(6, 5));
        List<Edge> path = finder.getTargetPath(from, to, units);
        assertEquals(3, path.size());
        assertValidPath(path, from, to, units);
    }

    @Test
    void unitsOnEndpointCellsAreIgnored() {
        Unit from = TestUnits.at(5, 5);
        Unit to = TestUnits.at(5, 5); // цель на той же клетке
        assertEquals(1, finder.getTargetPath(from, to, List.of(from, to)).size());

        Unit elsewhere = TestUnits.at(8, 5);
        List<Unit> units = List.of(from, elsewhere, TestUnits.at(5, 5), TestUnits.at(8, 5));
        assertEquals(4, finder.getTargetPath(from, elsewhere, units).size());
    }

    @Test
    void nullOrOutOfBoundsGivesEmptyList() {
        Unit unit = TestUnits.at(3, 3);
        assertTrue(finder.getTargetPath(null, unit, List.of()).isEmpty());
        assertTrue(finder.getTargetPath(unit, null, List.of()).isEmpty());
        assertTrue(finder.getTargetPath(unit, TestUnits.at(-1, 3), List.of()).isEmpty());
        assertTrue(finder.getTargetPath(unit, TestUnits.at(W, 3), List.of()).isEmpty());
        assertTrue(finder.getTargetPath(TestUnits.at(3, H), unit, List.of()).isEmpty());
    }

    @Test
    void nullUnitListMeansFreeField() {
        Unit from = TestUnits.at(0, 10);
        Unit to = TestUnits.at(10, 10);
        assertEquals(11, finder.getTargetPath(from, to, null).size());
        assertEquals(11, finder.getTargetPath(from, to, List.of()).size());
    }

    @Test
    void randomizedAgainstBfs() {
        Random random = new Random(2024);
        int reachable = 0;
        for (int iteration = 0; iteration < 500; iteration++) {
            Unit from = TestUnits.at(random.nextInt(W), random.nextInt(H));
            Unit to = TestUnits.at(random.nextInt(W), random.nextInt(H));
            List<Unit> units = new ArrayList<>();
            units.add(from);
            units.add(to);
            int obstacles = random.nextInt(80);
            for (int i = 0; i < obstacles; i++) {
                Unit obstacle = TestUnits.at(random.nextInt(W), random.nextInt(H));
                if (random.nextInt(5) == 0) {
                    obstacle.setAlive(false);
                }
                units.add(obstacle);
            }
            List<Edge> path = finder.getTargetPath(from, to, units);
            int[] oracle = bfs(from, to, units);
            if (oracle[0] < 0) {
                assertTrue(path.isEmpty(), "oracle says unreachable, got " + pathToString(path));
            } else {
                reachable++;
                assertValidPath(path, from, to, units);
            }
        }
        assertTrue(reachable > 250, "most random instances should be reachable, got " + reachable);
    }

    @Test
    void expandsFewerCellsThanPlainBfsOnBattlePosition() {
        // Типичная позиция: армия компьютера (43 юнита в зоне развёртывания) и армия игрока справа.
        List<Unit> units = new ArrayList<>(new GeneratePresetImpl().generate(TestUnits.gameTypes(), 1500).getUnits());
        Unit attacker = units.stream().filter(u -> TestUnits.sameCell(u, 2, 10)).findFirst().orElseThrow();
        Unit target = TestUnits.at(24, 10);
        units.add(target);
        for (int y = 1; y < H; y += 2) { // ряды игрока справа (нечётные y, чтобы не перекрывать цель)
            units.add(TestUnits.at(24, y));
            units.add(TestUnits.at(25, y));
        }

        List<Edge> path = finder.getTargetPath(attacker, target, units);
        assertValidPath(path, attacker, target, units);
        int bfsVisited = bfs(attacker, target, units)[1];
        assertTrue(finder.lastExpandedCells < bfsVisited / 2,
                "A* expanded " + finder.lastExpandedCells + " cells, BFS visited " + bfsVisited);
    }
}
