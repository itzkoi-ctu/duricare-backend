package ctu.project.DuriCare.knowledge.governance;

import java.nio.file.*;
import java.net.*;
import java.io.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import javax.net.*;
import javax.net.ssl.*;
import com.sun.net.httpserver.*;
import tools.jackson.databind.node.ObjectNode;
import static ctu.project.DuriCare.knowledge.governance.LiveRecord.*;

/** Offline v2 authority plus actual SDK/HTTPS behavior; no Internet sockets. */
public final class LiveRealChecks {
    static List<String> checks=new ArrayList<>();static Path out;static ObjectNode base;
    static void check(String name,boolean value){if(!value)throw new AssertionError(name);checks.add(name);}
    static void refused(String name,Action action,String code)throws Exception{try{action.run();throw new AssertionError(name);}catch(LiveBudget.Refusal f){if(!f.code.contains(code))throw new AssertionError(name+": expected "+code+", actual "+f.code);check(name,true);}}
    interface Action{void run()throws Exception;}
    static LiveRecord record(String name)throws Exception{return record(name,false);}
    static LiveRecord record(String name,boolean zero)throws Exception{
        Path dir=out.resolve(name);Files.createDirectory(dir);var r=base.deepCopy();r.put("proofMode","OFFLINE_REHEARSAL");r.put("stageId","S1");var v=(ObjectNode)r.path("runtime");v.put("stage","WORKER");((ObjectNode)v.path("flags")).put("worker",true);
        var limits=(ObjectNode)v.path("limits");var aggregate=(ObjectNode)v.path("window").path("limits");
        for(String key:LiveBudget.COUNTERS){long cap=key.equals("llmHttp")||key.equals("fallbackHttp")?0:1000;limits.put(key,cap);aggregate.put(key,cap);}
        var f=v.putArray("fixtures").addObject();f.put("sourceId",UUID.randomUUID().toString());f.put("revisionId",UUID.randomUUID().toString());f.put("publicationId",UUID.randomUUID().toString());f.put("jobId",UUID.randomUUID().toString());f.put("kind","INDEX");var c=f.putArray("chunks").addObject();c.put("chunkId",UUID.randomUUID().toString());c.put("content",r.path("inputs").path("primary").path("text").asText());c.put("contentSha256",r.path("inputs").path("primary").path("sha256").asText());
        if(zero)limits.put("embeddingRequests",0);
        ((ObjectNode)r.path("bindings")).put("mode","BOUND_FROM_SETUP");r.putArray("commands").add("SEED_LEGACY");System.setProperty("rag.live.command","SEED_LEGACY");
        Path path=dir.resolve("record.json");Files.writeString(path,PublicationCanonical.JSON.writeValueAsString(r));String hash=sha(Files.readAllBytes(path));var authority=new LiveRealAuthority(path,r,hash,true,System::currentTimeMillis);return new LiveRecord(path,authority);
    }
    static LiveBudget budget(LiveRecord r)throws Exception{Path p=r.directory.resolve("ledger.json");LiveBudget.initializeWindow(p,r);return new LiveBudget(p,r);}
    public static void main(String[] args)throws Exception{
        if(args[0].equals("reserve")){
            var caps=new TreeMap<String,Long>();LiveBudget.COUNTERS.forEach(k->caps.put(k,8L));var budget=new LiveBudget(Path.of(args[1]),"d".repeat(64),caps);int success=0;
            for(int i=0;i<10;i++)try{budget.reserve("apiHttp");success++;}catch(LiveBudget.Refusal f){if(!f.code.equals("CALL_CAP"))throw f;}
            System.out.println("RESERVED "+success);return;
        }
        out=Path.of(args[0]);Files.createDirectory(out);base=(ObjectNode)parse(Files.readAllBytes(Path.of(args[1])));
        System.setProperty("rag.live.command","PROVISION");refused("ungranted_v2_refused_before_credentials",()->new LiveRecord(Path.of(args[1])),"EXECUTION_NOT_AUTHORIZED");
        var r=record("authority");check("private_offline_constructor_accepts_exact_v2",!r.fake&&r.real.offlineTesting());
        String appPrefix="rag-live/"+r.real.text("executionId")+"/";
        check("current_stage_session_allowed",LiveScopeStore.sessionAllowed(r,Map.of("usename",r.text("target.role"),"application_name",appPrefix+"S1")));
        check("different_stage_writer_rejected_even_same_execution",!LiveScopeStore.sessionAllowed(r,Map.of("usename",r.text("target.role"),"application_name",appPrefix+"S3")));
        check("foreign_role_with_matching_name_rejected",!LiveScopeStore.sessionAllowed(r,Map.of("usename","other_role","application_name",appPrefix+"S1")));
        refused("offline_proof_cannot_use_public_real_entry",()->new LiveRecord(r.recordPath),"OFFLINE_PROOF_NOT_REAL");
        var b=budget(r);check("durable_command_started_once",b.beginCommand("QUERY_TEST")&&!b.beginCommand("QUERY_TEST"));b.completeCommand("QUERY_TEST",Map.of("fixture",true));check("durable_command_result",b.command("QUERY_TEST")!=null);
        var zero=record("zero",true);var zbudget=budget(zero);try(var ztransport=new LiveTransports(zero,zbudget)){
            var port=ztransport.embedding();check("zero_cap_port_exposes_only_exact_fingerprint",port.fingerprint().equals(zero.fingerprint()));refused("zero_cap_port_cannot_embed_or_open_sdk",()->port.embed(zero.real.text("inputs.primary.text")),"ZERO_CAP_EMBEDDING_FORBIDDEN");check("zero_cap_no_provider_attempt",LiveBudget.number(LiveBudget.object(zbudget.snapshot().get("counts")).get("providerHttp"))==0);
        }
        refused("wrong_document_text",()->r.contentHash("NOT APPROVED"),"UNAPPROVED_REAL_TEXT");refused("fake_cannot_emit_real_receipt",()->require(r.real.canEmitRealReceipt(),"REAL_RECEIPT_NOT_FROM_FAKE"),"REAL_RECEIPT_NOT_FROM_FAKE");
        // Per-process restarts keep the shared consumed counters.
        b.reserve("providerHttp");var restarted=new LiveBudget(r.directory.resolve("ledger.json"),r);check("v2_restart_preserves_attempt",LiveBudget.number(LiveBudget.object(restarted.snapshot().get("counts")).get("providerHttp"))==1);
        Path ks=Path.of(args[2]);KeyStore keys=KeyStore.getInstance("PKCS12");try(var in=Files.newInputStream(ks)){keys.load(in,"TEST-only-password".toCharArray());}
        var km=KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());km.init(keys,"TEST-only-password".toCharArray());var tm=TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());tm.init(keys);
        SSLContext tls=SSLContext.getInstance("TLS");tls.init(km.getKeyManagers(),tm.getTrustManagers(),null);var trust=(X509TrustManager)tm.getTrustManagers()[0];
        AtomicInteger calls=new AtomicInteger(),status=new AtomicInteger(200);AtomicBoolean badTokens=new AtomicBoolean();List<String> paths=new ArrayList<>();
        HttpsServer server=HttpsServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(),0),0);server.setHttpsConfigurator(new HttpsConfigurator(tls));server.createContext("/",e->{
            calls.incrementAndGet();synchronized(paths){paths.add(e.getRequestURI().getPath());}byte[] request=e.getRequestBody().readAllBytes();String key=e.getRequestHeaders().getFirst("x-goog-api-key");
            if(!"TEST-ONLY-NOT-A-REAL-KEY".equals(key))throw new AssertionError("HEADER");
            String body=e.getRequestURI().getPath().endsWith("countTokens")?(badTokens.get()?"{\"totalTokens\":129}":"{\"totalTokens\":24}"):"{\"embeddings\":[{\"values\":"+PublicationCanonical.JSON.writeValueAsString(Collections.nCopies(3072,0.02))+"}],\"embedding\":{\"values\":"+PublicationCanonical.JSON.writeValueAsString(Collections.nCopies(3072,0.02))+"}}";
            int code=status.get();if(code!=200)body="{\"error\":{\"code\":"+code+",\"message\":\"TEST synthetic rejection\"}}";if(code==302)e.getResponseHeaders().add("Location","https://example.invalid/must-not-follow");
            byte[] bytes=body.getBytes(java.nio.charset.StandardCharsets.UTF_8);e.getResponseHeaders().add("Content-Type","application/json");e.sendResponseHeaders(code,bytes.length);e.getResponseBody().write(bytes);e.close();
        });server.start();int port=server.getAddress().getPort();
        SocketFactory route=new SocketFactory(){
            public Socket createSocket(){return new Socket(){@Override public void connect(SocketAddress endpoint,int timeout)throws IOException{if(!(endpoint instanceof InetSocketAddress a)||a.getPort()!=443||!a.getAddress().isLoopbackAddress())throw new IOException("OFFLINE_SOCKET_SCOPE");super.connect(new InetSocketAddress(InetAddress.getLoopbackAddress(),port),timeout);}};}
            public Socket createSocket(String h,int p)throws IOException{throw new IOException("OFFLINE_SCOPE");}public Socket createSocket(String h,int p,InetAddress l,int lp)throws IOException{throw new IOException("OFFLINE_SCOPE");}public Socket createSocket(InetAddress h,int p)throws IOException{throw new IOException("OFFLINE_SCOPE");}public Socket createSocket(InetAddress h,int p,InetAddress l,int lp)throws IOException{throw new IOException("OFFLINE_SCOPE");}
        };
        try{
            var tr=record("tls");var ledger=budget(tr);
            try(var transport=new LiveTransports(tr,ledger,builder->builder.dns(host->{require(host.equals("generativelanguage.googleapis.com"),"OFFLINE_DNS_SCOPE");return List.of(InetAddress.getLoopbackAddress());}).socketFactory(route).sslSocketFactory(tls.getSocketFactory(),trust))){
                var embed=transport.embedding();float[] v=embed.embed(tr.real.text("inputs.primary.text"));check("real_sdk_named_google_tls_document_3072",v.length==3072&&calls.get()==2);check("count_tokens_then_embedding_paths",paths.get(0).endsWith("countTokens")&&paths.get(1).contains("Embed"));
                for(int code:List.of(429,408,500,503,302)){
                    status.set(code);int before=calls.get();try{embed.embed(tr.real.text("inputs.primary.text"));throw new AssertionError("provider error");}catch(RuntimeException expected){}
                    long counted=LiveBudget.number(LiveBudget.object(ledger.snapshot().get("counts")).get("providerHttp"));check("tls_"+code+"_attempts_reserved_no_redirect",calls.get()>before&&calls.get()<=before+2&&counted==calls.get());
                }
                status.set(200);badTokens.set(true);int before=calls.get();refused("count_tokens_failure_blocks_embedding",()->embed.embed(tr.real.text("inputs.primary.text")),"TOKEN_CAP");check("count_failure_one_actual_request",calls.get()==before+1);
            }
            var cancel=record("cancel");var cb=budget(cancel);cb.reserve("apiHttp");cb.cancel();refused("cancel_prevents_future_attempt",()->cb.reserve("apiHttp"),"WINDOW_CANCELLED");
            var caps=new TreeMap<String,Long>();LiveBudget.COUNTERS.forEach(k->caps.put(k,8L));Path shared=out.resolve("processes.json");LiveBudget.initialize(shared,"d".repeat(64),caps,System.currentTimeMillis()+60000);
            var children=new ArrayList<Process>();for(int i=0;i<4;i++)children.add(new ProcessBuilder(Path.of(System.getProperty("java.home"),"bin","java").toString(),"-cp",System.getProperty("java.class.path"),LiveRealChecks.class.getName(),"reserve",shared.toString()).redirectError(ProcessBuilder.Redirect.INHERIT).start());
            int sum=0;for(var child:children){String output=new String(child.getInputStream().readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);check("child_process_completed_"+sum,child.waitFor()==0);sum+=Integer.parseInt(output.strip().split(" ")[1]);}
            check("four_processes_durable_cap_exactly_eight",sum==8&&LiveBudget.number(LiveBudget.object(new LiveBudget(shared,"d".repeat(64),caps).snapshot().get("counts")).get("apiHttp"))==8);
            Path clock=out.resolve("clock.json");LiveBudget.initialize(clock,"d".repeat(64),caps,System.currentTimeMillis()+60000);var future=(ObjectNode)parse(Files.readAllBytes(clock));future.put("lastObservedEpochMillis",System.currentTimeMillis()+5000);Files.writeString(clock,PublicationCanonical.JSON.writeValueAsString(future));refused("clock_rollback_fails_closed",()->new LiveBudget(clock,"d".repeat(64),caps),"CLOCK_MOVED_BACKWARDS");
            Path expiry=out.resolve("expired.json");LiveBudget.initialize(expiry,"d".repeat(64),caps,System.currentTimeMillis()+200);Thread.sleep(250);refused("expired_existing_ledger_no_restart",()->new LiveBudget(expiry,"d".repeat(64),caps),"WALL_CAP");
        }finally{server.stop(0);}
        System.out.println("REAL_CHECKS "+PublicationCanonical.JSON.writeValueAsString(Map.of("status","PASS","checks",checks,"externalNetworkCalls",0,"scope","OFFLINE_ONLY_NOT_REAL_ACCEPTANCE")));
    }
}
