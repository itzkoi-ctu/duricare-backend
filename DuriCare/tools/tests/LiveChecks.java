package ctu.project.DuriCare.knowledge.governance;

import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import okhttp3.*;

/** Standalone harness boundary tests; no datasource/HTTP/vector connection. */
public final class LiveChecks {
    static final List<String> checks=new ArrayList<>();
    static void check(String name,boolean ok){if(!ok)throw new AssertionError(name);checks.add(name);}
    static void refuses(String name,Runnable action,String code){try{action.run();throw new AssertionError(name);}catch(LiveBudget.Refusal f){check(name,f.code.contains(code));}}
    static Map<String,Long> limits(long cap){var m=new TreeMap<String,Long>();LiveBudget.COUNTERS.forEach(k->m.put(k,cap));return m;}
    public static void main(String[] args)throws Exception{
        Path dir=Path.of(args[0]);Files.createDirectory(dir);
        String hash="a".repeat(64);Path file=dir.resolve("ledger.json");var limits=limits(8);
        LiveBudget.initialize(file,hash,limits,System.currentTimeMillis()+120000);
        var b=new LiveBudget(file,hash,limits);
        var pool=Executors.newFixedThreadPool(4);var allowed=new AtomicInteger();var denied=new AtomicInteger();
        var jobs=new ArrayList<Future<?>>();
        for(int i=0;i<30;i++)jobs.add(pool.submit(()->{try{b.reserve("providerHttp");allowed.incrementAndGet();}catch(LiveBudget.Refusal f){if(!f.code.equals("CALL_CAP"))throw f;denied.incrementAndGet();}}));
        for(var j:jobs)j.get();pool.shutdownNow();check("concurrent_attempts_stop_at_cap",allowed.get()==8&&denied.get()==22);
        var restarted=new LiveBudget(file,hash,limits);
        refuses("restart_never_refunds",()->restarted.reserve("providerHttp"),"CALL_CAP");
        refuses("paid_calls_refused",()->b.reserve(Map.of("apiHttp",1L),"0.01"),"PAID_CALL_FORBIDDEN");
        refuses("foreign_counter_refused",()->b.reserve("unknown"),"COUNTER_PROFILE");
        refuses("record_drift_refused",()->new LiveBudget(file,"b".repeat(64),limits),"LEDGER_IDENTITY");
        try{LiveBudget.initialize(file,hash,limits,System.currentTimeMillis()+10000);throw new AssertionError("reset");}catch(FileAlreadyExistsException expected){checks.add("create_new_prevents_reset");}
        refuses("count_tokens_required",()->b.tokens("c".repeat(64)),"COUNT_TOKENS_REQUIRED");
        refuses("oversized_token_input_refused",()->b.tokenCount("c".repeat(64),129,128),"TOKEN_CAP");
        b.tokenCount("c".repeat(64),24,128);check("count_tokens_recorded",b.tokens("c".repeat(64))==24);
        var pub=UUID.randomUUID();var run=UUID.randomUUID();
        refuses("foreign_run_refused",()->b.requireRun(pub,run),"UNAPPROVED_NAMESPACE");
        b.registerRun(pub,UUID.randomUUID(),run);b.requireRun(pub,run);checks.add("approved_run_registered");
        Path sample=Path.of(args[1]);var record=new LiveRecord(sample);
        check("synthetic_record_accepted",record.fake);
        var json=(tools.jackson.databind.node.ObjectNode)PublicationCanonical.JSON.readTree(Files.readAllBytes(sample));
        json.put("scope","REAL_TEST");Path real=dir.resolve("real.json");Files.writeString(real,PublicationCanonical.JSON.writeValueAsString(json));
        try{new LiveRecord(real);throw new AssertionError("real");}catch(LiveBudget.Refusal f){check("real_scope_refused_before_approval_or_credentials",f.code.equals("REAL_EXECUTION_NOT_IMPLEMENTED_OR_GRANTED"));}
        json.put("scope","DISPOSABLE");
        ((tools.jackson.databind.node.ObjectNode)json.path("limits")).put("apiHttp",2);
        ((tools.jackson.databind.node.ObjectNode)json.path("window").path("limits")).put("apiHttp",3);
        Path aggregateRecord=dir.resolve("aggregate-record.json");Files.writeString(aggregateRecord,PublicationCanonical.JSON.writeValueAsString(json));
        var scoped=new LiveRecord(aggregateRecord);
        Path stageA=dir.resolve("stage-a.json"),stageB=dir.resolve("stage-b.json");
        // Distinct stage records share the aggregate; the same exact record
        // must never acquire a fresh stage cap through another path (review R03).
        var second=json.deepCopy();((tools.jackson.databind.node.ObjectNode)second.path("target")).put("appContainer",record.text("target.appContainer")+"-stage-b");
        Path secondRecord=dir.resolve("aggregate-record-b.json");Files.writeString(secondRecord,PublicationCanonical.JSON.writeValueAsString(second));var scopedB=new LiveRecord(secondRecord);
        LiveBudget.initializeWindow(stageA,scoped);LiveBudget.initializeWindow(stageB,scopedB);
        var a=new LiveBudget(stageA,scoped);var z=new LiveBudget(stageB,scopedB);
        a.reserve(Map.of("apiHttp",2L),"0");z.reserve("apiHttp");
        refuses("aggregate_cap_across_stage_ledgers",()->z.reserve("apiHttp"),"CALL_CAP");
        check("stage_counts_preserved",LiveBudget.number(LiveBudget.object(a.snapshot().get("counts")).get("apiHttp"))==2&&LiveBudget.number(LiveBudget.object(z.snapshot().get("counts")).get("apiHttp"))==1);
        refuses("shared_budget_restart_no_reset",()->new LiveBudget(stageB,scopedB).reserve("apiHttp"),"CALL_CAP");
        try{LiveBudget.initialize(dir.resolve("expired.json"),hash,limits,System.currentTimeMillis()-1);throw new AssertionError("expiry");}catch(LiveBudget.Refusal f){check("expired_window_refused",f.code.equals("LEDGER_WINDOW"));}
        json.put("stage","PREFLIGHT");((tools.jackson.databind.node.ObjectNode)json.path("flags")).put("reader",true);
        var identity=json.putObject("identity");
        identity.put("status","MATCHED_TEST_ONLY");identity.put("engine","RAG-LIVE-FAKE-1");identity.put("legacyCollection",record.text("target.legacyCollection"));identity.put("governedCollection",record.text("target.collection"));
        identity.put("model","gemini-embedding-001");identity.put("revision","001");identity.put("dimension",3072);identity.put("creationReceiptSha256","a".repeat(64));
        Path reader=dir.resolve("reader.json");
        Files.writeString(reader,PublicationCanonical.JSON.writeValueAsString(json));
        try{new LiveRecord(reader);throw new AssertionError("missing proof");}catch(LiveBudget.Refusal f){check("missing_creation_receipt_before_io",f.code.equals("CREATION_RECEIPT_UNAVAILABLE"));}
        Path receipt=dir.resolve("creation-receipt.json");Files.writeString(receipt,PublicationCanonical.JSON.writeValueAsString(Map.of("engine","RAG-LIVE-FAKE-1","schema",record.text("target.schema"),"dimension",3072,"collections",List.of(record.text("target.collection"),record.text("target.legacyCollection")))));
        identity.put("creationReceiptSha256",LiveRecord.sha(Files.readAllBytes(receipt)));Files.writeString(reader,PublicationCanonical.JSON.writeValueAsString(json));
        check("matched_synthetic_creation_receipt_accepted",new LiveRecord(reader).fake);
        Files.writeString(receipt,"{}");
        try{new LiveRecord(reader);throw new AssertionError("proof drift");}catch(LiveBudget.Refusal f){check("creation_receipt_drift_before_io",f.code.equals("CREATION_RECEIPT_DRIFT"));}
        identity.put("revision","other");Files.writeString(reader,PublicationCanonical.JSON.writeValueAsString(json));
        try{new LiveRecord(reader);throw new AssertionError("revision");}catch(LiveBudget.Refusal f){check("equal_dimension_wrong_revision_refused",f.code.equals("COMMON_IDENTITY_MISMATCH"));}
        for(String path:List.of("//server/share/manifest.json","file://server/share/manifest.json","file:///C:/local.json")){
            try{LiveRecord.local(Path.of(path));throw new AssertionError("URI");}catch(LiveBudget.Refusal f){check("local_only_"+checks.size(),f.code.equals("LOCAL_RECORD_REQUIRED"));}catch(InvalidPathException windows){checks.add("invalid_uri_rejected_before_read_"+checks.size());}
        }
        System.out.println("LIVE_CHECKS "+PublicationCanonical.encode(Map.of("status","PASS","checks",checks,"networkCalls",0)));
    }
}
