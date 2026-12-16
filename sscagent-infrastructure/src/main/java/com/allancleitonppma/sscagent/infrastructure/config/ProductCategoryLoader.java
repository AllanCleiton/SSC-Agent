package com.allancleitonppma.sscagent.infrastructure.config;

import com.allancleitonppma.sscagent.domain.model.entities.productEntities.ProductCategory;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Carrega/salva a lista de categorias de produto em JSON.
 *
 * <p>Mora na infraestrutura (mesmo pacote do AddressProfileLoader) para a
 * ProductCategory continuar domínio puro, sem depender do Jackson. O DTO
 * de (de)serialização é interno a esta classe.</p>
 *
 * <p>O recurso embutido fica nos resources deste módulo:
 * {@code sscagent-infrastructure/src/main/resources/configurations/product-categories.json}.</p>
 */
public class ProductCategoryLoader {

    /** Recurso embutido no classpath com a lista de categorias. */
    public static final String DEFAULT_RESOURCE = "configurations/product-categories.json";

    /** DTO interno: espelha o formato do product-categories.json.
     *
     * <p>Público de propósito: o Jackson instancia o DTO por reflexão
     * a partir de outro módulo; classe package-private falha no JPMS
     * ("class is not public") mesmo com o pacote exportado.</p>
     */
    public static class ProductCategoryDto {
        public String categoryName;
        public Integer shelfLife;
        public List<String> productsContents = new ArrayList<>();

        public ProductCategoryDto() {
        }

        ProductCategoryDto(ProductCategory category) {
            this.categoryName = category.getCategoryName();
            this.shelfLife = category.getShelfLife();
            this.productsContents = new ArrayList<>(category.getProductsContents());
        }

        ProductCategory toCategory() {
            ProductCategory category = new ProductCategory(categoryName, shelfLife);
            if (productsContents != null) {
                category.getProductsContents().addAll(productsContents);
            }
            return category;
        }
    }

    /**
     * Carrega a lista de categorias de um arquivo JSON. O arquivo tem que
     * existir e estar válido — não há fallback silencioso.
     */
    public static List<ProductCategory> load(Path path) throws IOException {
        if (path == null || !Files.exists(path)) {
            throw new IOException(
                    "Arquivo de categorias de produto não encontrado: " + path
                            + " — criar o product-categories.json em "
                            + "sscagent-infrastructure/src/main/resources/configurations/");
        }
        try {
            List<ProductCategoryDto> dtos =
                    new ObjectMapper().readValue(path.toFile(), tipoLista());
            return converter(dtos);
        } catch (Exception e) {
            // Jackson 3 lança JacksonException (não checada) em JSON inválido.
            throw new IOException(
                    "Arquivo de categorias de produto inválido: " + path
                            + " — " + e.getMessage(), e);
        }
    }

    /**
     * Carrega as categorias embutidas no classpath deste módulo
     * (configurations/product-categories.json, dentro de resources).
     * Falha com mensagem clara se o recurso não estiver empacotado.
     */
    public static List<ProductCategory> loadDefault() throws IOException {
        // Buscar pela própria classe (mesmo módulo), não pelo classloader:
        // com JPMS o classloader não enxerga o recurso dentro do módulo fechado.
        InputStream in = ProductCategoryLoader.class.getResourceAsStream("/" + DEFAULT_RESOURCE);
        if (in == null) {
            throw new IOException(
                    "Categorias de produto embutidas não encontradas no classpath: "
                            + DEFAULT_RESOURCE
                            + " — verificar se o product-categories.json está em "
                            + "sscagent-infrastructure/src/main/resources/configurations/");
        }
        try (in) {
            List<ProductCategoryDto> dtos =
                    new ObjectMapper().readValue(in, tipoLista());
            return converter(dtos);
        } catch (Exception e) {
            throw new IOException(
                    "Categorias de produto embutidas inválidas: " + DEFAULT_RESOURCE
                            + " — " + e.getMessage(), e);
        }
    }

    /** Salva a lista de categorias em JSON (formatado) no caminho informado. */
    public static void save(Path path, List<ProductCategory> categories) throws IOException {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(categories, "categories");
        if (path.getParent() != null) {
            Files.createDirectories(path.getParent());
        }
        List<ProductCategoryDto> dtos = new ArrayList<>();
        for (ProductCategory category : categories) {
            dtos.add(new ProductCategoryDto(category));
        }
        new ObjectMapper().writerWithDefaultPrettyPrinter()
                .writeValue(path.toFile(), dtos);
    }

    private static List<ProductCategory> converter(List<ProductCategoryDto> dtos) {
        if (dtos == null) {
            // JSON "null": não devolver lista vazia silenciosa, igual
            // aos outros loaders (PickingConfig, CollectionProfile e
            // ClientCondition) — quem chama recebe IOException clara.
            throw new IllegalArgumentException(
                    "o JSON está null; esperado uma lista de categorias "
                            + "de produto");
        }
        List<ProductCategory> categories = new ArrayList<>();
        for (ProductCategoryDto dto : dtos) {
            if (dto == null) {
                throw new IllegalArgumentException(
                        "a lista de categorias tem um item null");
            }
            categories.add(dto.toCategory());
        }
        return categories;
    }

    private static TypeReference<List<ProductCategoryDto>> tipoLista() {
        return new TypeReference<>() {
        };
    }
}
