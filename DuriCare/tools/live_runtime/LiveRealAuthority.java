package ctu.project.DuriCare.knowledge.governance;

import tools.jackson.databind.JsonNode;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.LongSupplier;
import static ctu.project.DuriCare.knowledge.governance.LiveRecord.*;

/** Version2 operator authority. No record field or environment flag enables test trust. */
final class LiveRealAuthority {
    final JsonNode plan;final Path directory;final String hash;final String action;
    private final boolean testOnly;private final LongSupplier clock;
    LiveRealAuthority(Path path,JsonNode plan,String hash)throws Exception{this(path,plan,hash,false,System::currentTimeMillis);}
    // Package-private injection for separately compiled offline probes. No entrypoint calls it.
    LiveRealAuthority(Path path,JsonNode plan,String hash,boolean testOnly,LongSupplier clock)throws Exception{
        this.plan=plan;this.hash=hash;this.directory=path.toAbsolutePath().getParent();this.testOnly=testOnly;this.clock=clock;
        this.action=System.getProperty("rag.live.command","");
        keys(plan,Set.of("format","executionId","stageId","proofMode","runtime","commands","identityPolicy","inputs","bindings","operator","protocolSha256"),"realRecord");
        require(text("format").equals("RAG-LIVE-REAL-2")&&text("executionId").matches("[a-f0-9-]{36}"),"REAL_RECORD_FORMAT");UUID.fromString(text("executionId"));
        require(testOnly?text("proofMode").equals("OFFLINE_REHEARSAL"):text("proofMode").equals("REAL_TRANSPORT_ONLY"),"OFFLINE_PROOF_NOT_REAL");
        require(Set.of("S0","S1","S2","S3","S4","S5A","S5B","S5").contains(text("stageId")),"REAL_STAGE");
        byte[] protocol=Objects.requireNonNull(LiveRealAuthority.class.getResourceAsStream("/META-INF/rag-live-real-protocol.json")).readAllBytes();
        require(sha(protocol).equals(text("protocolSha256")),"PROTOCOL_BYTES");
        var stage=parse(protocol).path("stages").path(stage());
        require(stage.path("flags").equals(plan.path("runtime").path("flags"))&&stage.path("runtimeStage").asText().equals(plan.path("runtime").path("stage").asText()),"REAL_FLAG_MATRIX");
        if(stage.path("providerForbidden").asBoolean())for(String k:List.of("providerHttp","embeddingRequests","embeddingTexts","embeddingTokens","documentEmbeddings","queryEmbeddings"))require(plan.path("runtime").path("limits").path(k).asLong()==0,"STAGE_PROVIDER_FORBIDDEN");
        require(plan.path("runtime").path("limits").path("llmHttp").asLong()==0&&plan.path("runtime").path("limits").path("fallbackHttp").asLong()==0&&plan.path("runtime").path("queryBinding").asText("NATIVE").equals("NATIVE"),"REAL_UNAPPROVED_CAPABILITY");
        require(plan.path("runtime").path("scope").asText().equals("REAL_TEST"),"REAL_SCOPE");
        require(plan.path("commands").isArray()&&plan.path("commands").size()>0&&allowed(action),"ACTION_NOT_APPROVED");
        keys(plan.path("identityPolicy"),Set.of("kind","policySha256","servedRevisionAssurance","existingLegacyIdentity","modelId","metadataRevision","dimension","distance","documentTask","queryTask","maxUtf8Bytes","maxTokensPerText","adapter"),"identityPolicy");
        var p=plan.path("identityPolicy");
        require(p.path("kind").asText().equals("NEW_MATCHED_TEST_PAIR")&&p.path("servedRevisionAssurance").asText().equals("METADATA_ONLY_NO_IMMUTABLE_ATTESTATION")&&p.path("existingLegacyIdentity").asText().equals("UNKNOWN"),"REAL_IDENTITY_POLICY");
        require(p.path("modelId").asText().equals("gemini-embedding-001")&&p.path("metadataRevision").asText().equals("001")&&p.path("dimension").asInt()==3072&&p.path("distance").asText().equals("COSINE")&&p.path("documentTask").asText().equals("RETRIEVAL_DOCUMENT")&&p.path("queryTask").asText().equals("RETRIEVAL_QUERY")&&p.path("maxUtf8Bytes").asInt()==1024&&p.path("maxTokensPerText").asInt()==128&&p.path("adapter").asText().equals("google-genai-1.65.0/SpringAiPublicationEmbedding"),"REAL_PROFILE");
        keys(plan.path("inputs"),Set.of("legacy","primary","replacement","queries","legacyPointId"),"inputs");
        for(String name:List.of("legacy","primary","replacement")){
            var t=plan.path("inputs").path(name);keys(t,Set.of("text","sha256"),"input");String value=t.path("text").asText();
            require(!value.isBlank()&&value.getBytes(StandardCharsets.UTF_8).length<=1024&&sha(value.getBytes(StandardCharsets.UTF_8)).equals(t.path("sha256").asText()),"EXACT_REAL_INPUT");
        }
        UUID.fromString(plan.path("inputs").path("legacyPointId").asText());require(plan.path("inputs").path("queries").isObject(),"QUERY_INPUTS");
        plan.path("inputs").path("queries").properties().forEach(e->{require(e.getKey().matches("QUERY_[A-Z_]{1,40}")&&e.getValue().isTextual()&&!e.getValue().asText().isBlank()&&e.getValue().asText().getBytes(StandardCharsets.UTF_8).length<=1024,"QUERY_INPUTS");});
        keys(plan.path("bindings"),Set.of("mode","setupRecordSha256","targetManifestSha256","fixturesSha256","creationReceiptSha256","preparationRecordSha256","replacementProducerRecordSha256","providerProofSha256"),"bindings");
        require(text("bindings.mode").equals(stage().equals("S0")?"NEW_OWNED":"BOUND_FROM_SETUP"),"TARGET_BINDING_MODE");
        keys(plan.path("operator"),Set.of("driverSha256","groupRecordFiles","wallSeconds","dockerOps","preflightOps","queryTimeoutMillis","entrypoint"),"operator");
        require(number("operator.wallSeconds")>0&&number("operator.wallSeconds")<=1800&&number("operator.dockerOps")>0&&number("operator.dockerOps")<=1000&&number("operator.preflightOps")>0&&number("operator.preflightOps")<=80&&number("operator.queryTimeoutMillis")==90000&&text("operator.entrypoint").equals("ctu.project.DuriCare.knowledge.governance.LiveRuntime"),"OPERATOR_LIMITS");
        require(text("protocolSha256").matches("[a-f0-9]{64}")&&text("identityPolicy.policySha256").matches("[a-f0-9]{64}")&&text("operator.driverSha256").matches("[a-f0-9]{64}"),"POLICY_HASH_REQUIRED");
        var policy=PublicationCanonical.JSON.convertValue(plan.path("identityPolicy"),Map.class);policy.remove("policySha256");
        require(PublicationCanonical.hash("RAG-LIVE-POLICY-2\n"+PublicationCanonical.encode(new TreeMap<>(policy))).equals(text("identityPolicy.policySha256")),"IDENTITY_POLICY_BYTES");
        require(plan.path("runtime").path("credentials").path("embedding").asText().equals("GEMINI_API_KEY"),"REAL_CREDENTIAL_REFERENCE");
        require(plan.path("runtime").path("provider").path("origin").asText().equals("https://generativelanguage.googleapis.com:443"),"REAL_PROVIDER_ENDPOINT");
        active(false);
    }
    String stage(){return text("stageId");}
    boolean allowed(String command){for(var a:plan.path("commands"))if(a.isTextual()&&a.asText().equals(command))return true;return false;}
    JsonNode sidecar(String name)throws Exception{return parse(local(directory.resolve(name)));}
    String text(String dotted){var n=node(dotted);require(n.isTextual()&&!n.asText().isBlank(),"REAL_FIELD:"+dotted);return n.asText();}
    long number(String dotted){var n=node(dotted);require(n.isIntegralNumber()&&n.canConvertToLong(),"REAL_FIELD:"+dotted);return n.asLong();}
    JsonNode node(String dotted){JsonNode n=plan;for(String k:dotted.split("\\."))n=n.path(k);return n;}
    void active(boolean window)throws Exception{
        if(testOnly)return;
        var a=sidecar("APPROVAL.json");keys(a,Set.of("format","status","approver","executionId","authorizations","validUntilEpochMillis","approvalReference","identityPolicySha256","allowDerivedReceiptProducerHashes"),"approval");
        require(a.path("format").asText().equals("RAG-LIVE-GRANT-2")&&a.path("status").asText().equals("GRANTED")&&a.path("approver").asText().equals("HUMAN")&&a.path("executionId").asText().equals(text("executionId"))&&a.path("validUntilEpochMillis").isIntegralNumber()&&a.path("validUntilEpochMillis").asLong()>clock.getAsLong()&&!a.path("approvalReference").asText().isBlank()&&a.path("identityPolicySha256").asText().equals(text("identityPolicy.policySha256")),"EXECUTION_NOT_AUTHORIZED");
        boolean granted=false;for(var c:a.path("authorizations").path(hash))if(c.asText().equals(action))granted=true;require(granted&&allowed(action),"ACTION_NOT_APPROVED");
        if(window){
            var w=sidecar("WINDOW.json");keys(w,Set.of("format","executionId","windowId","approvalSha256","startedEpochMillis","deadlineEpochMillis","cancelled","preflightSha256"),"window");
            long start=w.path("startedEpochMillis").asLong(),end=w.path("deadlineEpochMillis").asLong(),now=clock.getAsLong();
            for(String key:List.of("startedEpochMillis","deadlineEpochMillis"))require(w.path(key).isIntegralNumber()&&w.path(key).canConvertToLong(),"WINDOW_INTEGER");
            require(w.path("format").asText().equals("RAG-LIVE-WINDOW-2")&&w.path("executionId").asText().equals(text("executionId"))&&w.path("windowId").asText().equals(plan.path("runtime").path("window").path("id").asText())&&w.path("approvalSha256").asText().equals(sha(local(directory.resolve("APPROVAL.json"))))&&w.path("cancelled").isBoolean()&&!w.path("cancelled").asBoolean()&&start<=now&&end>now&&end-start<=number("operator.wallSeconds")*1000&&end<=a.path("validUntilEpochMillis").asLong(),"WINDOW_EXPIRED_OR_CANCELLED");
            require(sha(local(directory.resolve("PREFLIGHT.json"))).equals(w.path("preflightSha256").asText()),"PREFLIGHT_DRIFT");
            targets();
            if(plan.path("runtime").path("limits").path("providerHttp").asLong()>0)providerProof();
        }
    }
    long deadline()throws Exception{active(true);return testOnly?clock.getAsLong()+number("operator.wallSeconds")*1000:sidecar("WINDOW.json").path("deadlineEpochMillis").asLong();}
    void targets()throws Exception{
        byte[] bytes=local(directory.resolve("TARGETS.json"));
        if(!stage().equals("S0"))require(sha(bytes).equals(text("bindings.targetManifestSha256")),"TARGET_RECEIPT_DRIFT");
        var t=parse(bytes);keys(t,Set.of("format","scope","executionId","producerRecordSha256","targets"),"targetReceipt");
        keys(t.path("targets"),Set.of("postgres","vector"),"targets");
        require(t.path("format").asText().equals("RAG-LIVE-TARGETS-2")&&t.path("scope").asText().equals("REAL_TEST")&&t.path("executionId").asText().equals(text("executionId")),"TARGET_RECEIPT_SCOPE");
        String producer=stage().equals("S0")?hash:text("bindings.setupRecordSha256");require(t.path("producerRecordSha256").asText().equals(producer),"TARGET_PRODUCER");
        for(String kind:List.of("postgres","vector")){
            var actual=t.path("targets").path(kind);keys(actual,Set.of("id","name","imageId","ownerRecordSha256","network"),"target");
            String expected=plan.path("runtime").path("target").path(kind.equals("postgres")?"pgContainer":"vectorContainer").asText();
            require(actual.path("id").asText().matches("[a-f0-9]{64}")&&actual.path("name").asText().equals(expected)&&actual.path("ownerRecordSha256").asText().equals(producer)&&actual.path("imageId").asText().equals(plan.path("runtime").path("docker").path(kind.equals("postgres")?"postgresImageId":"vectorImageId").asText()),"FOREIGN_TARGET");
            require(actual.path("network").asText().equals(kind.equals("postgres")?"bridge":"container:"+t.path("targets").path("postgres").path("id").asText()),"TARGET_NETWORK");
        }
    }
    void providerProof()throws Exception{
        require(sha(local(directory.resolve("FREE-TIER-PROJECT.json"))).equals(text("bindings.providerProofSha256")),"PROVIDER_PROOF_NOT_PINNED");
        var p=sidecar("FREE-TIER-PROJECT.json");keys(p,Set.of("format","authority","provider","projectRef","credentialReference","usageTier","billingEnabled","checkedAtEpochMillis","attestationReference"),"providerProof");
        require(p.path("checkedAtEpochMillis").isIntegralNumber()&&p.path("checkedAtEpochMillis").canConvertToLong(),"PROOF_TIMESTAMP_INTEGER");
        long age=clock.getAsLong()-p.path("checkedAtEpochMillis").asLong();
        require(p.path("format").asText().equals("RAG-LIVE-FREE-PROOF-2")&&p.path("authority").asText().equals("HUMAN_OPERATOR")&&p.path("provider").asText().equals("GOOGLE_GENAI_DEVELOPER_API")&&!p.path("projectRef").asText().isBlank()&&p.path("credentialReference").asText().equals("GEMINI_API_KEY")&&p.path("usageTier").asText().equals("FREE")&&p.path("billingEnabled").isBoolean()&&!p.path("billingEnabled").asBoolean()&&age>=0&&age<=86400000&&!p.path("attestationReference").asText().isBlank(),"FREE_PROJECT_PROOF_STALE_OR_UNKNOWN");
    }
    void identity()throws Exception{
        if(testOnly){
            byte[] bytes=local(directory.resolve("offline-pair.json"));var p=parse(bytes);
            require(sha(bytes).equals(text("bindings.creationReceiptSha256"))&&p.path("scope").asText().equals("OFFLINE_REHEARSAL")&&p.path("engine").asText().equals("RAG-LIVE-FAKE-1")&&p.path("legacyCollection").asText().equals(plan.path("runtime").path("target").path("legacyCollection").asText())&&p.path("governedCollection").asText().equals(plan.path("runtime").path("target").path("collection").asText()),"OFFLINE_PAIR_ONLY");return;
        }
        active(true);var created=parse(local(directory.resolve("creation-receipt.json")));
        keys(created,Set.of("schema","engine","dimension","collections","scope","executionId","producerRecordSha256","identityPolicySha256"),"creationReceipt");
        require(sha(local(directory.resolve("creation-receipt.json"))).equals(text("bindings.creationReceiptSha256"))&&created.path("scope").asText().equals("REAL_TEST")&&created.path("engine").asText().equals("GOOGLE_GENAI_TEST_PAIR_PROFILE")&&created.path("executionId").asText().equals(text("executionId")),"REAL_CREATION_PROVENANCE");
        var collections=new HashSet<String>();created.path("collections").forEach(x->collections.add(x.asText()));
        require(created.path("schema").asText().equals(plan.path("runtime").path("target").path("schema").asText())&&created.path("dimension").isIntegralNumber()&&created.path("dimension").asInt()==3072&&collections.equals(Set.of(plan.path("runtime").path("target").path("collection").asText(),plan.path("runtime").path("target").path("legacyCollection").asText()))&&created.path("producerRecordSha256").asText().equals(text("bindings.setupRecordSha256"))&&created.path("identityPolicySha256").asText().equals(text("identityPolicy.policySha256")),"REAL_CREATION_PROFILE");
        var prep=sidecar("prepared-pair.json");
        keys(prep,Set.of("format","scope","producerRecordSha256","executionId","identityPolicySha256","providerOrigin","measurementMode","immutableServedRevisionVerified","legacyCollection","governedCollection","legacyTextSha256","legacyVectorSha256","governedReceiptHash"),"pairReceipt");
        require(prep.path("scope").asText().equals("REAL_TEST")&&prep.path("format").asText().equals("RAG-LIVE-MATCHED-PAIR-2")&&prep.path("producerRecordSha256").asText().equals(text("bindings.preparationRecordSha256"))&&prep.path("executionId").asText().equals(text("executionId"))&&prep.path("identityPolicySha256").asText().equals(text("identityPolicy.policySha256"))&&prep.path("providerOrigin").asText().equals("https://generativelanguage.googleapis.com:443")&&prep.path("measurementMode").asText().equals("REAL_TRANSPORT")&&prep.path("immutableServedRevisionVerified").isBoolean()&&!prep.path("immutableServedRevisionVerified").asBoolean(),"REAL_PREPARATION_PROVENANCE");
        var a=sidecar("APPROVAL.json");boolean approved=false;for(var x:a.path("allowDerivedReceiptProducerHashes"))if(x.asText().equals(text("bindings.preparationRecordSha256")))approved=true;require(approved,"DERIVED_PROOF_NOT_APPROVED");
        require(prep.path("legacyCollection").asText().equals(plan.path("runtime").path("target").path("legacyCollection").asText())&&prep.path("governedCollection").asText().equals(plan.path("runtime").path("target").path("collection").asText())&&prep.path("legacyTextSha256").asText().equals(plan.path("inputs").path("legacy").path("sha256").asText())&&prep.path("legacyVectorSha256").asText().matches("[a-f0-9]{64}")&&prep.path("governedReceiptHash").asText().matches("[a-f0-9]{64}"),"MATCHED_PAIR_SCOPE");
    }
    String inputHash(String input,boolean query){
        if(query){for(var e:plan.path("inputs").path("queries").properties())if(e.getValue().asText().equals(input))return sha(input.getBytes(StandardCharsets.UTF_8));}
        else for(String name:List.of("legacy","primary","replacement")){var t=plan.path("inputs").path(name);if(t.path("text").asText().equals(input))return t.path("sha256").asText();}
        throw new LiveBudget.Refusal("UNAPPROVED_REAL_TEXT");
    }
    boolean seedLegacy(){return stage().equals("S1")&&action.equals("SEED_LEGACY");}
    Map<UUID,JsonNode> derivedFixtures(LiveRecord record)throws Exception{
        var result=new LinkedHashMap<UUID,JsonNode>();if(!Set.of("S4","S5A","S5B","S5").contains(stage()))return result;
        Path path=directory.resolve("replacement-receipt.json");
        require(Set.of("S4","S5A","S5B","S5").contains(stage()),"DERIVED_FIXTURE_STAGE");
        byte[] raw=local(directory.resolve("fixtures.json"));require(sha(raw).equals(text("bindings.fixturesSha256")),"FIXTURE_BYTES");var source=parse(raw);
        JsonNode response;
        if(Files.exists(path))response=sidecar("replacement-receipt.json");
        else{
            require(stage().equals("S4"),"REPLACEMENT_RECEIPT_REQUIRED");
            // Observe the normal API transaction's durable receipt, closing the
            // commit-to-host-receipt race without accepting an arbitrary new job.
            try(var c=record.database();var s=c.prepareStatement("SELECT response_snapshot::text FROM "+record.text("target.schema")+".knowledge_publication_event WHERE request_id=? AND operation='PUBLISH' AND response_status=202")){
                s.setObject(1,UUID.fromString(source.path("replacementRequestId").asText()));try(var rows=s.executeQuery()){
                    if(!rows.next())return result;var copy=(tools.jackson.databind.node.ObjectNode)parse(rows.getString(1).getBytes(StandardCharsets.UTF_8));require(!rows.next(),"AMBIGUOUS_REPLACEMENT_RECEIPT");copy.put("scope",testOnly?"OFFLINE_REHEARSAL":"REAL_TEST");copy.put("producerRecordSha256",hash);response=copy;
                }
            }
        }
        var pub=response.path("publication");var job=response.path("job");var revision=source.path("replacementRevision");
        String producer=stage().equals("S4")?hash:text("bindings.replacementProducerRecordSha256");
        require(response.path("producerRecordSha256").asText().equals(producer)&&response.path("scope").asText().equals(testOnly?"OFFLINE_REHEARSAL":"REAL_TEST")&&response.path("requestId").asText().equals(source.path("replacementRequestId").asText())&&pub.path("sourceId").asText().equals(revision.path("sourceId").asText())&&pub.path("revisionId").asText().equals(revision.path("id").asText())&&job.path("publicationId").asText().equals(pub.path("id").asText())&&job.path("kind").asText().equals("INDEX"),"DERIVED_FIXTURE_SCOPE");
        UUID.fromString(pub.path("id").asText());UUID id=UUID.fromString(job.path("id").asText());
        var f=PublicationCanonical.JSON.createObjectNode();f.put("sourceId",revision.path("sourceId").asText());f.put("revisionId",revision.path("id").asText());f.put("publicationId",pub.path("id").asText());f.put("jobId",id.toString());f.put("kind","INDEX");
        var chunks=f.putArray("chunks");for(var c:revision.path("chunks")){require(c.path("content").asText().equals(plan.path("inputs").path("replacement").path("text").asText()),"REPLACEMENT_INPUT_DRIFT");var x=chunks.addObject();x.put("chunkId",c.path("chunkId").asText());x.put("content",c.path("content").asText());x.put("contentSha256",sha(c.path("content").asText().getBytes(StandardCharsets.UTF_8)));}
        result.put(id,f);return result;
    }
    boolean canEmitRealReceipt(){return !testOnly;}
    boolean offlineTesting(){return testOnly;}
    void entry(String mode){
        String required=switch(mode){case "init-ledger"->"INIT_LEDGER";case "bootstrap"->"BOOTSTRAP";case "prepare"->"PREPARE";case "publish"->"PUBLISH";case "prepare-replacement"->"PREPARE_REPLACEMENT";case "seed-legacy"->"SEED_LEGACY";case "pair-receipt"->"PAIR_RECEIPT";case "verify"->stage().equals("S1")?"VERIFY_INDEX":stage().equals("S3")?"VERIFY_ACTIVE":"VERIFY_REPLACEMENT";case "publish-replacement"->"PUBLISH_REPLACEMENT";case "revoke"->"REVOKE_CURRENT";case "canaries"->"SNAPSHOT";case "serve"->"STATUS";default->mode.startsWith("QUERY_")?mode:"DENIED";};
        require(action.equals(required)&&allowed(action),"ENTRYPOINT_ACTION_MISMATCH");
    }
}
