package ctu.project.DuriCare.knowledge.importing.ai;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

/** Independent finite dispatcher and privacy janitor. Never holds JDBC during model HTTP. */
public final class AiWorker implements AutoCloseable {
    private final AiSuggestionService service;
    private final Supplier<AiProvider> providers;
    private volatile AiProvider provider;
    private record Flight(long actor,UUID operationId,long epoch) { }
    private final ConcurrentMap<Flight,AtomicBoolean> cancellations=new ConcurrentHashMap<>();
    private final ScheduledExecutorService dispatch=executor("knowledge-import-ai-dispatch"),janitor=executor("knowledge-import-ai-privacy");
    private static final org.slf4j.Logger LOG=org.slf4j.LoggerFactory.getLogger(AiWorker.class);
    public AiWorker(AiSuggestionService service,Supplier<AiProvider> providers){this.service=service;this.providers=providers;service.cancellation(this::cancel);}
    private static ScheduledExecutorService executor(String name){return Executors.newSingleThreadScheduledExecutor(r->{Thread t=new Thread(r,name);t.setDaemon(true);return t;});}
    public void start(){
        if(!service.readiness.healthy())return;
        sweep(); // privacy/recovery precedes any dispatch, including after restart.
        if(!service.readiness.healthy())return;
        janitor.scheduleWithFixedDelay(this::sweep,30,30,TimeUnit.SECONDS);
        dispatch.scheduleWithFixedDelay(this::tick,10,10,TimeUnit.SECONDS);
    }
    public void cancel(long actor,UUID id){cancellations.forEach((flight,flag)->{if(flight.actor()==actor&&flight.operationId().equals(id))flag.set(true);});}
    public void tick(){
        if(!service.readiness.healthy()||!service.readiness.enabled())return;
        try {
            var due=service.transaction(()->service.store.due());
            for(var hint:due){
                if(!service.readiness.enabled())return;
                var d=service.transaction(()->service.store.claim(((Number)hint.get("actor_id")).longValue(),(UUID)hint.get("operation_id")));
                if(d!=null){execute(d);return;}
            }
        }catch(RuntimeException unsafe){service.readiness.failed();LOG.warn("Knowledge import AI dispatch unavailable; no automatic retry of an uncertain flight");}
    }
    private void execute(AiStore.Dispatch d){
        var cancelled=new AtomicBoolean();var flight=new Flight(d.job().actor(),d.job().id(),d.epoch());cancellations.put(flight,cancelled);
        try{
            // A cancellation committed between reservation and local registration must still fence the call.
            var current=service.transaction(()->service.store.job(d.job().actor(),d.job().id(),false));
            if(current==null||!current.state().equals("RUNNING"))cancelled.set(true);
            if(provider==null)provider=providers.get();
            AiProvider.Reply reply=provider.call(d.envelope(),d.repair(),cancelled);AiOutput.Result result=null;
            if(reply.disposition().equals("OK")){
                try{AiProvider.Reply value=reply;result=service.transaction(()->service.store.reconstruct(d,value));}
                catch(AiFailure invalid){
                    // Only typed server identifiers and an allowlisted category may enter this log.
                    // No exception, finish reason, model text or source content is logged.
                    var diagnostic=invalid.diagnostic()==null?AiFailure.Diagnostic.SOURCE_RECHECK_REJECTED:invalid.diagnostic();
                    LOG.warn("Knowledge import AI validation rejected operation={} attempt={} reason={}",d.job().id(),d.ordinal(),diagnostic);
                    reply=new AiProvider.Reply("INVALID",null,null,reply.returnedModel(),reply.inputTokens(),reply.outputTokens(),0);
                }
            }
            AiProvider.Reply settled=reply;AiOutput.Result validated=result;
            service.transaction(()->{service.store.finish(d,settled,validated);return null;});
        }finally{cancellations.remove(flight,cancelled);}
    }
    public void sweep(){
        if(!service.readiness.healthy())return;
        try{
            var candidates=service.transaction(()->service.store.sweepCandidates());
            for(var hint:candidates)service.transaction(()->{service.store.sweepOne(((Number)hint.get("actor_id")).longValue(),(UUID)hint.get("operation_id"));return null;});
            if(!service.readiness.enabled())for(var hint:service.transaction(()->service.store.due()))service.transaction(()->{service.store.disableQueued(((Number)hint.get("actor_id")).longValue(),(UUID)hint.get("operation_id"));return null;});
        }catch(RuntimeException unavailable){service.readiness.failed();LOG.warn("Knowledge import AI privacy cleanup unavailable; dispatch stopped; manual import remains independent");}
    }
    @Override public void close(){cancellations.values().forEach(f->f.set(true));dispatch.shutdownNow();janitor.shutdownNow();if(provider!=null)provider.close();}
}
