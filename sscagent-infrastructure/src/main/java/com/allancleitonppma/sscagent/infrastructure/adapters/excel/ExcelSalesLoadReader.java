package com.allancleitonppma.sscagent.infrastructure.adapters.excel;

import com.allancleitonppma.sscagent.application.ports.SalesLoadReader;
import com.allancleitonppma.sscagent.domain.model.entities.orderEntities.ItemOrder;
import com.allancleitonppma.sscagent.domain.model.entities.orderEntities.Order;
import com.allancleitonppma.sscagent.domain.model.entities.orderEntities.SalesLoad;
import com.allancleitonppma.sscagent.infrastructure.exceptions.SpreadsheetReadException;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import static com.allancleitonppma.sscagent.infrastructure.Utils.ExcelManipulation.*;

/**
 * Lê a consolidação de pedidos exportada do SAG em Excel:
 * código Sankhya, apontamento, caixas e peso líquido.
 *
 * A planilha não traz pedido nem cliente, então cada linha
 * vira um pedido mocado: sequência 0, cliente 0 e número de
 * pedido sequencial a partir de 1, para a edição na tabela
 * continuar funcionando.
 */
public class ExcelSalesLoadReader implements SalesLoadReader {

    @Override
    public SalesLoad read(Path file) throws IOException {
        SalesLoad salesLoad = new SalesLoad();
        long nextOrderId = 1;

        try (InputStream inputStream = Files.newInputStream(file);
             Workbook workbook = criarWorkbook(file, inputStream)) {

            Sheet sheet = workbook.getSheetAt(0);

            // Ignora a primeira linha, que é o cabeçalho.
            for (int i = 1; i <= sheet.getLastRowNum(); i++) {
                Row row = sheet.getRow(i);
                if (row == null || getString(row.getCell(0)).isBlank()) {
                    continue;
                }
                try {
                    ItemOrder item = new ItemOrder();
                    item.productCode = getLong(row.getCell(0));
                    item.etiquetteCode = String.valueOf(getLong(row.getCell(1)));
                    // Caixas vêm na coluna 2, mas quem manda na
                    // necessidade continua sendo o peso líquido,
                    // igual ao romaneio em PDF.
                    item.quantity = getDouble(row.getCell(3));

                    Order order = new Order();
                    order.orderId = nextOrderId++;
                    order.customerId = 0;
                    order.sequence = 0;
                    order.lines.add(item);
                    salesLoad.Orders.add(order);
                } catch (RuntimeException e) {
                    throw new SpreadsheetReadException(
                            "Erro ao ler " + file.getFileName()
                                    + ", linha " + (i + 1) + ": "
                                    + e.getMessage(), e);
                }
            }
        }
        return salesLoad;
    }
}