package com.allancleitonppma.sscagent.application.pickingStrategies;


import com.allancleitonppma.sscagent.application.usecase.ImportPallet;
import com.allancleitonppma.sscagent.application.usecase.ImportStockBox;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.Condition;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.Expression;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.InterpretedOrder;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.PickingMap;
import com.allancleitonppma.sscagent.domain.model.entities.productEntities.StockBox;
import com.allancleitonppma.sscagent.domain.model.entities.stockEntities.Pallet;
import com.allancleitonppma.sscagent.domain.model.enums.ComparisonOperator;
import com.allancleitonppma.sscagent.domain.model.enums.ConditionType;
import com.allancleitonppma.sscagent.domain.model.enums.LogicalOperator;

import java.io.IOException;
import java.time.LocalDate;
import java.util.*;

/**
 * Estratégia de coleta responsável por localizar caixas de estoque que atendam
 * às condições definidas em um pedido interpretado.
 *
 * <p>A estratégia avalia as condições individualmente sobre as caixas de estoque
 * e utiliza o pallet como unidade de agrupamento para priorizar a concentração
 * física da coleta. Quando um pallet é considerado candidato, suas caixas são
 * exploradas para identificar aquelas que atendem à condição do pedido.</p>
 *
 * <p>A avaliação suporta condições lógicas {@code AND} e {@code OR}, além de
 * expressões contendo uma única condição lógica. Os valores avaliados podem
 * representar quantidade de pacotes, dias para vencimento e datas de produção
 * ou validade.</p>
 *
 * <p>Exceção do operador {@code =} para {@code DIAS}, {@code VAL} e
 * {@code PRO} em expressão simples ou {@code AND}: o valor exato é coletado
 * primeiro; se acabar antes de atingir a necessidade, a coleta sobe para os
 * próximos valores crescentes, nunca abaixo do pedido. Dentro do mesmo
 * valor, a facilidade do endereço desempata. {@code PAC =} continua exato,
 * assim como {@code >=} e os demais operadores, e expressão {@code OR}
 * mantém a avaliação exata de sempre.</p>
 *
 * @author Allan
 * @version 1.0
 * @implNote Encontra conjuntos de StockBoxes, agrupados por pallet, que atendem
 * a uma condição, priorizando a concentração física da coleta.
 */
public class ConditionStrategy implements PickingStrategy {


    /**
     * Gera um mapa de coleta para o pedido informado utilizando a estratégia
     * baseada em condições.
     *
     * @param order            pedido interpretado contendo o produto, quantidade necessária
     *                         e expressão de condição a ser avaliada
     * @param importPallet     serviço utilizado para acesso aos dados dos pallets
     * @param importStockBox   serviço utilizado para acesso às caixas de estoque
     * @return                 mapa de coleta contendo as caixas selecionadas para atender ao pedido
     * @throws IOException     caso ocorra um erro durante a leitura dos dados de estoque
     */
    @Override
    public PickingMap generated(InterpretedOrder order,ImportPallet importPallet, ImportStockBox importStockBox) throws IOException {

        return  processedOrder(order, importPallet, importStockBox);

    }

    /**
     * Processa o pedido e identifica as caixas de estoque que devem compor
     * o mapa de coleta.
     *
     * <p>As caixas são inicialmente ordenadas por endereço para favorecer
     * uma análise organizada da localização física. Cada pallet é analisado
     * apenas uma vez. Quando uma caixa atende à expressão definida no pedido,
     * seu pallet passa a ser considerado candidato e todas as suas caixas
     * são posteriormente avaliadas.</p>
     *
     * <p>A seleção é encerrada assim que a quantidade de peso líquido acumulada
     * atingir ou ultrapassar a necessidade definida pelo pedido.</p>
     *
     * @param order            pedido interpretado contendo o produto e a quantidade necessária
     * @param importPallet     serviço utilizado para acesso aos dados dos pallets
     * @param importStockBox   serviço utilizado para carregar as caixas de estoque
     * @return                 mapa de coleta contendo as caixas selecionadas
     * @throws IOException     caso ocorra um erro durante a leitura dos dados de estoque
     */
    public PickingMap processedOrder(
            InterpretedOrder order,
            ImportPallet importPallet,
            ImportStockBox importStockBox
    ) throws IOException {

        PickingMap pickingMap = new PickingMap();
        pickingMap.getOrders().add(order);
        double quantityRequired = 0.0;

        Set<String> processedPallets = new HashSet<>();
        List<StockBox> stockBoxes =
                new ArrayList<>(importStockBox.StockBoxLoadAll(order.getProduct()));

        // DIAS/VAL/PRO com "=": exato primeiro, depois subindo, nunca
        // abaixo; facilidade do endereço desempata dentro do mesmo valor.
        if (hasAscendingEqual(order.getExpression())) {
            return processedOrderAscending(order, pickingMap, stockBoxes);
        }

        stockBoxes.sort(Comparator.comparing(StockBox::getAddress));

        for (StockBox box : stockBoxes) {

            // Esse pallet já foi analisado anteriormente
            if (processedPallets.contains(box.palletId)) {
                continue;
            }

            // Essa caixa não atende à condição.
            // Portanto, seu pallet não é candidato.
            if (!evaluate(order.getExpression(), box) ) {
                continue;
            }

            processedPallets.add(box.palletId);

            // Encontramos um pallet candidato.
            // Agora exploramos o pallet inteiro.
            for (StockBox palletBox : importStockBox.loadAllForPallet(box.palletId)) {

                if (!evaluate(order.getExpression(), palletBox)) {
                    continue;
                }
                if(palletBox.SankhyaId.equals(box.SankhyaId)) {
                    quantityRequired += palletBox.getNetWeight();
                    pickingMap.getBoxes().add(palletBox);
                }


                if (quantityRequired >= order.getNeed()) {
                    return pickingMap;
                }
            }
        }

        return pickingMap;
    }

    /**
     * Coleta com subida do operador {@code =} para {@code DIAS},
     * {@code VAL} e {@code PRO}: só entram caixas com valor igual ou
     * maior que o pedido nas condições de subida e que atendam às
     * demais condições da expressão exatamente como escritas (ex.:
     * {@code PAC = 8 && DIAS = 39} mantém o PAC exato e sobe nos dias).
     * A ordem de coleta é o valor crescente; dentro do mesmo valor,
     * o endereço mais fácil primeiro. Acumula peso líquido até atingir
     * ou ultrapassar a necessidade.
     */
    private PickingMap processedOrderAscending(
            InterpretedOrder order,
            PickingMap pickingMap,
            List<StockBox> stockBoxes
    ) {
        List<Condition> ascending = new ArrayList<>();
        for (Condition condition : order.getExpression().getConditions()) {
            if (isAscendingEqual(condition)) {
                ascending.add(condition);
            }
        }

        List<StockBox> candidates = new ArrayList<>();
        for (StockBox box : stockBoxes) {
            if (evaluateAscending(order.getExpression(), box)) {
                candidates.add(box);
            }
        }

        candidates.sort((first, second) -> {
            for (Condition condition : ascending) {
                int byValue = compareActualValues(
                        getValue(condition.getType(), first),
                        getValue(condition.getType(), second));
                if (byValue != 0) {
                    return byValue;
                }
            }
            return compareAddressEase(first, second);
        });

        double quantityRequired = 0.0;
        for (StockBox box : candidates) {
            pickingMap.getBoxes().add(box);
            quantityRequired += box.getNetWeight() == null ? 0.0 : box.getNetWeight();
            if (quantityRequired >= order.getNeed()) {
                break;
            }
        }

        return pickingMap;
    }

    /**
     * A subida vale para expressão simples ou {@code AND} contendo
     * {@code DIAS =}, {@code VAL =} ou {@code PRO =}. Expressão
     * {@code OR} mantém a avaliação exata de sempre, para não mudar
     * o sentido dos ramos da expressão.
     */
    private boolean hasAscendingEqual(Expression expression) {
        if (expression == null
                || expression.getOperator() == LogicalOperator.OR) {
            return false;
        }
        for (Condition condition : expression.getConditions()) {
            if (isAscendingEqual(condition)) {
                return true;
            }
        }
        return false;
    }

    private boolean isAscendingEqual(Condition condition) {
        return condition.getOperator() == ComparisonOperator.EQUAL
                && condition.getType() != ConditionType.PAC;
    }

    /**
     * Avalia a expressão no caminho da subida: condição de subida
     * aceita valor igual ou maior que o pedido (nunca abaixo); as
     * demais condições são avaliadas exatamente como escritas.
     */
    private boolean evaluateAscending(Expression expression, StockBox stockBox) {
        for (Condition condition : expression.getConditions()) {
            if (isAscendingEqual(condition)) {
                Object actual = getValue(condition.getType(), stockBox);
                if (actual == null
                        || compareActualValues(actual, condition.getValue()) < 0) {
                    return false;
                }
            } else if (!atomEvaluate(
                    condition.getType(),
                    stockBox,
                    condition.getOperator(),
                    condition.getValue())) {
                return false;
            }
        }
        return true;
    }

    /**
     * Compara dois valores de condição ({@link Integer} ou
     * {@link LocalDate}); valor ausente vai para o fim.
     */
    private int compareActualValues(Object first, Object second) {
        if (first == null && second == null) {
            return 0;
        }
        if (first == null) {
            return 1;
        }
        if (second == null) {
            return -1;
        }
        if (first instanceof LocalDate && second instanceof LocalDate) {
            return ((LocalDate) first).compareTo((LocalDate) second);
        }
        if (first instanceof Integer && second instanceof Integer) {
            return Integer.compare((Integer) first, (Integer) second);
        }
        return 0;
    }

    /**
     * Desempate pela facilidade do endereço: menor peso da posição
     * primeiro, igual à ordenação natural do {@code Address}. Caixa
     * sem endereço ou sem peso vai para o fim.
     */
    private int compareAddressEase(StockBox first, StockBox second) {
        Integer firstPeso = first.getAddress() == null
                ? null : first.getAddress().getPeso();
        Integer secondPeso = second.getAddress() == null
                ? null : second.getAddress().getPeso();
        if (firstPeso == null && secondPeso == null) {
            return 0;
        }
        if (firstPeso == null) {
            return 1;
        }
        if (secondPeso == null) {
            return -1;
        }
        return Integer.compare(firstPeso, secondPeso);
    }


    /**
     * Avalia uma expressão lógica sobre uma caixa de estoque.
     *
     * <p>Quando a expressão utiliza {@code AND}, todas as condições precisam
     * ser satisfeitas. Quando utiliza {@code OR}, pelo menos uma condição
     * precisa ser satisfeita. Caso o operador lógico seja {@code null},
     * as condições são tratadas como uma avaliação conjunta.</p>
     *
     * @param expression   expressão contendo as condições que devem ser avaliadas
     * @param stockBox     caixa de estoque sobre a qual a expressão será aplicada
     * @return             {@code true} quando a caixa atende à expressão; caso contrário,
     *                     {@code false}
     */
    private boolean evaluate(
            Expression expression,
            StockBox stockBox
    ) {

        if (expression.getOperator() == LogicalOperator.AND) {

            for (Condition condition : expression.getConditions()) {

                boolean result = atomEvaluate(
                        condition.getType(),
                        stockBox,
                        condition.getOperator(),
                        condition.getValue()
                );

                if (!result) {
                    return false;
                }
            }

            return true;
        }

        if (expression.getOperator() == LogicalOperator.OR) {

            for (Condition condition : expression.getConditions()) {

                boolean result = atomEvaluate(
                        condition.getType(),
                        stockBox,
                        condition.getOperator(),
                        condition.getValue()
                );

                if (result) {
                    return true;
                }
            }

            return false;
        }

        if (expression.getOperator() == null) {

            for (Condition condition : expression.getConditions()) {

                boolean result = atomEvaluate(
                        condition.getType(),
                        stockBox,
                        condition.getOperator(),
                        condition.getValue()
                );

                if (!result) {
                    return false;
                }
            }

            return true;
        }

        return false;
    }

    /**
     * Avalia uma condição atômica de uma expressão sobre uma caixa de estoque.
     *
     * <p>O métodoo obtém o valor atual da caixa correspondente ao tipo da condição
     * e posteriormente realiza a comparação utilizando o operador informado.</p>
     *
     * @param variable        tipo da informação que deve ser obtida da caixa de estoque
     * @param stockBox        caixa de estoque que será avaliada
     * @param operator        operador de comparação a ser utilizado
     * @param expectedValue   valor esperado definido pela condição
     * @return                {@code true} quando o valor atual atende à condição;
     *                        caso contrário, {@code false}
     */
    private boolean atomEvaluate(ConditionType variable, StockBox stockBox, ComparisonOperator operator, Object expectedValue) {

        Object actualValue = getValue(variable, stockBox);

        return compare(actualValue, operator, expectedValue);
    }

    /**
     * Obtém da caixa de estoque o valor correspondente ao tipo de condição.
     *
     * <p>Os tipos suportados são quantidade de pacotes ({@code PAC}),
     * dias para vencimento ({@code DIAS}), data de produção ({@code PRO})
     * e data de validade ({@code VAL}).</p>
     *
     * @param variable   tipo de condição que determina qual atributo será consultado
     * @param stockBox   caixa de estoque da qual o valor será obtido
     * @return           valor atual correspondente ao tipo de condição informado
     */
    private Object getValue(ConditionType variable, StockBox stockBox) {

        return switch (variable) {

            case ConditionType.PAC -> stockBox.packages;
            case ConditionType.DIAS -> stockBox.getDaysToExpiry();
            case ConditionType.PRO -> stockBox.productionDate;
            case ConditionType.VAL -> stockBox.expirationDate;
        };
    }

    /**
     * Compara um valor atual com um valor esperado utilizando o operador
     * de comparação informado.
     *
     * <p>Para valores do tipo {@link LocalDate}, as comparações são realizadas
     * utilizando os métodos específicos da classe. Para valores inteiros,
     * são utilizadas as operações numéricas correspondentes.</p>
     *
     * @param actual     valor atual obtido da caixa de estoque
     * @param operator   operador que define como a comparação deve ser realizada
     * @param expected   valor esperado definido na condição
     * @return           {@code true} quando a comparação é satisfeita; caso contrário,
     *                   {@code false}
     */
    private boolean compare(
            Object actual,
            ComparisonOperator operator,
            Object expected
    ) {

        switch (operator) {

            case GREATER_THAN -> {
                if(actual instanceof LocalDate){
                    LocalDate actualAux = (LocalDate) actual;
                    LocalDate expectedAux = (LocalDate) expected;
                    return actualAux.isAfter(expectedAux);
                }

                if(actual instanceof Integer){
                    Integer actualAux = (Integer) actual;
                    Integer expecterAux = (Integer) expected;
                    return actualAux > expecterAux;
                }
            }

            case LESS_THAN -> {
                if(actual instanceof LocalDate){
                    LocalDate actualAux = (LocalDate) actual;
                    LocalDate expectedAux = (LocalDate) expected;
                    return actualAux.isBefore(expectedAux);
                }

                if(actual instanceof Integer){
                    Integer actualAux = (Integer) actual;
                    Integer expecterAux = (Integer) expected;
                    return actualAux < expecterAux;
                }
            }

            case GREATER_OR_EQUAL -> {
                if (actual instanceof LocalDate) {
                    LocalDate actualAux = (LocalDate) actual;
                    LocalDate expectedAux = (LocalDate) expected;

                    if (actualAux.isAfter(expectedAux) || actualAux.isEqual(expectedAux)){
                        return true;
                    }
                }

                if(actual instanceof Integer){
                    Integer actualAux = (Integer) actual;
                    Integer expecterAux = (Integer) expected;
                    return actualAux >= expecterAux;

                }

            }
            case LESS_OR_EQUAL -> {
                if (actual instanceof LocalDate) {
                    LocalDate actualAux = (LocalDate) actual;
                    LocalDate expectedAux = (LocalDate) expected;

                    if (actualAux.isBefore(expectedAux) || actualAux.isEqual(expectedAux)){
                        return true;
                    }
                }


                if(actual instanceof Integer){
                    Integer actualAux = (Integer) actual;
                    Integer expecterAux = (Integer) expected;
                    return actualAux <= expecterAux;

                }

            }
            case EQUAL -> {
                if (actual instanceof LocalDate) {
                    LocalDate actualAux = (LocalDate) actual;
                    LocalDate expectedAux = (LocalDate) expected;
                    return actualAux.isEqual(expectedAux);
                }


                if(actual instanceof Integer){
                    Integer actualAux = (Integer) actual;
                    Integer expecterAux = (Integer) expected;
                    return actualAux.equals(expecterAux);

                }
            }

            case NOT_EQUAL ->{
                if(actual instanceof LocalDate){
                    LocalDate actualAux = (LocalDate) actual;
                    LocalDate expectedAux = (LocalDate) expected;
                    return !actualAux.isEqual(expectedAux);
                }


                if(actual instanceof Integer){
                    Integer actualAux = (Integer) actual;
                    Integer expecterAux = (Integer) expected;
                    return !actualAux.equals(expecterAux);

                }
            }
        };

        return false;
    }

    public boolean matches(Expression expression, StockBox stockBox) {
        if (expression == null || stockBox == null) {
            return false;
        }
        return hasAscendingEqual(expression)
                ? evaluateAscending(expression, stockBox)
                : evaluate(expression, stockBox);
    }

    public boolean matchesExact(Expression expression, StockBox stockBox) {
        if (expression == null || stockBox == null) {
            return false;
        }
        return evaluate(expression, stockBox);
    }
}
