package ctu.project.DuriCare.knowledge.governance;

import com.sun.net.httpserver.HttpServer;
import java.net.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Separate disposable fake process, never included in the operator runtime JAR. */
public final class LiveFakeProviders {
    static final AtomicInteger calls=new AtomicInteger(),embeds=new AtomicInteger();
    static final Map<String,AtomicInteger> traps=new TreeMap<>();
    static final List<String> paths=new CopyOnWriteArrayList<>();
    static synchronized void evidence()throws Exception{
        var t=new TreeMap<String,Integer>();traps.forEach((k,v)->t.put(k,v.get()));
        Files.writeString(Path.of("/tmp/fake-evidence.json"),PublicationCanonical.encode(Map.of("http",calls.get(),"embeddings",embeds.get(),"paths",paths,"forbiddenConnections",t)));
    }
    public static void main(String[] args)throws Exception{
        for(var entry:Map.of("mqtt",1883,"llm",18091,"telegram",18092,"iotlab",18093).entrySet()){
            var socket=new ServerSocket();socket.bind(new InetSocketAddress("127.0.0.1",entry.getValue()));traps.put(entry.getKey(),new AtomicInteger());
            var thread=new Thread(()->{while(true)try(var client=socket.accept()){traps.get(entry.getKey()).incrementAndGet();evidence();}catch(Exception stopped){return;}},"forbidden-"+entry.getKey());thread.setDaemon(true);thread.start();
        }
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",18090),0);
        server.createContext("/",e->{
            try{
                calls.incrementAndGet();String path=e.getRequestURI().getPath();paths.add(path);byte[] request=e.getRequestBody().readAllBytes();
                var json=PublicationCanonical.JSON.readTree(request);boolean embed=!path.endsWith(":countTokens");int n=embed?embeds.incrementAndGet():embeds.get();
                int status=args.length>0&&args[0].equals("retry")&&embed&&n==1?503:200;
                byte[] response;
                if(status!=200){e.getResponseHeaders().set("Retry-After","0");response="{\"error\":{\"code\":503,\"message\":\"TEST failure after count\",\"status\":\"UNAVAILABLE\"}}".getBytes();}
                else if(!embed)response=PublicationCanonical.JSON.writeValueAsBytes(Map.of("totalTokens",24));
                else{var vector=new ArrayList<Double>(Collections.nCopies(3072,0.0));vector.set(0,1.0);response=PublicationCanonical.JSON.writeValueAsBytes(path.endsWith(":batchEmbedContents")?Map.of("embeddings",List.of(Map.of("values",vector))):Map.of("embedding",Map.of("values",vector)));}
                evidence();e.getResponseHeaders().set("Content-Type","application/json");e.sendResponseHeaders(status,response.length);e.getResponseBody().write(response);
            }catch(Exception failed){e.close();}finally{e.close();}
        });server.start();evidence();System.out.println("FAKE_PROVIDERS_READY");
    }
}
