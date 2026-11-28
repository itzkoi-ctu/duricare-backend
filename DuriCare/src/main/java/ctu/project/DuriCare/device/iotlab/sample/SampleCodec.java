package ctu.project.DuriCare.device.iotlab.sample;

import java.nio.*;
import java.nio.charset.*;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.*;
import tools.jackson.databind.json.JsonMapper;

/** ITS-1: strict UTF-8, string-only bounded fields and exact, sorted canonical bytes. */
public final class SampleCodec {
    static final JsonMapper JSON=JsonMapper.builder(tools.jackson.core.json.JsonFactory.builder()
        .streamReadConstraints(tools.jackson.core.StreamReadConstraints.builder().maxNestingDepth(8).maxStringLength(5_000_000).maxNumberLength(20).build())
        .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build())
        .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();
    static final Set<String> FIELDS=Set.of("contractVersion","kind","operationId","mappingId","expectedMappingVersion",
        "sourceStreamId","assignmentId","expectedAssignmentVersion","sensorId","zoneCode","from","to","reason");
    private SampleCodec(){}
    public record Command(UUID operationId,SortedMap<String,String> body){
        public String text(String key){return body.get(key);}
        public long id(String key){return Long.parseLong(text(key));}
        public Instant from(){return Instant.parse(text("from"));}
        public Instant to(){return Instant.parse(text("to"));}
        public String canonical(){return JSON.writeValueAsString(body);}
        public String hash(){return sha(canonical());}
    }
    public static Command parse(byte[] raw){
        if(raw==null)throw SampleFailure.invalid();
        if(raw.length>4096)throw new SampleFailure(413,"ITS_BODY_TOO_LARGE");
        JsonNode n;
        try{n=JSON.readTree(StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(raw)).toString());}
        catch(Exception e){throw SampleFailure.invalid();}
        if(n==null||!n.isObject()||n.size()!=FIELDS.size())throw SampleFailure.invalid();
        var b=new TreeMap<String,String>();
        for(String k:n.propertyNames()){
            if(!FIELDS.contains(k)||!n.get(k).isString())throw SampleFailure.invalid();
            String s=n.get(k).asString();text(s,k.equals("reason")?500:255);b.put(k,s);
        }
        if(!"ITS-1".equals(b.get("contractVersion"))||!"CAPTURE_SAMPLE".equals(b.get("kind")))throw SampleFailure.invalid();
        UUID op=operation(b.remove("operationId"));
        for(String k:List.of("mappingId","expectedMappingVersion","sourceStreamId","assignmentId","expectedAssignmentVersion","sensorId"))
            decimal(b.get(k),k.equals("expectedMappingVersion"));
        Instant from=time(b.get("from")),to=time(b.get("to"));
        if(!from.isBefore(to)||java.time.Duration.between(from,to).compareTo(java.time.Duration.ofHours(24))>0)
            throw new SampleFailure(400,"ITS_WINDOW_INVALID");
        return new Command(op,Collections.unmodifiableSortedMap(b));
    }
    static void text(String s,int max){
        if(s==null||s.isBlank()||!s.equals(s.strip())||s.length()>max)throw SampleFailure.invalid();
        for(int i=0;i<s.length();i++){
            char c=s.charAt(i);if(Character.isISOControl(c))throw SampleFailure.invalid();
            if(Character.isHighSurrogate(c)){if(++i>=s.length()||!Character.isLowSurrogate(s.charAt(i)))throw SampleFailure.invalid();}
            else if(Character.isLowSurrogate(c))throw SampleFailure.invalid();
        }
    }
    static long decimal(String s,boolean zero){
        try{if(s==null||!s.matches(zero?"0|[1-9][0-9]{0,18}":"[1-9][0-9]{0,18}"))throw SampleFailure.invalid();return Long.parseLong(s);}
        catch(NumberFormatException e){throw SampleFailure.invalid();}
    }
    public static UUID operation(String s){
        if(s==null||!s.matches("[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}"))throw SampleFailure.invalid();
        return UUID.fromString(s);
    }
    static Instant time(String s){
        try{if(s==null||!s.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}\\.[0-9]{3}Z"))throw SampleFailure.invalid();
            var t=Instant.parse(s);if(!java.time.format.DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(java.time.ZoneOffset.UTC).format(t).equals(s))throw SampleFailure.invalid();return t;
        }catch(RuntimeException e){throw new SampleFailure(400,"ITS_WINDOW_INVALID");}
    }
    static String sha(String s){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));}catch(Exception e){throw new IllegalStateException(e);}}
}
