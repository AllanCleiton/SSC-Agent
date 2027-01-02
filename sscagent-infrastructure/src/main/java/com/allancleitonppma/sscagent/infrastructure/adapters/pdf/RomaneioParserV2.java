package com.allancleitonppma.sscagent.infrastructure.adapters.pdf;

import com.allancleitonppma.sscagent.domain.model.entities.orderEntities.ItemOrder;
import com.allancleitonppma.sscagent.domain.model.entities.orderEntities.Order;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Parser do romaneio em PDF, segunda geração.
 *
 * <p>Em vez de coordenadas absolutas, ele lê o relatório como uma
 * pessoa lê: agrupa os elementos em linhas (página + altura),
 * classifica cada linha e mede as colunas da tabela a partir dos
 * rótulos do cabeçalho ("Código", "Cod. Etiq.", "Qtd. Carreg.").
 * Se o layout do relatório andar alguns pontos, o parser anda junto.</p>
 *
 * <p>Um item é uma linha com código na coluna do Código <b>e</b>
 * quantidade na coluna da Qtd. Carreg. Número de cabeçalho (rota,
 * sequência, pedido) não tem quantidade do lado, então não vira
 * item — mesmo no alto da página, onde o primeiro item de um pedido
 * pode cair.</p>
 *
 * <p>No fim de cada pedido, a soma dos itens é conferida contra o
 * "Sub Total" impresso. Divergência lança exceção nomeando a
 * sequência: item nunca some em silêncio.</p>
 *
 * <p>Entrada e saída são as mesmas do parser anterior:
 * {@code List<PdfTextElement>} → {@code List<Order>}.</p>
 */
public class RomaneioParserV2 {

    private static final float Y_TOLERANCE = 2.5f;
    private static final double SUBTOTAL_TOLERANCE = 0.01;
    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("dd/MM/yyyy");

    /** Uma linha da página: elementos na mesma altura, ordenados por x. */
    private record Line(int page, float y, List<PdfTextElement> elements) {

        boolean hasLabel(String label) {
            return elements.stream()
                    .anyMatch(e -> label.equalsIgnoreCase(e.text().trim()));
        }

        PdfTextElement label(String label) {
            return elements.stream()
                    .filter(e -> label.equalsIgnoreCase(e.text().trim()))
                    .findFirst()
                    .orElse(null);
        }

        /** Primeiro elemento à direita do rótulo, na mesma linha. */
        PdfTextElement valueAfter(String label) {
            PdfTextElement labelElement = label(label);
            if (labelElement == null) {
                return null;
            }
            return elements.stream()
                    .filter(e -> e.x() > labelElement.x() + labelElement.width() - 1)
                    .min(Comparator.comparing(PdfTextElement::x))
                    .orElse(null);
        }
    }

    /** Faixas horizontais das colunas, medidas dos rótulos da tabela. */
    private record Columns(float codeFrom, float codeTo,
                           float etiquetteFrom, float etiquetteTo,
                           float loadedFrom, float loadedTo) {
    }

    public List<Order> parse(List<PdfTextElement> elements) {
        List<Line> lines = groupLines(elements);
        List<List<Line>> orderBlocks = splitOrders(lines);

        List<Order> orders = new ArrayList<>();
        for (List<Line> block : orderBlocks) {
            orders.add(parseOrder(block));
        }
        return orders;
    }

    // ------------------------------------------------------------------
    // Linhas e pedidos
    // ------------------------------------------------------------------

    private List<Line> groupLines(List<PdfTextElement> elements) {
        List<PdfTextElement> sorted = elements.stream()
                .sorted(Comparator.comparingInt(PdfTextElement::page)
                        .thenComparing(PdfTextElement::y)
                        .thenComparing(PdfTextElement::x))
                .toList();

        List<Line> lines = new ArrayList<>();
        for (PdfTextElement element : sorted) {
            Line last = lines.isEmpty() ? null : lines.get(lines.size() - 1);
            if (last != null
                    && last.page() == element.page()
                    && Math.abs(last.y() - element.y()) <= Y_TOLERANCE) {
                last.elements().add(element);
            } else {
                List<PdfTextElement> lineElements = new ArrayList<>();
                lineElements.add(element);
                lines.add(new Line(element.page(), element.y(), lineElements));
            }
        }
        for (Line line : lines) {
            line.elements().sort(Comparator.comparing(PdfTextElement::x));
        }
        return lines;
    }

    private List<List<Line>> splitOrders(List<Line> lines) {
        List<List<Line>> orders = new ArrayList<>();
        List<Line> current = null;
        for (Line line : lines) {
            PdfTextElement name = line.label("Nome:");
            if (name != null && name.x() < 60) {
                current = new ArrayList<>();
                orders.add(current);
            }
            if (current != null) {
                current.add(line);
            }
        }
        return orders;
    }

    // ------------------------------------------------------------------
    // Pedido
    // ------------------------------------------------------------------

    private Order parseOrder(List<Line> block) {
        Order order = new Order();
        order.customerId = parseCustomerId(block);
        order.sequence = parseSequence(block);
        order.orderId = parseOrderId(block);
        order.orderDate = parseOrderDate(block);
        order.loadingInstruction = parseLoadingInstruction(block);
        order.lines = parseItems(block, order.sequence);
        return order;
    }

    private long parseCustomerId(List<Line> block) {
        for (Line line : block) {
            PdfTextElement value = line.valueAfter("Nome:");
            if (value != null) {
                String id = value.text().split(" - ", 2)[0].trim();
                return Long.parseLong(id);
            }
        }
        throw new IllegalStateException("Cliente (Nome:) não encontrado no pedido.");
    }

    private int parseSequence(List<Line> block) {
        for (Line line : block) {
            PdfTextElement value = line.valueAfter("Sequência:");
            if (value != null) {
                return Integer.parseInt(value.text().trim());
            }
        }
        throw new IllegalStateException("Sequência não encontrada no pedido.");
    }

    private long parseOrderId(List<Line> block) {
        for (Line line : block) {
            // O primeiro "Pedido:" do bloco é o número do pedido;
            // "Data Pedido:" e o "Pedido:" repetido vêm depois.
            PdfTextElement label = line.label("Pedido:");
            if (label != null && label.x() > 200 && label.x() < 400) {
                PdfTextElement value = line.valueAfter("Pedido:");
                if (value != null) {
                    return Long.parseLong(value.text().trim());
                }
            }
        }
        throw new IllegalStateException("Número do pedido não encontrado.");
    }

    private LocalDate parseOrderDate(List<Line> block) {
        for (Line line : block) {
            PdfTextElement value = line.valueAfter("Data Pedido:");
            if (value == null) {
                // O extrator pode separar "Data" e "Pedido:".
                PdfTextElement data = line.label("Data");
                PdfTextElement pedido = line.label("Pedido:");
                if (data != null && pedido != null
                        && Math.abs(data.x() - pedido.x()) < 40) {
                    value = line.valueAfter("Pedido:");
                }
            }
            if (value != null && value.text().trim().matches("\\d{2}/\\d{2}/\\d{4}")) {
                return LocalDate.parse(value.text().trim(), DATE_FORMAT);
            }
        }
        throw new IllegalStateException("Data do pedido não encontrada.");
    }

    private String parseLoadingInstruction(List<Line> block) {
        Line obsLine = null;
        Line tableHeader = null;
        for (Line line : block) {
            if (obsLine == null && line.label("Obs:") != null) {
                obsLine = line;
            }
            if (tableHeader == null && isTableHeader(line)) {
                tableHeader = line;
            }
        }
        if (obsLine == null || tableHeader == null) {
            return null;
        }

        float obsX = obsLine.label("Obs:").x();
        List<String> parts = new ArrayList<>();
        for (Line line : block) {
            if (line.page() != obsLine.page()
                    || line.y() < obsLine.y() - Y_TOLERANCE
                    || line.y() >= tableHeader.y()) {
                continue;
            }
            for (PdfTextElement element : line.elements()) {
                // A observação mora entre o rótulo Obs: e a coluna
                // da direita (Qtd. Caixa...), que começa bem depois.
                if (element.x() > obsX + 10 && element.x() < obsX + 120) {
                    parts.add(element.text().trim());
                }
            }
        }
        return parts.isEmpty() ? null : String.join(" ", parts);
    }

    // ------------------------------------------------------------------
    // Itens
    // ------------------------------------------------------------------

    private boolean isTableHeader(Line line) {
        return line.label("Código") != null;
    }

    private Columns measureColumns(Line header) {
        float codeX = header.label("Código").x();
        PdfTextElement description = header.label("Descrição");
        float codeTo = description != null ? description.x() - 5 : codeX + 30;

        PdfTextElement etiquette = firstLabelStartingWith(header, "Cod.");
        PdfTextElement unitValue = firstLabelStartingWith(header, "Vlr.");
        float etiquetteFrom = etiquette != null ? etiquette.x() - 5 : Float.MAX_VALUE;
        float etiquetteTo = unitValue != null ? unitValue.x() - 5 : Float.MAX_VALUE;

        PdfTextElement loaded = loadedQuantityLabel(header);
        PdfTextElement weight = header.label("Peso");
        float loadedFrom = loaded != null ? loaded.x() - 5 : Float.MAX_VALUE;
        float loadedTo = weight != null ? weight.x() - 5 : Float.MAX_VALUE;

        return new Columns(codeX - 5, codeTo,
                etiquetteFrom, etiquetteTo, loadedFrom, loadedTo);
    }

    private PdfTextElement firstLabelStartingWith(Line line, String prefix) {
        return line.elements().stream()
                .filter(e -> e.text().trim().startsWith(prefix))
                .findFirst()
                .orElse(null);
    }

    /** O "Qtd." que vem antes de "Carreg." no cabeçalho da tabela. */
    private PdfTextElement loadedQuantityLabel(Line header) {
        List<PdfTextElement> elements = header.elements();
        for (int i = 0; i < elements.size(); i++) {
            if (elements.get(i).text().trim().equalsIgnoreCase("Qtd. Carreg.")) {
                return elements.get(i);
            }
            if (elements.get(i).text().trim().equalsIgnoreCase("Qtd.")
                    && i + 1 < elements.size()
                    && elements.get(i + 1).text().trim().equalsIgnoreCase("Carreg.")) {
                return elements.get(i);
            }
        }
        return null;
    }

    private List<ItemOrder> parseItems(List<Line> block, int sequence) {
        Line header = block.stream()
                .filter(this::isTableHeader)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException(
                        "Cabeçalho da tabela de produtos não encontrado"
                                + " na sequência " + sequence + "."));
        Columns columns = measureColumns(header);

        List<ItemOrder> items = new ArrayList<>();
        Double subtotal = null;

        for (Line line : block) {
            if (line == header) {
                continue;
            }
            if (isSubtotalLine(line)) {
                PdfTextElement value = numericIn(line, columns.loadedFrom(), columns.loadedTo());
                if (value != null) {
                    subtotal = parseQuantity(value.text());
                }
                continue;
            }
            ItemOrder item = parseItemLine(line, columns);
            if (item != null) {
                items.add(item);
            }
        }

        if (items.isEmpty()) {
            throw new IllegalStateException(
                    "Nenhum item encontrado na sequência " + sequence + ".");
        }
        if (subtotal != null) {
            double sum = items.stream()
                    .mapToDouble(item -> item.quantity)
                    .sum();
            if (Math.abs(sum - subtotal) > SUBTOTAL_TOLERANCE) {
                throw new IllegalStateException(
                        "Sequência " + sequence + ": soma dos itens ("
                                + sum + " kg) difere do Sub Total impresso ("
                                + subtotal + " kg). Algum item foi lido"
                                + " errado ou ficou para trás.");
            }
        }
        return items;
    }

    private boolean isSubtotalLine(Line line) {
        return line.elements().stream()
                .anyMatch(e -> e.text().trim().equalsIgnoreCase("Sub Total:")
                        || e.text().trim().equalsIgnoreCase("Sub"));
    }

    private ItemOrder parseItemLine(Line line, Columns columns) {
        PdfTextElement code = numericIn(line, columns.codeFrom(), columns.codeTo());
        if (code == null || !code.text().trim().matches("\\d+")) {
            return null;
        }
        PdfTextElement quantity = numericIn(line, columns.loadedFrom(), columns.loadedTo());
        if (quantity == null) {
            // Código sem quantidade do lado não é item:
            // é número de cabeçalho que caiu na coluna.
            return null;
        }

        ItemOrder item = new ItemOrder();
        item.productCode = Long.parseLong(code.text().trim());
        item.quantity = parseQuantity(quantity.text());

        PdfTextElement etiquette = numericIn(line, columns.etiquetteFrom(), columns.etiquetteTo());
        if (etiquette != null && etiquette.text().trim().matches("\\d+")) {
            item.etiquetteCode = etiquette.text().trim();
        }
        return item;
    }

    private PdfTextElement numericIn(Line line, float from, float to) {
        return line.elements().stream()
                .filter(e -> e.x() >= from && e.x() < to)
                .filter(e -> e.text().trim().matches("-?[\\d.]+,\\d{2}|\\d+"))
                .findFirst()
                .orElse(null);
    }

    private double parseQuantity(String value) {
        return Double.parseDouble(
                value.trim().replace(".", "").replace(",", "."));
    }
}
