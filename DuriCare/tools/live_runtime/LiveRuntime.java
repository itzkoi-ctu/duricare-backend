package ctu.project.DuriCare.knowledge.governance;

import ctu.project.DuriCare.agent.knowledge.KnowledgeProperties;
import org.springframework.boot.*;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.*;
import org.springframework.context.annotation.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.env.MapPropertySource;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.transaction.PlatformTransactionManager;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

import static ctu.project.DuriCare.knowledge.governance.LiveRecord.require;

/** Separate opt-in harness entrypoint; the accepted application/SQL is unchanged. */
@SpringBootConfiguration
@EnableAutoConfiguration
@EntityScan("ctu.project.DuriCare")
@EnableJpaRepositories("ctu.project.DuriCare")
@EnableConfigurationProperties(KnowledgeProperties.class)
@Import(ctu.project.DuriCare.agent.knowledge.GovernedRetrievalService.class)
@ComponentScan(basePackages={"ctu.project.DuriCare.auth","ctu.project.DuriCare.expert","ctu.project.DuriCare.knowledge.governance"},
        excludeFilters=@ComponentScan.Filter(type=FilterType.REGEX,pattern={".*\\.PublicationProviderBindings",".*\\.PublicationWorkerStore",".*\\.LiveRuntime"}))
public class LiveRuntime {
    static LiveRecord RECORD;static LiveBudget BUDGET;static LiveTransports TRANSPORTS;
    @Bean LiveRecord controlledRecord(){return RECORD;}
    @Bean LiveBudget controlledBudget(){return BUDGET;}
    @Bean(destroyMethod="close") LiveTransports controlledTransports(){return TRANSPORTS;}
    @Bean @ConditionalOnProperty(name="knowledge.publication.worker-enabled",havingValue="true")
    PublicationEmbeddingPort publicationEmbeddingPort(){return TRANSPORTS.embedding();}
    @Bean(destroyMethod="close")
    io.qdrant.client.QdrantClient controlledQdrantClient(){return TRANSPORTS.vectorClient();}
    @Bean @ConditionalOnProperty(name="knowledge.publication.worker-enabled",havingValue="true")
    PublicationVectorPort publicationVectorPort(io.qdrant.client.QdrantClient client){return TRANSPORTS.vectors(client);}
    @Bean @ConditionalOnProperty(name="knowledge.publication.worker-enabled",havingValue="true")
    PublicationWorkerStore publicationWorkerStore(PublicationRepository repository,PublicationSchema schema,PublicationActivationGate gate,
                                                PublicationConfig config,PlatformTransactionManager manager){
        return new LiveScopeStore(repository,schema,gate,config,manager,RECORD,BUDGET);
    }
    @Bean @ConditionalOnProperty(name="knowledge.governed-retrieval.enabled",havingValue="true")
    ctu.project.DuriCare.agent.knowledge.GovernedQueryPort governedQueryPort(io.qdrant.client.QdrantClient client){
        RECORD.checkIdentity();
        String mode=RECORD.node("queryBinding").asText("NATIVE");
        if(mode.equals("MISSING"))return null;
        if(mode.equals("MISMATCH"))return new ctu.project.DuriCare.agent.knowledge.GovernedQueryPort(){
            public PublicationDtos.Fingerprint fingerprint(){return new PublicationDtos.Fingerprint(1,"TEST-other","TEST-other",3072,"COSINE",RECORD.text("target.collection"));}
            public float[] embed(String q){throw new LiveBudget.Refusal("MISBOUND_QUERY_MUST_NEVER_RUN");}
            public java.util.List<org.springframework.ai.document.Document> legacy(float[] v,ctu.project.DuriCare.device.enums.GrowthStage s,ctu.project.DuriCare.agent.knowledge.KnowledgeEntry.Topic t,int n){throw new AssertionError();}
            public java.util.List<GovernedKnowledgeRepository.Candidate> governed(float[] v,ctu.project.DuriCare.device.enums.GrowthStage s,ctu.project.DuriCare.agent.knowledge.KnowledgeEntry.Topic t,int n){throw new AssertionError();}
        };
        require(mode.equals("NATIVE"),"QUERY_BINDING_MODE");
        return new ctu.project.DuriCare.agent.knowledge.QdrantGovernedQuery(client,TRANSPORTS.queryEmbedding(),RECORD.fingerprint(),RECORD.text("target.legacyCollection"),"doc_content");
    }
    static Map<String,Object> properties(LiveRecord r){
        var p=new LinkedHashMap<String,Object>();
        p.put("spring.datasource.url",r.text("target.jdbcUrl"));p.put("spring.datasource.username",r.text("target.role"));p.put("spring.datasource.password",r.credential("database"));
        p.put("spring.jpa.hibernate.ddl-auto","validate");p.put("spring.sql.init.mode","never");p.put("spring.jpa.properties.hibernate.default_schema",r.text("target.schema"));
        p.put("spring.datasource.hikari.connection-timeout","5000");p.put("spring.datasource.hikari.data-source-properties.connectTimeout","5");p.put("spring.datasource.hikari.data-source-properties.socketTimeout","10");
        p.put("knowledge.publication.api-enabled",r.bool("flags.api"));p.put("knowledge.publication.worker-enabled",r.worker);p.put("knowledge.publication.bindings.enabled",r.worker);
        p.put("knowledge.publication.activation-enabled",r.bool("flags.activation"));p.put("knowledge.governed-retrieval.enabled",r.bool("flags.reader"));p.put("knowledge.ingest-on-startup",false);
        p.put("spring.ai.vectorstore.qdrant.initialize-schema",false);p.put("spring.ai.vectorstore.qdrant.collection-name",r.text("target.legacyCollection"));
        p.put("knowledge.publication.embedding-model-id","gemini-embedding-001");p.put("knowledge.publication.embedding-model-revision","001");p.put("knowledge.publication.dimension",3072);p.put("knowledge.publication.collection",r.text("target.collection"));
        p.put("iotlab.enabled",false);p.put("admin.seed-enabled",r.setup);p.put("admin.seed-email","test-rag-controlled-admin@example.invalid");
        if(r.setup)p.put("admin.seed-password",r.credential("admin"));
        p.put("jwt.secret",r.credential("jwt"));p.put("JWT_SECRET",r.credential("jwt"));
        p.put("server.address","127.0.0.1");p.put("server.port",URIport(r.text("target.apiOrigin")));p.put("cors.allowed-origins","http://localhost:5173");
        p.put("spring.main.allow-bean-definition-overriding",false);p.put("spring.main.allow-circular-references",false);
        p.put("spring.security.user.password","TEST-unused-local-harness");
        p.put("rag.live.control-api.enabled",r.real!=null&&r.bool("flags.reader"));
        if(r.real!=null){
            p.put("spring.datasource.hikari.data-source-properties.ApplicationName","rag-live/"+r.real.text("executionId")+"/"+r.real.stage());
            p.put("spring.datasource.hikari.connection-init-sql","SET statement_timeout='5s'; SET lock_timeout='3s'");
            p.put("spring.transaction.default-timeout","5s");
        }
        return p;
    }
    static int URIport(String uri){return java.net.URI.create(uri).getPort();}
    static void isolation(ConfigurableApplicationContext context){
        var forbidden=new ArrayList<String>();
        for(String name:context.getBeanDefinitionNames()){
            var bean=context.getBeanFactory().getBeanDefinition(name);String type=bean.getBeanClassName();
            if(type!=null&&(type.startsWith("org.springframework.ai.")||type.startsWith("ctu.project.DuriCare.device.")
                    ||type.startsWith("ctu.project.DuriCare.notification.")||type.startsWith("ctu.project.DuriCare.agent.")&&!type.equals(KnowledgeProperties.class.getName())&&!type.equals(ctu.project.DuriCare.agent.knowledge.GovernedRetrievalService.class.getName())))forbidden.add(type);
        }
        require(forbidden.isEmpty(),"BASELINE_INITIALIZER_NOT_ISOLATED");
        require(!context.containsBean("mqttClient")&&!context.containsBean("agentChatService")&&!context.containsBean("vectorStore")&&!context.containsBean("knowledgeIngestService"),"BASELINE_INITIALIZER_NOT_ISOLATED");
        System.out.println("RAG_LIVE "+PublicationCanonical.encode(Map.of("kind","ISOLATION","forbiddenBeanDefinitions",forbidden,"mocksPresent",false,"springSchedulingEnabled",context.containsBean("org.springframework.context.annotation.internalScheduledAnnotationProcessor"))));
        require(!context.containsBean("org.springframework.context.annotation.internalScheduledAnnotationProcessor"),"BASELINE_SCHEDULERS_NOT_ISOLATED");
    }
    static void controlled(LiveRecord supplied,java.util.function.Consumer<okhttp3.OkHttpClient.Builder> offlineTransport)throws Exception{
            RECORD=supplied;
            if(RECORD.real!=null)require(Set.of("START_APP","RESUME").contains(RECORD.real.action),"RUNTIME_ENTRY_ACTION");
            RECORD.checkArtifacts(Path.of(System.getProperty("rag.live.appJar","/app/app.jar")),Path.of(System.getProperty("rag.live.helperJar","/app/worker-control.jar")));
            Path ledger=Path.of("/control/ledger-"+RECORD.hash+".json");
            BUDGET=new LiveBudget(ledger,RECORD);TRANSPORTS=new LiveTransports(RECORD,BUDGET,offlineTransport);
            try(var connection=RECORD.database()){/* exact local identity before Spring constructs its datasource */}
            var app=new SpringApplication(LiveRuntime.class);
            app.addInitializers((ApplicationContextInitializer<ConfigurableApplicationContext>)ctx->{
                ctx.getEnvironment().getPropertySources().addFirst(new MapPropertySource("exact-controlled-record",properties(RECORD)));
                ctx.addBeanFactoryPostProcessor(factory->{
                    // Structural exclusion is checked before eager beans can connect.
                    for(String name:factory.getBeanDefinitionNames()){
                        String type=factory.getBeanDefinition(name).getBeanClassName();
                        require(type==null||!type.startsWith("ctu.project.DuriCare.device.mqtt.")&&!type.startsWith("ctu.project.DuriCare.notification.")&&!type.equals("ctu.project.DuriCare.agent.config.AgentConfig"),"FORBIDDEN_EAGER_BEAN");
                    }
                });
            });
            try(var context=app.run()){
                isolation(context);
                var flags=new LinkedHashMap<String,Object>();for(String k:List.of("knowledge.publication.api-enabled","knowledge.publication.bindings.enabled","knowledge.publication.worker-enabled","knowledge.governed-retrieval.enabled","knowledge.publication.activation-enabled","spring.ai.vectorstore.qdrant.initialize-schema","spring.jpa.hibernate.ddl-auto","spring.sql.init.mode"))flags.put(k,context.getEnvironment().getProperty(k));
                System.out.println("RAG_LIVE "+PublicationCanonical.encode(Map.of("kind","READY","flags",flags,"recordSha256",RECORD.hash)));
                if(RECORD.node("queries").isArray()&&RECORD.bool("flags.reader")){
                    if(RECORD.text("queryWhen").equals("ACTIVE")){
                        // Reconcile and poll both use the accepted 60s cadence;
                        // resumption may follow a poll and need the next tick.
                        long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(180);
                        var repo=context.getBean(PublicationRepository.class);
                        while(repo.jdbc().queryForObject("SELECT count(*) FROM "+repo.table("knowledge_publication")+" WHERE status='ACTIVE'",Long.class)==0){
                            BUDGET.remainingMillis();require(System.nanoTime()<end,"ACTIVATION_TIMEOUT");Thread.sleep(200);
                        }
                    }
                    var service=context.getBean(ctu.project.DuriCare.agent.knowledge.GovernedRetrievalService.class);
                    var results=new ArrayList<Object>();
                    for(var q:RECORD.node("queries")){
                        var evidence=new ctu.project.DuriCare.agent.knowledge.GovernedEvidence();
                        var hits=service.search(q.asText(),null,null,evidence);
                        String answer=context.getBean(GovernedGateService.class).admitAnswer(evidence,"TEST synthetic answer");
                        results.add(Map.of("hits",hits,"diagnostic",evidence.diagnostics(),"admitted",evidence.used(),"answer",answer));
                    }
                    System.out.println("RAG_LIVE "+PublicationCanonical.JSON.writeValueAsString(Map.of("kind","QUERY_RESULTS","results",results)));
                }
                var stopped=new CountDownLatch(1);var timer=Executors.newSingleThreadScheduledExecutor(r->{var t=new Thread(r,"controlled-window-stop");t.setDaemon(true);return t;});
                Runtime.getRuntime().addShutdownHook(new Thread(()->{TRANSPORTS.cancel();context.close();stopped.countDown();},"controlled-shutdown"));
                timer.schedule(stopped::countDown,Math.max(1,BUDGET.remainingMillis()),TimeUnit.MILLISECONDS);
                try{stopped.await();}finally{timer.shutdownNow();TRANSPORTS.cancel();}
            }
    }
    public static void main(String[] args){
        try{require(args.length==1,"RECORD_REQUIRED");controlled(new LiveRecord(Path.of(args[0])),null);}catch(Exception failure){
            // Safe diagnostic locations, never provider bodies, credentials or
            // exception messages. REAL_TEST additionally needs exact v2 authority.
            System.out.println("RAG_LIVE "+PublicationCanonical.encode(Map.of("kind","REFUSED","code",failure instanceof LiveBudget.Refusal f?f.code:"LIVE_RUNTIME_FAILED","exceptionClass",failure.getClass().getName(),"frames",Arrays.stream(failure.getStackTrace()).limit(6).map(Object::toString).toList())));
            System.exit(2);
        }
    }
}
