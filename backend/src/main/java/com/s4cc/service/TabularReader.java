package com.s4cc.service;

import org.apache.poi.ss.usermodel.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Reads a tabular export into rows of strings. Handles CSV (any of , ; tab) and real .xlsx workbooks. */
public final class TabularReader {

    private TabularReader() {
    }

    public static List<List<String>> read(MultipartFile file) throws IOException {
        String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase();
        if (name.endsWith(".xlsx") || name.endsWith(".xlsm")) {
            return readXlsx(file.getInputStream());
        }
        if (name.endsWith(".xls")) {
            throw new IllegalArgumentException("Legacy .xls is not supported — save the export as .xlsx or CSV.");
        }
        byte[] bytes = file.getBytes();
        String text = new String(bytes, StandardCharsets.UTF_8);
        if (text.indexOf('\u0000') >= 0) {
            throw new IllegalArgumentException("The file looks binary. Upload a CSV or .xlsx export.");
        }
        return parseCsv(text);
    }

    public static List<List<String>> parseCsv(String raw) {
        String text = raw.replace("\uFEFF", "");
        int nl = text.indexOf('\n');
        String first = nl >= 0 ? text.substring(0, nl) : text;
        char delim = ',';
        int best = -1;
        for (char c : new char[]{',', ';', '\t', '|'}) {
            int count = 0;
            for (int i = 0; i < first.length(); i++) if (first.charAt(i) == c) count++;
            if (count > best) {
                best = count;
                delim = c;
            }
        }
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (quoted) {
                if (ch == '"') {
                    if (i + 1 < text.length() && text.charAt(i + 1) == '"') {
                        field.append('"');
                        i++;
                    } else {
                        quoted = false;
                    }
                } else {
                    field.append(ch);
                }
            } else if (ch == '"') {
                quoted = true;
            } else if (ch == delim) {
                row.add(field.toString());
                field.setLength(0);
            } else if (ch == '\n') {
                row.add(field.toString());
                field.setLength(0);
                rows.add(row);
                row = new ArrayList<>();
            } else if (ch != '\r') {
                field.append(ch);
            }
        }
        if (field.length() > 0 || !row.isEmpty()) {
            row.add(field.toString());
            rows.add(row);
        }
        rows.removeIf(r -> r.stream().allMatch(c -> c == null || c.isBlank()));
        return rows;
    }

    public static List<List<String>> readXlsx(InputStream in) throws IOException {
        List<List<String>> rows = new ArrayList<>();
        try (Workbook wb = WorkbookFactory.create(in)) {
            Sheet sheet = wb.getSheetAt(0);
            DataFormatter fmt = new DataFormatter();
            for (Row r : sheet) {
                int last = Math.max(r.getLastCellNum(), 0);
                List<String> cells = new ArrayList<>();
                for (int c = 0; c < last; c++) {
                    Cell cell = r.getCell(c, Row.MissingCellPolicy.RETURN_BLANK_AS_NULL);
                    cells.add(cell == null ? "" : fmt.formatCellValue(cell).trim());
                }
                rows.add(cells);
            }
        }
        rows.removeIf(r -> r.stream().allMatch(String::isBlank));
        return rows;
    }
}
