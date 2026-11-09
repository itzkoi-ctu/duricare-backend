package ctu.project.DuriCare.knowledge.governance;

import tools.jackson.databind.JsonNode;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;

/** Exact local test-window authority. A HUMAN attestation is not a billing audit. */
public final class LiveRecord {
    public static final String BASE="bacbff3d09136f4a0ee600a8ac23d0989ff9601b";
    public static final String PROBE="ae0337727754568c4a6ca21b73e795290014737c402eea9cd008b2836a4cdc79";
    public static final String PROBE_RESULT="51ed2fa9372d09176e20970453cf178a2707be554440549bf45a884bce9b909a";
    public static final String PROBE_TEXT="db4d18f7df93edcc22bbcf46b1e7270ab38c42af584be4c905581e3c2fe97a90";
    public static final UUID ANTIN=UUID.fromString("4bac40a8-d176-4d1d-b225-2568cbb83d0e");
    final JsonNode json;final Path directory,recordPath;final String hash;
    final Map<String,Long> limits=new TreeMap<>();
    public final boolean fake,worker,setup;
    final LiveRealAuthority real;

    public static String sha(byte[] bytes){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}catch(Exception impossible){throw new IllegalStateException(impossible);}}
    public static void require(boolean condition,String code){LiveBudget.require(condition,code);}
    public static byte[] local(Path path)throws Exception{
        String value=path.toString();require(!value.startsWith("\\\\")&&!value.startsWith("//")&&!value.contains("://")&&!value.toLowerCase(Locale.ROOT).startsWith("file:"),"LOCAL_RECORD_REQUIRED");
        try(var in=Files.newInputStream(path)){byte[] b=in.readNBytes(1048577);require(b.length<=1048576,"RECORD_SIZE");return b;}
    }
    static JsonNode parse(byte[] bytes){
        var parser=tools.jackson.databind.json.JsonMapper.builder().enable(tools.jackson.core.StreamReadFeature.STRICT_DUPLICATE_DETECTION).build();
        var node=parser.readTree(bytes);require(node!=null&&node.isObject(),"RECORD_JSON");return node;
    }
    public LiveRecord(Path path)throws Exception{
        this(path,null);
    }
    LiveRecord(Path path,LiveRealAuthority testAuthority)throws Exception{
        byte[] bytes=local(path);var root=parse(bytes);recordPath=path.toAbsolutePath();directory=recordPath.getParent();hash=sha(bytes);
        real=root.path("format").asText().equals("RAG-LIVE-REAL-2")?(testAuthority!=null?testAuthority:new LiveRealAuthority(path,root,hash)):null;
        if(testAuthority!=null)require(testAuthority.hash.equals(hash),"TEST_AUTHORITY_RECORD_MISMATCH");
        json=real==null?root:root.path("runtime");
        require(text("format").equals("RAG-CONTROL-1"),"RECORD_FORMAT");
        fake=text("scope").equals("DISPOSABLE");require(fake||real!=null,"REAL_EXECUTION_NOT_IMPLEMENTED_OR_GRANTED");setup=text("stage").equals("SETUP");worker=bool("flags.worker");
        strictLegacyShape();
        require(Set.of("DISPOSABLE","REAL_TEST").contains(text("scope"))&&Set.of("SETUP","WORKER","ROLLBACK","CLEANUP","PREFLIGHT").contains(text("stage")),"RECORD_SCOPE");
        require(text("source.commit").equals(text("stage").equals("ROLLBACK")?"4a5d9bf127175fa33d1f20d149778b01eaf45ac4":BASE)&&text("source.imageId").matches("sha256:[a-f0-9]{64}"),"SOURCE_IDENTITY");
        require(text("target.dbName").matches("duricare_rag_control_[a-z0-9_]+_test")&&text("target.schema").matches("rag_control_[a-z0-9_]{1,45}")
                &&text("target.role").matches("rag_control_[a-z0-9_]{1,45}"),"LOCAL_DATABASE_REQUIRED");
        require(text("target.jdbcUrl").matches("jdbc:postgresql://127\\.0\\.0\\.1:[0-9]+/"+text("target.dbName")),"LOCAL_DATABASE_REQUIRED");
        require(text("target.vectorHost").equals("127.0.0.1")&&integer("target.vectorPort")>0&&integer("target.vectorPort")<=65535,"LOCAL_VECTOR_REQUIRED");
        for(String key:List.of("target.apiOrigin","target.vectorRestOrigin")){var u=URI.create(text(key));require("http".equals(u.getScheme())&&"127.0.0.1".equals(u.getHost())&&u.getPort()>0&&u.getRawUserInfo()==null&&u.getRawQuery()==null&&u.getRawFragment()==null&&u.getPath().isEmpty(),"LOCAL_TARGET_REQUIRED");}
        require(text("target.collection").matches("rag_control_[a-z0-9_]+")&&text("target.legacyCollection").matches("rag_control_[a-z0-9_]+")&&!text("target.collection").equals(text("target.legacyCollection")),"COLLECTION_SCOPE");
        require(text("policy.ddlAuto").equals("validate")&&text("policy.sqlInit").equals("never")&&!bool("policy.qdrantInitializeSchema")&&!bool("policy.ingestOnStartup"),"UNSAFE_POLICY");
        require(text("limits.maxCostUsd").equals("0")&&text("billing.mode").equals("FREE_TIER_ONLY"),"FREE_ONLY_REQUIRED");
        for(String key:LiveBudget.COUNTERS){long value=integer("limits."+key);require(value>=0&&value<=10000,"LIMIT_PROFILE");limits.put(key,value);}
        if(!worker&&!bool("flags.reader"))for(String key:List.of("providerHttp","embeddingRequests","embeddingTexts","embeddingTokens"))require(limits.get(key)==0,"NON_WORKER_PROVIDER_FORBIDDEN");
        require(integer("limits.wallSeconds")>0&&integer("limits.wallSeconds")<=600&&integer("limits.maxTokensPerText")>0&&integer("limits.maxTokensPerText")<=128,"LIMIT_PROFILE");
        require(text("model.id").equals("gemini-embedding-001")&&text("model.revision").equals("001")&&integer("model.dimension")==3072&&text("model.distance").equals("COSINE"),"MODEL_PROFILE");
        URI provider=URI.create(text("provider.origin"));
        require(provider.getRawUserInfo()==null&&provider.getRawQuery()==null&&provider.getRawFragment()==null&&provider.getPath().isEmpty(),"PROVIDER_ORIGIN");
        require(fake?provider.getScheme().equals("http")&&provider.getHost().equals("127.0.0.1")&&provider.getPort()>0:text("provider.origin").equals("https://generativelanguage.googleapis.com:443"),"PROVIDER_ORIGIN");
        require(json.path("fixtures").isArray()&&json.path("fixtures").size()<=2,"FIXTURE_SCOPE");
        Set<UUID> jobs=new HashSet<>();int chunks=0;
        for(var fixture:json.path("fixtures")){
            if(setup)continue;
            UUID source=UUID.fromString(fixture.path("sourceId").asText());require(!source.equals(ANTIN),"ANTIN_EXCLUDED");
            UUID.fromString(fixture.path("revisionId").asText());UUID.fromString(fixture.path("publicationId").asText());require(jobs.add(UUID.fromString(fixture.path("jobId").asText())),"DUPLICATE_JOB");
            require(fixture.path("kind").asText().equals(text("stage").equals("CLEANUP")?"CLEANUP":"INDEX"),"JOB_KIND");
            for(var chunk:fixture.path("chunks")){String content=chunk.path("content").asText();require(content.getBytes(StandardCharsets.UTF_8).length<=1024&&sha(content.getBytes(StandardCharsets.UTF_8)).equals(chunk.path("contentSha256").asText()),"EXACT_SHORT_CONTENT_REQUIRED");UUID.fromString(chunk.path("chunkId").asText());chunks++;}
        }
        require(setup||Set.of("ROLLBACK","PREFLIGHT").contains(text("stage"))||!jobs.isEmpty()&&chunks>0&&chunks<=4,"FIXTURE_SCOPE");
        for(String reference:List.of("database","admin","jwt","embedding"))require(text("credentials."+reference).matches("[A-Z][A-Z0-9_]{2,80}"),"CREDENTIAL_REFERENCE_ONLY");
        // REAL approval is checked before credentials, Spring, DB or transport construction.
        if(real!=null)require(text("credentials.embedding").equals("GEMINI_API_KEY"),"REAL_CREDENTIAL_REFERENCE");
        if(bool("flags.reader"))checkIdentity();
        require(text("source.appJarSha256").matches("[a-f0-9]{64}")&&text("source.helperJarSha256").matches("[a-f0-9]{64}"),"ARTIFACT_IDENTITY");
    }
    static void keys(JsonNode node,Set<String> allowed,String name){
        require(node.isObject(),"RECORD_OBJECT:"+name);
        node.properties().forEach(e->require(allowed.contains(e.getKey()),"UNKNOWN_RECORD_FIELD:"+name+"."+e.getKey()));
    }
    void strictLegacyShape(){
        keys(json,Set.of("format","scope","stage","source","target","docker","policy","flags","limits","window","billing","model","provider","fixtures","corpus","queries","queryWhen","credentials","identity","queryBinding"),"root");
        keys(node("source"),Set.of("commit","imageId","appJarSha256","helperJarSha256"),"source");
        keys(node("target"),Set.of("dbName","schema","role","jdbcUrl","vectorHost","vectorPort","apiOrigin","vectorRestOrigin","collection","legacyCollection","pgContainer","vectorContainer","appContainer","budgetVolume","dataVolume"),"target");
        keys(node("docker"),Set.of("postgresImageId","vectorImageId","networkMode"),"docker");
        keys(node("policy"),Set.of("ddlAuto","sqlInit","qdrantInitializeSchema","ingestOnStartup"),"policy");
        keys(node("flags"),Set.of("api","worker","reader","activation"),"flags");
        for(var k:List.of("api","worker","reader","activation"))bool("flags."+k);
        var limits=new HashSet<>(LiveBudget.COUNTERS);limits.addAll(Set.of("maxCostUsd","wallSeconds","maxTokensPerText"));keys(node("limits"),limits,"limits");
        keys(node("window"),Set.of("id","limits"),"window");keys(node("window.limits"),LiveBudget.COUNTERS,"window.limits");
        keys(node("billing"),Set.of("mode"),"billing");keys(node("model"),Set.of("id","revision","dimension","distance"),"model");
        keys(node("provider"),Set.of("origin"),"provider");keys(node("credentials"),Set.of("database","admin","jwt","embedding","postgres"),"credentials");
        require(node("fixtures").isArray()&&node("corpus").isArray()&&node("queries").isArray(),"RECORD_ARRAY");
        for(var f:node("fixtures")){
            keys(f,Set.of("sourceId","revisionId","publicationId","jobId","kind","chunks"),"fixture");require(f.path("chunks").isArray(),"RECORD_ARRAY");
            for(var c:f.path("chunks"))keys(c,Set.of("chunkId","content","contentSha256"),"chunk");
        }
        for(var c:node("corpus"))keys(c,Set.of("content","contentSha256"),"corpus");
        for(var q:node("queries"))require(q.isTextual()&&!q.asText().isBlank()&&q.asText().getBytes(StandardCharsets.UTF_8).length<=1024,"QUERY_INPUT_POLICY");
        require(Set.of("READY","ACTIVE").contains(text("queryWhen")),"QUERY_WHEN");
        if(json.has("identity"))keys(node("identity"),Set.of("status","engine","legacyCollection","governedCollection","model","revision","dimension","creationReceiptSha256"),"identity");
    }
    void checkIdentity(){
        if(real!=null){try{real.identity();return;}catch(LiveBudget.Refusal refused){throw refused;}catch(Exception invalid){throw new LiveBudget.Refusal("REAL_IDENTITY_PROOF_UNAVAILABLE");}}
        // A dimension match or 05B provider metadata is insufficient. This
        // proof is synthetic only; REAL_TEST is refused before any I/O.
        var p=node("identity");
        require(p.path("status").asText().equals("MATCHED_TEST_ONLY")&&p.path("engine").asText().equals("RAG-LIVE-FAKE-1"),"COMMON_IDENTITY_UNKNOWN");
        require(p.path("legacyCollection").asText().equals(text("target.legacyCollection"))&&p.path("governedCollection").asText().equals(text("target.collection")),"IDENTITY_COLLECTION_SCOPE");
        require(p.path("model").asText().equals(text("model.id"))&&p.path("revision").asText().equals(text("model.revision"))&&p.path("dimension").asLong()==integer("model.dimension"),"COMMON_IDENTITY_MISMATCH");
        require(p.path("creationReceiptSha256").asText().matches("[a-f0-9]{64}"),"CREATION_PROVENANCE_REQUIRED");
        try{
            byte[] receipt=local(directory.resolve("creation-receipt.json"));
            require(sha(receipt).equals(p.path("creationReceiptSha256").asText()),"CREATION_RECEIPT_DRIFT");
            var created=parse(receipt);
            require(created.path("engine").asText().equals("RAG-LIVE-FAKE-1")&&created.path("schema").asText().equals(text("target.schema"))&&created.path("dimension").asInt()==3072,"CREATION_RECEIPT_SCOPE");
            var collections=new HashSet<String>();created.path("collections").forEach(c->collections.add(c.asText()));
            require(collections.equals(Set.of(text("target.collection"),text("target.legacyCollection"))),"CREATION_RECEIPT_SCOPE");
        }catch(LiveBudget.Refusal refused){throw refused;}
        catch(Exception invalid){throw new LiveBudget.Refusal("CREATION_RECEIPT_UNAVAILABLE");}
    }
    public String queryHash(String query){
        if(real!=null)return real.inputHash(query,true);
        require(node("queries").isArray(),"QUERY_ALLOWLIST_REQUIRED");
        for(var q:node("queries"))if(q.asText().equals(query))return sha(query.getBytes(StandardCharsets.UTF_8));
        throw new LiveBudget.Refusal("UNAPPROVED_QUERY");
    }
    public Map<String,Long> aggregateLimits(){
        require(text("window.id").matches("[a-f0-9]{64}"),"WINDOW_IDENTITY");
        var limits=new TreeMap<String,Long>();
        for(var key:LiveBudget.COUNTERS){long value=integer("window.limits."+key);require(value>=0&&value<=10000,"AGGREGATE_LIMIT");limits.put(key,value);}
        return limits;
    }
    public void checkArtifacts(Path main,Path helper)throws Exception{
        require(sha(Files.readAllBytes(main)).equals(text("source.appJarSha256"))&&sha(Files.readAllBytes(helper)).equals(text("source.helperJarSha256")),"ARTIFACT_DRIFT");
    }
    public void activeAuthority()throws Exception{
        require(sha(local(recordPath)).equals(hash),"RECORD_DRIFT");
        if(real!=null)real.active(true);
    }
    public long windowDeadlineMillis()throws Exception{
        if(real!=null)return real.deadline();
        activeAuthority();long end=System.currentTimeMillis()+integer("limits.wallSeconds")*1000;
        if(!fake){
            end=Math.min(end,parse(local(directory.resolve("APPROVAL.json"))).path("expiresAtEpoch").asLong()*1000);
            if(text("stage").equals("WORKER"))end=Math.min(end,(parse(local(directory.resolve("free-tier-project.json"))).path("checkedAtEpoch").asLong()+86400)*1000);
        }
        require(end>System.currentTimeMillis(),"WINDOW_EXPIRED");return end;
    }
    public java.sql.Connection database()throws Exception{
        activeAuthority();var properties=new java.util.Properties();properties.setProperty("user",text("target.role"));properties.setProperty("password",credential("database"));properties.setProperty("connectTimeout","5");properties.setProperty("socketTimeout","10");
        if(real!=null){properties.setProperty("ApplicationName","rag-live/"+real.text("executionId")+"/helper");properties.setProperty("options","-c statement_timeout=5000 -c lock_timeout=3000");}
        var connection=java.sql.DriverManager.getConnection(text("target.jdbcUrl"),properties);
        try(var statement=connection.createStatement();var result=statement.executeQuery("SELECT current_database(),current_user,rolsuper,rolbypassrls,rolcreaterole FROM pg_roles WHERE rolname=current_user")){
            require(result.next()&&result.getString(1).equals(text("target.dbName"))&&result.getString(2).equals(text("target.role"))&&!result.getBoolean(3)&&!result.getBoolean(4),"DATABASE_ROLE_IDENTITY");
            require((real==null?setup:setup&&real.action.equals("BOOTSTRAP"))||!result.getBoolean(5),"RUNTIME_CREATEROLE_FORBIDDEN");
        }catch(Exception refused){connection.close();throw refused;}
        return connection;
    }
    public void checkProviderAcceptance()throws Exception{
        byte[] binding=local(directory.resolve("binding-acceptance.json"));require(sha(binding).equals(text("provider.acceptanceSha256")),"BINDING_BYTES");var b=parse(binding);
        require(b.path("providerStatus").asText().equals("OPERATOR_ACCEPTED")&&b.path("probeRecordSha256").asText().equals(PROBE)&&b.path("probeResultSha256").asText().equals(PROBE_RESULT)
                &&b.path("modelId").asText().equals("gemini-embedding-001")&&b.path("metadataVersion").asText().equals("001")&&b.path("dimension").asInt()==3072
                &&b.path("revisionAssurance").asText().equals("METADATA_ONLY")&&b.path("inputCoverage").asText().equals("EXACT_SHORT_FIXTURE_ONLY"),"PROVIDER_ACCEPTANCE_REQUIRED");
        require(b.path("shortTextSha256").asText().equals(PROBE_TEXT),"PROVIDER_INPUT_COVERAGE");
        for(var f:json.path("fixtures"))for(var c:f.path("chunks"))require(c.path("contentSha256").asText().equals(PROBE_TEXT),"PROVIDER_INPUT_COVERAGE");
        byte[] proof=local(directory.resolve("free-tier-project.json"));require(sha(proof).equals(text("billing.projectProofSha256")),"PROJECT_PROOF_BYTES");var p=parse(proof);long age=System.currentTimeMillis()/1000-p.path("checkedAtEpoch").asLong();
        require(p.path("usageTier").asText().equals("FREE")&&p.path("billingEnabled").isBoolean()&&!p.path("billingEnabled").asBoolean()&&p.path("credentialReference").asText().equals(text("credentials.embedding"))
                &&p.path("provider").asText().equals("GOOGLE_GENAI_DEVELOPER_API")&&age>=0&&age<=86400,"FREE_PROJECT_PROOF_STALE_OR_UNKNOWN");
    }
    public String credential(String purpose){String value=System.getenv(text("credentials."+purpose));require(value!=null&&!value.isBlank(),"CREDENTIAL_REFERENCE_MISSING");return value;}
    public String text(String dotted){JsonNode node=node(dotted);require(node.isTextual()&&!node.asText().isBlank(),"RECORD_FIELD:"+dotted);return node.asText();}
    public long integer(String dotted){JsonNode node=node(dotted);require(node.isIntegralNumber()&&node.canConvertToLong(),"RECORD_FIELD:"+dotted);return node.asLong();}
    public boolean bool(String dotted){JsonNode node=node(dotted);require(node.isBoolean(),"RECORD_FIELD:"+dotted);return node.asBoolean();}
    JsonNode node(String dotted){JsonNode node=json;for(String key:dotted.split("\\."))node=node.path(key);return node;}
    public PublicationDtos.Fingerprint fingerprint(){return new PublicationDtos.Fingerprint(1,"gemini-embedding-001","001",3072,"COSINE",text("target.collection"));}
    public Map<UUID,JsonNode> fixtures(){var result=new LinkedHashMap<UUID,JsonNode>();for(var f:json.path("fixtures"))if(!setup)result.put(UUID.fromString(f.path("jobId").asText()),f);if(real!=null)try{result.putAll(real.derivedFixtures(this));}catch(LiveBudget.Refusal refused){throw refused;}catch(Exception invalid){throw new LiveBudget.Refusal("DERIVED_FIXTURE_UNAVAILABLE");}return result;}
    public String contentHash(String content){if(real!=null)return real.inputHash(content,false);String hash=sha(content.getBytes(StandardCharsets.UTF_8));boolean allowed=false;for(var f:json.path("fixtures"))for(var c:f.path("chunks"))if(c.path("contentSha256").asText().equals(hash)&&c.path("content").asText().equals(content))allowed=true;require(allowed,"UNAPPROVED_TEXT");return hash;}
}
