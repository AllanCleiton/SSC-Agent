package com.allancleitonppma.sscagent.application.model;

import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.Condition;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.Expression;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.InterpretedOrder;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Perfil de coleta de um produto: as regras exclusivas que o usuário
 * definiu para aquele produto, no lugar das regras globais da
 * PickingConfig.
 *
 * <p>Exemplos (desenho do Allan, 13/12/2026): o 5020 usa validade mínima
 * de 1/6 no varejo e 3/6 no atacado, atacado a partir de 10% do estoque
 * ou 5 caixas, busca por caixas individuais e gatilho {@code DIAS >= 15};
 * o frango 11046 usa 1/3 e 2/3, movimentação máxima 7, troca de rua por
 * diferença de validade de 16%, atacado a partir de 10% ou 100 caixas,
 * busca por palete e gatilhos {@code PAC = 7} até {@code PAC = 11}.</p>
 *
 * <p>Cada perfil tem um {@code id} (identificador definido pela
 * interface gráfica) e uma {@code description} livre, para o usuário
 * comentar por que criou aquele perfil.</p>
 *
 * <p>Os gatilhos reaproveitam a classe {@link Condition} do domínio
 * (tipo, operador e valor). O perfil casa com um pedido quando o produto
 * é o mesmo e — conforme o modo de ativação — algum gatilho casa com
 * alguma condição da expressão do pedido, ou sempre.</p>
 *
 * <p>Não existe limiar extra de ativação (ex.: 30% do estoque): quem
 * decide atacado x varejo dentro da coleta é a regra de atacado do
 * próprio perfil ({@link #isWholesale(int, int)}). Um limiar só.</p>
 *
 * <p>Esta classe é só dado e regra: quem carrega/salva a lista de
 * perfis em JSON é o CollectionProfileLoader, no módulo
 * sscagent-infrastructure (pacote infrastructure.config). A application
 * não depende do Jackson. A classe é imutável e valida tudo no
 * construtor: valor inválido falha na criação, com mensagem clara, sem
 * fallback silencioso.</p>
 */
public final class CollectionProfile {

    /**
     * Quando o perfil entra em cena (combobox da interface gráfica):
     * só quando um gatilho casa com a condição do pedido, ou sempre
     * que o produto do pedido for o produto do perfil.
     */
    public enum ActivationMode {
        /** Ativa só se algum gatilho casar com a expressão do pedido. */
        TRIGGER_MATCHES,
        /** Ativa para todo pedido do produto, com ou sem condição. */
        ALWAYS
    }

    private final String id;
    private final String description;
    private final String product;
    private final int retailMinValidityNumerator;
    private final int retailMinValidityDenominator;
    private final int wholesaleMinValidityNumerator;
    private final int wholesaleMinValidityDenominator;
    private final int maxMovement;
    private final int dangerMarginPercent;
    private final int wholesaleMinBoxes;
    private final double wholesaleMinPercent;
    private final boolean searchByIndividualBoxes;
    private final boolean searchByPallet;
    private final ActivationMode activationMode;
    private final List<Condition> triggers;

    public CollectionProfile(
            String id,
            String description,
            String product,
            int retailMinValidityNumerator,
            int retailMinValidityDenominator,
            int wholesaleMinValidityNumerator,
            int wholesaleMinValidityDenominator,
            int maxMovement,
            int dangerMarginPercent,
            int wholesaleMinBoxes,
            double wholesaleMinPercent,
            boolean searchByIndividualBoxes,
            boolean searchByPallet,
            ActivationMode activationMode,
            List<Condition> triggers) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException(
                    "id do perfil é obrigatório, recebido: " + id);
        }
        if (product == null || product.isBlank()) {
            throw new IllegalArgumentException(
                    "product (código Sankhya) é obrigatório, recebido: " + product);
        }
        validarFracao("retailMinValidity", retailMinValidityNumerator, retailMinValidityDenominator);
        validarFracao("wholesaleMinValidity", wholesaleMinValidityNumerator, wholesaleMinValidityDenominator);
        if (maxMovement < 1) {
            throw new IllegalArgumentException(
                    "maxMovement deve ser >= 1, recebido: " + maxMovement);
        }
        if (dangerMarginPercent  < 0 || dangerMarginPercent  > 100) {
            throw new IllegalArgumentException(
                    "dangerMarginPercent  deve estar entre 0 e 100, recebido: " + dangerMarginPercent );
        }
        if (wholesaleMinBoxes < 1) {
            throw new IllegalArgumentException(
                    "wholesaleMinBoxes deve ser >= 1, recebido: " + wholesaleMinBoxes);
        }
        if (wholesaleMinPercent < 0 || wholesaleMinPercent > 100) {
            throw new IllegalArgumentException(
                    "wholesaleMinPercent deve estar entre 0 e 100, recebido: " + wholesaleMinPercent);
        }
        if (searchByIndividualBoxes == searchByPallet) {
            throw new IllegalArgumentException(
                    "perfil do produto " + product + ": exatamente um modo de busca "
                            + "deve estar marcado — buscar por caixas individuais OU "
                            + "por palete, nunca os dois ao mesmo tempo e nunca nenhum "
                            + "(searchByIndividualBoxes=" + searchByIndividualBoxes
                            + ", searchByPallet=" + searchByPallet + ")");
        }
        Objects.requireNonNull(activationMode, "activationMode");
        List<Condition> copia = triggers == null ? List.of() : List.copyOf(triggers);
        if (activationMode == ActivationMode.TRIGGER_MATCHES && copia.isEmpty()) {
            throw new IllegalArgumentException(
                    "perfil do produto " + product + ": ativação por gatilho exige "
                            + "pelo menos um gatilho (condition)");
        }
        this.id = id.trim();
        // Descrição é opcional: nula vira vazia para o JSON ficar limpo.
        this.description = description == null ? "" : description.trim();
        this.product = product.trim();
        this.retailMinValidityNumerator = retailMinValidityNumerator;
        this.retailMinValidityDenominator = retailMinValidityDenominator;
        this.wholesaleMinValidityNumerator = wholesaleMinValidityNumerator;
        this.wholesaleMinValidityDenominator = wholesaleMinValidityDenominator;
        this.maxMovement = maxMovement;
        this.dangerMarginPercent  = dangerMarginPercent ;
        this.wholesaleMinBoxes = wholesaleMinBoxes;
        this.wholesaleMinPercent = wholesaleMinPercent;
        this.searchByIndividualBoxes = searchByIndividualBoxes;
        this.searchByPallet = searchByPallet;
        this.activationMode = activationMode;
        this.triggers = copia;
    }

    private static void validarFracao(String nome, int numerador, int denominador) {
        if (denominador <= 0) {
            throw new IllegalArgumentException(
                    nome + ": denominador deve ser > 0, recebido: " + denominador);
        }
        if (numerador < 0 || numerador > denominador) {
            throw new IllegalArgumentException(
                    nome + ": numerador deve estar entre 0 e " + denominador
                            + ", recebido: " + numerador);
        }
    }

    public String getId() {
        return id;
    }

    public String getDescription() {
        return description;
    }

    public String getProduct() {
        return product;
    }

    public int getRetailMinValidityNumerator() {
        return retailMinValidityNumerator;
    }

    public int getRetailMinValidityDenominator() {
        return retailMinValidityDenominator;
    }

    public int getWholesaleMinValidityNumerator() {
        return wholesaleMinValidityNumerator;
    }

    public int getWholesaleMinValidityDenominator() {
        return wholesaleMinValidityDenominator;
    }

    public int getMaxMovement() {
        return maxMovement;
    }

    public int getDangerMarginPercent () {
        return dangerMarginPercent ;
    }

    public int getWholesaleMinBoxes() {
        return wholesaleMinBoxes;
    }

    public double getWholesaleMinPercent() {
        return wholesaleMinPercent;
    }

    public boolean isSearchByIndividualBoxes() {
        return searchByIndividualBoxes;
    }

    public boolean isSearchByPallet() {
        return searchByPallet;
    }

    public ActivationMode getActivationMode() {
        return activationMode;
    }

    public List<Condition> getTriggers() {
        return triggers;
    }

    /**
     * O perfil casa com o pedido? Produto igual e — no modo
     * {@link ActivationMode#ALWAYS} — sempre; no modo
     * {@link ActivationMode#TRIGGER_MATCHES}, algum gatilho precisa
     * casar com alguma condição da expressão do pedido (mesmo tipo,
     * mesmo operador e mesmo valor). Pedido sem expressão só casa no
     * modo ALWAYS.
     */
    public boolean matches(InterpretedOrder order) {
        if (order == null || order.getProduct() == null
                || !product.equals(order.getProduct().trim())) {
            return false;
        }
        if (activationMode == ActivationMode.ALWAYS) {
            return true;
        }
        Expression expression = order.getExpression();
        if (expression == null || expression.getConditions() == null) {
            return false;
        }
        for (Condition trigger : triggers) {
            for (Condition condition : expression.getConditions()) {
                if (mesmaCondition(trigger, condition)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean mesmaCondition(Condition a, Condition b) {
        return a != null && b != null
                && a.getType() == b.getType()
                && a.getOperator() == b.getOperator()
                && valoresIguais(a.getValue(), b.getValue());
    }

    private static boolean valoresIguais(Object a, Object b) {
        if (Objects.equals(a, b)) {
            return true;
        }
        if (a instanceof Number na && b instanceof Number nb) {
            return new BigDecimal(na.toString()).compareTo(new BigDecimal(nb.toString())) == 0;
        }
        return a != null && b != null && a.toString().equals(b.toString());
    }

    /**
     * Validade mínima do varejo em dias, pela fração do perfil:
     * floor(DiasProd * numerador / denominador).
     * Ex.: 5020, 1/6 de 90 -> 15 dias; 11046, 1/3 de 365 -> 121 dias.
     */
    public int retailMinValidityDays(int daysProd) {
        return (daysProd * retailMinValidityNumerator) / retailMinValidityDenominator;
    }

    /**
     * Validade mínima do atacado em dias, pela fração do perfil:
     * floor(DiasProd * numerador / denominador).
     * Ex.: 5020, 3/6 de 90 -> 45 dias; 11046, 2/3 de 365 -> 243 dias.
     */
    public int wholesaleMinValidityDays(int daysProd) {
        return (daysProd * wholesaleMinValidityNumerator) / wholesaleMinValidityDenominator;
    }

    /**
     * Limite da zona de perigo em dias: mínimo de atacado mais
     * dangerMarginPercent sobre ele. Palete elegível até esse limite
     * é buscado independente da movimentação.
     * Ex.: mínimo 243, margem 10% -> perigo até 267 dias.
     */

    public long dangerLimitDays(long minimumDays) {

        return minimumDays + (minimumDays * dangerMarginPercent) / 100;

    }

    /**
     * Classificação atacado x varejo pela regra do perfil: true se a
     * quantidade pedida for >= wholesaleMinBoxes caixas OU >=
     * wholesaleMinPercent % do estoque do produto.
     * Ex.: 5020 com 5 caixas pedidas já é atacado.
     */
    public boolean isWholesale(int boxesRequested, int stockBoxes) {
        if (boxesRequested >= wholesaleMinBoxes) {
            return true;
        }
        if (stockBoxes <= 0) {
            return false;
        }
        return boxesRequested * 100.0 >= wholesaleMinPercent * stockBoxes;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof CollectionProfile other)) {
            return false;
        }
        if (triggers.size() != other.triggers.size()) {
            return false;
        }
        for (int i = 0; i < triggers.size(); i++) {
            if (!mesmaCondition(triggers.get(i), other.triggers.get(i))) {
                return false;
            }
        }
        return id.equals(other.id)
                && description.equals(other.description)
                && product.equals(other.product)
                && retailMinValidityNumerator == other.retailMinValidityNumerator
                && retailMinValidityDenominator == other.retailMinValidityDenominator
                && wholesaleMinValidityNumerator == other.wholesaleMinValidityNumerator
                && wholesaleMinValidityDenominator == other.wholesaleMinValidityDenominator
                && maxMovement == other.maxMovement
                && dangerMarginPercent  == other.dangerMarginPercent
                && wholesaleMinBoxes == other.wholesaleMinBoxes
                && Double.compare(wholesaleMinPercent, other.wholesaleMinPercent) == 0
                && searchByIndividualBoxes == other.searchByIndividualBoxes
                && searchByPallet == other.searchByPallet
                && activationMode == other.activationMode;
    }

    @Override
    public int hashCode() {
        List<Object> partes = new ArrayList<>(List.of(id, description, product,
                retailMinValidityNumerator, retailMinValidityDenominator,
                wholesaleMinValidityNumerator, wholesaleMinValidityDenominator,
                maxMovement, dangerMarginPercent , wholesaleMinBoxes,
                wholesaleMinPercent, searchByIndividualBoxes, searchByPallet,
                activationMode));
        for (Condition trigger : triggers) {
            partes.add(trigger.getType());
            partes.add(trigger.getOperator());
            partes.add(String.valueOf(trigger.getValue()));
        }
        return Objects.hash(partes.toArray());
    }

    @Override
    public String toString() {
        StringBuilder gatilhos = new StringBuilder();
        for (Condition trigger : triggers) {
            if (!gatilhos.isEmpty()) {
                gatilhos.append(", ");
            }
            gatilhos.append(trigger.getType()).append(' ')
                    .append(trigger.getOperator().getSymbol()).append(' ')
                    .append(trigger.getValue());
        }
        return "CollectionProfile{id=" + id
                + ", description=" + description
                + ", product=" + product
                + ", retailMinValidity=" + retailMinValidityNumerator
                + "/" + retailMinValidityDenominator
                + ", wholesaleMinValidity=" + wholesaleMinValidityNumerator
                + "/" + wholesaleMinValidityDenominator
                + ", maxMovement=" + maxMovement
                + ", dangerMarginPercent =" + dangerMarginPercent
                + ", wholesaleRule=" + wholesaleMinPercent + "% ou "
                + wholesaleMinBoxes + " cx"
                + ", searchByIndividualBoxes=" + searchByIndividualBoxes
                + ", searchByPallet=" + searchByPallet
                + ", activationMode=" + activationMode
                + ", triggers=[" + gatilhos + "]}";
    }
}
