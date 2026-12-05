package ctu.project.duricare.knowledge.importing.worker;

import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.List;
import javax.xml.stream.XMLInputFactory;

import ctu.project.duricare.knowledge.importing.dto.ImportDtos;
import ctu.project.duricare.knowledge.importing.exception.ImportFailure;
import ctu.project.duricare.knowledge.importing.service.ImportJson;
import ctu.project.duricare.knowledge.importing.service.ImportPolicy;

/** Fixed credential-free subprocess entrypoint. Never calls SpringApplication. */
public final class ImportExtractorMain {
    public record Result(Long version, Boolean ok, Boolean probe, ImportDtos.Extraction extraction, Long status,
            String code, List<ImportFailure.Field> fields) {
    }
    private ImportExtractorMain() {
    }
    public static void main(String[] args) {
        PrintStream protocol = System.out;
        // Library diagnostics cannot corrupt the protocol or expose document data.
        System.setOut(new PrintStream(OutputStream.nullOutputStream()));
        System.setErr(new PrintStream(OutputStream.nullOutputStream()));
        Result result;
        try {
            if (args.length == 1 && args[0].equals("--probe")) {
                Class.forName("org.apache.pdfbox.pdfparser.PDFParser", false,
                        ImportExtractorMain.class.getClassLoader());
                XMLInputFactory.newDefaultFactory();
                result = new Result(1L, true, true, null, null, null, List.of());
            } else {
                if (args.length != 3 || !args[0].equals("--extract")) {
                    throw new ImportFailure(422, "unsafe_document");
                }
                var format = ImportPolicy.Format.valueOf(args[1]);
                Path input = Path.of(args[2]).toAbsolutePath().normalize();
                if (!input.getFileName().toString().equals("input.bin")
                        || !input.getParent().equals(Path.of("").toAbsolutePath().normalize())) {
                    throw new ImportFailure(422, "unsafe_document");
                }
                var attrs = Files.readAttributes(input, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                if (!attrs.isRegularFile() || attrs.isSymbolicLink() || attrs.isOther() || attrs.size() == 0) {
                    throw new ImportFailure(400, "empty_file");
                }
                if (attrs.size() > ImportPolicy.FILE_BYTES) {
                    throw new ImportFailure(413, "file_too_large");
                }
                try (var in = Files.newInputStream(input)) {
                    ImportPolicy.signature(format, in.readNBytes(8));
                }
                var value = switch (format) {
                    case TXT, MD -> ImportTextExtractor.extract(input, format);
                    case PDF -> ImportPdfExtractor.extract(input);
                    case DOCX -> ImportDocxExtractor.extract(input);
                };
                result = new Result(1L, true, false, value, null, null, List.of());
            }
        } catch (ImportFailure failed) {
            result = new Result(1L, false, false, null, (long) failed.status(), failed.code(), failed.fields());
        } catch (Throwable failed) {
            result = new Result(1L, false, false, null, 422L, "unsafe_document", List.of());
        }
        try {
            byte[] bytes = ImportJson.bytes(result);
            if (bytes.length > ImportPolicy.JSON_BYTES) {
                bytes = ImportJson.bytes(new Result(1L, false, false, null, 413L, "segment_limit", List.of()));
            }
            protocol.write(bytes);
            protocol.flush();
        } catch (Throwable failure) {
            System.exit(2);
        }
    }
}
