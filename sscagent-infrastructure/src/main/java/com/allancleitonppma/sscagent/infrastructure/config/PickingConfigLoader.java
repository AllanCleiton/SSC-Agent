package com.allancleitonppma.sscagent.infrastructure.config;


import com.allancleitonppma.sscagent.application.model.PickingConfig;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;

/**
 * Carrega/salva a {@link PickingConfig} em JSON.
 *
 * <p>Mora na infraestrutura (mesmo pacote dos outros loaders) para a
 * PickingConfig continuar só dado e regra na application, sem depender
 * do Jackson. O DTO de (de)serialização é interno a esta classe e
 * espelha o formato do picking-config.json.</p>
 *
 * <p>O recurso embutido fica nos resources deste módulo:
 * {@code sscagent-infrastructure/src/main/resources/configurations/picking-config.json}.
 * A pasta {@code configurations/} existe só neste módulo — é isso que
 * evita o split package do JPMS.</p>
 */
public class PickingConfigLoader {

    /** Recurso embutido no classpath com a configuração de picking. */
    public static final String DEFAULT_RESOURCE = "configurations/picking-config.json";

    /** DTO interno: espelha o formato do picking-config.json.
     *
     * <p>Público de propósito: o Jackson instancia o DTO por reflexão
     * a partir de outro módulo; classe package-private falha no JPMS
     * ("class is not public") mesmo com o pacote exportado.</p>
     */
    public static class PickingConfigDto {
        public int maxMovement;
        public int streetChangePercent;
        public int wholesaleMinBoxes;
        public double wholesaleMinPercent;
        public int retailMinValidityNumerator;
        public int retailMinValidityDenominator;
        public int wholesaleMinValidityNumerator;
        public int wholesaleMinValidityDenominator;

        public PickingConfigDto() {
        }

        PickingConfigDto(PickingConfig config) {
            this.maxMovement = config.getMaxMovement();
            this.streetChangePercent = config.getStreetChangePercent();
            this.wholesaleMinBoxes = config.getWholesaleMinBoxes();
            this.wholesaleMinPercent = config.getWholesaleMinPercent();
            this.retailMinValidityNumerator = config.getRetailMinValidityNumerator();
            this.retailMinValidityDenominator = config.getRetailMinValidityDenominator();
            this.wholesaleMinValidityNumerator = config.getWholesaleMinValidityNumerator();
            this.wholesaleMinValidityDenominator = config.getWholesaleMinValidityDenominator();
        }

        PickingConfig toConfig() {
            return new PickingConfig(maxMovement, streetChangePercent,
                    wholesaleMinBoxes, wholesaleMinPercent,
                    retailMinValidityNumerator, retailMinValidityDenominator,
                    wholesaleMinValidityNumerator, wholesaleMinValidityDenominator);
        }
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
                            + "sscagent-infrastructure/src/main/resources/configurations/");
        }
        try {
            PickingConfigDto dto =
                    new ObjectMapper().readValue(path.toFile(), PickingConfigDto.class);
            return converter(dto, "Arquivo de configuração inválido: " + path);
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            // Jackson 3 lança JacksonException (não checada) em JSON inválido.
            throw new IOException(
                    "Arquivo de configuração inválido: " + path
                            + " — " + e.getMessage(), e);
        }
    }

    /**
     * Carrega a configuração embutida no classpath deste módulo
     * (configurations/picking-config.json, dentro de resources).
     * Falha com mensagem clara se o recurso não estiver empacotado.
     */
    public static PickingConfig loadDefault() throws IOException {
        // Buscar pela própria classe (mesmo módulo), não pelo classloader:
        // com JPMS o classloader não enxerga o recurso dentro do módulo fechado.
        InputStream in = PickingConfigLoader.class.getResourceAsStream("/" + DEFAULT_RESOURCE);
        if (in == null) {
            throw new IOException(
                    "Configuração embutida não encontrada no classpath: " + DEFAULT_RESOURCE
                            + " — verificar se o picking-config.json está em "
                            + "sscagent-infrastructure/src/main/resources/configurations/");
        }
        try (in) {
            PickingConfigDto dto =
                    new ObjectMapper().readValue(in, PickingConfigDto.class);
            return converter(dto, "Configuração embutida inválida: " + DEFAULT_RESOURCE);
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException(
                    "Configuração embutida inválida: " + DEFAULT_RESOURCE
                            + " — " + e.getMessage(), e);
        }
    }

    /** Salva a configuração em JSON (formatado) no caminho informado. */
    public static void save(Path path, PickingConfig config) throws IOException {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(config, "config");
        if (path.getParent() != null) {
            Files.createDirectories(path.getParent());
        }
        new ObjectMapper().writerWithDefaultPrettyPrinter()
                .writeValue(path.toFile(), new PickingConfigDto(config));
    }

    private static PickingConfig converter(PickingConfigDto dto,
                                           String mensagemDeErro) throws IOException {
        if (dto == null) {
            // JSON "null": não devolver null nem inventar valores.
            throw new IOException(mensagemDeErro
                    + " — o JSON está null; esperado um objeto de configuração");
        }
        try {
            return dto.toConfig();
        } catch (IllegalArgumentException e) {
            throw new IOException(mensagemDeErro + " — " + e.getMessage(), e);
        }
    }
}
