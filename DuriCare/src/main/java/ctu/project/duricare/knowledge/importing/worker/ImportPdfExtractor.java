package ctu.project.duricare.knowledge.importing.worker;

import java.io.IOException;
import java.io.Writer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSObject;
import org.apache.pdfbox.cos.COSStream;
import org.apache.pdfbox.io.RandomAccessReadBufferedFile;
import org.apache.pdfbox.pdfparser.PDFParser;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.text.PDFTextStripper;

import ctu.project.duricare.knowledge.importing.exception.ImportFailure;
import ctu.project.duricare.knowledge.importing.service.ImportPolicy;

import static ctu.project.duricare.knowledge.importing.dto.ImportDtos.Extraction;
import static ctu.project.duricare.knowledge.importing.dto.ImportDtos.Segment;

/** Runs only in the bounded extractor JVM in production. No OCR, rasterization or action execution. */
public final class ImportPdfExtractor {
    private ImportPdfExtractor() {
    }
    private static final class Encrypted extends IOException {
    }
    public static Extraction extract(Path file) {
        try (var input = new RandomAccessReadBufferedFile(file.toFile())) {
            // Loader delegates to PDFParser; intercept before its empty-password decryption path.
            var parser = new PDFParser(input) {
                @Override
                protected void prepareDecryption() throws IOException {
                    if (document.isEncrypted() || document.getTrailer().containsKey(COSName.ENCRYPT)) {
                        throw new Encrypted();
                    }
                    super.prepareDecryption();
                }
            };
            try (PDDocument pdf = parser.parse(false)) {
                if (pdf.isEncrypted()) {
                    throw new Encrypted();
                }
                int pages = pdf.getNumberOfPages();
                if (pages > 100) {
                    throw new ImportFailure(413, "page_limit");
                }
                inspect(pdf.getDocument().getTrailer(), new IdentityHashMap<>(), 0, new int[]{0});
                if (!pdf.getDocument().getObjectsByType(COSName.getPDFName("EmbeddedFile")).isEmpty()) {
                    throw new ImportFailure(422, "unsafe_document");
                }
                var text = new StringBuilder();
                var segments = new ArrayList<Segment>();
                int index = 0;
                var stripper = new PDFTextStripper();
                stripper.setSortByPosition(true);
                stripper.setLineSeparator("\n");
                stripper.setPageEnd("");
                for (PDPage ignored : pdf.getPages()) {
                    if (++index > 100) {
                        throw new ImportFailure(413, "page_limit");
                    }
                    stripper.setStartPage(index);
                    stripper.setEndPage(index);
                    final int remaining = ImportPolicy.TEXT_UNITS - text.length() - (text.length() > 0 ? 1 : 0);
                    var writer = new LimitedWriter(Math.max(remaining, 0));
                    stripper.writeText(pdf, writer);
                    String page = ImportPolicy.normalize(writer.value());
                    if (text.length() > 0) {
                        text.append('\n');
                    }
                    int start = text.length();
                    text.append(page);
                    ImportPolicy.textLimit(text.toString());
                    if (!page.isEmpty()) {
                        segments.add(ImportTextExtractor.segment(segments.size(), start, text.length(),
                                ImportTextExtractor.locator("PDF_PAGE", "page" + index, null, null, (long) index,
                                        (long) index, null, null, null, null, null)));
                    }
                }
                if (index != pages) {
                    throw new ImportFailure(422, "pdf_corrupt");
                }
                if (!ImportTextExtractor.hasText(text.toString())) {
                    throw new ImportFailure(422, "pdf_no_text", List.of(new ImportFailure.Field("file", "OCR_REQUIRED",
                            "No text layer was extracted; use manual text entry.")));
                }
                return ImportTextExtractor.result("PDFBox", "3.0.8", text.toString(), segments,
                        List.of("PDF_READING_ORDER_REVIEW", "EXTRACTION_NOT_EXPERT_REVIEW"), (long) index, 0, 0, 0, 0,
                        0);
            }
        } catch (Encrypted | InvalidPasswordException encrypted) {
            throw new ImportFailure(422, "pdf_encrypted");
        } catch (ImportFailure failure) {
            throw failure;
        } catch (IOException | RuntimeException malformed) {
            throw new ImportFailure(422, "pdf_corrupt");
        }
    }
    private static void inspect(COSBase value, IdentityHashMap<COSBase, Boolean> seen, int depth, int[] nodes)
            throws IOException {
        if (value == null || seen.put(value, true) != null) {
            return;
        }
        if (depth > 64 || ++nodes[0] > 2_000_000) {
            throw new ImportFailure(422, "unsafe_document");
        }
        if (value instanceof COSObject object) {
            inspect(object.getObject(), seen, depth + 1, nodes);
            return;
        }
        if (value instanceof COSDictionary dictionary) {
            String action = dictionary.getNameAsString(COSName.S), type = dictionary.getNameAsString(COSName.TYPE);
            if (Set.of("JavaScript", "Launch").contains(action == null ? "" : action) || "EmbeddedFile".equals(type)
                    || "Filespec".equals(type) || dictionary.containsKey(COSName.getPDFName("EmbeddedFiles"))
                    || dictionary.containsKey(COSName.getPDFName("EF"))
                    || (dictionary instanceof COSStream && dictionary.containsKey(COSName.F))) {
                throw new ImportFailure(422, "unsafe_document");
            }
            for (var entry : dictionary.entrySet()) {
                inspect(entry.getValue(), seen, depth + 1, nodes);
            }
        } else if (value instanceof COSArray array) {
            for (COSBase item : array) {
                inspect(item, seen, depth + 1, nodes);
            }
        }
    }
    private static final class LimitedWriter extends Writer {
        private final int limit;
        private final StringBuilder content = new StringBuilder();
        LimitedWriter(int limit) {
            this.limit = limit;
        }
        @Override
        public void write(char[] c, int off, int len) {
            if (content.length() + (long) len > limit) {
                throw new ImportFailure(413, "extracted_text_limit");
            }
            content.append(c, off, len);
        }
        @Override
        public void flush() {
        }
        @Override
        public void close() {
        }
        String value() {
            return content.toString();
        }
    }
}
