package com.allancleitonppma.sscagent.application.services;

import com.allancleitonppma.sscagent.application.model.PickingConfig;
import com.allancleitonppma.sscagent.application.pickingStrategies.ConditionStrategy;
import com.allancleitonppma.sscagent.domain.model.entities.orderEntities.OrderPreview;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.Expression;
import com.allancleitonppma.sscagent.domain.model.entities.productEntities.StockBox;

import java.math.BigDecimal;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public class OrderStatusCalculator {

    public record Row(UUID id, String product, double need, String condition) {}

    private final InterpretationEngine engine;
    private final ConditionStrategy conditionStrategy = new ConditionStrategy();


    public OrderStatusCalculator(InterpretationEngine engine) {
        this.engine = engine;
    }

    public Map<UUID, String> calculate(
            List<Row> rows,
            List<StockBox> allBoxes,
            PickingConfig config) {

        Map<Long, List<StockBox>> boxesByProduct = new HashMap<>();
        for (StockBox box : allBoxes) {
            if (box != null && box.SankhyaId != null) {
                boxesByProduct
                        .computeIfAbsent(box.SankhyaId, key -> new ArrayList<>())
                        .add(box);
            }
        }

        Map<UUID, Integer> requestedByRow = new HashMap<>();
        Map<Long, Integer> requestedByProduct = new HashMap<>();
        Map<Long, StockBox> referenceByProduct = new HashMap<>();

        for (Row row : rows) {
            Long product = parseProduct(row.product());
            List<StockBox> boxes = product == null
                    ? List.of()
                    : boxesByProduct.getOrDefault(product, List.of());
            StockBox reference = referenceByProduct.computeIfAbsent(
                    product, key -> referenceBox(boxes));

            int requested = 0;
            if (reference != null && row.need() > 0) {
                requested = Math.max(1,
                        (int) Math.round(row.need() / reference.getNetWeight()));
            }
            requestedByRow.put(row.id(), requested);
            if (product != null) {
                requestedByProduct.merge(product, requested, Integer::sum);
            }
        }

        Map<GroupKey, List<Row>> groups = new LinkedHashMap<>();
        for (Row row : rows) {
            groups.computeIfAbsent(
                    new GroupKey(parseProduct(row.product()),
                            normalizeCondition(row.condition())),
                    key -> new ArrayList<>()).add(row);
        }

        Map<UUID, String> result = new HashMap<>();

        for (Map.Entry<GroupKey, List<Row>> entry : groups.entrySet()) {
            GroupKey key = entry.getKey();
            List<Row> groupRows = entry.getValue();
            List<StockBox> boxes = key.product() == null
                    ? List.of()
                    : boxesByProduct.getOrDefault(key.product(), List.of());
            StockBox reference = key.product() == null
                    ? null
                    : referenceByProduct.get(key.product());

            if (reference == null) {
                for (Row row : groupRows) {
                    result.put(row.id(), "sem caixa de referência");
                }
                continue;
            }

            long productionDays = ChronoUnit.DAYS.between(
                    reference.getProductionDate(),
                    reference.getExpirationDate());
            int addressedStock = (int) boxes.stream()
                    .filter(this::hasValidAddress)
                    .count();
            boolean wholesale = config.isWholesale(
                    requestedByProduct.getOrDefault(key.product(), 0),
                    addressedStock);
            long minimumDays = wholesale
                    ? config.wholesaleMinValidityDays((int) productionDays)
                    : config.retailMinValidityDays((int) productionDays);

            Expression expression = null;
            if (key.condition() != null) {
                try {
                    expression = expressionOf(groupRows.get(0));
                } catch (RuntimeException e) {
                    for (Row row : groupRows) {
                        result.put(row.id(), "condição inválida");
                    }
                    continue;
                }
            }
            int stock = countStock(boxes, minimumDays, expression);

            int requested = groupRows.stream()
                    .mapToInt(row -> requestedByRow.getOrDefault(row.id(), 0))
                    .sum();
            int balance = stock - requested;
            String text = String.format("stock: %5d  pedido: %5d  saldo: %5d",
                    stock, requested, balance);

            for (Row row : groupRows) {
                result.put(row.id(), text);
            }
        }

        return result;
    }

    private Expression expressionOf(Row row) {
        OrderPreview preview = new OrderPreview(
                row.id(), row.product(), row.need(),
                row.condition(), null, null);
        return engine.interpret(preview).getExpression();
    }

    private StockBox referenceBox(List<StockBox> boxes) {
        for (StockBox box : boxes) {
            if (box != null
                    && box.getNetWeight() != null
                    && box.getNetWeight() > 0
                    && box.getProductionDate() != null
                    && box.getExpirationDate() != null
                    && box.getExpirationDate().isAfter(box.getProductionDate())) {
                return box;
            }
        }
        return null;
    }

    private boolean hasValidAddress(StockBox box) {
        return box.getAddress() != null
                && box.getAddress().getOriginal() != null
                && !box.getAddress().getOriginal().isBlank()
                && !box.getAddress().getOriginal()
                .toUpperCase(Locale.ROOT)
                .contains("SEM ENDEREÇO");
    }

    private Long parseProduct(String product) {
        if (product == null || product.isBlank()) {
            return null;
        }
        try {
            return new BigDecimal(product.trim()
                    .replace(".", "")
                    .replace(",", "."))
                    .longValueExact();
        } catch (RuntimeException e) {
            return null;
        }
    }

    private String normalizeCondition(String condition) {
        if (condition == null || condition.isBlank()
                || condition.trim().equalsIgnoreCase("null")) {
            return null;
        }
        return condition.trim()
                .replaceAll("\\s+", " ")
                .toUpperCase(Locale.ROOT);
    }

    private int countStock(List<StockBox> boxes, long minimumDays,
                           Expression expression) {
        return (int) boxes.stream()
                .filter(this::hasValidAddress)
                .filter(box -> expression != null
                        ? conditionStrategy.matchesExact(expression, box)
                        : box.getDaysToExpire() != null
                        && box.getDaysToExpire() >= minimumDays)
                .count();
    }

    private record GroupKey(Long product, String condition) {}
}
