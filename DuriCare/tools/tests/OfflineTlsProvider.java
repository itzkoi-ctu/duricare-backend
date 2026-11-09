package ctu.project.DuriCare.knowledge.governance;
import java.nio.file.*;
import java.net.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import javax.net.ssl.*;
import com.sun.net.httpserver.*;
/** Explicit separately mounted fake provider, no Internet route. */
public final class OfflineTlsProvider {
    public static void main(String[] args)throws Exception{
        KeyStore keys=KeyStore.getInstance("PKCS12");try(var in=Files.newInputStream(Path.of("/test/tls.p12"))){keys.load(in,"TEST-only-password".toCharArray());}
        var km=KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());km.init(keys,"TEST-only-password".toCharArray());var tls=SSLContext.getInstance("TLS");tls.init(km.getKeyManagers(),null,null);
        var calls=new AtomicInteger();var counts=new AtomicInteger();var embeds=new AtomicInteger();var vector=new ArrayList<Double>(Collections.nCopies(3072,0.0));vector.set(0,1.0);
        var server=HttpsServer.create(new InetSocketAddress("127.0.0.1",18443),0);server.setHttpsConfigurator(new HttpsConfigurator(tls));server.createContext("/",e->{
            calls.incrementAndGet();e.getRequestBody().readAllBytes();if(!"TEST-ONLY-NOT-A-REAL-KEY".equals(e.getRequestHeaders().getFirst("x-goog-api-key")))throw new AssertionError("TEST_HEADER");
            String body;if(e.getRequestURI().getPath().endsWith("countTokens")){counts.incrementAndGet();body="{\"totalTokens\":24}";}else{embeds.incrementAndGet();body="{\"embeddings\":[{\"values\":"+PublicationCanonical.JSON.writeValueAsString(vector)+"}]}";}
            Files.writeString(Path.of("/tmp/tls-fake-evidence.json"),PublicationCanonical.JSON.writeValueAsString(Map.of("scope","OFFLINE_ONLY","http",calls.get(),"countTokens",counts.get(),"embeddings",embeds.get())));
            byte[] bytes=body.getBytes(java.nio.charset.StandardCharsets.UTF_8);e.getResponseHeaders().add("Content-Type","application/json");e.sendResponseHeaders(200,bytes.length);e.getResponseBody().write(bytes);e.close();
        });server.start();System.out.println("OFFLINE_TLS_READY");new CountDownLatch(1).await();
    }
}
