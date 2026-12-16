package com.allancleitonppma.sscagent.domain.model.entities.productEntities;

import java.util.ArrayList;
import java.util.List;

/**
 * Categoria de produto: nome, vida útil (ShelfLife, em dias) e a lista de
 * códigos de produto que fazem parte dela.
 *
 * <p>É a chave do mapa {@code shippingConditions} da ClientCondition — por
 * isso {@code equals}/{@code hashCode} são pelo {@code categoryName}: duas
 * categorias com o mesmo nome são a mesma chave, mesmo sendo objetos
 * diferentes.</p>
 *
 * <p>Domínio puro: esta classe não conhece JSON nem biblioteca nenhuma.
 * Quem carrega/salva a lista de categorias é a infraestrutura
 * (ProductCategoryLoader, no módulo sscagent-infrastructure).</p>
 */
public class ProductCategory {

    private String categoryName;

    private Integer ShelfLife;

    private final List<String> productsContents = new ArrayList<>();

    public ProductCategory(String categoryName, Integer shelfLife) {
        this.categoryName = validarCategoryName(categoryName);
        ShelfLife = validarShelfLife(shelfLife);
    }

    public String getCategoryName() {
        return categoryName;
    }

    public void setCategoryName(String categoryName) {
        this.categoryName = validarCategoryName(categoryName);
    }

    public Integer getShelfLife() {
        return ShelfLife;
    }

    public void setShelfLife(Integer shelfLife) {
        ShelfLife = validarShelfLife(shelfLife);
    }

    public List<String> getProductsContents() {
        return productsContents;
    }

    private static String validarCategoryName(String categoryName) {
        if (categoryName == null || categoryName.isBlank()) {
            throw new IllegalArgumentException(
                    "categoryName da categoria não pode ser vazio");
        }
        return categoryName.trim();
    }

    private static Integer validarShelfLife(Integer shelfLife) {
        if (shelfLife != null && shelfLife <= 0) {
            throw new IllegalArgumentException(
                    "shelfLife da categoria tem que ser positivo (dias de vida útil), "
                            + "veio: " + shelfLife);
        }
        return shelfLife;
    }

    /** Duas categorias são a mesma se tiverem o mesmo nome. */
    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof ProductCategory other)) {
            return false;
        }
        return categoryName.equals(other.categoryName);
    }

    @Override
    public int hashCode() {
        return categoryName.hashCode();
    }

    @Override
    public String toString() {
        return "ProductCategory{categoryName='" + categoryName + '\''
                + ", shelfLife=" + ShelfLife
                + ", productsContents=" + productsContents + '}';
    }
}
