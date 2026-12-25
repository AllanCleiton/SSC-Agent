package com.allancleitonppma.sscagent.infrastructure.adapters.excel;

import com.allancleitonppma.sscagent.application.ports.PalletReader;
import com.allancleitonppma.sscagent.domain.model.entities.stockEntities.Pallet;
import com.allancleitonppma.sscagent.infrastructure.Utils.DefaultAddressParser;
import com.allancleitonppma.sscagent.infrastructure.config.AddressProfileLoader;
import com.allancleitonppma.sscagent.infrastructure.dto.AddressPattern;
import com.allancleitonppma.sscagent.infrastructure.dto.IdIntegration;
import com.allancleitonppma.sscagent.infrastructure.dto.PalletDto;
import com.allancleitonppma.sscagent.infrastructure.exceptions.SpreadsheetReadException;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.allancleitonppma.sscagent.infrastructure.Utils.ExcelManipulation.*;


public class ExcelLoaderPallet implements PalletReader {
    private final Path arquivo;
    private final  Map<String, Integer> addressProfile;



    public ExcelLoaderPallet(Path path) throws IOException {
        this.arquivo = path;
        AddressProfileLoader addressProfileLoader = new AddressProfileLoader();
        addressProfile = addressProfileLoader.load(Path.of("Data", "addressProfile.yaml")).getAddressProfile();

    }

    public PalletDto load(String idPallet) throws IOException {

        try (InputStream inputStream = Files.newInputStream(arquivo);
             Workbook workbook = criarWorkbook(arquivo, inputStream)) {

            Sheet sheet = workbook.getSheetAt(0);

            // Ignora a primeira linha, que é o cabeçalho.
            for (int i = 1; i <= sheet.getLastRowNum(); i++) {

                Row row = sheet.getRow(i);

                if (row == null) {
                    continue;
                }

                /*
                 * Segunda coluna = Etiq Produto.
                 *
                 * Se estiver vazia, a linha inteira é ignorada.
                 */
                String etiquetaPallet = getString(row.getCell(0));

                if (etiquetaPallet.isBlank()) {
                    continue;
                }

                if (normalize(etiquetaPallet).equals(normalize(idPallet))) {
                    return new PalletDto(
                            getString(row.getCell(0)),
                            getString(row.getCell(1)),
                            getString(row.getCell(2)),
                            getDouble(row.getCell(3)),
                            getInteger(row.getCell(4)),
                            getString(row.getCell(5)),
                            getString(row.getCell(6)),
                            getInteger(row.getCell(7)),
                            getInteger(row.getCell(8))

                    );

                }
            }
        }

        return null;
    }

    private List<PalletDto> loadAll(String code) throws IOException {

        List<PalletDto> pallets = new ArrayList<>();

        try (InputStream inputStream = Files.newInputStream(arquivo);
             Workbook workbook = criarWorkbook(arquivo, inputStream)) {

            Sheet sheet = workbook.getSheetAt(0);

            // Ignora a primeira linha, que é o cabeçalho.
            for (int i = 1; i <= sheet.getLastRowNum(); i++) {

                Row row = sheet.getRow(i);
                try{
                    if (row == null) {
                        continue;
                    }

                    /*
                     * Segunda coluna = Etiq Produto.
                     *
                     * Se estiver vazia, a linha inteira é ignorada.
                     */
                    String etiquetaPallet = getString(row.getCell(0));
                    String codepalle = getString(row.getCell(2));

                    if (etiquetaPallet.isBlank()) {
                        continue;
                    }

                    //if( codepalle.replace(".", "").replace(",00", "").equals(code)) {
                    if( code == null || codepalle.replace(".", "").replace(",00", "").equals(code)) {
                        PalletDto palletDto = new PalletDto(
                                getString(row.getCell(0)),
                                getString(row.getCell(1)),
                                getString(row.getCell(2)),
                                getDouble(row.getCell(3)),
                                getInteger(row.getCell(4)),
                                getString(row.getCell(5)),
                                getString(row.getCell(6)),
                                getInteger(row.getCell(7)),
                                getInteger(row.getCell(8))

                        );
                        pallets.add(palletDto);
                    }
                } catch (RuntimeException e) {
                    throw new SpreadsheetReadException(
                            "Erro ao ler " + arquivo.getFileName()
                                    + ", linha " + (i + 1) + ": " + e.getMessage(), e);
                }


            }
        }



        return pallets;
    }

    private Pallet mapPallet(PalletDto palletDto){
        Pallet pallet = new Pallet();

        AddressPattern pattern = new AddressPattern("CAM", "R", "A");
        DefaultAddressParser addressParser = new DefaultAddressParser(pattern ,addressProfile );

        pallet.setPalletID(palletDto.etiquetaPalet);
        pallet.setStatus(palletDto.situacao);
        pallet.setProductCode(palletDto.apontamento);
        pallet.setProductDescription(palletDto.produto);

        pallet.setExpectedBoxCount(palletDto.totalCaixas == null ? 0 : palletDto.totalCaixas);
        pallet.setDaysToExpire(palletDto.diasAVencer == null ? 0 : palletDto.diasAVencer);

        pallet.setAddress( addressParser.parse(palletDto.local));  //<- tem que consertar aqui.
        pallet.setSankhyaId(IdIntegration.getIntegrationIds().get(palletDto.apontamento));

        return pallet;
    }

    public Pallet palletLoad(String id) throws IOException {
        PalletDto dto = load(id);
        return dto == null ? null : mapPallet(dto);
    }

    @Override
    public List<Pallet> palletLoadAll(String code) throws IOException {
        return loadAll(code)
                .stream()
                .map(this::mapPallet)
                .toList();
    }

    @Override
    public List<Pallet> palletLoadAll() throws IOException {
        return loadAll(null)
                .stream()
                .map(this::mapPallet)
                .toList();
    }

    /*
     * Normaliza um código vindo da planilha ou da chamada para a forma
     * canônica, para a comparação não depender de como o número foi
     * formatado:
     *  - "11.046,00" (pt-BR, como o getString formata célula numérica)
     *    vira "11046";
     *  - "346.925,00" vira "346925";
     *  - "11046.0" e " 11046 " viram "11046";
     *  - valor com decimal de verdade ("1.234.567,89") vira
     *    "1234567.89", sem separador de milhar e sem zeros à toa;
     *  - texto que não é número (ex.: código com letras) só perde os
     *    espaços das pontas; vazio continua vazio.
     */
    private static String normalize(String value) {
        if (value == null) {
            return "";
        }
        String normalized = value.trim();
        String canonico;
        if (normalized.matches("-?\\d{1,3}(\\.\\d{3})+(,\\d+)?")
                || normalized.matches("-?\\d+,\\d+")) {
            // Número em pt-BR: '.' é milhar e ',' é o decimal.
            canonico = normalized.replace(".", "").replace(',', '.');
        } else if (normalized.matches("-?\\d+(\\.\\d+)?")) {
            // Número simples: "11046" ou "11046.0".
            canonico = normalized;
        } else {
            return normalized;
        }
        double numero = Double.parseDouble(canonico);
        if (numero == Math.rint(numero) && Math.abs(numero) < 1e15) {
            return String.valueOf((long) numero);
        }
        return new BigDecimal(canonico).stripTrailingZeros().toPlainString();
    }
}
