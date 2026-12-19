package com.allancleitonppma.sscagent.application.services;

import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.InterpretedOrder;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.PickingMap;
import com.allancleitonppma.sscagent.domain.model.entities.productEntities.StockBox;
import com.allancleitonppma.sscagent.domain.model.entities.stockEntities.Address;
import com.allancleitonppma.sscagent.domain.model.entities.stockEntities.Pallet;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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
 * Mapa coletado caixa a caixa (ConditionStrategy) não tem palete,
 * mas cada caixa carrega o endereço dela: as caixas são agrupadas
 * por posição e toda posição sai com seta e quantidade, porque
 * nunca é o palete inteiro. Ex.: {@code 11046 5cx Cam 3 Rua 11 = 1C->5cx}.
 */
public class CollectionMapFormatter {

    public String format(List<PickingMap> pickingMaps) {
        List<SectionLine> forklift = new ArrayList<>();
        List<SectionLine> ground = new ArrayList<>();
        List<String> pending = new ArrayList<>();

        if (pickingMaps != null) {
            java.util.Set<String> seenMaps = new java.util.HashSet<>();
            for (PickingMap pickingMap : pickingMaps) {
                // A mesma coleta não entra duas vezes: se a lista vier
                // com o mapa repetido (mesmo pedido, mesmos paletes/
                // caixas), a segunda cópia é ignorada — senão cada
                // linha duplica e o total dobra.
                if (pickingMap != null && seenMaps.add(signatureOf(pickingMap))) {
                    collect(pickingMap, forklift, ground, pending);
                }
            }
        }

        // Pendência repetida aparece uma vez só.
        pending = new ArrayList<>(new java.util.LinkedHashSet<>(pending));

        StringBuilder text = new StringBuilder();
        appendSection(text, "Separação da Empilhadeira.", forklift);
        appendSection(text, "Separação do chão.", ground);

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

            Address address = pallet.getAddress();
            int level = numberIn(address.getLevel());
            boolean isGround = level == 1;
            String displayCode = displayCode(pickingMap, code, packagesOf(pallet));
            String key = (isGround ? "ground" : "forklift")
                    + "|" + displayCode
                    + "|" + address.getZone()
                    + "|" + address.getStreet();

            SectionLine line = linesBySectionAndStreet.computeIfAbsent(
                    key,
                    ignored -> new SectionLine(displayCode, address.getZone(), address.getStreet())
            );

            boolean partial = isPartial(pickingMap, pallet);
            int boxes = partial && pickingMap.getQuantityToRemove() != null
                    ? pickingMap.getQuantityToRemove()
                    : pallet.getExpectedBoxCount();

            line.boxes += boxes;
            line.positions.add(new Position(
                    level,
                    address.getModule(),
                    partial && boxes < pallet.getExpectedBoxCount()
                            ? positionName(level, address.getModule()) + "->" + boxes + "cx"
                            : positionName(level, address.getModule())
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
                .comparingInt((SectionLine line) -> numberIn(line.zone))
                .thenComparingInt(line -> numberIn(line.street))
                .thenComparing(line -> line.code));

        if (!text.isEmpty()) {
            text.append(System.lineSeparator());
        }
        text.append(title).append(System.lineSeparator());

        Map<String, Integer> totalByCode = new LinkedHashMap<>();
        for (SectionLine line : lines) {
            totalByCode.merge(line.code, line.boxes, Integer::sum);
        }

        java.util.Set<String> shownCodes = new java.util.HashSet<>();
        for (SectionLine line : lines) {
            line.positions.sort(Comparator
                    .comparingInt(Position::level)
                    .thenComparing(Position::module,
                            Comparator.nullsLast(String::compareTo)));

            String positions = String.join(" ",
                    line.positions.stream().map(Position::text).toList());
            String location = "Cam " + numberIn(line.zone)
                    + "  Rua " + numberIn(line.street)
                    + " = " + positions;

            if (shownCodes.contains(line.code)) {
                text.append(" ".repeat(19)).append(location);
            } else {
                text.append(String.format("%-10s %-7s %s",
                        line.code, totalByCode.get(line.code) + "cx", location));
                shownCodes.add(line.code);
            }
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
