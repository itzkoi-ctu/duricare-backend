package ctu.project.duricare.knowledge.importing.controller;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;

import ctu.project.duricare.knowledge.importing.config.ImportPrivateRoot;
import ctu.project.duricare.knowledge.importing.dto.ImportDtos;
import ctu.project.duricare.knowledge.importing.exception.ImportFailure;
import ctu.project.duricare.knowledge.importing.service.ImportAdmission;
import ctu.project.duricare.knowledge.importing.service.ImportPolicy;

/** One bounded raw part, never getParts()/getParameter() before the admission guard. */
public final class ImportMultipart {
    public record Upload(ImportDtos.FileInfo file, ImportPolicy.Format format) {
    }
    private ImportMultipart() {
    }
    private static ImportFailure invalid() {
        return new ImportFailure(400, "invalid_multipart");
    }
    public static Upload read(HttpServletRequest request, ImportPrivateRoot.Task task, ImportAdmission.Lease lease)
            throws IOException {
        String content = request.getContentType();
        if (content == null) {
            throw invalid();
        }
        var type = parameters(content);
        if (!"multipart/form-data".equalsIgnoreCase(type.get(""))) {
            throw invalid();
        }
        String boundary = type.get("boundary");
        if (boundary == null || boundary.isEmpty() || boundary.length() > 70 || boundary.endsWith(" ")
                || !boundary.matches("[0-9A-Za-z'()+_,./:=? -]+")) {
            throw invalid();
        }
        if (request.getContentLengthLong() > ImportPolicy.REQUEST_BYTES) {
            throw new ImportFailure(413, "request_too_large");
        }
        byte[] body;
        try (var input = request.getInputStream(); var out = new ByteArrayOutputStream()) {
            if (lease != null) {
                lease.cancellation(() -> {
                    try {
                        input.close();
                    } catch (IOException ignored) {
                    }
                });
            }
            byte[] buffer = new byte[8192];
            int n;
            long count = 0;
            while (true) {
                if (lease != null) {
                    lease.check();
                }
                n = input.read(buffer);
                if (n < 0) {
                    break;
                }
                count += n;
                if (count > ImportPolicy.REQUEST_BYTES) {
                    throw new ImportFailure(413, "request_too_large");
                }
                out.write(buffer, 0, n);
            }
            body = out.toByteArray();
        }
        if (lease != null) {
            lease.check();
        }
        byte[] first = ("--" + boundary + "\r\n").getBytes(StandardCharsets.US_ASCII);
        int start = index(body, first, 0);
        if (start < 0) {
            throw new ImportFailure(400, "missing_file");
        }
        if (start > 0 && (start < 2 || body[start - 2] != 13 || body[start - 1] != 10)) {
            throw invalid();
        }
        int headers = start + first.length, headerEnd = index(body, new byte[]{13, 10, 13, 10}, headers);
        if (headerEnd < 0) {
            throw invalid();
        }
        if (headerEnd - headers > 8192) {
            throw new ImportFailure(413, "request_too_large");
        }
        String header;
        try {
            header = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(body, headers, headerEnd - headers)).toString();
        } catch (CharacterCodingException bad) {
            throw invalid();
        }
        Map<String, String> values = new HashMap<>();
        for (String line : header.split("\r\n", -1)) {
            int colon = line.indexOf(':');
            if (colon <= 0) {
                throw invalid();
            }
            String key = line.substring(0, colon).strip().toLowerCase(Locale.ROOT),
                    value = line.substring(colon + 1).strip();
            if (values.putIfAbsent(key, value) != null || key.chars().anyMatch(c -> c <= 32 || c >= 127)
                    || value.chars().anyMatch(c -> c < 32 && c != '\t')) {
                throw invalid();
            }
        }
        var disposition = parameters(values.getOrDefault("content-disposition", ""));
        if (!"form-data".equalsIgnoreCase(disposition.get("")) || !"file".equals(disposition.get("name"))) {
            throw new ImportFailure(400, "missing_file");
        }
        String filename = disposition.get("filename");
        if (disposition.containsKey("filename*")) {
            filename = extended(disposition.get("filename*"));
        }
        if (filename == null) {
            throw new ImportFailure(400, "missing_file");
        }
        ImportPolicy.filename(filename);
        String encoding = values.get("content-transfer-encoding");
        if (encoding != null && !Set.of("binary", "8bit").contains(encoding.toLowerCase(Locale.ROOT))) {
            throw invalid();
        }
        var format = ImportPolicy.format(filename, values.get("content-type"));
        byte[] marker = ("\r\n--" + boundary).getBytes(StandardCharsets.US_ASCII);
        int end = headerEnd + 4, delimiter;
        while (true) {
            delimiter = index(body, marker, end);
            if (delimiter < 0) {
                throw invalid();
            }
            int after = delimiter + marker.length;
            if (after + 2 <= body.length && body[after] == '-' && body[after + 1] == '-') {
                int tail = after + 2;
                while (tail < body.length && (body[tail] == ' ' || body[tail] == '\t')) {
                    tail++;
                }
                if (tail == body.length || tail + 1 < body.length && body[tail] == 13 && body[tail + 1] == 10) {
                    break;
                }
            }
            if (after + 2 <= body.length && body[after] == 13 && body[after + 1] == 10) {
                throw new ImportFailure(400, "multiple_files");
            }
            end = after;
        }
        int dataStart = headerEnd + 4, size = delimiter - dataStart;
        if (size <= 0) {
            throw new ImportFailure(400, "empty_file");
        }
        if (size > ImportPolicy.FILE_BYTES) {
            throw new ImportFailure(413, "file_too_large");
        }
        byte[] bytes = Arrays.copyOfRange(body, dataStart, delimiter);
        ImportPolicy.signature(format, bytes);
        Files.write(task.input(), bytes, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE,
                LinkOption.NOFOLLOW_LINKS);
        return new Upload(new ImportDtos.FileInfo(filename, format.media, (long) bytes.length, ImportPolicy.sha(bytes)),
                format);
    }
    static Map<String, String> parameters(String header) {
        var result = new LinkedHashMap<String, String>();
        int at = header.indexOf(';');
        String value = at < 0 ? header : header.substring(0, at);
        result.put("", value.strip());
        int i = at < 0 ? header.length() : at + 1;
        while (i < header.length()) {
            while (i < header.length() && Character.isWhitespace(header.charAt(i))) {
                i++;
            }
            int eq = header.indexOf('=', i);
            if (eq < 0) {
                throw invalid();
            }
            String key = header.substring(i, eq).strip().toLowerCase(Locale.ROOT);
            if (key.isEmpty() || key.chars().anyMatch(c -> c <= 32 || c >= 127 || c == ';')) {
                throw invalid();
            }
            i = eq + 1;
            String parameter;
            if (i < header.length() && header.charAt(i) == '"') {
                i++;
                var b = new StringBuilder();
                boolean closed = false;
                while (i < header.length()) {
                    char c = header.charAt(i++);
                    if (c == '"') {
                        closed = true;
                        break;
                    }
                    if (c == '\\' && i < header.length() && (header.charAt(i) == '"' || header.charAt(i) == '\\')) {
                        c = header.charAt(i++);
                    }
                    b.append(c);
                }
                if (!closed) {
                    throw invalid();
                }
                parameter = b.toString();
                while (i < header.length() && Character.isWhitespace(header.charAt(i))) {
                    i++;
                }
                if (i < header.length() && header.charAt(i) != ';') {
                    throw invalid();
                }
                if (i < header.length()) {
                    i++;
                }
            } else {
                int semi = header.indexOf(';', i);
                if (semi < 0) {
                    semi = header.length();
                }
                parameter = header.substring(i, semi).strip();
                i = semi + 1;
            }
            if (parameter.chars().anyMatch(c -> c < 32 || c == 127) || result.putIfAbsent(key, parameter) != null) {
                throw invalid();
            }
        }
        return result;
    }
    private static String extended(String value) {
        int first = value.indexOf('\''), second = first < 0 ? -1 : value.indexOf('\'', first + 1);
        if (first < 0 || second < 0 || !value.substring(0, first).equalsIgnoreCase("UTF-8")) {
            throw invalid();
        }
        var out = new ByteArrayOutputStream();
        for (int i = second + 1; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '%') {
                if (i + 2 >= value.length()) {
                    throw invalid();
                }
                try {
                    out.write(Integer.parseInt(value.substring(i + 1, i + 3), 16));
                } catch (NumberFormatException bad) {
                    throw invalid();
                }
                i += 2;
            } else {
                if (c > 127) {
                    throw invalid();
                }
                out.write(c);
            }
        }
        try {
            return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(out.toByteArray())).toString();
        } catch (CharacterCodingException bad) {
            throw invalid();
        }
    }
    private static int index(byte[] body, byte[] needle, int from) {
        outer : for (int i = from; i <= body.length - needle.length; i++) {
            for (int j = 0; j < needle.length; j++) {
                if (body[i + j] != needle[j]) {
                    continue outer;
                }
            }
            return i;
        }
        return -1;
    }
}
