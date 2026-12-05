package ctu.project.duricare.knowledge.importing.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Locale;

import ctu.project.duricare.knowledge.importing.exception.ImportFailure;

public final class ImportPolicy {
    public static final int FILE_BYTES = 5 * 1024 * 1024;
    public static final int REQUEST_BYTES = 6 * 1024 * 1024;
    public static final int JSON_BYTES = 2 * 1024 * 1024;
    public static final int TEXT_UNITS = 120_000;
    public static final int SEGMENTS = 2_000;
    public static final String NORMALIZATION = "DURI-IMPORT-TEXT-1";
    private ImportPolicy() {
    }

    public enum Format {
        TXT("text/plain"), MD("text/markdown"), PDF("application/pdf"), DOCX(
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document");
        public final String media;
        Format(String media) {
            this.media = media;
        }
    }

    public static String filename(String value) {
        if (value == null || value.isBlank() || value.length() > 180 || value.equals(".") || value.equals("..")
                || value.indexOf('/') >= 0 || value.indexOf('\\') >= 0
                || value.chars().anyMatch(Character::isISOControl)) {
            throw new ImportFailure(400, "unsafe_filename");
        }
        validUnicode(value);
        return value;
    }

    public static Format format(String name, String declared) {
        filename(name);
        String lower = name.toLowerCase(Locale.ROOT);
        Format format = lower.endsWith(".txt")
                ? Format.TXT
                : lower.endsWith(".md") || lower.endsWith(".markdown")
                        ? Format.MD
                        : lower.endsWith(".pdf") ? Format.PDF : lower.endsWith(".docx") ? Format.DOCX : null;
        if (format == null) {
            throw new ImportFailure(415, "unsupported_format");
        }
        if (declared != null && !declared.isBlank()) {
            String mime = declared.split(";", 2)[0].strip().toLowerCase(Locale.ROOT);
            if (!mime.equals("application/octet-stream") && !mime.equals(format.media)
                    && !(format == Format.MD && mime.equals("text/plain"))) {
                throw new ImportFailure(415, "media_mismatch");
            }
        }
        return format;
    }

    public static void signature(Format format, byte[] start) {
        boolean pdf = starts(start, "%PDF-".getBytes(StandardCharsets.US_ASCII));
        boolean zip = start.length >= 4 && start[0] == 'P' && start[1] == 'K' && ((start[2] == 3 && start[3] == 4)
                || (start[2] == 5 && start[3] == 6) || (start[2] == 7 && start[3] == 8));
        boolean ole = starts(start, new byte[]{(byte) 0xd0, (byte) 0xcf, 0x11, (byte) 0xe0});
        boolean image = starts(start, new byte[]{(byte) 0x89, 'P', 'N', 'G'})
                || starts(start, new byte[]{(byte) 0xff, (byte) 0xd8, (byte) 0xff});
        if ((format == Format.PDF && !pdf) || (format == Format.DOCX && !zip)
                || ((format == Format.TXT || format == Format.MD) && (pdf || zip || ole || image))) {
            throw new ImportFailure(415, "media_mismatch");
        }
    }

    private static boolean starts(byte[] a, byte[] b) {
        return a.length >= b.length && Arrays.equals(Arrays.copyOf(a, b.length), b);
    }

    public static long copy(InputStream input, OutputStream output, int limit, String code) throws IOException {
        byte[] block = new byte[8192];
        long total = 0;
        int n;
        while ((n = input.read(block, 0, (int) Math.min(block.length, limit + 1L - total))) != -1) {
            total += n;
            if (total > limit) {
                throw new ImportFailure(413, code);
            }
            output.write(block, 0, n);
        }
        return total;
    }

    public static byte[] read(InputStream input, int limit, String code) throws IOException {
        var out = new ByteArrayOutputStream(Math.min(limit, 8192));
        copy(input, out, limit, code);
        return out.toByteArray();
    }

    public static String utf8(byte[] bytes) {
        try {
            String value = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
            if (value.startsWith("\ufeff")) {
                value = value.substring(1);
            }
            if (value.chars().anyMatch(c -> (c < 32 && c != 9 && c != 10 && c != 13) || c == 127)) {
                throw new ImportFailure(415, "media_mismatch");
            }
            return normalize(value);
        } catch (CharacterCodingException invalid) {
            throw new ImportFailure(400, "invalid_utf8");
        }
    }

    public static String normalize(String text) {
        validUnicode(text);
        return text.replace("\r\n", "\n").replace('\r', '\n');
    }

    public static void validUnicode(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isHighSurrogate(c)) {
                if (++i == text.length() || !Character.isLowSurrogate(text.charAt(i))) {
                    throw new ImportFailure(400, "invalid_request");
                }
            } else if (Character.isLowSurrogate(c)) {
                throw new ImportFailure(400, "invalid_request");
            }
        }
    }

    public static void textLimit(String value) {
        if (value.length() > TEXT_UNITS || value.getBytes(StandardCharsets.UTF_8).length > 480_000) {
            throw new ImportFailure(413, "extracted_text_limit");
        }
    }

    public static String sha(byte[] value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
    public static String sha(String value) {
        return sha(value.getBytes(StandardCharsets.UTF_8));
    }
}
