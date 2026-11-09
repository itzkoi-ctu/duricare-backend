package ctu.project.DuriCare.knowledge.governance;

import org.springframework.transaction.PlatformTransactionManager;
import java.util.*;
import static ctu.project.DuriCare.knowledge.governance.LiveRecord.require;

/** Restricts the existing store/worker to the exact approved local fixture jobs. */
public class LiveScopeStore extends PublicationWorkerStore {
    private final PublicationRepository repository;
    private final LiveRecord record;
    private final LiveBudget budget;
    public LiveScopeStore(PublicationRepository repository,PublicationSchema schema,PublicationActivationGate gate,
                                PublicationConfig config,PlatformTransactionManager manager,LiveRecord record,LiveBudget budget){
        super(repository,schema,gate,config,manager);this.repository=repository;this.record=record;this.budget=budget;
    }
    void inventory(){
        try{inventoryInternal();}catch(LiveBudget.Refusal denied){System.out.println("RAG_LIVE "+PublicationCanonical.encode(Map.of("kind","SCOPED_STORE_REFUSED","code",denied.code.matches("[A-Z0-9_]{1,80}")?denied.code:"SCOPED_REFUSAL")));throw denied;}
    }
    void inventoryInternal(){
        try{record.activeAuthority();require(budget.remainingMillis()>7000,"WORKER_WINDOW_MARGIN");}catch(Exception refused){throw new LiveBudget.Refusal("WORKER_WINDOW_OR_AUTHORITY");}
        if(record.real!=null)for(var w:repository.jdbc().queryForList("SELECT usename,application_name,backend_xid FROM pg_stat_activity WHERE datname=current_database() AND pid<>pg_backend_pid()")){
            require(sessionAllowed(record,w),"FOREIGN_DATABASE_SESSION");
        }
        var fixtures=record.fixtures();Set<String> publications=new HashSet<>();fixtures.values().forEach(f->publications.add(f.path("publicationId").asText()));
        for(var p:repository.jdbc().queryForList("SELECT id,source_id FROM "+repository.table("knowledge_publication"))){
            if(record.real!=null&&record.real.stage().equals("S4")&&!publications.contains(p.get("id").toString()))record.fixtures().values().forEach(f->publications.add(f.path("publicationId").asText()));
            require(publications.contains(p.get("id").toString())&&!LiveRecord.ANTIN.toString().equals(p.get("source_id").toString()),"FOREIGN_PUBLICATION_IN_QUEUE_TARGET");
        }
        if(record.real!=null&&record.real.stage().equals("S4"))fixtures=record.fixtures();
        for(var j:repository.jdbc().queryForList("SELECT id,publication_id,kind,status,claim_count FROM "+repository.table("knowledge_publication_job")+" WHERE status IN ('QUEUED','RETRY_WAIT','RUNNING','WAITING_GATE')")){
            boolean cleanup=record.real!=null&&Set.of("S4","S5A","S5B","S5").contains(record.real.stage())&&j.get("kind").equals("CLEANUP")&&publications.contains(j.get("publication_id").toString())&&j.get("status").equals("QUEUED")&&((Number)j.get("claim_count")).longValue()==0;
            require(cleanup||fixtures.containsKey(UUID.fromString(j.get("id").toString())),"FOREIGN_ELIGIBLE_JOB");
        }
    }
    static boolean sessionAllowed(LiveRecord record,Map<String,?> session){
        String prefix="rag-live/"+record.real.text("executionId")+"/";Object application=session.get("application_name");
        boolean runtime=record.text("target.role").equals(session.get("usename"))&&application instanceof String&&Set.of(prefix+record.real.stage(),prefix+"helper").contains(application);
        // Only the pinned operator issues this name, with BEGIN READ ONLY.
        boolean inspector="postgres".equals(session.get("usename"))&&(prefix+"operator-ro").equals(application)&&session.get("backend_xid")==null;
        return runtime||inspector;
    }
    @Override public List<UUID> candidates(){inventory();var ids=super.candidates();if(record.real!=null&&Set.of("S4","S5A").contains(record.real.stage()))return ids.stream().filter(record.fixtures()::containsKey).toList();require(record.fixtures().keySet().containsAll(ids),"FOREIGN_ELIGIBLE_JOB");return ids;}
    void fence(PublicationWork.Lease lease){inventory();require(record.fixtures().containsKey(lease.jobId()),"UNAPPROVED_JOB");budget.requireRun(lease.publicationId(),lease.runId());}
    @Override public boolean snapshotValid(PublicationWork.Lease l){fence(l);return super.snapshotValid(l);}
    @Override public boolean progress(PublicationWork.Lease l,String phase){fence(l);return super.progress(l,phase);}
    @Override public boolean renew(PublicationWork.Lease l){fence(l);return super.renew(l);}
    @Override public boolean complete(PublicationWork.Lease l,Map<String,Object> receipt){fence(l);return super.complete(l,receipt);}
    @Override public boolean fail(PublicationWork.Lease l,String code,boolean permanent){fence(l);return super.fail(l,code,permanent);}
    @Override public PublicationWork.Lease claim(UUID job,UUID owner){
        inventory();var expected=record.fixtures().get(job);require(expected!=null,"UNAPPROVED_JOB");
        var rows=repository.jdbc().queryForList("SELECT p.id,p.source_id,p.revision_id,p.fingerprint,j.kind FROM "+repository.table("knowledge_publication_job")+" j JOIN "+repository.table("knowledge_publication")+" p ON p.id=j.publication_id WHERE j.id=?",job);
        require(rows.size()==1,"APPROVED_JOB_MISSING");var row=rows.get(0);
        for(String key:List.of("sourceId","revisionId","publicationId")){
            String column=key.equals("publicationId")?"id":key.equals("sourceId")?"source_id":"revision_id";
            require(expected.path(key).asText().equals(row.get(column).toString()),"JOB_IDENTITY_DRIFT");
        }
        require(expected.path("kind").asText().equals(row.get("kind")),"JOB_KIND_DRIFT");
        require(PublicationRepository.map(row.get("fingerprint").toString()).equals(PublicationConfig.projection(record.fingerprint())),"JOB_FINGERPRINT_DRIFT");
        var lease=super.claim(job,owner);
        if(lease!=null){
            budget.registerRun(lease.publicationId(),job,lease.runId());
            for(UUID old:lease.cleanupRuns())budget.registerRun(lease.publicationId(),job,old);
        }
        return lease;
    }
    @Override public int expireLeases(){inventory();return super.expireLeases();}
    @Override public int resumeWaiting(){inventory();return super.resumeWaiting();}
    @Override public int reconcileOrphans(){inventory();return super.reconcileOrphans();}
}
