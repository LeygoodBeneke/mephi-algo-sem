package programs;

import com.battle.heroes.army.Unit;
import com.battle.heroes.army.programs.Edge;
import com.battle.heroes.army.programs.UnitTargetPathFinder;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Поиск кратчайшего пути юнита к цели по полю {@link #WIDTH}×{@link #HEIGHT} с препятствиями.
 * <p>
 * <b>Алгоритм:</b> A* с эвристикой Чебышёва {@code h(x, y) = max(|x - tx|, |y - ty|)} — точной оценкой длины
 * пути без препятствий для 8-связного движения с единичной ценой шага. Эвристика допустима и согласована
 * (один шаг меняет её не более чем на 1), поэтому первый раз узел извлекается из очереди уже с окончательной
 * длиной пути, а f-значения узлов извлекаются в неубывающем порядке.
 * <p>
 * Вместо двоичной кучи используется {@link BucketQueue} — кольцевой массив из трёх корзин.
 * Пока обрабатывается узел с f = f<sub>0</sub>, его соседи получают f ∈ [f<sub>0</sub>, f<sub>0</sub>+2]
 * (g растёт на 1, h меняется не более чем на 1), а все остальные узлы очереди имеют f ≥ f<sub>0</sub>.
 * Значит, в любой момент в очереди не более трёх различных f-значений, и корзина {@code f mod 3}
 * однозначно определяет f: добавление и извлечение минимума выполняются за O(1).
 * <p>
 * <b>Сложность:</b> разметка препятствий O(W·H + U), сам поиск — каждая клетка закрывается не более одного раза,
 * при закрытии просматривается 8 соседей, релаксация и операции с очередью O(1) → O(W·H) = O(567)
 * независимо от количества юнитов; восстановление пути O(length). Это теоретический минимум для поиска
 * на сетке в худшем случае (нужно хотя бы посмотреть все клетки), эвристика лишь уменьшает число реально
 * проверяемых клеток: A* раскрывает только клетки с f ≤ длина пути, т.е. лежащие в «коридоре» к цели,
 * тогда как Дейкстра/BFS проверяет всё поле.
 * <p>
 * <b>Правила:</b> живые юниты (кроме самого атакующего и цели) — препятствия; мёртвые не препятствуют;
 * клетки атакующего и цели всегда проходимы; разрешены ходы по диагонали, в том числе «срезание угла»
 * между двумя диагонально стоящими юнитами — так же, как в движке игры. Если путь не существует,
 * возвращается пустой список.
 */
public class UnitTargetPathFinderImpl implements UnitTargetPathFinder {

    /** Размеры поля из движка игры. */
    static final int WIDTH = 27;
    static final int HEIGHT = 21;
    private static final int CELL_COUNT = WIDTH * HEIGHT;
    private static final int NO_CELL = -1;

    private static final int DIRECTIONS = 8;
    private static final int[] DX = {1, -1, 0, 0, 1, 1, -1, -1};
    private static final int[] DY = {0, 0, 1, -1, 1, -1, 1, -1};

    /** Диагностика: сколько клеток раскрыл последний вызов {@link #getTargetPath}. */
    int lastExpandedCells;

    @Override
    public List<Edge> getTargetPath(Unit attackUnit, Unit targetUnit, List<Unit> existingUnitList) {
        List<Edge> path = new ArrayList<>();
        lastExpandedCells = 0;
        if (attackUnit == null || targetUnit == null) {
            return path;
        }
        int startX = attackUnit.getxCoordinate();
        int startY = attackUnit.getyCoordinate();
        int targetX = targetUnit.getxCoordinate();
        int targetY = targetUnit.getyCoordinate();
        if (!isInside(startX, startY) || !isInside(targetX, targetY)) {
            return path;
        }
        if (startX == targetX && startY == targetY) {
            path.add(new Edge(startX, startY));
            return path;
        }

        boolean[] blocked = markObstacles(attackUnit, targetUnit, existingUnitList);
        int start = cellIndex(startX, startY);
        int target = cellIndex(targetX, targetY);

        int[] gScore = new int[CELL_COUNT];
        Arrays.fill(gScore, Integer.MAX_VALUE);
        int[] parent = new int[CELL_COUNT];
        Arrays.fill(parent, NO_CELL);
        boolean[] closed = new boolean[CELL_COUNT];
        int[] order = new int[DIRECTIONS]; // порядок обхода соседей текущей клетки
        int[] manhattan = new int[DIRECTIONS]; // и ключ его сортировки (манхэттенское расстояние до цели)
        for (int d = 0; d < DIRECTIONS; d++) {
            order[d] = d;
        }

        BucketQueue open = new BucketQueue(heuristic(startX, startY, targetX, targetY));
        gScore[start] = 0;
        open.push(start);

        while (!open.isEmpty()) {
            int current = open.pop();
            if (current == target) {
                return reconstructPath(parent, target); // согласованная эвристика: g[target] окончателен
            }
            if (closed[current]) {
                continue; // устаревшая (не минимальная) запись узла в очереди
            }
            closed[current] = true;
            lastExpandedCells++;

            int cx = x(current);
            int cy = y(current);
            int gNext = gScore[current] + 1;
            sortNeighboursByManhattanDistance(order, manhattan, cx, cy, targetX, targetY);
            for (int i = 0; i < DIRECTIONS; i++) {
                int d = order[i];
                int nx = cx + DX[d];
                int ny = cy + DY[d];
                if (!isInside(nx, ny)) {
                    continue;
                }
                int next = cellIndex(nx, ny);
                if (blocked[next] || closed[next] || gNext >= gScore[next]) {
                    continue;
                }
                gScore[next] = gNext;
                parent[next] = current;
                open.push(next, gNext + heuristic(nx, ny, targetX, targetY));
            }
        }
        return path; // цель недостижима
    }

    /** Живые юниты, кроме атакующего и цели, занимают свои клетки; клетки концов пути всегда свободны. */
    private static boolean[] markObstacles(Unit attackUnit, Unit targetUnit, List<Unit> existingUnitList) {
        boolean[] blocked = new boolean[CELL_COUNT];
        if (existingUnitList == null) {
            return blocked;
        }
        for (Unit unit : existingUnitList) {
            if (unit == null || unit == attackUnit || unit == targetUnit || !unit.isAlive()) {
                continue;
            }
            int x = unit.getxCoordinate();
            int y = unit.getyCoordinate();
            if (isInside(x, y)) {
                blocked[cellIndex(x, y)] = true;
            }
        }
        blocked[cellIndex(attackUnit.getxCoordinate(), attackUnit.getyCoordinate())] = false;
        blocked[cellIndex(targetUnit.getxCoordinate(), targetUnit.getyCoordinate())] = false;
        return blocked;
    }

    private static List<Edge> reconstructPath(int[] parent, int target) {
        int length = 1;
        for (int cell = parent[target]; cell != NO_CELL; cell = parent[cell]) {
            length++;
        }
        Edge[] edges = new Edge[length];
        for (int cell = target, i = length - 1; i >= 0; i--, cell = parent[cell]) {
            edges[i] = new Edge(x(cell), y(cell));
        }
        return new ArrayList<>(Arrays.asList(edges));
    }

    /**
     * Сортирует направления по убыванию манхэттенского расстояния соседа до цели (устойчивая сортировка вставками,
     * 8 элементов). Очередь внутри корзины — стек: последним добавляется сосед с минимальным манхэттенским
     * расстоянием и среди соседей с одинаковым f раскрывается первым. На длину пути это не влияет (все они
     * равнозначны по f), но форма пути получается естественной: прямая линия для цели «по горизонтали/вертикали»,
     * диагональ — для цели «по диагонали», как в примере из задания.
     */
    private static void sortNeighboursByManhattanDistance(int[] order, int[] manhattan, int cx, int cy, int tx, int ty) {
        for (int d = 0; d < DIRECTIONS; d++) {
            manhattan[d] = Math.abs(cx + DX[d] - tx) + Math.abs(cy + DY[d] - ty);
        }
        for (int i = 1; i < DIRECTIONS; i++) {
            int d = order[i];
            int key = manhattan[d];
            int j = i - 1;
            while (j >= 0 && manhattan[order[j]] < key) {
                order[j + 1] = order[j];
                j--;
            }
            order[j + 1] = d;
        }
    }

    /** Чебышёвское расстояние до цели — точная длина пути без препятствий. */
    private static int heuristic(int x, int y, int targetX, int targetY) {
        return Math.max(Math.abs(x - targetX), Math.abs(y - targetY));
    }

    private static boolean isInside(int x, int y) {
        return x >= 0 && x < WIDTH && y >= 0 && y < HEIGHT;
    }

    private static int cellIndex(int x, int y) {
        return y * WIDTH + x;
    }

    private static int x(int cell) {
        return cell % WIDTH;
    }

    private static int y(int cell) {
        return cell / WIDTH;
    }

    /**
     * Очередь с приоритетом по f-значению за O(1): три корзины-стека в кольце.
     * Инвариант: все элементы имеют f ∈ [currentF, currentF + 2], поэтому корзина f mod 3 хранит только
     * элементы со значением f. При опустошении текущей корзины минимум сдвигается на следующую непустую.
     */
    private static final class BucketQueue {
        private static final int BUCKET_COUNT = 3;

        private final int[][] buckets = new int[BUCKET_COUNT][];
        private final int[] sizes = new int[BUCKET_COUNT];
        private int currentF; // минимальное f среди элементов очереди
        private int size;

        /** @param initialF f-значение первого элемента; все последующие будут не меньше него. */
        BucketQueue(int initialF) {
            this.currentF = initialF;
        }

        boolean isEmpty() {
            return size == 0;
        }

        void push(int cell, int f) {
            int b = f % BUCKET_COUNT;
            int[] bucket = buckets[b];
            if (bucket == null) {
                buckets[b] = bucket = new int[16];
            } else if (sizes[b] == bucket.length) {
                buckets[b] = bucket = Arrays.copyOf(bucket, bucket.length << 1);
            }
            bucket[sizes[b]++] = cell;
            size++;
        }

        /** Первый элемент очереди — с f-значением currentF. */
        void push(int cell) {
            push(cell, currentF);
        }

        int pop() {
            int b = currentF % BUCKET_COUNT;
            while (sizes[b] == 0) {
                b = (b + 1) % BUCKET_COUNT;
                currentF++;
            }
            size--;
            return buckets[b][--sizes[b]];
        }
    }
}
