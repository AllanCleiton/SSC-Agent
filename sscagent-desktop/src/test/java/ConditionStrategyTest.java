import com.allancleitonppma.sscagent.application.pickingStrategies.ConditionStrategy;
import com.allancleitonppma.sscagent.application.ports.StockBoxReader;
import com.allancleitonppma.sscagent.application.usecase.ImportStockBox;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.Condition;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.Expression;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.InterpretedOrder;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.PickingMap;
import com.allancleitonppma.sscagent.domain.model.entities.productEntities.StockBox;
import com.allancleitonppma.sscagent.domain.model.entities.stockEntities.Address;
import com.allancleitonppma.sscagent.domain.model.enums.ComparisonOperator;
import com.allancleitonppma.sscagent.domain.model.enums.ConditionType;
import com.allancleitonppma.sscagent.domain.model.enums.LogicalOperator;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * Subida do operador "=" na ConditionStrategy: DIAS/VAL/PRO exato
 * primeiro, depois valores crescentes, nunca abaixo, com a facilidade
 * do endereço desempatando dentro do mesmo valor. PAC = continua
 * exato, >= mantém a facilidade mandando e OR mantém o exato.
 *
 * <p>Onde entra no projeto: sscagent-desktop/src/test/java, mesmo
 * lugar dos outros testes (o desktop já tem JUnit e enxerga todos
 * os módulos). Caixa de 10 kg; peso do endereço menor = mais fácil.</p>
 */
class ConditionStrategyTest {

    // ---------- estoque fake ----------

    private static class EstoqueFake implements StockBoxReader {
        final List<StockBox> boxes = new ArrayList<>();

        EstoqueFake caixa(String palletId, int pesoEndereco, int pacotes,
                          Integer dias, LocalDate producao, LocalDate validade) {
            StockBox box = new StockBox();
            box.address = new Address(palletId, null, null, null, null, pesoEndereco);
            box.palletId = palletId;
            box.SankhyaId = 5009L;
            box.packages = pacotes;
            box.NetWeight = 10.0;
            box.daysToExpiry = dias;
            box.productionDate = producao;
            box.expirationDate = validade;
            boxes.add(box);
            return this;
        }

        @Override
        public StockBox StockBoxLoad(String idProduct) {
            return boxes.isEmpty() ? null : boxes.get(0);
        }

        @Override
        public List<StockBox> StockBoxLoadAll(String idProduct) {
            return new ArrayList<>(boxes);
        }

        @Override
        public List<StockBox> loadAllForPallet(String idPallet) {
            return boxes.stream()
                    .filter(box -> box.palletId.equals(idPallet))
                    .toList();
        }

        /**
         * @return
         * @throws IOException
         */
        @Override
        public List<StockBox> loadAllBoxes() throws IOException {
            return List.of();
        }
    }

    private static InterpretedOrder pedido(double needKg, Expression expression) {
        return new InterpretedOrder(
                "5009", needKg, "condicao", "1", "null",
                expression, null, "5009");
    }

    private static Expression simples(ConditionType type,
                                      ComparisonOperator operator, Object value) {
        return new Expression(null, List.of(new Condition(type, operator, value)));
    }

    private static PickingMap gerar(EstoqueFake estoque, InterpretedOrder order)
            throws IOException {
        return new ConditionStrategy().generated(
                order, null, new ImportStockBox(estoque));
    }

    private static List<String> paletes(PickingMap map) {
        return map.getBoxes().stream().map(box -> box.palletId).toList();
    }

    // ---------- subida do "=" ----------

    @Test
    void diasIgualPegaExatoDepoisSobeNuncaAbaixo() throws IOException {
        EstoqueFake estoque = new EstoqueFake()
                .caixa("ABAIXO-38", 1, 0, 38, null, null)
                .caixa("DIAS-41-FACIL", 1, 0, 41, null, null)
                .caixa("DIAS-39-DIFICIL", 9, 0, 39, null, null)
                .caixa("DIAS-39-MEDIO", 5, 0, 39, null, null)
                .caixa("DIAS-40", 2, 0, 40, null, null);

        PickingMap map = gerar(estoque,
                pedido(30.0, simples(ConditionType.DIAS,
                        ComparisonOperator.EQUAL, 39)));

        // 39 (fácil antes do difícil), depois 40; 38 e 41 ficam fora
        assertEquals(List.of("DIAS-39-MEDIO", "DIAS-39-DIFICIL", "DIAS-40"),
                paletes(map));
    }

    @Test
    void validadeIgualPegaExataDepoisSobe() throws IOException {
        LocalDate pedida = LocalDate.of(2027, 1, 25);
        EstoqueFake estoque = new EstoqueFake()
                .caixa("VAL-ANTES", 1, 0, null, null, pedida.minusDays(1))
                .caixa("VAL-DEPOIS-FACIL", 1, 0, null, null, pedida.plusDays(2))
                .caixa("VAL-EXATA", 9, 0, null, null, pedida)
                .caixa("VAL-SEGUINTE", 2, 0, null, null, pedida.plusDays(1));

        PickingMap map = gerar(estoque,
                pedido(20.0, simples(ConditionType.VAL,
                        ComparisonOperator.EQUAL, pedida)));

        assertEquals(List.of("VAL-EXATA", "VAL-SEGUINTE"), paletes(map));
    }

    @Test
    void producaoIgualPegaExataDepoisSobe() throws IOException {
        LocalDate pedida = LocalDate.of(2026, 12, 1);
        EstoqueFake estoque = new EstoqueFake()
                .caixa("PRO-ANTES", 1, 0, null, pedida.minusDays(1), null)
                .caixa("PRO-EXATA", 9, 0, null, pedida, null)
                .caixa("PRO-SEGUINTE", 1, 0, null, pedida.plusDays(3), null);

        PickingMap map = gerar(estoque,
                pedido(20.0, simples(ConditionType.PRO,
                        ComparisonOperator.EQUAL, pedida)));

        assertEquals(List.of("PRO-EXATA", "PRO-SEGUINTE"), paletes(map));
    }

    @Test
    void pacExatoComDiasSubindoNaExpressaoAnd() throws IOException {
        EstoqueFake estoque = new EstoqueFake()
                .caixa("PAC9-DIAS39", 1, 9, 39, null, null)
                .caixa("PAC8-DIAS40", 1, 8, 40, null, null)
                .caixa("PAC8-DIAS39", 9, 8, 39, null, null)
                .caixa("PAC8-DIAS38", 1, 8, 38, null, null);

        Expression expression = new Expression(LogicalOperator.AND, List.of(
                new Condition(ConditionType.PAC, ComparisonOperator.EQUAL, 8),
                new Condition(ConditionType.DIAS, ComparisonOperator.EQUAL, 39)));

        PickingMap map = gerar(estoque, pedido(20.0, expression));

        assertEquals(List.of("PAC8-DIAS39", "PAC8-DIAS40"), paletes(map));
    }

    // ---------- comportamento preservado ----------

    @Test
    void maiorOuIgualContinuaFacilidadeMandando() throws IOException {
        EstoqueFake estoque = new EstoqueFake()
                .caixa("DIAS-100-FACIL", 1, 0, 100, null, null)
                .caixa("DIAS-39-DIFICIL", 9, 0, 39, null, null);

        PickingMap map = gerar(estoque,
                pedido(10.0, simples(ConditionType.DIAS,
                        ComparisonOperator.GREATER_OR_EQUAL, 39)));

        assertEquals(List.of("DIAS-100-FACIL"), paletes(map));
    }

    @Test
    void pacIgualContinuaExatoSemSubir() throws IOException {
        EstoqueFake estoque = new EstoqueFake()
                .caixa("PAC9", 1, 9, null, null, null)
                .caixa("PAC8", 9, 8, null, null, null);

        PickingMap map = gerar(estoque,
                pedido(20.0, simples(ConditionType.PAC,
                        ComparisonOperator.EQUAL, 8)));

        // só a caixa C/8; a C/9 não entra para completar o peso
        assertEquals(List.of("PAC8"), paletes(map));
    }

    @Test
    void orMantemAvaliacaoExata() throws IOException {
        EstoqueFake estoque = new EstoqueFake()
                .caixa("DIAS40-PAC9", 1, 9, 40, null, null)
                .caixa("DIAS39-PAC9", 5, 9, 39, null, null)
                .caixa("DIAS10-PAC8", 9, 8, 10, null, null);

        Expression expression = new Expression(LogicalOperator.OR, List.of(
                new Condition(ConditionType.DIAS, ComparisonOperator.EQUAL, 39),
                new Condition(ConditionType.PAC, ComparisonOperator.EQUAL, 8)));

        PickingMap map = gerar(estoque, pedido(20.0, expression));

        assertFalse(paletes(map).contains("DIAS40-PAC9"));
        assertEquals(2, map.getBoxes().size());
    }
}
