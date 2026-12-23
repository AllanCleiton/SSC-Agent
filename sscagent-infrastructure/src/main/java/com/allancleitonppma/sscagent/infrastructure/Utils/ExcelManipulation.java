package com.allancleitonppma.sscagent.infrastructure.Utils;

import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

public class ExcelManipulation {
    public static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("dd/MM/yyyy");

    public static Workbook criarWorkbook(Path path, InputStream inputStream)
            throws IOException {

        String nome = path.getFileName()
                .toString()
                .toLowerCase();

        if (nome.endsWith(".xls")) {
            return new HSSFWorkbook(inputStream);
        }

        if (nome.endsWith(".xlsx")) {
            return new XSSFWorkbook(inputStream);
        }

        throw new IllegalArgumentException(
                "Formato de path não suportado: " + path
        );
    }

    public static String getString(Cell cell) {

        if (cell == null) {
            return "";
        }

        DataFormatter formatter = new DataFormatter();

        return formatter.formatCellValue(cell).trim();
    }

    public static Long getLong(Cell cell) {

        String valor = getString(cell);

        if (valor.isBlank()) {
            return null;
        }

        return new java.math.BigDecimal(normalizeNumber(valor)).longValueExact();
    }

    public static Integer getInteger(Cell cell) {

        String valor = getString(cell);

        if (valor.isBlank()) {
            return null;
        }

        return new java.math.BigDecimal(normalizeNumber(valor)).intValueExact();
    }

    public static Double getDouble(Cell cell) {

        String valor = getString(cell);

        if (valor == null || valor.isBlank()) {
            return null;
        }

        valor = valor.trim()
                .replace(".", "")
                .replace(",", ".");

        return Double.valueOf(valor);
    }

    public static LocalDate getData(Cell cell) {

        if (cell == null) {
            return null;
        }

        if (cell.getCellType() == CellType.NUMERIC
                && DateUtil.isCellDateFormatted(cell)) {

            return cell.getLocalDateTimeCellValue().toLocalDate();
        }

        String valor = getString(cell);

        if (valor.isBlank()) {
            return null;
        }

        return LocalDate.parse(valor, DATE_FORMAT);
    }

    private static String normalizeNumber(String valor) {
        String v = valor.trim().replace(" ", "").replace("\u00A0", "");
        boolean temPonto = v.contains(".");
        boolean temVirgula = v.contains(",");
        if (temPonto && temVirgula) {
            if (v.lastIndexOf(',') > v.lastIndexOf('.')) {
                v = v.replace(".", "").replace(",", ".");
            } else {
                v = v.replace(",", "");
            }
        } else if (temVirgula) {
            v = v.matches("-?\\d{1,3}(,\\d{3})+")
                    ? v.replace(",", "")
                    : v.replace(",", ".");
        } else if (temPonto) {
            if (v.matches("-?\\d{1,3}(\\.\\d{3})+")) {
                v = v.replace(".", "");
            }
        }
        return v;
    }
}
