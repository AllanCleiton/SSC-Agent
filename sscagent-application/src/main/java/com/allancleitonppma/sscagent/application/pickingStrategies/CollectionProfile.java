package com.allancleitonppma.sscagent.application.pickingStrategies;


import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.Condition;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.Expression;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.InterpretedOrder;
import com.allancleitonppma.sscagent.domain.model.enums.ComparisonOperator;
import com.allancleitonppma.sscagent.domain.model.enums.ConditionType;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import tools.jackson.core.JsonGenerator;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.annotation.JsonDeserialize;
import tools.jackson.databind.annotation.JsonSerialize;
import tools.jackson.databind.deser.std.StdDeserializer;
import tools.jackson.databind.ser.std.StdSerializer;
import tools.jackson.core.type.TypeReference;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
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
 * <p>Os perfis vivem em JSON (lista), no mesmo padrão da PickingConfig:
 * {@link #load(Path)}, {@link #loadDefault()} e
 * {@link #save(Path, List)}. A interface gráfica usa os mesmos métodos
 * para carregar e salvar os perfis de coleta. A classe é imutável e
 * valida tudo no construtor: arquivo inválido falha na carga, com
 * mensagem clara, sem fallback silencioso.</p>
 *
 * <p>Detalhe de serialização: a {@link Condition} do domínio não tem
 * anotações do Jackson, então a leitura/escrita dos gatilhos é feita por
 * (de)serializadores aninhados nesta classe — a Condition não é alterada.
 * No JSON, cada gatilho é
 * {@code {"type":"PAC","operator":"EQUAL","value":8}}; para
 * {@code PRO}/{@code VAL} o valor é a data em texto ISO
 * ({@code "2027-12-11"}).</p>
 */
public final class CollectionProfile {

    /** Caminho do arquivo embutido no classpath (resources). */
    public static final String DEFAULT_RESOURCE = "configurations/collection-profiles.json";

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
    private final int streetChangePercent;
    private final int wholesaleMinBoxes;
    private final double wholesaleMinPercent;
    private final boolean searchByIndividualBoxes;
    private final boolean searchByPallet;
    private final ActivationMode activationMode;
    private final List<Condition> triggers;

    @JsonCreator
    public CollectionProfile(
            @JsonProperty("id") String id,
            @JsonProperty("description") String description,
            @JsonProperty("product") String product,
            @JsonProperty("retailMinValidityNumerator") int retailMinValidityNumerator,
            @JsonProperty("retailMinValidityDenominator") int retailMinValidityDenominator,
            @JsonProperty("wholesaleMinValidityNumerator") int wholesaleMinValidityNumerator,
            @JsonProperty("wholesaleMinValidityDenominator") int wholesaleMinValidityDenominator,
            @JsonProperty("maxMovement") int maxMovement,
            @JsonProperty("streetChangePercent") int streetChangePercent,
            @JsonProperty("wholesaleMinBoxes") int wholesaleMinBoxes,
            @JsonProperty("wholesaleMinPercent") double wholesaleMinPercent,
            @JsonProperty("searchByIndividualBoxes") boolean searchByIndividualBoxes,
            @JsonProperty("searchByPallet") boolean searchByPallet,
            @JsonProperty("activationMode") ActivationMode activationMode,
            @JsonProperty("triggers")
            @JsonDeserialize(contentUsing = ConditionDeserializer.class)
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
        this.streetChangePercent = streetChangePercent;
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

    public int getStreetChangePercent() {
        return streetChangePercent;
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

    @JsonSerialize(contentUsing = ConditionSerializer.class)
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

    /**
     * Carrega a lista de perfis de um arquivo JSON. O arquivo tem que
     * existir e estar válido — não há fallback silencioso.
     */
    public static List<CollectionProfile> load(Path path) throws IOException {
        if (path == null || !Files.exists(path)) {
            throw new IOException(
                    "Arquivo de perfis de coleta não encontrado: " + path
                            + " — criar o collection-profiles.json em "
                            + "sscagent-application/src/main/resources/configurations/");
        }
        try {
            return new ObjectMapper().readValue(path.toFile(), tipoLista());
        } catch (Exception e) {
            // Jackson 3 lança JacksonException (não checada) em JSON inválido.
            throw new IOException(
                    "Arquivo de perfis de coleta inválido: " + path + " — " + e.getMessage(), e);
        }
    }

    /**
     * Carrega os perfis embutidos no classpath
     * (configurations/collection-profiles.json, dentro de resources).
     * Falha com mensagem clara se o recurso não estiver empacotado.
     */
    public static List<CollectionProfile> loadDefault() throws IOException {
        // Buscar pelo próprio classe (mesmo módulo), não pelo classloader:
        // com JPMS o classloader não enxerga o recurso dentro do módulo fechado.
        InputStream in = CollectionProfile.class.getResourceAsStream("/" + DEFAULT_RESOURCE);
        if (in == null) {
            throw new IOException(
                    "Perfis de coleta embutidos não encontrados no classpath: " + DEFAULT_RESOURCE
                            + " — verificar se o collection-profiles.json está em "
                            + "sscagent-application/src/main/resources/configurations/");
        }
        try (in) {
            return new ObjectMapper().readValue(in, tipoLista());
        } catch (Exception e) {
            throw new IOException(
                    "Perfis de coleta embutidos inválidos: " + DEFAULT_RESOURCE
                            + " — " + e.getMessage(), e);
        }
    }

    /** Salva a lista de perfis em JSON (formatado) no caminho informado. */
    public static void save(Path path, List<CollectionProfile> profiles) throws IOException {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(profiles, "profiles");
        if (path.getParent() != null) {
            Files.createDirectories(path.getParent());
        }
        new ObjectMapper().writerWithDefaultPrettyPrinter()
                .writeValue(path.toFile(), List.copyOf(profiles));
    }

    private static TypeReference<List<CollectionProfile>> tipoLista() {
        return new TypeReference<>() {
        };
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
                && streetChangePercent == other.streetChangePercent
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
                maxMovement, streetChangePercent, wholesaleMinBoxes,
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
                + ", streetChangePercent=" + streetChangePercent
                + ", wholesaleRule=" + wholesaleMinPercent + "% ou "
                + wholesaleMinBoxes + " cx"
                + ", searchByIndividualBoxes=" + searchByIndividualBoxes
                + ", searchByPallet=" + searchByPallet
                + ", activationMode=" + activationMode
                + ", triggers=[" + gatilhos + "]}";
    }

    /**
     * Escrita de um gatilho no JSON. Existe porque a Condition do
     * domínio não tem anotações do Jackson — e ela não é alterada.
     */
    static final class ConditionSerializer extends StdSerializer<Condition> {

        ConditionSerializer() {
            super(Condition.class);
        }

        @Override
        public void serialize(Condition condition, JsonGenerator gen,
                              SerializationContext provider) {
            gen.writeStartObject();
            gen.writeStringProperty("type", condition.getType().name());
            gen.writeStringProperty("operator", condition.getOperator().name());
            Object value = condition.getValue();
            if (value instanceof Number numero) {
                gen.writeNumberProperty("value", new BigDecimal(numero.toString()));
            } else {
                // PRO/VAL: LocalDate vira texto ISO; demais valores, texto.
                gen.writeStringProperty("value", String.valueOf(value));
            }
            gen.writeEndObject();
        }
    }

    /** Leitura de um gatilho do JSON, de volta para Condition. */
    static final class ConditionDeserializer extends StdDeserializer<Condition> {

        ConditionDeserializer() {
            super(Condition.class);
        }

        @Override
        public Condition deserialize(JsonParser parser, DeserializationContext context) {
            JsonNode node = parser.readValueAsTree();
            ConditionType type = ConditionType.valueOf(node.get("type").asString());
            ComparisonOperator operator =
                    ComparisonOperator.valueOf(node.get("operator").asString());
            JsonNode valueNode = node.get("value");
            Object value;
            if (valueNode.isIntegralNumber()) {
                value = valueNode.intValue();
            } else if (valueNode.isNumber()) {
                value = valueNode.doubleValue();
            } else if (type == ConditionType.PRO || type == ConditionType.VAL) {
                value = LocalDate.parse(valueNode.asString());
            } else {
                value = valueNode.asString();
            }
            return new Condition(type, operator, value);
        }
    }
}
