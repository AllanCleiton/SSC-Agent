package com.allancleitonppma.sscagent.application.config;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;

/**
 * Configuração das regras de picking, carregada de arquivo JSON.
 *
 * Todas as regras numéricas do sistema vivem aqui — nenhuma estratégia
 * guarda número de regra embutido no código. Quem muda uma regra edita o
 * arquivo picking-config.json (em
 * sscagent-desktop/src/main/resources/configurations/) e reinicia o
 * sistema; nenhuma classe precisa ser recompilada.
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
 * A classe é imutável e valida tudo no construtor: arquivo inválido ou
 * com valor fora do permitido falha na carga, com mensagem clara, em vez
 * de o sistema rodar com regra errada. Não existe fallback silencioso
 * para valores embutidos: se o arquivo não existir ou estiver inválido,
 * load() lança exceção.
 *
 * Biblioteca JSON: Jackson databind (tools.jackson.core), que já é
 * dependência do módulo sscagent-infrastructure do projeto. Detalhe do
 * Jackson 3: não existe módulo de anotações 3.x — ele reutiliza o
 * jackson-annotations 2.x (com.fasterxml.jackson.core), por isso os
 * imports das anotações são com.fasterxml e os do databind são
 * tools.jackson. Para usar esta classe no módulo sscagent-application,
 * adicionar as duas dependências ao pom dele:
 *   <dependency>
 *     <groupId>tools.jackson.core</groupId>
 *     <artifactId>jackson-databind</artifactId>
 *     <version>3.2.2</version>
 *   </dependency>
 *   <dependency>
 *     <groupId>com.fasterxml.jackson.core</groupId>
 *     <artifactId>jackson-annotations</artifactId>
 *     <version>2.22</version>
 *   </dependency>
 */
public final class PickingConfig {

    /** Caminho do arquivo embutido no classpath (resources). */
    public static final String DEFAULT_RESOURCE = "configurations/picking-config.json";

    private final int maxMovement;
    private final int streetChangePercent;
    private final int wholesaleMinBoxes;
    private final double wholesaleMinPercent;
    private final int retailMinValidityNumerator;
    private final int retailMinValidityDenominator;
    private final int wholesaleMinValidityNumerator;
    private final int wholesaleMinValidityDenominator;

    @JsonCreator
    public PickingConfig(
            @JsonProperty("maxMovement") int maxMovement,
            @JsonProperty("streetChangePercent") int streetChangePercent,
            @JsonProperty("wholesaleMinBoxes") int wholesaleMinBoxes,
            @JsonProperty("wholesaleMinPercent") double wholesaleMinPercent,
            @JsonProperty("retailMinValidityNumerator") int retailMinValidityNumerator,
            @JsonProperty("retailMinValidityDenominator") int retailMinValidityDenominator,
            @JsonProperty("wholesaleMinValidityNumerator") int wholesaleMinValidityNumerator,
            @JsonProperty("wholesaleMinValidityDenominator") int wholesaleMinValidityDenominator) {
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

    /**
     * Carrega a configuração de um arquivo JSON. O arquivo tem que
     * existir e estar válido — não há fallback silencioso para valores
     * embutidos.
     */
    public static PickingConfig load(Path path) throws IOException {
        if (path == null || !Files.exists(path)) {
            throw new IOException(
                    "Arquivo de configuração não encontrado: " + path
                            + " — criar o picking-config.json em "
                            + "sscagent-desktop/src/main/resources/configurations/");
        }
        try {
            return new ObjectMapper().readValue(path.toFile(), PickingConfig.class);
        } catch (Exception e) {
            // Jackson 3 lança JacksonException (não checada) em JSON inválido.
            throw new IOException(
                    "Arquivo de configuração inválido: " + path + " — " + e.getMessage(), e);
        }
    }

    /**
     * Carrega a configuração embutida no classpath
     * (configurations/picking-config.json, dentro de resources).
     * Falha com mensagem clara se o recurso não estiver empacotado.
     */
    public static PickingConfig loadDefault() throws IOException {
        InputStream in = PickingConfig.class.getClassLoader()
                .getResourceAsStream(DEFAULT_RESOURCE);
        if (in == null) {
            throw new IOException(
                    "Configuração embutida não encontrada no classpath: " + DEFAULT_RESOURCE
                            + " — verificar se o picking-config.json está em "
                            + "sscagent-desktop/src/main/resources/configurations/");
        }
        try (in) {
            return new ObjectMapper().readValue(in, PickingConfig.class);
        } catch (Exception e) {
            throw new IOException(
                    "Configuração embutida inválida: " + DEFAULT_RESOURCE + " — " + e.getMessage(), e);
        }
    }

    /** Salva a configuração em JSON (formatado) no caminho informado. */
    public static void save(Path path, PickingConfig config) throws IOException {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(config, "config");
        if (path.getParent() != null) {
            Files.createDirectories(path.getParent());
        }
        new ObjectMapper().writerWithDefaultPrettyPrinter().writeValue(path.toFile(), config);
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
