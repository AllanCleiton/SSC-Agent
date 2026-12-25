package com.allancleitonppma.sscagent.infrastructure.adapters.excel;

import com.allancleitonppma.sscagent.application.ports.StockUpdate;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.PickingMap;
import com.allancleitonppma.sscagent.domain.model.entities.productEntities.StockBox;
import com.allancleitonppma.sscagent.domain.model.entities.stockEntities.Pallet;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Baixa de um mapa nas planilhas de estoque.
 *
 * Pallet.xls: 0=Etiqueta Palete, 4=Total Caixas, 8=Dias a Vencer.
 * StockBox.xls: 1=Etiq Mãe, 6=Dias a Vencer, 7=Data Val, 14=Pacotes.
 *
 * Regras: palete inteiro exclui a linha do palete e as caixas dele;
 * palete parcial diminui o Total Caixas e remove as caixas da
 * StockBox; caixa a caixa diminui o palete de cada caixa e remove
 * as linhas correspondentes. Se o Total Caixas zerar, a linha do
 * palete sai. O Dias a Vencer do palete é recalculado pela caixa
 * mais velha que sobrou. Total Líquido não é atualizado (decisão
 * do Allan: palete é tratado por quantidade de caixas).
 *
 * As duas planilhas são escritas em arquivos temporários e só
 * substituem os originais no fim; quem chama guarda snapshot para
 * rollback se algo falhar.
 */
public class ExcelStockUpdater implements StockUpdate {

    private static final int PALLET_ID = 0;
    private static final int PALLET_TOTAL_BOXES = 4;
    private static final int PALLET_DAYS = 8;

    private static final int BOX_MOTHER_ID = 1;
    private static final int BOX_DAYS = 6;
    private static final int BOX_EXPIRATION = 7;
    private static final int BOX_PACKAGES = 14;

    private final Path palletFile;
    private final Path stockBoxFile;
    private final DataFormatter formatter = new DataFormatter();



    public ExcelStockUpdater(Path palletFile, Path stockBoxFile) {
        this.palletFile = palletFile;
        this.stockBoxFile = stockBoxFile;
    }

    /** Aplica a baixa de um mapa. Falha = exceção, nada é gravado. */
    public void applyMap(PickingMap map) throws IOException {
        boolean byPallets = !map.getPallets().isEmpty();
        boolean byBoxes = !map.getBoxes().isEmpty();
        if (!byPallets && !byBoxes) {
            throw new IOException("mapa sem paletes e sem caixas "
                    + "(pendência, nada para baixar)");
        }

        // Perfil que planeja só parte das caixas de um palete sem
        // marcar parcial: não dá para saber quanto sai de cada
        // palete. Falha registrada é melhor que baixar a mais.
        if (byPallets && map.getPalletToRemoveBoxes() == null) {
            int palletTotal = 0;
            for (Pallet pallet : map.getPallets()) {
                palletTotal += pallet.getExpectedBoxCount();
            }
            if (map.getPlannedBoxes() < palletTotal) {
                throw new IOException("mapa planeja "
                        + map.getPlannedBoxes() + "cx em paletes de "
                        + palletTotal + "cx sem parcial marcado");
            }
        }

        try (Workbook palletBook = open(palletFile);
             Workbook stockBook = open(stockBoxFile)) {
            Sheet pallets = palletBook.getSheetAt(0);
            Sheet boxes = stockBook.getSheetAt(0);

            if (byPallets) {
                for (Pallet pallet : map.getPallets()) {
                    boolean partial = map.getPalletToRemoveBoxes() != null
                            && sameId(map.getPalletToRemoveBoxes()
                            .getPalletID(), pallet.getPalletID());
                    if (partial) {
                        int remove = map.getQuantityToRemove() == null
                                ? 0 : map.getQuantityToRemove();
                        removeBoxesFromPallet(pallets, boxes,
                                pallet.getPalletID(), remove, null);
                    } else {
                        removeWholePallet(pallets, boxes,
                                pallet.getPalletID());
                    }
                }
            }

            if (byBoxes) {
                Map<String, List<StockBox>> byMother =
                        new LinkedHashMap<>();
                for (StockBox box : map.getBoxes()) {
                    if (box == null || box.palletId == null
                            || box.palletId.isBlank()) {
                        throw new IOException(
                                "caixa coletada sem etiqueta mãe");
                    }
                    byMother.computeIfAbsent(box.palletId.trim(),
                            key -> new ArrayList<>()).add(box);
                }
                for (Map.Entry<String, List<StockBox>> entry
                        : byMother.entrySet()) {
                    removeBoxesFromPallet(pallets, boxes,
                            entry.getKey(), entry.getValue().size(),
                            entry.getValue());
                }
            }

            writeBoth(palletBook, stockBook);
        }
    }

    private void removeWholePallet(Sheet pallets, Sheet boxes,
                                   String palletId) throws IOException {
        int row = findPalletRow(pallets, palletId);
        if (row < 0) {
            throw new IOException("palete " + palletId
                    + " não encontrado no Pallet.xls");
        }
        deleteRow(pallets, row);
        // Caixas do palete inteiro: apaga todas as da etiqueta mãe.
        // Palete sem caixa na StockBox (planilhas divergentes) não
        // é erro aqui: a linha do palete já saiu.
        List<Integer> boxRows = boxRowsOf(boxes, palletId);
        deleteRows(boxes, boxRows);
    }

    private void removeBoxesFromPallet(Sheet pallets, Sheet boxes,
                                       String palletId, int remove,
                                       List<StockBox> collected)
            throws IOException {
        if (remove <= 0) {
            throw new IOException("quantidade a remover inválida: "
                    + remove + " (palete " + palletId + ")");
        }
        int row = findPalletRow(pallets, palletId);
        if (row < 0) {
            throw new IOException("palete " + palletId
                    + " não encontrado no Pallet.xls");
        }
        int total = intCell(pallets.getRow(row)
                .getCell(PALLET_TOTAL_BOXES));
        if (remove > total) {
            throw new IOException("palete " + palletId + " tem "
                    + total + "cx, mapa pede remover " + remove + "cx");
        }

        List<Integer> candidates = boxRowsOf(boxes, palletId);
        if (candidates.size() < remove) {
            throw new IOException("palete " + palletId + " tem só "
                    + candidates.size() + " caixas na StockBox, "
                    + "mapa pede remover " + remove + "cx");
        }

        List<Integer> chosen = chooseBoxRows(boxes, candidates,
                remove, collected);
        deleteRows(boxes, chosen);

        int remaining = total - remove;
        if (remaining == 0) {
            deleteRow(pallets, row);
        } else {
            Row palletRow = pallets.getRow(row);
            palletRow.getCell(PALLET_TOTAL_BOXES)
                    .setCellValue(remaining);
            // Dias a Vencer = caixa mais velha que sobrou.
            Integer minDays = minDaysOf(boxes, palletId);
            if (minDays != null) {
                Cell days = palletRow.getCell(PALLET_DAYS);
                if (days == null) {
                    days = palletRow.createCell(PALLET_DAYS);
                }
                days.setCellValue(minDays);
            }
        }
    }

    /**
     * Quais linhas da StockBox saem: sem caixas coletadas (parcial),
     * as primeiras; com caixas coletadas (condição), prefere mesma
     * validade e mesmos pacotes da caixa coletada.
     */
    private List<Integer> chooseBoxRows(Sheet boxes,
                                        List<Integer> candidates,
                                        int remove,
                                        List<StockBox> collected) {
        List<Integer> pool = new ArrayList<>(candidates);
        List<Integer> chosen = new ArrayList<>();
        if (collected != null) {
            for (StockBox box : collected) {
                Integer best = null;
                for (Integer rowIndex : pool) {
                    Row row = boxes.getRow(rowIndex);
                    boolean samePackages = box.getPackages() != null
                            && box.getPackages() == intCell(
                            row.getCell(BOX_PACKAGES));
                    boolean sameExpiration =
                            box.getExpirationDate() != null
                                    && formatter.formatCellValue(
                                            row.getCell(BOX_EXPIRATION)).trim()
                                    .equals(box.getExpirationDate()
                                            .format(java.time.format
                                                    .DateTimeFormatter
                                                    .ofPattern(
                                                            "dd/MM/yyyy")));
                    if (samePackages && sameExpiration) {
                        best = rowIndex;
                        break;
                    }
                    if (best == null && samePackages) {
                        best = rowIndex;
                    }
                }
                if (best == null && !pool.isEmpty()) {
                    best = pool.get(0);
                }
                if (best != null) {
                    chosen.add(best);
                    pool.remove(best);
                }
            }
        }
        while (chosen.size() < remove && !pool.isEmpty()) {
            chosen.add(pool.remove(0));
        }
        return chosen;
    }

    private int findPalletRow(Sheet pallets, String palletId) {
        for (int i = 1; i <= pallets.getLastRowNum(); i++) {
            Row row = pallets.getRow(i);
            if (row != null && sameId(
                    formatter.formatCellValue(
                            row.getCell(PALLET_ID)), palletId)) {
                return i;
            }
        }
        return -1;
    }

    private List<Integer> boxRowsOf(Sheet boxes, String palletId) {
        List<Integer> rows = new ArrayList<>();
        for (int i = 1; i <= boxes.getLastRowNum(); i++) {
            Row row = boxes.getRow(i);
            if (row != null && sameId(
                    formatter.formatCellValue(
                            row.getCell(BOX_MOTHER_ID)), palletId)) {
                rows.add(i);
            }
        }
        return rows;
    }

    private Integer minDaysOf(Sheet boxes, String palletId) {
        Integer min = null;
        for (Integer rowIndex : boxRowsOf(boxes, palletId)) {
            int days = intCell(boxes.getRow(rowIndex)
                    .getCell(BOX_DAYS));
            if (min == null || days < min) {
                min = days;
            }
        }
        return min;
    }

    private void deleteRows(Sheet sheet, List<Integer> rows) {
        List<Integer> sorted = new ArrayList<>(rows);
        sorted.sort((a, b) -> Integer.compare(b, a));
        for (Integer rowIndex : sorted) {
            deleteRow(sheet, rowIndex);
        }
    }

    private void deleteRow(Sheet sheet, int rowIndex) {
        int last = sheet.getLastRowNum();
        if (rowIndex < last) {
            sheet.shiftRows(rowIndex + 1, last, -1);
        }
        Row lastRow = sheet.getRow(last);
        if (lastRow != null) {
            sheet.removeRow(lastRow);
        }
    }

    private void writeBoth(Workbook palletBook, Workbook stockBook)
            throws IOException {
        Path palletTmp = palletFile.resolveSibling(
                palletFile.getFileName() + ".tmp");
        Path stockTmp = stockBoxFile.resolveSibling(
                stockBoxFile.getFileName() + ".tmp");
        try (OutputStream out = Files.newOutputStream(palletTmp)) {
            palletBook.write(out);
        }
        try (OutputStream out = Files.newOutputStream(stockTmp)) {
            stockBook.write(out);
        }
        Files.move(palletTmp, palletFile,
                StandardCopyOption.REPLACE_EXISTING);
        Files.move(stockTmp, stockBoxFile,
                StandardCopyOption.REPLACE_EXISTING);
    }

    private Workbook open(Path file) throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            String name = file.getFileName().toString().toLowerCase();
            if (name.endsWith(".xlsx")) {
                return new XSSFWorkbook(in);
            }
            return new HSSFWorkbook(in);
        }
    }

    private int intCell(Cell cell) {
        if (cell == null) {
            return 0;
        }
        String value = formatter.formatCellValue(cell).trim();
        if (value.isBlank()) {
            return 0;
        }
        return (int) Math.round(Double.parseDouble(
                value.replace(".", "").replace(',', '.')));
    }

    private boolean sameId(String a, String b) {
        return normalizeId(a).equals(normalizeId(b));
    }

    /** "310.458,00", "310458.0" e "310458" viram o mesmo id. */
    private String normalizeId(String value) {
        if (value == null) {
            return "";
        }
        String normalized = value.trim();
        if (normalized.matches("-?\\d{1,3}(\\.\\d{3})+(,\\d+)?")
                || normalized.matches("-?\\d+,\\d+")) {
            normalized = normalized.replace(".", "").replace(',', '.');
        }
        if (normalized.matches("-?\\d+(\\.\\d+)?")) {
            double number = Double.parseDouble(normalized);
            if (number == Math.rint(number)
                    && Math.abs(number) < 1e15) {
                return String.valueOf((long) number);
            }
            return new BigDecimal(normalized)
                    .stripTrailingZeros().toPlainString();
        }
        return normalized;
    }
}
