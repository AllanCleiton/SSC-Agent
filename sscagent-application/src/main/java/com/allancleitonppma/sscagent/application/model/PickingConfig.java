package com.allancleitonppma.sscagent.application.model;


import java.util.Objects;

/**
 * Configuração das regras de picking.
 *
 * Todas as regras numéricas do sistema vivem aqui — nenhuma estratégia
 * guarda número de regra embutido no código. Quem muda uma regra edita o
 * arquivo picking-config.json (nos resources do módulo
 * sscagent-infrastructure, pasta configurations/) e reinicia o sistema;
 * nenhuma classe precisa ser recompilada.
 *
 * Esta classe é só dado e regra: quem carrega/salva o JSON é o
 * PickingConfigLoader, no módulo sscagent-infrastructure
 * (pacote infrastructure.config). A application não depende do Jackson.
 *
 * Regras cobertas (valores do arquivo de exemplo, que são os valores em
 * uso hoje — o arquivo é a fonte da verdade, não este Javadoc):
 *   - maxMovement: regra dos 7 — só pega o palete se precisar movimentar
 *     menos que esse número de paletes na frente dele.
 *   - streetChangePercent: troca de rua só por palete pelo menos esse
 *     percentual mais velho que o mais velho da rua base.
 *   - wholesaleMinBoxes / wholesaleMinPercent: pedido é atacado se pedir
 *     pelo menos wholesaleMinBoxes caixas OU pelo menos
 *     wholesaleMinPercent % do estoque do produto.
 *   - retailMinValidityNumerator / retailMinValidityDenominator e
 *     wholesaleMinValidityNumerator / wholesaleMinValidityDenominator:
 *     validade mínima como fração dos Dias Prod (1/3 no varejo, 2/3 no
 *     atacado). Guardada como fração para o cálculo
 *     floor(DiasProd * numerador / denominador) ser exato.
 *
 * A classe é imutável e valida tudo no construtor: valor fora do
 * permitido falha na criação, com mensagem clara, em vez de o sistema
 * rodar com regra errada. Não existe fallback silencioso para valores
 * embutidos: se o arquivo não existir ou estiver inválido, o loader
 * lança exceção.
 */
public final class PickingConfig {

    private final int maxMovement;
    private final int streetChangePercent;
    private final int wholesaleMinBoxes;
    private final double wholesaleMinPercent;
    private final int retailMinValidityNumerator;
    private final int retailMinValidityDenominator;
    private final int wholesaleMinValidityNumerator;
    private final int wholesaleMinValidityDenominator;

    public PickingConfig(
            int maxMovement,
            int streetChangePercent,
            int wholesaleMinBoxes,
            double wholesaleMinPercent,
            int retailMinValidityNumerator,
            int retailMinValidityDenominator,
            int wholesaleMinValidityNumerator,
            int wholesaleMinValidityDenominator) {
        if (maxMovement < 1) {
            throw new IllegalArgumentException(
                    "maxMovement deve ser >= 1, recebido: " + maxMovement);
        }
        if (streetChangePercent < 0 || streetChangePercent > 100) {
            throw new IllegalArgumentException(
                    "streetChangePercent deve estar entre 0 e 100, recebido: " + streetChangePercent);
        }
        if (wholesaleMinBoxes < 1) {
            throw new IllegalArgumentException(
                    "wholesaleMinBoxes deve ser >= 1, recebido: " + wholesaleMinBoxes);
        }
        if (wholesaleMinPercent < 0 || wholesaleMinPercent > 100) {
            throw new IllegalArgumentException(
                    "wholesaleMinPercent deve estar entre 0 e 100, recebido: " + wholesaleMinPercent);
        }
        validarFracao("retailMinValidity", retailMinValidityNumerator, retailMinValidityDenominator);
        validarFracao("wholesaleMinValidity", wholesaleMinValidityNumerator, wholesaleMinValidityDenominator);
        this.maxMovement = maxMovement;
        this.streetChangePercent = streetChangePercent;
        this.wholesaleMinBoxes = wholesaleMinBoxes;
        this.wholesaleMinPercent = wholesaleMinPercent;
        this.retailMinValidityNumerator = retailMinValidityNumerator;
        this.retailMinValidityDenominator = retailMinValidityDenominator;
        this.wholesaleMinValidityNumerator = wholesaleMinValidityNumerator;
        this.wholesaleMinValidityDenominator = wholesaleMinValidityDenominator;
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

    public int getMaxMovement() {
        return maxMovement;
    }

    public int getStreetChangePercent() {
        return streetChangePercent;
    }

    public int getWholesaleMinBoxes() {
        return wholesaleMinBoxes;
    }

    public double getWholesaleMinPercent() {
        return wholesaleMinPercent;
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

    /**
     * Validade mínima do varejo em dias: floor(DiasProd * 1/3).
     * Ex.: DiasProd 90 -> 30 dias; DiasProd 365 -> 121 dias.
     */
    public int retailMinValidityDays(int daysProd) {
        return (daysProd * retailMinValidityNumerator) / retailMinValidityDenominator;
    }

    /**
     * Validade mínima do atacado em dias: floor(DiasProd * 2/3).
     * Ex.: DiasProd 90 -> 60 dias; DiasProd 365 -> 243 dias.
     */
    public int wholesaleMinValidityDays(int daysProd) {
        return (daysProd * wholesaleMinValidityNumerator) / wholesaleMinValidityDenominator;
    }

    /**
     * Classificação atacado x varejo: true se a quantidade pedida for
     * >= wholesaleMinBoxes caixas OU >= wholesaleMinPercent % do estoque
     * do produto.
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
        if (!(o instanceof PickingConfig other)) {
            return false;
        }
        return maxMovement == other.maxMovement
                && streetChangePercent == other.streetChangePercent
                && wholesaleMinBoxes == other.wholesaleMinBoxes
                && Double.compare(wholesaleMinPercent, other.wholesaleMinPercent) == 0
                && retailMinValidityNumerator == other.retailMinValidityNumerator
                && retailMinValidityDenominator == other.retailMinValidityDenominator
                && wholesaleMinValidityNumerator == other.wholesaleMinValidityNumerator
                && wholesaleMinValidityDenominator == other.wholesaleMinValidityDenominator;
    }

    @Override
    public int hashCode() {
        return Objects.hash(maxMovement, streetChangePercent, wholesaleMinBoxes,
                wholesaleMinPercent, retailMinValidityNumerator, retailMinValidityDenominator,
                wholesaleMinValidityNumerator, wholesaleMinValidityDenominator);
    }

    @Override
    public String toString() {
        return "PickingConfig{maxMovement=" + maxMovement
                + ", streetChangePercent=" + streetChangePercent
                + ", wholesaleMinBoxes=" + wholesaleMinBoxes
                + ", wholesaleMinPercent=" + wholesaleMinPercent
                + ", retailMinValidity=" + retailMinValidityNumerator
                + "/" + retailMinValidityDenominator
                + ", wholesaleMinValidity=" + wholesaleMinValidityNumerator
                + "/" + wholesaleMinValidityDenominator + "}";
    }
}

