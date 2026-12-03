package ctu.project.DuriCare.knowledge.importing.ai;

import ctu.project.DuriCare.knowledge.importing.ImportJson;
import org.junit.jupiter.api.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.stream.Stream;
import static org.junit.jupiter.api.Assertions.*;

class AiCanonicalTest {
    @TestFactory Stream<DynamicTest> exactApprovedSharedVectors() throws Exception {
        var root=ImportJson.JSON.readTree(Objects.requireNonNull(getClass().getResourceAsStream("/knowledge-import-ai-canonical-vectors.json")).readAllBytes());
        List<DynamicTest> tests=new ArrayList<>();
        for(var v:root.get("valid"))tests.add(DynamicTest.dynamicTest(v.get("id").asString(),()->{
            for(var variant:v.get("inputJsonVariants")) {
                var parsed=AiCanonical.parse(variant.asString().getBytes(StandardCharsets.UTF_8),65536);
                byte[] canonical=AiCanonical.bytes(parsed);
                assertEquals(v.get("canonicalUtf8Hex").asString(),HexFormat.of().formatHex(canonical));
                assertEquals(v.get("canonicalSha256").asString(),AiCanonical.sha(canonical));
                assertEquals(v.get("domainSha256").asString(),AiCanonical.hash(v.get("domainKind").asString(),parsed));
            }
        }));
        for(var v:root.get("reject"))tests.add(DynamicTest.dynamicTest(v.get("id").asString(),()->assertThrows(AiFailure.class,()->AiCanonical.parse(v.get("inputJson").asString().getBytes(StandardCharsets.UTF_8),65536))));
        return tests.stream();
    }
    @Test void malformedUtf8AndDepthAndSizeFailBeforeDecode() {
        assertThrows(AiFailure.class,()->AiCanonical.parse(new byte[]{(byte)0xc0,(byte)0xaf},10));
        assertThrows(AiFailure.class,()->AiCanonical.parse("[".repeat(65).getBytes(StandardCharsets.UTF_8),100));
        assertEquals(413,assertThrows(AiFailure.class,()->AiCanonical.parse(new byte[11],10)).status());
    }
    @Test void publicationAndLegacyImportCodecRemainIndependent() {
        var value=new LinkedHashMap<String,Object>();value.put("z",1);value.put("a",2);
        assertEquals("{\"z\":1,\"a\":2}",ImportJson.encode(value));
        assertEquals("{\"a\":2,\"z\":1}",AiCanonical.canonical(value));
        assertNotEquals(ImportJson.digest("BUFFER",value),AiCanonical.hash("BUFFER",value));
    }
    @Test void unknownFieldsAndNumbersUsedAsStringsReject() {
        assertThrows(AiFailure.class,()->AiProtocol.cancel("{\"cancelOperationId\":\"cb15c47e-3d43-498f-94fa-a39e46b880c7\",\"expectedJobVersion\":\"1\"}".getBytes(StandardCharsets.UTF_8)));
        assertThrows(AiFailure.class,()->AiProtocol.cancel("{\"cancelOperationId\":\"cb15c47e-3d43-498f-94fa-a39e46b880c7\",\"expectedJobVersion\":1,\"extra\":0}".getBytes(StandardCharsets.UTF_8)));
    }
}
