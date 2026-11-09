package ctu.project.DuriCare.knowledge.governance;

import com.google.genai.Client;
import com.google.genai.types.*;
import io.grpc.*;
import io.grpc.netty.shaded.io.grpc.netty.NettyChannelBuilder;
import io.qdrant.client.*;
import okhttp3.*;
import okio.Buffer;
import tools.jackson.databind.JsonNode;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

import static ctu.project.DuriCare.knowledge.governance.LiveRecord.require;

/** Transport-level reservations cover follow-ups and gRPC substream retries. */
public final class LiveTransports implements AutoCloseable {
    private final LiveRecord record;
    private final LiveBudget budget;
    private final List<OkHttpClient> http=new CopyOnWriteArrayList<>();
    private final List<ManagedChannel> channels=new CopyOnWriteArrayList<>();
    private final List<Client> sdks=new CopyOnWriteArrayList<>();
    private final java.util.function.Consumer<OkHttpClient.Builder> testProvider;
    private final ScheduledExecutorService watchdog=Executors.newSingleThreadScheduledExecutor(r->{var t=new Thread(r,"controlled-transport-stop");t.setDaemon(true);return t;});

    public LiveTransports(LiveRecord record,LiveBudget budget){
        this(record,budget,null);
    }
    // Separately compiled offline tests may route Google-named TLS to loopback.
    // Production entrypoints cannot select this constructor via record/env/flag.
    LiveTransports(LiveRecord record,LiveBudget budget,java.util.function.Consumer<OkHttpClient.Builder> testProvider){
        this.record=record;this.budget=budget;
        require(testProvider==null||record.real!=null&&record.real.offlineTesting(),"TRANSPORT_INJECTION_NOT_REAL");this.testProvider=testProvider;
        watchdog.schedule(this::cancel,Math.max(1,budget.remainingMillis()),TimeUnit.MILLISECONDS);
    }
    void authority(){
        try{record.activeAuthority();budget.remainingMillis();}
        catch(LiveBudget.Refusal refused){throw refused;}
        catch(Exception invalid){throw new LiveBudget.Refusal("CONTROL_AUTHORITY_UNAVAILABLE");}
    }
    static boolean origin(HttpUrl actual,String expected){
        var e=URI.create(expected);int port=e.getPort()<0?(e.getScheme().equals("https")?443:80):e.getPort();
        return actual.scheme().equals(e.getScheme())&&actual.host().equals(e.getHost())&&actual.port()==port&&actual.username().isEmpty()&&actual.password().isEmpty();
    }
    record Intent(String kind,String hash){}
    static final class Reservation {final AtomicBoolean used=new AtomicBoolean();}
    void providerReservation(Intent intent){
        var amounts=new TreeMap<String,Long>();amounts.put("providerHttp",1L);
        if(intent.kind.endsWith("EMBED")){amounts.put("embeddingRequests",1L);amounts.put("embeddingTexts",1L);amounts.put("embeddingTokens",(long)budget.tokens(intent.hash));amounts.put(intent.kind.startsWith("QUERY")?"queryEmbeddings":"documentEmbeddings",1L);}
        budget.reserve(amounts,"0");
    }
    Intent providerIntent(Request request)throws java.io.IOException{
        require(origin(request.url(),record.text("provider.origin"))&&request.method().equals("POST")&&request.url().encodedQuery()==null,"PROVIDER_REQUEST_SCOPE");
        String path=request.url().encodedPath(),prefix="/v1beta/models/gemini-embedding-001:";
        require(path.equals(prefix+"countTokens")||path.equals(prefix+"embedContent")||path.equals(prefix+"batchEmbedContents"),"PROBE_OR_OTHER_PROVIDER_METHOD_FORBIDDEN");
        var buffer=new Buffer();require(request.body()!=null,"PROVIDER_BODY");request.body().writeTo(buffer);require(buffer.size()<=8192,"PROVIDER_BODY");
        JsonNode body=PublicationCanonical.JSON.readTree(buffer.readByteArray());boolean embed=!path.endsWith(":countTokens");
        if(path.endsWith(":batchEmbedContents")){require(body.path("requests").isArray()&&body.path("requests").size()==1,"BATCH_LIMIT");body=body.path("requests").path(0);}
        JsonNode content=embed?body.path("content"):body.path("contents").path(0);
        require(embed||body.path("contents").isArray()&&body.path("contents").size()==1,"PROVIDER_BODY");
        var parts=content.path("parts");require(parts.isArray()&&parts.size()==1&&parts.path(0).size()==1&&parts.path(0).path("text").isTextual(),"PROVIDER_BODY");
        String text=parts.path(0).path("text").asText();
        if(embed){
            String task=body.path("taskType").asText();
            require(Set.of("RETRIEVAL_DOCUMENT","RETRIEVAL_QUERY").contains(task)&&body.path("outputDimensionality").asInt()==3072,"PROVIDER_TASK_OPTIONS");
            return new Intent(task.equals("RETRIEVAL_QUERY")?"QUERY_EMBED":"DOCUMENT_EMBED",task.equals("RETRIEVAL_QUERY")?record.queryHash(text):record.contentHash(text));
        }
        String hash;
        try{hash=record.contentHash(text);}catch(LiveBudget.Refusal notDocument){hash=record.queryHash(text);}
        return new Intent("COUNT",hash);
    }
    OkHttpClient providerHttp(){
        var builder=new OkHttpClient.Builder().proxy(Proxy.NO_PROXY).authenticator(okhttp3.Authenticator.NONE).proxyAuthenticator(okhttp3.Authenticator.NONE).protocols(List.of(Protocol.HTTP_1_1)).retryOnConnectionFailure(false)
                .followRedirects(false).followSslRedirects(false).connectTimeout(Duration.ofSeconds(5))
                .readTimeout(Duration.ofSeconds(10)).callTimeout(Duration.ofSeconds(15))
                .addInterceptor(chain->{authority();providerReservation(providerIntent(chain.request()));return chain.proceed(chain.request().newBuilder().tag(Reservation.class,new Reservation()).build());})
                .addNetworkInterceptor(chain->{
                    authority();Intent intent=providerIntent(chain.request());
                    var reserved=chain.request().tag(Reservation.class);require(reserved!=null,"UNRESERVED_HTTP_EXCHANGE");
                    // Network interceptors run for every exchange, including an
                    // OkHttp503 Retry-After follow-up. Reserve before headers/body.
                    if(!reserved.used.compareAndSet(false,true))providerReservation(intent);
                    var response=chain.proceed(chain.request());
                    // OkHttp can follow503 Retry-After:0 even with connection
                    // retry disabled. Preserve status/body but suppress that hint.
                    return response.code()==503?response.newBuilder().removeHeader("Retry-After").build():response;
                });
        if(testProvider!=null)testProvider.accept(builder);
        var client=builder.build();
        http.add(client);return client;
    }
    public PublicationEmbeddingPort embedding(){return embedding(false);}
    public PublicationEmbeddingPort queryEmbedding(){return embedding(true);}
    private PublicationEmbeddingPort embedding(boolean query){
        authority();require(query?record.bool("flags.reader"):record.worker,"EMBEDDING_SCOPE_REQUIRED");
        if(record.text("stage").equals("CLEANUP")||record.integer("limits.embeddingRequests")==0)return new PublicationEmbeddingPort(){
            public PublicationDtos.Fingerprint fingerprint(){return record.fingerprint();}
            public float[] embed(String ignored){throw new LiveBudget.Refusal(record.text("stage").equals("CLEANUP")?"CLEANUP_EMBEDDING_FORBIDDEN":"ZERO_CAP_EMBEDDING_FORBIDDEN");}
        };
        require("1.65.0".equals(Client.class.getPackage().getImplementationVersion()),"SDK_VERSION");
        String key=record.fake?"TEST-DISPOSABLE-NOT-A-PROVIDER-KEY":record.credential("embedding");
        var sdk=Client.builder().vertexAI(false).apiKey(key)
                .clientOptions(ClientOptions.builder().customHttpClient(providerHttp()).build())
                .httpOptions(HttpOptions.builder().baseUrl(record.text("provider.origin")).apiVersion("v1beta").build()).build();sdks.add(sdk);
        var delegate=new SpringAiPublicationEmbedding(sdk,record.fingerprint(),query?"RETRIEVAL_QUERY":"RETRIEVAL_DOCUMENT");
        return new PublicationEmbeddingPort(){
            public PublicationDtos.Fingerprint fingerprint(){return delegate.fingerprint();}
            public float[] embed(String content){
                authority();String hash=query?record.queryHash(content):record.contentHash(content);
                var count=sdk.models.countTokens("gemini-embedding-001",content,CountTokensConfig.builder()
                        .httpOptions(HttpOptions.builder().timeout(10000).retryOptions(HttpRetryOptions.builder().attempts(1).build()).build()).build());
                int tokens=count.totalTokens().orElse(0);budget.tokenCount(hash,tokens,(int)record.integer("limits.maxTokensPerText"));
                // The accepted adapter is unchanged; its owned HTTP transport
                // now reserves actual per-exchange embedding input tokens.
                return delegate.embed(content);
            }
        };
    }

    public ClientInterceptor vectorInterceptor(){
        return new LiveUnaryGuard(record,budget,this::authority);
    }
    public QdrantClient vectorClient(){
        authority();
        var channel=NettyChannelBuilder.forAddress("127.0.0.1",(int)record.integer("target.vectorPort"))
                .usePlaintext().disableRetry().disableServiceConfigLookUp().intercept(vectorInterceptor()).build();channels.add(channel);
        // false = no SDK compatibility/health request during construction.
        return new QdrantClient(QdrantGrpcClient.newBuilder(channel,true,false).withTimeout(Duration.ofSeconds(10)).build());
    }
    public PublicationVectorPort vectors(QdrantClient client){
        var delegate=new QdrantPublicationVector(client,record.fingerprint(),record.text("target.legacyCollection"));
        return new PublicationVectorPort(){
            public PublicationDtos.Fingerprint fingerprint(){return delegate.fingerprint();}
            public PublicationWork.CollectionInfo describe(){authority();return delegate.describe();}
            public void upsert(UUID pub,UUID run,List<PublicationWork.Point> points){budget.requireRun(pub,run);delegate.upsert(pub,run,points);}
            public List<PublicationWork.Point> read(UUID pub,UUID run,List<UUID> ids){budget.requireRun(pub,run);return delegate.read(pub,run,ids);}
            public long countNamespace(UUID pub,UUID run){budget.requireRun(pub,run);return delegate.countNamespace(pub,run);}
            public void deleteNamespace(UUID pub,UUID run){budget.requireRun(pub,run);require(record.text("stage").equals("CLEANUP"),"CLEANUP_NOT_APPROVED");delegate.deleteNamespace(pub,run);}
        };
    }

    public record HttpResult(int status,JsonNode body){}
    public HttpResult local(String endpoint,String method,String path,Object body,String bearer,boolean vector)throws Exception{
        authority();String approved=record.text(vector?"target.vectorRestOrigin":"target.apiOrigin");require(endpoint.equals(approved),"LOCAL_HTTP_SCOPE");
        require(path.startsWith(vector?"/collections/":"/api/")&&!path.contains("..")&&!path.contains("?")&&!path.contains("#")&&!path.contains("//"),"LOCAL_HTTP_SCOPE");
        if(vector){
            boolean governed=path.equals("/collections/"+record.text("target.collection"))||path.startsWith("/collections/"+record.text("target.collection")+"/");
            boolean legacy=(path.equals("/collections/"+record.text("target.legacyCollection"))||path.startsWith("/collections/"+record.text("target.legacyCollection")+"/"));
            require((governed||legacy)&&!method.equals("DELETE"),"VECTOR_REST_SCOPE");
            if(record.real!=null){
                boolean create=record.setup&&record.real.action.equals("BOOTSTRAP")&&method.equals("PUT")&&path.equals("/collections/"+record.text(legacy?"target.legacyCollection":"target.collection"));
                boolean read=method.equals("POST")&&path.endsWith("/points")&&body instanceof Map<?,?> m&&m.keySet().equals(Set.of("ids","with_payload","with_vector"));
                boolean seed=legacy&&record.real.seedLegacy()&&method.equals("PUT")&&path.endsWith("/points");
                require(create||read||seed,"REAL_VECTOR_REST_ACTION");
            }
        }
        String counter=vector?"vectorRest":"apiHttp";
        long timeout=record.real!=null&&path.equals("/api/admin/rag-live/query")?record.real.number("operator.queryTimeoutMillis"):15000;
        timeout=Math.max(1,Math.min(timeout,budget.remainingMillis()));
        var client=new OkHttpClient.Builder().proxy(Proxy.NO_PROXY).authenticator(okhttp3.Authenticator.NONE).proxyAuthenticator(okhttp3.Authenticator.NONE).protocols(List.of(Protocol.HTTP_1_1)).retryOnConnectionFailure(false).followRedirects(false).followSslRedirects(false)
                .connectTimeout(Duration.ofSeconds(3)).readTimeout(Duration.ofMillis(timeout)).callTimeout(Duration.ofMillis(timeout))
                .addInterceptor(chain->{authority();require(origin(chain.request().url(),approved),"LOCAL_HTTP_SCOPE");budget.reserve(counter);return chain.proceed(chain.request().newBuilder().tag(Reservation.class,new Reservation()).build());})
                .addNetworkInterceptor(chain->{authority();require(origin(chain.request().url(),approved),"LOCAL_HTTP_SCOPE");var reserved=chain.request().tag(Reservation.class);require(reserved!=null,"UNRESERVED_HTTP_EXCHANGE");if(!reserved.used.compareAndSet(false,true))budget.reserve(counter);var response=chain.proceed(chain.request());return response.code()==503?response.newBuilder().removeHeader("Retry-After").build():response;}).build();
        http.add(client);
        RequestBody bytes=body==null?null:RequestBody.create(PublicationCanonical.JSON.writeValueAsBytes(body),MediaType.get("application/json"));
        var builder=new Request.Builder().url(endpoint+path).method(method,bytes);
        if(bearer!=null)builder.header("Authorization","Bearer "+bearer);
        try(var response=client.newCall(builder.build()).execute()){
            byte[] value=response.body()==null?new byte[0]:response.body().byteStream().readNBytes(1048577);require(value.length<=1048576,"LOCAL_RESPONSE_SIZE");
            return new HttpResult(response.code(),value.length==0?null:PublicationCanonical.JSON.readTree(value));
        }finally{client.dispatcher().cancelAll();client.connectionPool().evictAll();http.remove(client);}
    }
    public void cancel(){for(var client:http){client.dispatcher().cancelAll();client.connectionPool().evictAll();}for(var channel:channels)channel.shutdownNow();}
    @Override public void close(){watchdog.shutdownNow();cancel();for(var sdk:sdks)sdk.close();}
}
