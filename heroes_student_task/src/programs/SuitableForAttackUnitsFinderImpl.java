package programs;

import com.battle.heroes.army.Unit;
import com.battle.heroes.army.programs.SuitableForAttackUnitsFinder;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/**
 * Отбор юнитов противника, к которым может подойти (и которых может атаковать) атакующий юнит ближнего боя.
 * <p>
 * Правила (те же, что в движке игры):
 * <ul>
 *   <li>атаковать можно только живых юнитов, и только живой юнит прикрывает того, кто стоит за ним;</li>
 *   <li>ряд, ближайший к атакующему, — передний; все его юниты доступны для атаки;</li>
 *   <li>юнит любого другого ряда доступен тогда и только тогда, когда клетка прямо перед ним
 *       (та же координата y, соседний ряд в сторону атакующего) не занята живым юнитом.</li>
 * </ul>
 * Для {@code isLeftArmyTarget == true} атакуемая (левая, компьютерная) армия стоит в рядах x = 0..2 и её
 * атакуют справа: передний ряд имеет максимальный индекс, ряд {@code i} прикрывает ряд {@code i + 1}.
 * Для {@code isLeftArmyTarget == false} атакуемая (правая, армия игрока) армия стоит в рядах x = 24..26 и её
 * атакуют слева: передний ряд имеет индекс 0, ряд {@code i} прикрывает ряд {@code i - 1}.
 * <p>
 * Алгоритм — один проход по рядам от переднего к заднему. Пока обрабатывается ряд, мы одновременно
 * (а) проверяем каждого его живого юнита по битовой маске занятых y предыдущего (стоящего перед ним) ряда и
 * (б) строим маску занятых y текущего ряда, которая на следующем шаге сама станет «прикрывающей».
 * Каждый юнит посещается ровно один раз, проверка и установка бита — O(1), поэтому итоговая сложность
 * {@code O(R + N)} = {@code O(N)}, где R — число рядов, N — число юнитов во входном списке.
 */
public class SuitableForAttackUnitsFinderImpl implements SuitableForAttackUnitsFinder {

    @Override
    public List<Unit> getSuitableUnits(List<List<Unit>> unitsByRow, boolean isLeftArmyTarget) {
        List<Unit> suitable = new ArrayList<>();
        if (unitsByRow == null || unitsByRow.isEmpty()) {
            return suitable;
        }

        int frontRow = isLeftArmyTarget ? unitsByRow.size() - 1 : 0;
        int step = isLeftArmyTarget ? -1 : 1; // обход рядов: от переднего к заднему

        // y-координаты живых юнитов ряда, стоящего прямо перед текущим (для переднего ряда — пусто)
        BitSet cover = new BitSet();
        for (int row = frontRow; row >= 0 && row < unitsByRow.size(); row += step) {
            List<Unit> units = unitsByRow.get(row);
            BitSet currentRow = new BitSet();
            for (Unit unit : units == null ? List.<Unit>of() : units) {
                if (unit == null || !unit.isAlive()) {
                    continue;
                }
                int y = unit.getyCoordinate();
                if (y < 0 || !cover.get(y)) {
                    suitable.add(unit);
                }
                if (y >= 0) {
                    currentRow.set(y);
                }
            }
            cover = currentRow;
        }
        return suitable;
    }
}
