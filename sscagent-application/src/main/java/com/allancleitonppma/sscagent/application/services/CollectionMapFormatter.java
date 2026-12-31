package com.allancleitonppma.sscagent.application.services;

import com.allancleitonppma.sscagent.domain.model.entities.orderEntities.OrderIdentity;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.InterpretedOrder;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.PickingMap;
import com.allancleitonppma.sscagent.domain.model.entities.productEntities.StockBox;
import com.allancleitonppma.sscagent.domain.model.entities.stockEntities.Address;
import com.allancleitonppma.sscagent.domain.model.entities.stockEntities.Pallet;

import java.util.*;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/**
 * Formata os mapas gerados no estilo compacto de coleta:
 *
 * <pre>
 * Separação da Empilhadeira.
 * 3006  18cx   Cam 1  Rua 20 = 2B-&gt;18cx
 *
 * Separação do chão.
 * 11076 36cx   Cam 3  Rua 15 = 1A 1B 1C-&gt;2cx
 *
 * Produtos não encontrados / pendências.
 * 2703  sem caixa de referência
 * 1026  faltam 1cx
 * </pre>
 *
 * Posição sem seta é palete inteiro. Posição com seta é o palete
 * parcial, e o número depois da seta é quantas caixas tirar dele.
 *
 * Só o frango 11046 ganha a referência de pacotes por caixa entre
 * colchetes, ex.: {@code 11046[8] 5cx Cam 3 Rua 11 = 1C->5cx}.
 * Tamanhos diferentes do 11046 saem em linhas separadas.
 *
 * Mapa especial — pedido com condição (ConditionStrategy) ou cliente
 * com regra de coleta (ClientStrategy, identificada pelo carimbo
 * {@code clientRuleDescription} do PickingMap) — sai em bloco próprio,
 * com a identidade do pedido no cabeçalho, para o pessoal da coleta
 * física saber de quem são as caixas:
 *
 * <pre>
 * *PEDIDO ESPECIAL
 * SEQUENCIA: 6
 * CLIENTE: 874544
 * CONDIÇÃO: DIAS &gt;= 39
 * ---------------------------------------------------------------------
 * 5009       38cx    Cam 5  Rua 14 = 2B-&gt;12cx  val. 25/01/2027
 *                            Rua 15 = 7A-&gt;26cx  val. 25/01/2027
 * </pre>
 *
 * No bloco especial toda posição sai com seta e quantidade, seguida
 * da validade das caixas daquela posição (agrupando também pela
 * validade: mesma rua com validades diferentes vira linhas
 * separadas). Continuação na mesma câmara indenta até a rua; câmara
 * nova volta a mostrar "Cam n Rua n". Cliente com regra em várias
 * sequências lista todas no cabeçalho (SEQUENCIAS: 6, 7). Mapa comum
 * não muda: continua nas seções empilhadeira/chão, sem cabeçalho.
 *
 * Mapa coletado caixa a caixa (ConditionStrategy) não tem palete,
 * mas cada caixa carrega o endereço dela: as caixas são agrupadas
 * por posição e toda posição sai com seta e quantidade, porque
 * nunca é o palete inteiro. Ex.: {@code 11046 5cx Cam 3 Rua 11 = 1C->5cx}.
 */
public class CollectionMapFormatter {

    public String format(List<PickingMap> pickingMaps) {
        List<SectionLine> forklift = new ArrayList<>();
        List<SectionLine> ground = new ArrayList<>();
        List<PickingMap> special = new ArrayList<>();
        List<String> pending = new ArrayList<>();

        if (pickingMaps != null) {
            java.util.Set<String> seenMaps = new java.util.HashSet<>();
            for (PickingMap pickingMap : pickingMaps) {
                // A mesma coleta não entra duas vezes: se a lista vier
                // com o mapa repetido (mesmo pedido, mesmos paletes/
                // caixas), a segunda cópia é ignorada — senão cada
                // linha duplica e o total dobra.
                if (pickingMap != null && seenMaps.add(signatureOf(pickingMap))) {
                    if (isSpecial(pickingMap)) {
                        special.add(pickingMap);
                    } else {
                        collect(pickingMap, forklift, ground, pending);
                    }
                }
            }
        }

        // Pendência repetida aparece uma vez só.
        pending = new ArrayList<>(new java.util.LinkedHashSet<>(pending));

        StringBuilder text = new StringBuilder();
        appendSection(text, "Separação da Empilhadeira.", forklift);
        appendSection(text, "Separação do chão.", ground);
        for (PickingMap pickingMap : special) {
            if (!text.isEmpty()) {
                text.append(System.lineSeparator());
            }
            text.append(formatSpecial(pickingMap))
                    .append(System.lineSeparator());
        }

        if (!pending.isEmpty()) {
            if (!text.isEmpty()) {
                text.append(System.lineSeparator());
            }
            text.append("Produtos não encontrados / pendências.")
                    .append(System.lineSeparator());
            for (String line : pending) {
                text.append(line).append(System.lineSeparator());
            }
        }

        return text.toString().stripTrailing();
    }

    /**
     * Assinatura da coleta para reconhecer mapa repetido na lista:
     * código + pedidas/planejadas + etiquetas dos paletes (ou das
     * caixas, no mapa caixa a caixa) + parcial.
     */
    private String signatureOf(PickingMap pickingMap) {
        StringBuilder signature = new StringBuilder(codeOf(pickingMap));
        // Identidade entra na assinatura: dois pedidos especiais do
        // mesmo produto, de sequências diferentes, são coletas
        // diferentes e nunca se apagam como duplicados.
        for (OrderIdentity identity : identitiesOf(pickingMap)) {
            signature.append("|seq=").append(identity.sequence())
                    .append(":cli=").append(identity.customerId());
        }
        InterpretedOrder firstOrder = firstOrder(pickingMap);
        signature.append("|cond=")
                .append(firstOrder == null ? null : firstOrder.getCondition())
                .append("|regra=").append(pickingMap.getClientRuleDescription());
        signature.append('|').append(pickingMap.getRequestedBoxes());
        signature.append('|').append(pickingMap.getPlannedBoxes());

        if (pickingMap.getPallets() != null && !pickingMap.getPallets().isEmpty()) {
            for (Pallet pallet : pickingMap.getPallets()) {
                signature.append("|P").append(pallet == null ? null : pallet.getPalletID());
            }
            Pallet partial = pickingMap.getPalletToRemoveBoxes();
            signature.append("|parcial=")
                    .append(partial == null ? null : partial.getPalletID())
                    .append(':').append(pickingMap.getQuantityToRemove());
        } else if (pickingMap.getBoxes() != null) {
            signature.append("|caixas=").append(pickingMap.getBoxes().size());
            for (StockBox box : pickingMap.getBoxes()) {
                if (box == null) {
                    signature.append("|Cnull");
                    continue;
                }
                ParsedAddress address = parseAddress(box.getAddress());
                signature.append("|C")
                        .append(address == null ? null : address.zone())
                        .append(':').append(address == null ? null : address.street())
                        .append(':').append(address == null ? 0 : address.level())
                        .append(':').append(address == null ? null : address.module())
                        .append(':').append(box.getPackages())
                        .append(':').append(box.getNetWeight());
            }
        }
        return signature.toString();
    }

    // ------------------------------------------------------------------
    // Mapa especial: condição do pedido ou cliente com regra
    // ------------------------------------------------------------------

    /**
     * Especial é o mapa de pedido com condição (expressão interpretada
     * ou texto de condição) ou o mapa carimbado pela ClientStrategy
     * com a descrição da regra do cliente. O resto é mapa comum.
     */
    private boolean isSpecial(PickingMap pickingMap) {
        if (pickingMap.getClientRuleDescription() != null
                && !pickingMap.getClientRuleDescription().isBlank()) {
            return true;
        }
        InterpretedOrder order = firstOrder(pickingMap);
        return order != null
                && (order.getExpression() != null
                || meaningfulCondition(order.getCondition()) != null);
    }

    private InterpretedOrder firstOrder(PickingMap pickingMap) {
        if (pickingMap.getOrders() == null || pickingMap.getOrders().isEmpty()) {
            return null;
        }
        return pickingMap.getOrders().get(0);
    }

    private String meaningfulCondition(String condition) {
        if (condition == null || condition.isBlank()
                || condition.equals("null")) {
            return null;
        }
        return condition.trim();
    }

    /**
     * Identidades (sequência + cliente) de todos os pedidos do mapa,
     * sem repetir. Item antigo, sem lista de identidades, cai para os
     * campos singulares do pedido.
     */
    private List<OrderIdentity> identitiesOf(PickingMap pickingMap) {
        List<OrderIdentity> identities = new ArrayList<>();
        if (pickingMap.getOrders() == null) {
            return identities;
        }
        for (InterpretedOrder order : pickingMap.getOrders()) {
            if (order == null) {
                continue;
            }
            if (order.getIdentities() != null && !order.getIdentities().isEmpty()) {
                for (OrderIdentity identity : order.getIdentities()) {
                    if (identity != null && !identities.contains(identity)) {
                        identities.add(identity);
                    }
                }
            } else if (order.getSequence() != null || order.getCustomerId() != null) {
                OrderIdentity identity = new OrderIdentity(
                        order.getSequence(), order.getCustomerId());
                if (!identities.contains(identity)) {
                    identities.add(identity);
                }
            }
        }
        return identities;
    }

    private String formatSpecial(PickingMap pickingMap) {
        String code = codeOf(pickingMap);
        InterpretedOrder order = firstOrder(pickingMap);
        List<OrderIdentity> identities = identitiesOf(pickingMap);

        List<String> sequences = new ArrayList<>();
        List<String> customers = new ArrayList<>();
        for (OrderIdentity identity : identities) {
            if (identity.sequence() != null
                    && !sequences.contains(String.valueOf(identity.sequence()))) {
                sequences.add(String.valueOf(identity.sequence()));
            }
            if (identity.customerId() != null
                    && !customers.contains(String.valueOf(identity.customerId()))) {
                customers.add(String.valueOf(identity.customerId()));
            }
        }

        StringBuilder text = new StringBuilder();
        text.append("*PEDIDO ESPECIAL").append(System.lineSeparator());
        if (!sequences.isEmpty()) {
            text.append(sequences.size() == 1 ? "SEQUENCIA: " : "SEQUENCIAS: ")
                    .append(String.join(", ", sequences))
                    .append(System.lineSeparator());
        }
        if (!customers.isEmpty()) {
            text.append(customers.size() == 1 ? "CLIENTE: " : "CLIENTES: ")
                    .append(String.join(", ", customers))
                    .append(System.lineSeparator());
        }
        String condition = order == null
                ? null : meaningfulCondition(order.getCondition());
        if (condition != null) {
            text.append("CONDIÇÃO: ").append(condition)
                    .append(System.lineSeparator());
        }

        text.append("-".repeat(69)).append(System.lineSeparator());

        // Validade só aparece (e só separa linhas) quando a condição
        // fala de data/dias ou é regra de cliente. Condição só de PAC
        // não mostra validade nem separa a mesma rua por validade.
        boolean showValidity =
                condition != null
                        && condition.toUpperCase()
                        .matches(".*\\b(DIAS|VAL|PRO)\\b.*");

        List<SpecialLine> lines = specialLines(pickingMap, code, showValidity);
        if (lines.isEmpty()) {
            text.append(code).append("  ")
                    .append(pendingWithoutPallets(pickingMap, code)
                            .substring(code.length()).trim());
            return text.toString();
        }

        int totalBoxes = 0;
        for (SpecialLine line : lines) {
            totalBoxes += line.boxes;
        }

        lines.sort(Comparator
                .comparingInt((SpecialLine line) -> numberIn(line.zone))
                .thenComparingInt(line -> numberIn(line.street))
                .thenComparing(line -> line.validity, Comparator.nullsLast(String::compareTo)));

        String previousZone = null;
        boolean first = true;
        for (SpecialLine line : lines) {

            line.positions.sort(Comparator
                    .comparingInt(Position::level)
                    .thenComparing(Position::module,
                            Comparator.nullsLast(String::compareTo)));

            String validity = !showValidity || line.validity == null ? "" : "  val. " + line.validity;

            if (first) {
                appendWrapped(text, String.format("%-10s %-7s Cam %d  Rua %d = ",
                                line.displayCode, totalBoxes + "cx",
                                numberIn(line.zone), numberIn(line.street)),
                        line.positions, validity);
                first = false;
            } else if (line.zone != null && line.zone.equals(previousZone)) {
                appendWrapped(text, " ".repeat(26) + "Rua "
                                + numberIn(line.street) + " = ",
                        line.positions, validity);
            } else {
                text.append(System.lineSeparator());
                appendWrapped(text, " ".repeat(19) + "Cam "
                                + numberIn(line.zone) + "  Rua "
                                + numberIn(line.street) + " = ",
                        line.positions, validity);
            }
            text.append(System.lineSeparator());
            previousZone = line.zone;
        }

        if (pickingMap.getDeficit() != null && pickingMap.getDeficit() > 0) {
            text.append(code).append("  faltam ")
                    .append(formatNumber(pickingMap.getDeficit())).append("cx")
                    .append(System.lineSeparator());
        }
        return text.toString().stripTrailing();
    }

    private void appendWrapped(StringBuilder text, String prefix,
                               List<Position> positions, String validity) {
        int indent = prefix.length();
        StringBuilder line = new StringBuilder(prefix);
        List<String> tokens = new ArrayList<>(
                positions.stream().map(Position::text).toList());
        if (validity != null && !validity.isBlank()) {
            tokens.add(validity.trim());
        }
        for (String token : tokens) {
            if (line.length() > indent
                    && line.length() + 1 + token.length() > 69) {
                text.append(line).append(System.lineSeparator());
                line = new StringBuilder(" ".repeat(indent));
            }
            if (line.length() > indent) {
                line.append(' ');
            }
            line.append(token);
        }
        text.append(line);
    }

    /**
     * Linhas do bloco especial agrupadas por câmara/rua/validade (e
     * tamanho, no 11046). Mapa por caixas agrupa as caixas coletadas;
     * mapa por paletes usa cada palete como posição, com a quantidade
     * a tirar e a validade das caixas dele — sem caixa conhecida no
     * palete, a validade sai em dias a vencer do próprio palete.
     */
    private List<SpecialLine> specialLines(PickingMap pickingMap, String code,
                                           boolean showValidity) {
        Map<String, SpecialLine> linesByKey = new LinkedHashMap<>();
        Map<String, Map<String, Integer>> boxesByLineAndPosition =
                new LinkedHashMap<>();

        if (pickingMap.getPallets() != null && !pickingMap.getPallets().isEmpty()) {
            for (Pallet pallet : pickingMap.getPallets()) {
                if (pallet == null) {
                    continue;
                }
                ParsedAddress address = parseAddress(pallet.getAddress());
                if (address == null) {
                    continue;
                }
                boolean partial = isPartial(pickingMap, pallet);
                int boxes = partial && pickingMap.getQuantityToRemove() != null
                        ? pickingMap.getQuantityToRemove()
                        : pallet.getExpectedBoxCount();
                String displayCode = displayCode(pickingMap, code, packagesOf(pallet));
                String validity = showValidity ? palletValidity(pallet) : null;
                String key = displayCode + "|" + address.zone() + "|"
                        + address.street() + "|" + validity;
                linesByKey.computeIfAbsent(key, ignored -> new SpecialLine(
                        displayCode, address.zone(), address.street(), validity));
                boxesByLineAndPosition
                        .computeIfAbsent(key, ignored -> new LinkedHashMap<>())
                        .merge(address.level() + "|" + address.module(),
                                boxes, Integer::sum);
            }
        } else if (pickingMap.getBoxes() != null) {
            for (StockBox box : pickingMap.getBoxes()) {
                ParsedAddress address = box == null
                        ? null : parseAddress(box.getAddress());
                if (address == null) {
                    continue;
                }
                String displayCode = displayCode(pickingMap, code, box.getPackages());
                String validity = showValidity ? boxValidity(box) : null;
                String key = displayCode + "|" + address.zone() + "|"
                        + address.street() + "|" + validity;
                linesByKey.computeIfAbsent(key, ignored -> new SpecialLine(
                        displayCode, address.zone(), address.street(), validity));
                boxesByLineAndPosition
                        .computeIfAbsent(key, ignored -> new LinkedHashMap<>())
                        .merge(address.level() + "|" + address.module(),
                                1, Integer::sum);
            }
        }

        List<SpecialLine> lines = new ArrayList<>();
        for (Map.Entry<String, SpecialLine> entry : linesByKey.entrySet()) {
            SpecialLine line = entry.getValue();
            for (Map.Entry<String, Integer> position
                    : boxesByLineAndPosition.get(entry.getKey()).entrySet()) {
                String[] parts = position.getKey().split("\\|", -1);
                int level = Integer.parseInt(parts[0]);
                String module = parts.length > 1 ? parts[1] : "";
                int boxes = position.getValue();
                line.boxes += boxes;
                line.positions.add(new Position(level, module,
                        positionName(level, module) + "->" + boxes + "cx"));
            }
            lines.add(line);
        }
        return lines;
    }

    private static final DateTimeFormatter VALIDITY_FORMAT =
            DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private String boxValidity(StockBox box) {
        LocalDate expiration = box == null ? null : box.getExpirationDate();
        return expiration == null ? null : expiration.format(VALIDITY_FORMAT);
    }

    /**
     * Validade do palete: a data das caixas dele, quando conhecidas
     * (a mais velha primeiro; faixa quando há mais de uma). Sem caixa
     * conhecida, os dias a vencer do palete — que pela regra do
     * estoque são os da caixa mais velha dele.
     */
    private String palletValidity(Pallet pallet) {
        java.util.TreeSet<LocalDate> dates = new java.util.TreeSet<>();
        if (pallet.getBoxes() != null) {
            for (StockBox box : pallet.getBoxes()) {
                if (box != null && box.getExpirationDate() != null) {
                    dates.add(box.getExpirationDate());
                }
            }
        }
        if (dates.size() == 1) {
            return dates.first().format(VALIDITY_FORMAT);
        }
        if (dates.size() > 1) {
            return dates.first().format(VALIDITY_FORMAT)
                    + " a " + dates.last().format(VALIDITY_FORMAT);
        }
        return pallet.getDaysToExpire() + " dias a vencer";
    }

    private static final class SpecialLine {
        private final String displayCode;
        private final String zone;
        private final String street;
        private final String validity;
        private final List<Position> positions = new ArrayList<>();
        private int boxes;

        private SpecialLine(String displayCode, String zone,
                            String street, String validity) {
            this.displayCode = displayCode;
            this.zone = zone;
            this.street = street;
            this.validity = validity;
        }
    }


    private void collect(
            PickingMap pickingMap,
            List<SectionLine> forklift,
            List<SectionLine> ground,
            List<String> pending
    ) {
        String code = codeOf(pickingMap);

        if (pickingMap.getPallets() == null || pickingMap.getPallets().isEmpty()) {
            if (pickingMap.getBoxes() != null && !pickingMap.getBoxes().isEmpty()) {
                collectBoxes(pickingMap, code, forklift, ground, pending);
            } else {
                pending.add(pendingWithoutPallets(pickingMap, code));
            }
            return;
        }

        Map<String, SectionLine> linesBySectionAndStreet = new LinkedHashMap<>();

        for (Pallet pallet : pickingMap.getPallets()) {
            if (pallet == null || pallet.getAddress() == null) {
                pending.add(code + "  palete sem endereço");
                continue;
            }

            ParsedAddress address = parseAddress(pallet.getAddress());
            if (address == null) {
                pending.add(code + "  palete sem endereço");
                continue;
            }
            int level = address.level();
            boolean isGround = level == 1;
            String displayCode = displayCode(pickingMap, code, packagesOf(pallet));
            String key = (isGround ? "ground" : "forklift")
                    + "|" + displayCode
                    + "|" + address.zone()
                    + "|" + address.street();

            SectionLine line = linesBySectionAndStreet.computeIfAbsent(
                    key,
                    ignored -> new SectionLine(displayCode, address.zone(), address.street())
            );

            boolean partial = isPartial(pickingMap, pallet);
            int boxes = partial && pickingMap.getQuantityToRemove() != null
                    ? pickingMap.getQuantityToRemove()
                    : pallet.getExpectedBoxCount();

            line.boxes += boxes;
            line.positions.add(new Position(
                    level,
                    address.module(),
                    partial && boxes < pallet.getExpectedBoxCount()
                            ? positionName(level, address.module()) + "->" + boxes + "cx"
                            : positionName(level, address.module())
            ));
        }

        for (Map.Entry<String, SectionLine> entry : linesBySectionAndStreet.entrySet()) {
            if (entry.getKey().startsWith("ground|")) {
                ground.add(entry.getValue());
            } else {
                forklift.add(entry.getValue());
            }
        }

        if (pickingMap.getDeficit() != null && pickingMap.getDeficit() > 0) {
            pending.add(code + "  faltam " + formatNumber(pickingMap.getDeficit()) + "cx");
        }
    }

    /**
     * Mapa por caixas (ConditionStrategy): agrupa as caixas coletadas
     * por câmara/rua e, dentro da linha, por posição (nível + módulo),
     * sempre com seta e quantidade — coleta caixa a caixa nunca é o
     * palete inteiro. Caixa sem endereço utilizável vira pendência.
     */
    private void collectBoxes(
            PickingMap pickingMap,
            String code,
            List<SectionLine> forklift,
            List<SectionLine> ground,
            List<String> pending
    ) {
        Map<String, SectionLine> linesBySectionAndStreet = new LinkedHashMap<>();
        Map<String, Map<String, Integer>> boxesByLineAndPosition = new LinkedHashMap<>();
        int withoutAddress = 0;

        for (StockBox box : pickingMap.getBoxes()) {
            ParsedAddress address = box == null ? null : parseAddress(box.getAddress());
            if (address == null) {
                withoutAddress++;
                continue;
            }

            boolean isGround = address.level() == 1;
            String displayCode = displayCode(pickingMap, code, box.getPackages());
            String key = (isGround ? "ground" : "forklift")
                    + "|" + displayCode
                    + "|" + address.zone()
                    + "|" + address.street();

            linesBySectionAndStreet.computeIfAbsent(
                    key,
                    ignored -> new SectionLine(displayCode, address.zone(), address.street())
            );
            boxesByLineAndPosition
                    .computeIfAbsent(key, ignored -> new LinkedHashMap<>())
                    .merge(address.level() + "|" + address.module(), 1, Integer::sum);
        }

        for (Map.Entry<String, SectionLine> entry : linesBySectionAndStreet.entrySet()) {
            SectionLine line = entry.getValue();
            for (Map.Entry<String, Integer> position
                    : boxesByLineAndPosition.get(entry.getKey()).entrySet()) {
                String[] parts = position.getKey().split("\\|", -1);
                int level = Integer.parseInt(parts[0]);
                String module = parts.length > 1 ? parts[1] : "";
                int boxes = position.getValue();

                line.boxes += boxes;
                line.positions.add(new Position(
                        level,
                        module,
                        positionName(level, module) + "->" + boxes + "cx"
                ));
            }

            if (entry.getKey().startsWith("ground|")) {
                ground.add(line);
            } else {
                forklift.add(line);
            }
        }

        if (withoutAddress > 0) {
            pending.add(code + "  " + withoutAddress + "cx sem endereço");
        }
    }

    /**
     * Lê câmara, rua, nível e módulo do Address. Se os campos vierem
     * vazios, cai para o endereço original no formato CAMnnRnnAnnX
     * (ex.: CAM03R11A01C = câmara 3, rua 11, posição 1C).
     * Sem endereço utilizável (ex.: "SEM ENDEREÇO"), devolve null.
     */
    private ParsedAddress parseAddress(Address address) {
        if (address == null) {
            return null;
        }

        String zone = address.getZone();
        String street = address.getStreet();
        String module = address.getModule();
        int level = numberIn(address.getLevel());

        if ((zone == null || street == null || module == null || level == 0)
                && address.getOriginal() != null) {
            java.util.regex.Matcher matcher = java.util.regex.Pattern
                    .compile("(?i)CAM\\s*(\\d+)\\s*R\\s*(\\d+)\\s*A\\s*(\\d+)\\s*([A-C])")
                    .matcher(address.getOriginal().trim());
            if (matcher.matches()) {
                if (zone == null) {
                    zone = "CAM" + matcher.group(1);
                }
                if (street == null) {
                    street = "R" + matcher.group(2);
                }
                if (level == 0) {
                    level = Integer.parseInt(matcher.group(3));
                }
                if (module == null) {
                    module = matcher.group(4).toUpperCase(java.util.Locale.ROOT);
                }
            }
        }

        if (zone == null || street == null || module == null || level == 0) {
            return null;
        }
        return new ParsedAddress(zone, street, module, level);
    }

    private record ParsedAddress(String zone, String street, String module, int level) {
    }

    private String pendingWithoutPallets(PickingMap pickingMap, String code) {
        if (pickingMap.getRequestedBoxes() == null) {
            return code + "  sem caixa de referência";
        }

        if (pickingMap.getDeficit() != null && pickingMap.getDeficit() > 0) {
            return code + "  faltam " + formatNumber(pickingMap.getDeficit()) + "cx";
        }

        return code + "  não encontrado";
    }

    private void appendSection(StringBuilder text, String title, List<SectionLine> lines) {
        if (lines.isEmpty()) {
            return;
        }

        lines.sort(Comparator

                .comparing((SectionLine line) -> line.code)

                .thenComparingInt(line -> numberIn(line.zone))

                .thenComparingInt(line -> numberIn(line.street)));

        if (!text.isEmpty()) {
            text.append(System.lineSeparator());
        }
        text.append(title).append(System.lineSeparator());

        Map<String, Integer> totalByCode = new LinkedHashMap<>();
        for (SectionLine line : lines) {
            totalByCode.merge(line.code, line.boxes, Integer::sum);
        }

        Map<String, Integer> streetsByCode = new LinkedHashMap<>();

        for (SectionLine line : lines) {

            streetsByCode.merge(line.code, 1, Integer::sum);

        }

        String previousCode = null;


        for (SectionLine line : lines) {

            line.positions.sort(Comparator
                    .comparing((Position position) -> position.text().contains("->"))
                    .thenComparingInt(Position::level)
                    .thenComparing(Position::module, Comparator.nullsLast(String::compareTo))
            );

            String positions = String.join(" ", line.positions.stream().map(Position::text).toList());

            String location = String.format("Cam %d  Rua %-2d = %s", numberIn(line.zone), numberIn(line.street), positions);

            if (previousCode != null && !previousCode.equals(line.code) && streetsByCode.get(previousCode) > 1) {

                text.append(System.lineSeparator());

            }

            if (line.code.equals(previousCode)) {
                text.append(" ".repeat(19)).append(location);
            } else {
                text.append(String.format("%-10s %-7s %s", line.code, totalByCode.get(line.code) + "cx", location));
            }

            previousCode = line.code;
            text.append(System.lineSeparator());
        }
    }

    /**
     * Só o 11046 mostra pacotes por caixa: 11046[8]. O tamanho vem das
     * caixas do palete/caixa coletada; se não vier, usa a condição
     * PAC = n do pedido. Sem tamanho conhecido, sai só 11046.
     */
    private String displayCode(PickingMap pickingMap, String code, Integer packages) {
        if (!"11046".equals(code)) {
            return code;
        }
        Integer size = validPackages(packages);
        if (size == null) {
            size = requestedPackages(pickingMap);
        }
        return size == null ? code : code + "[" + size + "]";
    }

    private Integer packagesOf(Pallet pallet) {
        if (pallet == null || pallet.getBoxes() == null) {
            return null;
        }
        for (StockBox box : pallet.getBoxes()) {
            Integer packages = box == null ? null : validPackages(box.getPackages());
            if (packages != null) {
                return packages;
            }
        }
        return null;
    }

    private Integer requestedPackages(PickingMap pickingMap) {
        if (pickingMap.getOrders() == null || pickingMap.getOrders().isEmpty()) {
            return null;
        }
        InterpretedOrder order = pickingMap.getOrders().get(0);

        // Reserva sem depender das classes de condição: lê o tamanho
        // direto do texto da condição do pedido, ex.: "PAC = 8".
        String condition = order.getCondition();
        if (condition == null || condition.isBlank()) {
            return null;
        }
        java.util.regex.Matcher matcher = java.util.regex.Pattern
                .compile("(?i)\\bPAC\\s*=\\s*(\\d+)")
                .matcher(condition);
        if (matcher.find()) {
            return validPackages(Integer.parseInt(matcher.group(1)));
        }
        return null;
    }

    private Integer validPackages(Integer packages) {
        return packages == null || packages <= 0 ? null : packages;
    }

    private String codeOf(PickingMap pickingMap) {
        if (pickingMap.getOrders() == null || pickingMap.getOrders().isEmpty()) {
            return "?";
        }
        InterpretedOrder order = pickingMap.getOrders().get(0);
        if (order.getEtiquetteCode() != null && !order.getEtiquetteCode().isBlank()) {
            return order.getEtiquetteCode();
        }
        return order.getProduct();
    }

    private boolean isPartial(PickingMap pickingMap, Pallet pallet) {
        Pallet partial = pickingMap.getPalletToRemoveBoxes();
        if (partial == null) {
            return false;
        }
        if (partial == pallet) {
            return true;
        }
        return partial.getPalletID() != null
                && partial.getPalletID().equals(pallet.getPalletID());
    }

    private String positionName(int level, String module) {
        return level + (module == null ? "" : module);
    }

    private int numberIn(String value) {
        if (value == null) {
            return 0;
        }
        String digits = value.replaceAll("\\D", "");
        return digits.isEmpty() ? 0 : Integer.parseInt(digits);
    }

    private String formatNumber(double value) {
        if (value == Math.rint(value)) {
            return String.valueOf((long) value);
        }
        return String.format("%.2f", value).replace('.', ',');
    }

    private static final class SectionLine {
        private final String code;
        private final String zone;
        private final String street;
        private final List<Position> positions = new ArrayList<>();
        private int boxes;

        private SectionLine(String code, String zone, String street) {
            this.code = code;
            this.zone = zone;
            this.street = street;
        }
    }

    private record Position(int level, String module, String text) {
    }
}
