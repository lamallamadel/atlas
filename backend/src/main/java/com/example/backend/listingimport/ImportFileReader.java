package com.example.backend.listingimport;

import com.opencsv.CSVParserBuilder;
import com.opencsv.CSVReader;
import com.opencsv.CSVReaderBuilder;
import com.opencsv.exceptions.CsvException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.dhatim.fastexcel.reader.Cell;
import org.dhatim.fastexcel.reader.CellType;
import org.dhatim.fastexcel.reader.ReadableWorkbook;
import org.dhatim.fastexcel.reader.Row;
import org.dhatim.fastexcel.reader.Sheet;

/**
 * Lit un fichier d'import : classeur Excel {@code .xlsx} (première feuille) ou CSV. Un CSV
 * enregistré par Excel en français utilise le point-virgule et souvent l'encodage Windows-1252 : le
 * séparateur ({@code ;}, {@code ,} ou tabulation) est déduit de la ligne d'en-tête et l'encodage
 * est UTF-8 (avec ou sans BOM) si le fichier est de l'UTF-8 valide, Windows-1252 sinon.
 */
public final class ImportFileReader {

    public static final long MAX_BYTES = 10L * 1024 * 1024;
    public static final int MAX_ROWS = 2000;
    public static final int MAX_COLUMNS = 60;

    private static final Charset WINDOWS_1252 = Charset.forName("windows-1252");

    private ImportFileReader() {}

    public static ImportTable read(String filename, byte[] bytes) {
        return read(filename, bytes, null);
    }

    /**
     * @param sheet feuille à lire dans un classeur Excel ; sans elle, la première feuille qui a des
     *     lignes. Une feuille vide demandée est refusée en le disant (SF-31, EX-QDD-004).
     */
    public static ImportTable read(String filename, byte[] bytes, String sheet) {
        if (bytes == null || bytes.length == 0) {
            throw new IllegalArgumentException("Le fichier est vide.");
        }
        if (bytes.length > MAX_BYTES) {
            throw new IllegalArgumentException("Le fichier dépasse 10 Mo.");
        }
        String name = filename == null ? "" : filename.toLowerCase(Locale.ROOT);
        if (name.endsWith(".xlsx")) {
            return readXlsx(bytes, sheet);
        }
        if (name.endsWith(".csv") || name.endsWith(".txt")) {
            return readCsv(bytes);
        }
        if (name.endsWith(".xls")) {
            throw new IllegalArgumentException(
                    "Ancien format Excel (.xls) : enregistrez le fichier en .xlsx ou en CSV.");
        }
        throw new IllegalArgumentException("Format accepté : Excel (.xlsx) ou CSV.");
    }

    // ── CSV ─────────────────────────────────────────────────────────────────────────────────

    static ImportTable readCsv(byte[] bytes) {
        String text = decode(bytes);
        char separator = separatorOf(firstLine(text));
        List<String[]> lines;
        try (CSVReader reader =
                new CSVReaderBuilder(new StringReader(text))
                        .withCSVParser(new CSVParserBuilder().withSeparator(separator).build())
                        .build()) {
            lines = reader.readAll();
        } catch (IOException | CsvException | RuntimeException e) {
            throw new IllegalArgumentException(
                    "Ce fichier ne peut pas être lu. Enregistrez-le en .xlsx ou en .csv.");
        }
        List<List<String>> rows = new ArrayList<>();
        for (String[] line : lines) {
            rows.add(new ArrayList<>(List.of(line)));
        }
        return toTable(rows);
    }

    /** UTF-8 si le fichier en est (BOM retiré), Windows-1252 sinon (CSV Excel français). */
    public static String decode(byte[] bytes) {
        int offset =
                bytes.length >= 3
                                && (bytes[0] & 0xff) == 0xef
                                && (bytes[1] & 0xff) == 0xbb
                                && (bytes[2] & 0xff) == 0xbf
                        ? 3
                        : 0;
        ByteBuffer buffer = ByteBuffer.wrap(bytes, offset, bytes.length - offset);
        try {
            return StandardCharsets.UTF_8
                    .newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(buffer)
                    .toString();
        } catch (CharacterCodingException e) {
            return new String(bytes, offset, bytes.length - offset, WINDOWS_1252);
        }
    }

    public static String firstLine(String text) {
        for (String line : text.split("\\R", -1)) {
            if (!line.isBlank()) {
                return line;
            }
        }
        return "";
    }

    /** Séparateur le plus présent hors guillemets dans la ligne d'en-tête ; virgule par défaut. */
    public static char separatorOf(String header) {
        int semicolons = 0;
        int commas = 0;
        int tabs = 0;
        boolean quoted = false;
        for (char c : header.toCharArray()) {
            if (c == '"') {
                quoted = !quoted;
            } else if (!quoted) {
                if (c == ';') semicolons++;
                else if (c == ',') commas++;
                else if (c == '\t') tabs++;
            }
        }
        if (semicolons > commas && semicolons >= tabs) return ';';
        if (tabs > commas && tabs > semicolons) return '\t';
        return ',';
    }

    // ── Excel ───────────────────────────────────────────────────────────────────────────────

    static ImportTable readXlsx(byte[] bytes) {
        return readXlsx(bytes, null);
    }

    static ImportTable readXlsx(byte[] bytes, String wanted) {
        Map<String, List<List<String>>> byName = new LinkedHashMap<>();
        try (InputStream in = new ByteArrayInputStream(bytes);
                ReadableWorkbook workbook = new ReadableWorkbook(in)) {
            for (Sheet sheet : workbook.getSheets().toList()) {
                byName.put(sheet.getName(), rowsOf(sheet));
            }
        } catch (IOException | RuntimeException e) {
            if (e instanceof IllegalArgumentException iae) {
                throw iae;
            }
            throw new IllegalArgumentException(
                    "Ce fichier ne peut pas être lu. Enregistrez-le en .xlsx ou en .csv.");
        }
        if (byName.isEmpty()) {
            throw new IllegalArgumentException("Classeur sans feuille.");
        }
        List<ImportTable.Sheet> sheets = new ArrayList<>();
        byName.forEach(
                (n, rows) ->
                        sheets.add(
                                new ImportTable.Sheet(
                                        n, (int) rows.stream().filter(r -> !isBlank(r)).count())));
        String chosen;
        if (wanted != null && !wanted.isBlank()) {
            if (!byName.containsKey(wanted)) {
                throw new IllegalArgumentException(
                        "Le classeur n'a pas de feuille « " + wanted + " ».");
            }
            chosen = wanted;
        } else {
            chosen =
                    sheets.stream()
                            .filter(sh -> sh.filledRows() > 0)
                            .map(ImportTable.Sheet::name)
                            .findFirst()
                            .orElseThrow(
                                    () ->
                                            new IllegalArgumentException(
                                                    "Le fichier ne contient aucune ligne."));
        }
        List<List<String>> rows = byName.get(chosen);
        if (rows.stream().allMatch(ImportFileReader::isBlank)) {
            throw new IllegalArgumentException(
                    "La feuille « " + chosen + " » est vide : choisissez une autre feuille.");
        }
        return toTable(rows).inSheet(chosen, List.copyOf(sheets));
    }

    private static List<List<String>> rowsOf(Sheet sheet) throws IOException {
        List<List<String>> rows = new ArrayList<>();
        try (var stream = sheet.openStream()) {
            var iterator = stream.iterator();
            int expectedRow = 1;
            while (iterator.hasNext()) {
                Row row = iterator.next();
                // Lignes entièrement vides absentes du fichier : on les garde, pour que les numéros
                // de ligne restent ceux d'Excel.
                while (expectedRow < row.getRowNum()) {
                    rows.add(new ArrayList<>());
                    expectedRow++;
                }
                List<String> values = new ArrayList<>();
                for (int c = 0; c < Math.min(row.getCellCount(), MAX_COLUMNS); c++) {
                    values.add(text(row.getCell(c)));
                }
                rows.add(values);
                expectedRow = row.getRowNum() + 1;
                if (rows.size() > MAX_ROWS + 50) {
                    break;
                }
            }
        }
        return rows;
    }

    private static String text(Cell cell) {
        if (cell == null || cell.getType() == CellType.EMPTY) {
            return null;
        }
        if (cell.getType() == CellType.NUMBER) {
            BigDecimal number = cell.asNumber();
            return number == null ? null : number.stripTrailingZeros().toPlainString();
        }
        return cell.getText();
    }

    // ── Commun ──────────────────────────────────────────────────────────────────────────────

    /** Première ligne non vide = en-têtes ; lignes entièrement vides ignorées ensuite. */
    private static ImportTable toTable(List<List<String>> raw) {
        int headerIndex = -1;
        for (int i = 0; i < raw.size(); i++) {
            if (!isBlank(raw.get(i))) {
                headerIndex = i;
                break;
            }
        }
        if (headerIndex < 0) {
            throw new IllegalArgumentException("Le fichier ne contient aucune ligne.");
        }
        List<String> headers = new ArrayList<>();
        for (String h : raw.get(headerIndex)) {
            headers.add(h == null ? "" : h.replace(' ', ' ').strip());
        }
        while (!headers.isEmpty() && headers.get(headers.size() - 1).isEmpty()) {
            headers.remove(headers.size() - 1);
        }
        if (headers.isEmpty()) {
            throw new IllegalArgumentException(
                    "La première ligne doit porter les noms de colonnes.");
        }
        if (headers.size() > MAX_COLUMNS) {
            throw new IllegalArgumentException(
                    "Le fichier a plus de " + MAX_COLUMNS + " colonnes.");
        }
        List<List<String>> data = new ArrayList<>();
        for (int i = headerIndex + 1; i < raw.size(); i++) {
            data.add(raw.get(i));
        }
        // Lignes vides de fin retirées ; celles du milieu restent (numérotation), ignorées à
        // l'import.
        while (!data.isEmpty() && isBlank(data.get(data.size() - 1))) {
            data.remove(data.size() - 1);
        }
        long filled = data.stream().filter(r -> !isBlank(r)).count();
        if (filled > MAX_ROWS) {
            throw new IllegalArgumentException(
                    "Le fichier a plus de "
                            + MAX_ROWS
                            + " lignes : découpez-le en plusieurs fichiers.");
        }
        return new ImportTable(headers, data, headerIndex + 2);
    }

    static boolean isBlank(List<String> row) {
        return row.stream().allMatch(v -> v == null || v.replace(' ', ' ').isBlank());
    }
}
