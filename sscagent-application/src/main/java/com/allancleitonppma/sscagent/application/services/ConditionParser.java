package com.allancleitonppma.sscagent.application.services;


import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.*;
import com.allancleitonppma.sscagent.domain.model.enums.ComparisonOperator;
import com.allancleitonppma.sscagent.domain.model.enums.ConditionType;
import com.allancleitonppma.sscagent.domain.model.enums.LogicalOperator;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Responsável por interpretar expressões de condições utilizadas pelo SSCAGENT,
 * convertendo sua representação textual em uma estrutura de objetos de domínio.
 *
 * <p>O parser interpreta condições compostas por um tipo de condição, um operador
 * de comparação e um valor esperado, podendo também combinar múltiplas condições
 * através dos operadores lógicos {@code &&} (AND) ou {@code ||} (OR).</p>
 *
 * <p>Na versão 1.0, uma expressão não pode misturar os operadores lógicos
 * {@code &&} e {@code ||}. Valores dos tipos {@code PAC} e {@code DIAS} são
 * interpretados como números inteiros, enquanto {@code PRO} e {@code VAL}
 * são interpretados como datas no formato {@code dd/MM/yyyy}.</p>
 *
 * @author   Allan cleiton melo de oliveira da penha
 * @version  1.0
 */
public class ConditionParser {

    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy");


    /**
     * Interpreta uma expressão textual e a converte em uma {@link Expression}.
     *
     * <p>A expressão pode conter uma única condição ou múltiplas condições
     * conectadas por {@code &&} ou {@code ||}. Na versão 1.0, os dois operadores
     * lógicos não podem ser utilizados simultaneamente na mesma expressão.</p>
     *
     * <p>Exemplos de expressões válidas:</p>
     * <ul>
     *     <li>{@code PAC = 9}</li>
     *     <li>{@code DIAS >= 90}</li>
     *     <li>{@code PAC = 9 && DIAS >= 90}</li>
     *     <li>{@code PAC = 9 || PAC = 12}</li>
     *     <li>{@code VAL >= 01/01/2027}</li>
     * </ul>
     *
     * @param text                     expressão textual que será interpretada
     * @return                         expressão contendo as condições e o operador lógico identificado
     * @throws IllegalArgumentException caso a expressão seja vazia, contenha
     *                                 operadores lógicos misturados, possua condições inválidas ou
     *                                 apresente valores incompatíveis com seus respectivos tipos
     */
    public Expression parse(String text) {

        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException(
                    "A condição não pode ser vazia."
            );
        }

        String condition = text.trim();

        boolean hasAnd = condition.contains("&&");
        boolean hasOr = condition.contains("||");

        /*
         * V1:
         * Não permitimos misturar && e ||.
         */
        if (hasAnd && hasOr) {
            throw new IllegalArgumentException(
                    "A V1 não permite misturar && e || na mesma expressão."
            );
        }

        LogicalOperator logicalOperator = null;

        if (hasAnd) {
            logicalOperator = LogicalOperator.AND;
        } else if (hasOr) {
            logicalOperator = LogicalOperator.OR;
        }

        String separator = logicalOperator == LogicalOperator.AND
                ? "&&"
                : logicalOperator == LogicalOperator.OR
                ? "\\|\\|"
                : null;

        String[] parts;

        if (separator != null) {
            parts = condition.split("\\s*" + separator + "\\s*");
        } else {
            parts = new String[]{condition};
        }

        List<Condition> conditions = new ArrayList<>();

        for (String part : parts) {
            conditions.add(parseCondition(part));
        }

        /*
         * Se existe conectivo, precisamos ter pelo menos
         * duas condições.
         */
        if (logicalOperator != null && conditions.size() < 2) {
            throw new IllegalArgumentException(
                    "Uma expressão lógica precisa possuir pelo menos duas condições."
            );
        }

        return new Expression(
                logicalOperator,
                conditions
        );
    }

    /**
     * Interpreta uma condição individual da expressão.
     *
     * <p>Uma condição é composta por um tipo, um operador de comparação
     * e um valor. O métodoo identifica o operador presente no texto,
     * interpreta o tipo e converte o valor para o tipo correspondente.</p>
     *
     * @param text                     condição textual que será interpretada
     * @return                         objeto {@link Condition} representando a condição informada
     * @throws IllegalArgumentException caso a condição não possua uma estrutura
     *                                 válida ou não contenha um valor
     */
    private Condition parseCondition(String text) {

        String condition = text.trim();

        String[] operators = {
                ">=",
                "<=",
                "!=",
                "=",
                ">",
                "<"
        };

        for (String operatorSymbol : operators) {

            int index = condition.indexOf(operatorSymbol);

            if (index > 0) {

                String typeText =
                        condition.substring(0, index).trim();

                String valueText =
                        condition.substring(
                                index + operatorSymbol.length()
                        ).trim();

                if (valueText.isBlank()) {
                    throw new IllegalArgumentException(
                            "Valor da condição não informado: " + condition
                    );
                }

                ConditionType type = parseType(typeText);

                ComparisonOperator operator =
                        parseOperator(operatorSymbol);

                Object value =
                        parseValue(type, valueText);

                return new Condition(
                        type,
                        operator,
                        value
                );
            }
        }

        throw new IllegalArgumentException(
                "Condição inválida: " + condition
        );
    }

    /**
     * Converte a representação textual de um tipo de condição para
     * seu respectivo {@link ConditionType}.
     *
     * <p>A comparação do tipo é realizada ignorando diferenças entre
     * letras maiúsculas e minúsculas.</p>
     *
     * @param value                    representação textual do tipo de condição
     * @return                         tipo de condição correspondente
     * @throws IllegalArgumentException caso o tipo informado não exista
     */
    private ConditionType parseType(String value) {

        try {
            return ConditionType.valueOf(
                    value.toUpperCase()
            );

        } catch (IllegalArgumentException exception) {

            throw new IllegalArgumentException(
                    "Tipo de condição desconhecido: " + value
            );
        }
    }


    /**
     * Converte um operador textual para seu respectivo
     * {@link ComparisonOperator}.
     *
     * @param value                    representação textual do operador
     * @return                         operador de comparação correspondente
     * @throws IllegalArgumentException caso o operador informado não seja
     *                                 suportado pelo parser
     */
    private ComparisonOperator parseOperator(String value) {

        return switch (value) {

            case ">" -> ComparisonOperator.GREATER_THAN;
            case "<" -> ComparisonOperator.LESS_THAN;
            case ">=" -> ComparisonOperator.GREATER_OR_EQUAL;
            case "<=" -> ComparisonOperator.LESS_OR_EQUAL;
            case "=" -> ComparisonOperator.EQUAL;
            case "!=" -> ComparisonOperator.NOT_EQUAL;

            default -> throw new IllegalArgumentException(
                    "Operador desconhecido: " + value
            );
        };
    }

    /**
     * Converte o valor textual para o tipo correspondente à condição.
     *
     * <p>Condições {@code PAC} e {@code DIAS} são convertidas para
     * {@link Integer}, enquanto condições {@code PRO} e {@code VAL}
     * são convertidas para {@link LocalDate}.</p>
     *
     * @param type                     tipo da condição que determina como o valor será interpretado
     * @param value                    valor textual que será convertido
     * @return                         valor convertido para o tipo correspondente
     * @throws IllegalArgumentException caso o valor não seja compatível
     *                                 com o tipo da condição
     */
    private Object parseValue(
            ConditionType type,
            String value
    ) {

        return switch (type) {

            case PAC, DIAS ->
                    parseInteger(value, type);

            case PRO, VAL ->
                    parseDate(value, type);
        };
    }


    /**
     * Converte um valor textual para {@link Integer}.
     *
     * <p>Este métodoo é utilizado pelas condições que trabalham com
     * valores numéricos inteiros.</p>
     *
     * @param value                    valor textual que será convertido
     * @param type                     tipo da condição associada ao valor
     * @return                         valor convertido para {@link Integer}
     * @throws IllegalArgumentException caso o valor não represente
     *                                 um número inteiro válido
     */
    private Integer parseInteger(
            String value,
            ConditionType type
    ) {

        try {
            return Integer.valueOf(value);

        } catch (NumberFormatException exception) {

            throw new IllegalArgumentException(
                    "O tipo " + type +
                            " espera um valor inteiro: " + value
            );
        }
    }


    /**
     * Converte um valor textual para {@link LocalDate} utilizando
     * o formato definido pelo parser.
     *
     * @param value                    valor textual da data
     * @param type                     tipo da condição associada à data
     * @return                         data convertida para {@link LocalDate}
     * @throws IllegalArgumentException caso o valor não represente
     *                                 uma data válida no formato {@code dd/MM/yyyy}
     */
    private LocalDate parseDate(
            String value,
            ConditionType type
    ) {

        try {
            return LocalDate.parse(
                    value,
                    DATE_FORMAT
            );

        } catch (Exception exception) {

            throw new IllegalArgumentException(
                    "O tipo " + type +
                            " espera uma data no formato dd/MM/yyyy: "
                            + value
            );
        }
    }
}