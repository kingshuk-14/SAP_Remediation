package com.s4cc.service;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Turns an uploaded functional or technical specification into plain text for the prompt.
 *
 * The extraction is deliberately lossy in one direction only: it never invents text. If a format
 * cannot be read the caller gets a readable error naming the format, never a silent empty string —
 * an empty requirement would let the model improvise a whole program from nothing.
 */
@Service
public class SpecExtractionService {

    /** One file's contribution, reported back to the UI so the user can see what was recovered. */
    public record Extracted(String fileName, String format, String text, int chars, boolean truncated) {
    }

    /** Combined result of a multi-file upload. */
    public record Extraction(List<Extracted> files, String text, int chars, boolean truncated) {
    }

    private static final int MAX_CHARS_PER_FILE = 24_000;
    private static final int MAX_COMBINED_CHARS = 40_000;

    public Extraction extract(List<MultipartFile> files) {
        List<Extracted> out = new ArrayList<>();
        for (MultipartFile f : files) {
            if (f == null || f.isEmpty()) continue;
            String name = f.getOriginalFilename() == null ? "spec" : f.getOriginalFilename();
            String format = extension(name);
            String raw = switch (format) {
                case "pdf" -> fromPdf(f);
                case "docx" -> fromDocx(f);
                case "xlsx", "xlsm" -> fromXlsx(f);
                case "txt", "md", "csv" -> fromPlain(f);
                case "doc" -> throw new IllegalArgumentException(
                        "Legacy .doc is not read directly — save it as .docx or PDF and upload that.");
                default -> throw new IllegalArgumentException(
                        "Unsupported format '" + format + "' for " + name + ". Use PDF, DOCX, XLSX, TXT or MD.");
            };
            String text = normalise(raw);
            if (text.isBlank()) {
                throw new IllegalArgumentException("No text could be read from " + name
                        + " — it may be a scanned image. Export a text PDF or paste the requirement instead.");
            }
            boolean truncated = false;
            if (text.length() > MAX_CHARS_PER_FILE) {
                text = text.substring(0, MAX_CHARS_PER_FILE);
                truncated = true;
            }
            out.add(new Extracted(name, format, text, text.length(), truncated));
        }
        if (out.isEmpty()) throw new IllegalArgumentException("Attach at least one specification file.");

        StringBuilder combined = new StringBuilder();
        for (Extracted e : out) {
            combined.append("\n--- ").append(e.fileName()).append(" ---\n").append(e.text()).append('\n');
        }
        String all = combined.toString().trim();
        boolean truncated = truncatedCombined(out);
        if (all.length() > MAX_COMBINED_CHARS) {
            all = all.substring(0, MAX_COMBINED_CHARS);
            truncated = true;
        }
        return new Extraction(out, all, all.length(), truncated);
    }

    private static boolean truncatedCombined(List<Extracted> files) {
        return files.stream().anyMatch(Extracted::truncated);
    }

    private static String fromPdf(MultipartFile f) {
        try (InputStream in = f.getInputStream(); PDDocument doc = PDDocument.load(in)) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            return stripper.getText(doc);
        } catch (Exception e) {
            throw new IllegalArgumentException("Could not read PDF " + f.getOriginalFilename() + ": " + e.getMessage(), e);
        }
    }

    private static String fromDocx(MultipartFile f) {
        StringBuilder b = new StringBuilder();
        try (InputStream in = f.getInputStream(); XWPFDocument doc = new XWPFDocument(in)) {
            for (XWPFParagraph p : doc.getParagraphs()) {
                String t = p.getText();
                if (t != null && !t.isBlank()) b.append(t.trim()).append('\n');
            }
            for (XWPFTable table : doc.getTables()) {
                b.append('\n');
                for (XWPFTableRow row : table.getRows()) {
                    List<String> cells = new ArrayList<>();
                    for (XWPFTableCell c : row.getTableCells()) cells.add(c.getText().trim());
                    b.append(String.join(" | ", cells)).append('\n');
                }
                b.append('\n');
            }
            return b.toString();
        } catch (Exception e) {
            throw new IllegalArgumentException("Could not read DOCX " + f.getOriginalFilename() + ": " + e.getMessage(), e);
        }
    }

    private static String fromXlsx(MultipartFile f) {
        StringBuilder b = new StringBuilder();
        DataFormatter fmt = new DataFormatter();
        try (InputStream in = f.getInputStream(); Workbook wb = WorkbookFactory.create(in)) {
            for (int s = 0; s < wb.getNumberOfSheets(); s++) {
                Sheet sheet = wb.getSheetAt(s);
                b.append("\n## ").append(sheet.getSheetName()).append('\n');
                for (Row row : sheet) {
                    List<String> cells = new ArrayList<>();
                    row.forEach(c -> cells.add(fmt.formatCellValue(c).trim()));
                    String line = String.join(" | ", cells).trim();
                    if (!line.replace("|", "").isBlank()) b.append(line).append('\n');
                }
            }
            return b.toString();
        } catch (Exception e) {
            throw new IllegalArgumentException("Could not read XLSX " + f.getOriginalFilename() + ": " + e.getMessage(), e);
        }
    }

    private static String fromPlain(MultipartFile f) {
        try (InputStream in = f.getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalArgumentException("Could not read " + f.getOriginalFilename() + ": " + e.getMessage(), e);
        }
    }

    private static String extension(String name) {
        int i = name.lastIndexOf('.');
        return i < 0 ? "" : name.substring(i + 1).toLowerCase(Locale.ROOT);
    }

    /** Collapses runs of blank lines and trailing spaces without touching the wording. */
    private static String normalise(String s) {
        return s.replace("\r\n", "\n").replace('\r', '\n')
                .replaceAll("[ \t]+\n", "\n")
                .replaceAll("\n{3,}", "\n\n")
                .trim();
    }
}
