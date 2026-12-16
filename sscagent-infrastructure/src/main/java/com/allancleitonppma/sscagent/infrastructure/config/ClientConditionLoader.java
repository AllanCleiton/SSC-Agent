package com.allancleitonppma.sscagent.infrastructure.config;

import com.allancleitonppma.sscagent.domain.model.entities.clientEntities.ClientCondition;
import com.allancleitonppma.sscagent.domain.model.entities.productEntities.ProductCategory;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Carrega/salva a lista de condições de cliente em JSON.
 *
 * <p>Mora na infraestrutura (mesmo pacote do ProductCategoryLoader) para a
 * ClientCondition continuar domínio puro, sem depender do Jackson. O DTO
 * de (de)serialização é interno a esta classe.</p>
 *
 * <p>No JSON, o mapa {@code shippingConditions} é nome da categoria →
 * percentual; ao converter para o domínio, a chave é reconstruída com
 * {@code new ProductCategory(nome, null)} (o {@code equals} da categoria é
 * pelo nome, então casa com a categoria cadastrada de mesmo nome). Ao
 * salvar, serializa de volta pelo nome da categoria.</p>
 *
 * <p>O recurso embutido fica nos resources deste módulo:
 * {@code sscagent-infrastructure/src/main/resources/configurations/client-conditions.json}.</p>
 */
public class ClientConditionLoader {

    /** Recurso embutido no classpath com a lista de condições de cliente. */
    public static final String DEFAULT_RESOURCE = "configurations/client-conditions.json";

    /** DTO interno: espelha o formato do client-conditions.json.
     *
     * <p>Público de propósito: o Jackson instancia o DTO por reflexão
     * a partir de outro módulo; classe package-private falha no JPMS
     * ("class is not public") mesmo com o pacote exportado.</p>
     */
    public static class ClientConditionDto {
        public long customerId;
        public String socialReason;
        public Boolean conditionAll;
        public Integer shippingConditionAll;
        public Map<String, Integer> shippingConditions = new LinkedHashMap<>();

        public ClientConditionDto() {
        }

        ClientConditionDto(ClientCondition condition) {
            this.customerId = condition.getCustomerId();
            this.socialReason = condition.getSocialReason();
            this.conditionAll = condition.getConditionAll();
            this.shippingConditionAll = condition.getShippingConditionAll();
            // Ordenar pelo nome da categoria: o mapa do domínio é HashMap,
            // sem ordem garantida, e o JSON salvo fica estável entre saves.
            condition.getShippingConditions().entrySet().stream()
                    .sorted(Map.Entry.comparingByKey(
                            (a, b) -> a.getCategoryName().compareTo(b.getCategoryName())))
                    .forEach(entry -> {
                        validarPercentualDaCategoria(
                                entry.getKey().getCategoryName(), entry.getValue());
                        this.shippingConditions.put(
                                entry.getKey().getCategoryName(), entry.getValue());
                    });
        }

        ClientCondition toCondition() {
            ClientCondition condition = new ClientCondition(
                    customerId, socialReason, conditionAll, shippingConditionAll);
            if (shippingConditions != null) {
                for (Map.Entry<String, Integer> entry : shippingConditions.entrySet()) {
                    validarPercentualDaCategoria(entry.getKey(), entry.getValue());
                    condition.getShippingConditions().put(
                            new ProductCategory(entry.getKey(), null), entry.getValue());
                }
            }
            return condition;
        }

        // O mapa do domínio é preenchido pelo getter, sem validação; a
        // conferência de 0 a 100 dos percentuais por categoria é feita aqui,
        // na leitura e no salvamento do JSON.
        private void validarPercentualDaCategoria(String categoryName, Integer percentual) {
            if (percentual != null && (percentual < 0 || percentual > 100)) {
                throw new IllegalArgumentException(
                        "percentual da categoria '" + categoryName + "' do cliente "
                                + customerId + " tem que estar entre 0 e 100, "
                                + "veio: " + percentual);
            }
        }
    }

    /**
     * Carrega a lista de condições de cliente de um arquivo JSON. O arquivo
     * tem que existir e estar válido — não há fallback silencioso.
     */
    public static List<ClientCondition> load(Path path) throws IOException {
        if (path == null || !Files.exists(path)) {
            throw new IOException(
                    "Arquivo de condições de cliente não encontrado: " + path
                            + " — criar o client-conditions.json em "
                            + "sscagent-infrastructure/src/main/resources/configurations/");
        }
        try {
            List<ClientConditionDto> dtos =
                    new ObjectMapper().readValue(path.toFile(), tipoLista());
            return converter(dtos, "Arquivo de condições de cliente inválido: " + path);
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            // Jackson 3 lança JacksonException (não checada) em JSON inválido.
            throw new IOException(
                    "Arquivo de condições de cliente inválido: " + path
                            + " — " + e.getMessage(), e);
        }
    }

    /**
     * Carrega as condições de cliente embutidas no classpath deste módulo
     * (configurations/client-conditions.json, dentro de resources).
     * Falha com mensagem clara se o recurso não estiver empacotado.
     */
    public static List<ClientCondition> loadDefault() throws IOException {
        // Buscar pela própria classe (mesmo módulo), não pelo classloader:
        // com JPMS o classloader não enxerga o recurso dentro do módulo fechado.
        InputStream in = ClientConditionLoader.class.getResourceAsStream("/" + DEFAULT_RESOURCE);
        if (in == null) {
            throw new IOException(
                    "Condições de cliente embutidas não encontradas no classpath: "
                            + DEFAULT_RESOURCE
                            + " — verificar se o client-conditions.json está em "
                            + "sscagent-infrastructure/src/main/resources/configurations/");
        }
        try (in) {
            List<ClientConditionDto> dtos =
                    new ObjectMapper().readValue(in, tipoLista());
            return converter(dtos,
                    "Condições de cliente embutidas inválidas: " + DEFAULT_RESOURCE);
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException(
                    "Condições de cliente embutidas inválidas: " + DEFAULT_RESOURCE
                            + " — " + e.getMessage(), e);
        }
    }

    /** Salva a lista de condições de cliente em JSON (formatado) no caminho informado. */
    public static void save(Path path, List<ClientCondition> conditions) throws IOException {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(conditions, "conditions");
        if (path.getParent() != null) {
            Files.createDirectories(path.getParent());
        }
        List<ClientConditionDto> dtos = new ArrayList<>();
        for (ClientCondition condition : conditions) {
            dtos.add(new ClientConditionDto(condition));
        }
        new ObjectMapper().writerWithDefaultPrettyPrinter()
                .writeValue(path.toFile(), dtos);
    }

    private static List<ClientCondition> converter(List<ClientConditionDto> dtos,
                                                   String mensagemDeErro) throws IOException {
        if (dtos == null) {
            // JSON "null": não devolver null nem lista vazia silenciosa.
            throw new IOException(mensagemDeErro
                    + " — o JSON está null; esperado uma lista de clientes "
                    + "(use [] se não houver nenhum cliente cadastrado)");
        }
        List<ClientCondition> conditions = new ArrayList<>();
        for (ClientConditionDto dto : dtos) {
            if (dto == null) {
                throw new IOException(mensagemDeErro
                        + " — a lista de clientes tem um item null");
            }
            conditions.add(dto.toCondition());
        }
        return conditions;
    }

    private static TypeReference<List<ClientConditionDto>> tipoLista() {
        return new TypeReference<>() {
        };
    }
}
