package ctu.project.DuriCare.device.iotlab.sample;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.Flow;
import java.nio.ByteBuffer;
import static org.assertj.core.api.Assertions.*;
class SampleCodecTest {
    Map<String,Object> body(){return new LinkedHashMap<>(Map.ofEntries(Map.entry("contractVersion","ITS-1"),Map.entry("kind","CAPTURE_SAMPLE"),Map.entry("operationId",UUID.randomUUID().toString()),Map.entry("mappingId","9007199254740993"),Map.entry("expectedMappingVersion","0"),Map.entry("sourceStreamId","2"),Map.entry("assignmentId","2"),Map.entry("expectedAssignmentVersion","1"),Map.entry("sensorId","19"),Map.entry("zoneCode","TESTTH"),Map.entry("from","2026-11-27T00:00:00.000Z"),Map.entry("to","2026-11-28T00:00:00.000Z"),Map.entry("reason","TEST — đọc mẫu")));}
    SampleCodec.Command parse(Map<String,Object> b){return SampleCodec.parse(SampleCodec.JSON.writeValueAsBytes(b));}
    @Test void exactBigintAndCanonicalReplay(){var b=body();var c=parse(b);assertThat(c.id("mappingId")).isEqualTo(9007199254740993L);b.put("operationId",UUID.randomUUID().toString());assertThat(parse(b).hash()).isEqualTo(c.hash());b.put("reason","TEST different");assertThat(parse(b).hash()).isNotEqualTo(c.hash());assertThat(c.canonical()).startsWith("{\"assignmentId\":").doesNotContain("operationId");}
    @ParameterizedTest @ValueSource(strings={"00","01","-1","+1","1.0","1e3","9223372036854775808"," 1","1 ","NaN",""})
    void invalidDecimal(String value){var b=body();b.put("mappingId",value);assertThatThrownBy(()->parse(b)).isInstanceOf(SampleFailure.class);}
    @ParameterizedTest @ValueSource(strings={"mappingId","sourceStreamId","assignmentId","sensorId","expectedAssignmentVersion"})
    void positiveIdsAndNumericJSON(String field){var b=body();b.put(field,"0");assertThatThrownBy(()->parse(b)).isInstanceOf(SampleFailure.class);b.put(field,1);assertThatThrownBy(()->parse(b)).isInstanceOf(SampleFailure.class);}
    @ParameterizedTest @ValueSource(strings={"2026-11-28T00:00:00Z","2026-02-30T00:00:00.000Z","2026-11-28T07:00:00.000+07:00","2026-11-28T00:00:00.0000Z","2026-11-28T00:00:60.000Z"})
    void invalidTimestamp(String value){var b=body();b.put("to",value);assertThatThrownBy(()->parse(b)).isInstanceOf(SampleFailure.class);}
    @ParameterizedTest @ValueSource(strings={" "," leading","trailing ","TEST\nsecret","TEST\u0000","\uD800","\uDC00"})
    void invalidText(String value){var b=body();b.put("reason",value);assertThatThrownBy(()->parse(b)).isInstanceOf(SampleFailure.class);}
    @Test void fieldAndDepthAndByteBounds(){var b=body();b.put("extra",Map.of("deep",Map.of("deep",1)));assertThatThrownBy(()->parse(b)).isInstanceOf(SampleFailure.class);var missing=body();missing.remove("reason");assertThatThrownBy(()->parse(missing)).isInstanceOf(SampleFailure.class);assertThatThrownBy(()->SampleCodec.parse(" ".repeat(4097).getBytes(StandardCharsets.UTF_8))).extracting("status").isEqualTo(413);assertThatThrownBy(()->SampleCodec.parse(new byte[]{(byte)0xff})).isInstanceOf(SampleFailure.class);String raw=SampleCodec.JSON.writeValueAsString(body());assertThatThrownBy(()->SampleCodec.parse((raw.substring(0,raw.length()-1)+",\"kind\":\"CAPTURE_SAMPLE\"}").getBytes(StandardCharsets.UTF_8))).isInstanceOf(SampleFailure.class);}
    @Test void bodySubscriberCancelsBeforeAccumulatingPastLimit(){var b=new SampleTransport.BoundedBody(4);var cancelled=new java.util.concurrent.atomic.AtomicBoolean();b.onSubscribe(new Flow.Subscription(){public void request(long n){}public void cancel(){cancelled.set(true);}});b.onNext(List.of(ByteBuffer.wrap(new byte[3])));b.onNext(List.of(ByteBuffer.wrap(new byte[2])));assertThat(cancelled).isTrue();assertThat(b.getBody().toCompletableFuture()).isCompletedExceptionally();}

    @Test void approvedExamplesBindActualProductionCodec()throws Exception {
        var packet=SampleCodec.JSON.readTree(java.nio.file.Files.readString(java.nio.file.Path.of("docs/iotlab-targeted-sync-001/approved-c0/EXAMPLES.json")));
        for(var item:packet.path("examples")){
            if(!item.has("request"))continue;
            byte[] raw=SampleCodec.JSON.writeValueAsBytes(item.get("request"));
            if("VALID".equals(item.path("expected").asString()))assertThat(SampleCodec.parse(raw).hash()).isEqualTo(item.path("canonicalSha256").asString());
            else if("INVALID".equals(item.path("expected").asString()))assertThatThrownBy(()->SampleCodec.parse(raw)).isInstanceOf(SampleFailure.class);
        }
    }
}
