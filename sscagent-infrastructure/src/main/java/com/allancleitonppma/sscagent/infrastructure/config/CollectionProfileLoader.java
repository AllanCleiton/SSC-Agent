package com.allancleitonppma.sscagent.infrastructure.config;


import com.allancleitonppma.sscagent.application.model.CollectionProfile;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.Condition;
import com.allancleitonppma.sscagent.domain.model.enums.ComparisonOperator;
import com.allancleitonppma.sscagent.domain.model.enums.ConditionType;
import tools.jackson.core.JsonGenerator;
import tools.jackson.core.JsonParser;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.annotation.JsonDeserialize;
import tools.jackson.databind.annotation.JsonSerialize;
import tools.jackson.databind.deser.std.StdDeserializer;
import tools.jackson.databind.ser.std.StdSerializer;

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
 * Carrega/salva a lista de perfis de coleta em JSON.
 *
 * <p>Mora na infraestrutura (mesmo pacote dos outros loaders) para a
 * CollectionProfile continuar só dado e regra na application, sem
 * depender do Jackson. O DTO de (de)serialização é interno a esta
 * classe e espelha o formato do collection-profiles.json.</p>
 *
 * <p>Detalhe de serialização: a {@link Condition} do domínio não tem
 * anotações do Jackson, então a leitura/escrita dos gatilhos é feita por
 * (de)serializadores aninhados nesta classe — a Condition não é
 * alterada. No JSON, cada gatilho é
 * {@code {"type":"PAC","operator":"EQUAL","value":8}}; para
 * {@code PRO}/{@code VAL} o valor é a data em texto ISO
 * ({@code "2027-12-11"}). O formato é o mesmo de quando a carga morava
 * na própria CollectionProfile.</p>
 *
 * <p>O recurso embutido fica nos resources deste módulo:
 * {@code sscagent-infrastructure/src/main/resources/configurations/collection-profiles.json}.
 * A pasta {@code configurations/} existe só neste módulo — é isso que
 * evita o split package do JPMS.</p>
 */
public class CollectionProfileLoader {

    /** Recurso embutido no classpath com a lista de perfis de coleta. */
    public static final String DEFAULT_RESOURCE = "configurations/collection-profiles.json";

    /** DTO interno: espelha o formato do collection-profiles.json.
     *
     * <p>Público de propósito: o Jackson instancia o DTO por reflexão
     * a partir de outro módulo; classe package-private falha no JPMS
     * ("class is not public") mesmo com o pacote exportado.</p>
     */
    public static class CollectionProfileDto {
        public String id;
        public String description;
        public String product;
        public int retailMinValidityNumerator;
        public int retailMinValidityDenominator;
        public int wholesaleMinValidityNumerator;
        public int wholesaleMinValidityDenominator;
        public int maxMovement;
        public int streetChangePercent;
        public int wholesaleMinBoxes;
        public double wholesaleMinPercent;
        public boolean searchByIndividualBoxes;
        public boolean searchByPallet;
        public CollectionProfile.ActivationMode activationMode;

        @JsonDeserialize(contentUsing = ConditionDeserializer.class)
        @JsonSerialize(contentUsing = ConditionSerializer.class)
        public List<Condition> triggers = new ArrayList<>();

        public CollectionProfileDto() {
        }

        CollectionProfileDto(CollectionProfile profile) {
            this.id = profile.getId();
            this.description = profile.getDescription();
            this.product = profile.getProduct();
            this.retailMinValidityNumerator = profile.getRetailMinValidityNumerator();
            this.retailMinValidityDenominator = profile.getRetailMinValidityDenominator();
            this.wholesaleMinValidityNumerator = profile.getWholesaleMinValidityNumerator();
            this.wholesaleMinValidityDenominator = profile.getWholesaleMinValidityDenominator();
            this.maxMovement = profile.getMaxMovement();
            this.streetChangePercent = profile.getStreetChangePercent();
            this.wholesaleMinBoxes = profile.getWholesaleMinBoxes();
            this.wholesaleMinPercent = profile.getWholesaleMinPercent();
            this.searchByIndividualBoxes = profile.isSearchByIndividualBoxes();
            this.searchByPallet = profile.isSearchByPallet();
            this.activationMode = profile.getActivationMode();
            this.triggers = new ArrayList<>(profile.getTriggers());
        }

        CollectionProfile toProfile() {
            return new CollectionProfile(id, description, product,
                    retailMinValidityNumerator, retailMinValidityDenominator,
                    wholesaleMinValidityNumerator, wholesaleMinValidityDenominator,
                    maxMovement, streetChangePercent,
                    wholesaleMinBoxes, wholesaleMinPercent,
                    searchByIndividualBoxes, searchByPallet,
                    activationMode, triggers);
        }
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
                            + "sscagent-infrastructure/src/main/resources/configurations/");
        }
        try {
            List<CollectionProfileDto> dtos =
                    new ObjectMapper().readValue(path.toFile(), tipoLista());
            return converter(dtos, "Arquivo de perfis de coleta inválido: " + path);
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            // Jackson 3 lança JacksonException (não checada) em JSON inválido.
            throw new IOException(
                    "Arquivo de perfis de coleta inválido: " + path
                            + " — " + e.getMessage(), e);
        }
    }

    /**
     * Carrega os perfis embutidos no classpath deste módulo
     * (configurations/collection-profiles.json, dentro de resources).
     * Falha com mensagem clara se o recurso não estiver empacotado.
     */
    public static List<CollectionProfile> loadDefault() throws IOException {
        // Buscar pela própria classe (mesmo módulo), não pelo classloader:
        // com JPMS o classloader não enxerga o recurso dentro do módulo fechado.
        InputStream in = CollectionProfileLoader.class.getResourceAsStream("/" + DEFAULT_RESOURCE);
        if (in == null) {
            throw new IOException(
                    "Perfis de coleta embutidos não encontrados no classpath: " + DEFAULT_RESOURCE
                            + " — verificar se o collection-profiles.json está em "
                            + "sscagent-infrastructure/src/main/resources/configurations/");
        }
        try (in) {
            List<CollectionProfileDto> dtos =
                    new ObjectMapper().readValue(in, tipoLista());
            return converter(dtos,
                    "Perfis de coleta embutidos inválidos: " + DEFAULT_RESOURCE);
        } catch (IOException e) {
            throw e;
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
        List<CollectionProfileDto> dtos = new ArrayList<>();
        for (CollectionProfile profile : profiles) {
            dtos.add(new CollectionProfileDto(profile));
        }
        new ObjectMapper().writerWithDefaultPrettyPrinter()
                .writeValue(path.toFile(), dtos);
    }

    private static List<CollectionProfile> converter(List<CollectionProfileDto> dtos,
                                                     String mensagemDeErro) throws IOException {
        if (dtos == null) {
            // JSON "null": não devolver null nem lista vazia silenciosa.
            throw new IOException(mensagemDeErro
                    + " — o JSON está null; esperado uma lista de perfis "
                    + "(use [] se não houver nenhum perfil cadastrado)");
        }
        List<CollectionProfile> profiles = new ArrayList<>();
        for (CollectionProfileDto dto : dtos) {
            if (dto == null) {
                throw new IOException(mensagemDeErro
                        + " — a lista de perfis tem um item null");
            }
            try {
                profiles.add(dto.toProfile());
            } catch (IllegalArgumentException | NullPointerException e) {
                throw new IOException(mensagemDeErro + " — " + e.getMessage(), e);
            }
        }
        return profiles;
    }

    private static TypeReference<List<CollectionProfileDto>> tipoLista() {
        return new TypeReference<>() {
        };
    }

    /**
     * Escrita de um gatilho no JSON. Existe porque a Condition do
     * domínio não tem anotações do Jackson — e ela não é alterada.
     */
    public static final class ConditionSerializer extends StdSerializer<Condition> {

        public ConditionSerializer() {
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
    public static final class ConditionDeserializer extends StdDeserializer<Condition> {

        public ConditionDeserializer() {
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
