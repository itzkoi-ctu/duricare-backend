package ctu.project.DuriCare.knowledge.governance;

import java.nio.file.*;
import java.net.*;
import java.io.*;
import java.security.*;
import java.util.*;
import javax.net.*;
import javax.net.ssl.*;
import okhttp3.OkHttpClient;
import static ctu.project.DuriCare.knowledge.governance.LiveRecord.*;

/** Not in companion/image. Explicit extra test JAR, only OFFLINE_REHEARSAL. */
public final class OfflineLiveEntry {
    static java.util.function.Consumer<OkHttpClient.Builder> loopback()throws Exception{
        KeyStore keys=KeyStore.getInstance("PKCS12");try(var in=Files.newInputStream(Path.of("/test/tls.p12"))){keys.load(in,"TEST-only-password".toCharArray());}
        var tm=TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());tm.init(keys);var trust=(X509TrustManager)tm.getTrustManagers()[0];var tls=SSLContext.getInstance("TLS");tls.init(null,tm.getTrustManagers(),null);
        SocketFactory route=new SocketFactory(){
            public Socket createSocket(){return new Socket(){@Override public void connect(SocketAddress endpoint,int timeout)throws IOException{if(!(endpoint instanceof InetSocketAddress a)||a.getPort()!=443||!a.getAddress().isLoopbackAddress())throw new IOException("OFFLINE_SOCKET_SCOPE");super.connect(new InetSocketAddress(InetAddress.getLoopbackAddress(),18443),timeout);}};}
            public Socket createSocket(String h,int p)throws IOException{throw new IOException("OFFLINE_SCOPE");}public Socket createSocket(String h,int p,InetAddress l,int lp)throws IOException{throw new IOException("OFFLINE_SCOPE");}public Socket createSocket(InetAddress h,int p)throws IOException{throw new IOException("OFFLINE_SCOPE");}public Socket createSocket(InetAddress h,int p,InetAddress l,int lp)throws IOException{throw new IOException("OFFLINE_SCOPE");}
        };
        return b->b.dns(host->{require(host.equals("generativelanguage.googleapis.com"),"OFFLINE_DNS");return List.of(InetAddress.getLoopbackAddress());}).socketFactory(route).sslSocketFactory(tls.getSocketFactory(),trust);
    }
    static String command(String mode,String stage){return switch(mode){case "app"->"START_APP";case "init-ledger"->"INIT_LEDGER";case "seed-legacy"->"SEED_LEGACY";case "publish-replacement"->"PUBLISH_REPLACEMENT";case "verify"->stage.equals("S1")?"VERIFY_INDEX":stage.equals("S3")?"VERIFY_ACTIVE":"VERIFY_REPLACEMENT";case "revoke"->"REVOKE_CURRENT";case "auth"->"QUERY_ACTIVE";default->mode;};}
    public static void main(String[] args)throws Exception{
        Path path=Path.of(args[0]);var root=parse(local(path));String mode=args.length==1?"app":args[1];System.setProperty("rag.live.command",command(mode,root.path("stageId").asText()));
        require(root.path("proofMode").asText().equals("OFFLINE_REHEARSAL"),"TEST_ENTRY_OFFLINE_ONLY");var authority=new LiveRealAuthority(path,root,sha(local(path)),true,System::currentTimeMillis);var r=new LiveRecord(path,authority);
        if(mode.equals("app")){LiveRuntime.controlled(r,loopback());return;}
        if(mode.equals("auth")){
            LiveFixture.RECORD=r;LiveFixture.BUDGET=new LiveBudget(Path.of("/control/ledger-"+r.hash+".json"),r);LiveFixture.PASSWORD=r.credential("admin");
            try(var transport=new LiveTransports(r,LiveFixture.BUDGET,loopback())){
                LiveFixture.TRANSPORTS=transport;
                LiveFixture.call("POST","/api/admin/rag-live/query",Map.of("queryId","QUERY_ACTIVE"),null,401);
                String token=LiveFixture.login("test-rag-index-reviewer@example.invalid");LiveFixture.call("POST","/api/admin/rag-live/query",Map.of("queryId","QUERY_ACTIVE"),token,403);
                System.out.println("RAG_LIVE_RESULT {\"result\":{\"unauthenticated\":401,\"expert\":403,\"scope\":\"OFFLINE_ONLY\"}}");
            }return;
        }
        LiveFixture.run(args,r,loopback());
    }
}
