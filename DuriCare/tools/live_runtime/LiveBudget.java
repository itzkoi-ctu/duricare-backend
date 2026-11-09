package ctu.project.DuriCare.knowledge.governance;

import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.channels.*;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.TimeUnit;

/** A shared, durable before-I/O ledger. Attempts are never refunded or reset. */
public final class LiveBudget {
    public static final Set<String> COUNTERS=Set.of("providerHttp","embeddingRequests","embeddingTexts",
            "embeddingTokens","vectorRpc","vectorRest","apiHttp","documentEmbeddings","queryEmbeddings","llmHttp","fallbackHttp");
    private final Path path;
    private final String recordHash;
    private final Map<String,Long> limits;
    private final long monotonicDeadline;
    private LiveBudget aggregate;

    /** Separate durable reservation may overcharge a denied stage attempt, never refund. */
    public static void initializeWindow(Path path,LiveRecord record)throws Exception {
        Path shared=path.resolveSibling("aggregate.json");
        if(!Files.exists(shared))initialize(shared,record.text("window.id"),record.aggregateLimits(),record.windowDeadlineMillis());
        var aggregate=new LiveBudget(shared,record.text("window.id"),record.aggregateLimits());
        aggregate.mutate(true,state->{
            var records=object(state.get("records"));require(!records.containsKey(record.hash),"RECORD_ALREADY_INITIALIZED");
            records.put(record.hash,Map.of("path",path.getFileName().toString(),"limits",record.limits));
        });
        initialize(path,record.hash,record.limits,System.currentTimeMillis()+Math.min(aggregate.remainingMillis(),record.integer("limits.wallSeconds")*1000));
    }

    public LiveBudget(Path path,LiveRecord record){
        this(path,record.hash,record.limits);
        aggregate=new LiveBudget(path.resolveSibling("aggregate.json"),record.text("window.id"),record.aggregateLimits());
        var registered=object(aggregate.snapshot().get("records")).get(record.hash);
        require(registered!=null&&path.getFileName().toString().equals(object(registered).get("path")),"STAGE_LEDGER_PATH_IDENTITY");
    }

    public static final class Refusal extends RuntimeException {
        public final String code;
        public Refusal(String code){super(code);this.code=code;}
    }
    static void require(boolean condition,String code){if(!condition)throw new Refusal(code);}
    static long number(Object value){
        require(value instanceof Byte||value instanceof Short||value instanceof Integer||value instanceof Long||value instanceof java.math.BigInteger,"LEDGER_CORRUPT");
        try{return value instanceof java.math.BigInteger b?b.longValueExact():((Number)value).longValue();}catch(ArithmeticException overflow){throw new Refusal("LEDGER_CORRUPT");}
    }
    @SuppressWarnings("unchecked") static Map<String,Object> object(Object value){require(value instanceof Map,"LEDGER_CORRUPT");return (Map<String,Object>)value;}

    public static void initialize(Path path,String hash,Map<String,Long> limits,long deadlineEpochMillis) throws Exception {
        require(hash.matches("[a-f0-9]{64}")&&limits.keySet().equals(COUNTERS)
                &&limits.values().stream().allMatch(v->v>=0),"LEDGER_PROFILE");
        long now=System.currentTimeMillis();require(deadlineEpochMillis>now&&deadlineEpochMillis-now<=1_800_000,"LEDGER_WINDOW");
        var counts=new TreeMap<String,Long>();COUNTERS.forEach(k->counts.put(k,0L));
        var state=new LinkedHashMap<String,Object>();state.put("format","RAG-CONTROL-BUDGET-1");state.put("recordSha256",hash);
        state.put("deadlineEpochMillis",deadlineEpochMillis);state.put("lastObservedEpochMillis",now);
        state.put("limits",new TreeMap<>(limits));state.put("counts",counts);state.put("tokenCounts",new TreeMap<>());
        state.put("runs",new TreeMap<>());state.put("events",new ArrayList<>());
        state.put("records",new TreeMap<>());
        state.put("commands",new TreeMap<>());state.put("cancelled",false);
        // CREATE_NEW is deliberate. A restart must consume the existing ledger.
        try(var channel=FileChannel.open(path,StandardOpenOption.CREATE_NEW,StandardOpenOption.READ,StandardOpenOption.WRITE)){
            try(var lock=channel.lock()){write(channel,state);}
        }
    }

    public LiveBudget(Path path,String hash,Map<String,Long> limits){
        this.path=path;this.recordHash=hash;this.limits=Map.copyOf(limits);
        var state=mutate(false,s->{});
        long remaining=number(state.get("deadlineEpochMillis"))-System.currentTimeMillis();
        require(remaining>0,"WALL_CAP");this.monotonicDeadline=System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(remaining);
    }

    @FunctionalInterface interface Change{void apply(Map<String,Object> state);}
    @SuppressWarnings("unchecked")
    private Map<String,Object> mutate(boolean live,Change change){
        long waitEnd=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
        try(var channel=FileChannel.open(path,StandardOpenOption.READ,StandardOpenOption.WRITE)){
            FileLock lock=null;
            while(lock==null){
                try{lock=channel.tryLock();}catch(OverlappingFileLockException busy){/* another local caller */}
                if(lock==null){require(System.nanoTime()<waitEnd,"LEDGER_LOCK_TIMEOUT");Thread.sleep(2);}
            }
            try(var acquired=lock){
                require(channel.size()>0&&channel.size()<=262144,"LEDGER_CORRUPT");
                var buffer=ByteBuffer.allocate((int)channel.size());while(buffer.hasRemaining())require(channel.read(buffer)>0,"LEDGER_CORRUPT");
                var parsed=LiveRecord.parse(buffer.array());
                LiveRecord.keys(parsed,Set.of("format","recordSha256","deadlineEpochMillis","lastObservedEpochMillis","limits","counts","tokenCounts","runs","events","records","commands","cancelled"),"ledger");
                var state=PublicationCanonical.JSON.convertValue(parsed,Map.class);
                require(Boolean.FALSE.equals(state.get("cancelled")),"WINDOW_CANCELLED");
                require("RAG-CONTROL-BUDGET-1".equals(state.get("format"))&&recordHash.equals(state.get("recordSha256")),"LEDGER_IDENTITY");
                var declared=object(state.get("limits"));require(declared.keySet().equals(COUNTERS),"LEDGER_CORRUPT");
                for(String key:COUNTERS)require(number(declared.get(key))==limits.get(key),"LEDGER_IDENTITY");
                var counts=object(state.get("counts"));require(counts.keySet().equals(COUNTERS),"LEDGER_CORRUPT");
                for(String key:COUNTERS)require(number(counts.get(key))>=0&&number(counts.get(key))<=limits.get(key),"LEDGER_CORRUPT");
                long now=System.currentTimeMillis();require(now+1000>=number(state.get("lastObservedEpochMillis")),"CLOCK_MOVED_BACKWARDS");
                require(now<number(state.get("deadlineEpochMillis")),"WALL_CAP");
                if(live)require(System.nanoTime()<monotonicDeadline,"WALL_CAP");
                change.apply(state);state.put("lastObservedEpochMillis",Math.max(now,number(state.get("lastObservedEpochMillis"))));
                write(channel,state);return state;
            }
        }catch(Refusal failure){throw failure;}
        catch(InterruptedException stop){Thread.currentThread().interrupt();throw new Refusal("CONTROL_INTERRUPTED");}
        catch(Exception failure){throw new Refusal("LEDGER_UNAVAILABLE_OR_CORRUPT");}
    }
    static void write(FileChannel channel,Map<String,Object> state)throws Exception{
        byte[] bytes=PublicationCanonical.JSON.writeValueAsBytes(state);require(bytes.length<=262144,"LEDGER_CAPACITY");
        channel.position(0);channel.truncate(0);var buffer=ByteBuffer.wrap(bytes);while(buffer.hasRemaining())channel.write(buffer);
        channel.force(true); // reservation is durable before the caller can perform I/O
    }
    @SuppressWarnings("unchecked") static void event(Map<String,Object> state,String kind,Object values){
        var events=(List<Object>)state.get("events");require(events.size()<512,"LEDGER_CAPACITY");
        events.add(Map.of("kind",kind,"at",Instant.now().toString(),"value",values));
    }

    public void reserve(Map<String,Long> increments,String costUsd){
        require(new BigDecimal(costUsd).compareTo(BigDecimal.ZERO)==0,"PAID_CALL_FORBIDDEN");
        require(COUNTERS.containsAll(increments.keySet())&&increments.values().stream().allMatch(v->v>=0),"COUNTER_PROFILE");
        if(aggregate!=null)aggregate.reserve(increments,costUsd);
        mutate(true,state->{
            var counts=object(state.get("counts"));
            for(var e:increments.entrySet())require(e.getValue()<=limits.get(e.getKey())-number(counts.get(e.getKey())),"CALL_CAP");
            increments.forEach((key,value)->counts.put(key,number(counts.get(key))+value));
            event(state,"RESERVE",new TreeMap<>(increments));
        });
    }
    public void reserve(String counter){reserve(Map.of(counter,1L),"0");}
    public void tokenCount(String textHash,int tokens,int maximum){
        require(textHash.matches("[a-f0-9]{64}")&&tokens>0&&tokens<=maximum,"TOKEN_CAP");
        mutate(true,state->{object(state.get("tokenCounts")).put(textHash,tokens);event(state,"COUNTED",Map.of("contentSha256",textHash,"tokens",tokens));});
    }
    public int tokens(String textHash){var state=mutate(true,s->{});var value=object(state.get("tokenCounts")).get(textHash);require(value!=null,"COUNT_TOKENS_REQUIRED");return Math.toIntExact(number(value));}
    public void registerRun(UUID publication,UUID job,UUID run){
        if(aggregate!=null)aggregate.registerRun(publication,job,run);
        mutate(true,state->{object(state.get("runs")).put(run.toString(),Map.of("publicationId",publication.toString(),"jobId",job.toString()));event(state,"RUN",Map.of("runId",run.toString(),"publicationId",publication.toString()));});
    }
    public void requireRun(UUID publication,UUID run){var state=mutate(true,s->{});var value=object(state.get("runs")).get(run.toString());if(value==null&&aggregate!=null){aggregate.requireRun(publication,run);return;}require(value!=null&&publication.toString().equals(object(value).get("publicationId")),"UNAPPROVED_NAMESPACE");}
    public boolean beginCommand(String id){
        require(id.matches("[A-Z0-9_:-]{1,100}"),"COMMAND_ID");boolean[] begun={false};
        mutate(true,s->{var commands=object(s.get("commands"));if(!commands.containsKey(id)){commands.put(id,Map.of("status","STARTED"));event(s,"COMMAND_STARTED",id);begun[0]=true;}});return begun[0];
    }
    public void completeCommand(String id,Object result){mutate(true,s->{var commands=object(s.get("commands"));require(commands.containsKey(id),"COMMAND_NOT_STARTED");commands.put(id,Map.of("status","DONE","result",result));event(s,"COMMAND_DONE",id);});}
    public Object command(String id){return object(snapshot().get("commands")).get(id);}
    public void cancel(){if(aggregate!=null)aggregate.cancel();mutate(false,s->{s.put("cancelled",true);event(s,"CANCELLED","operator");});}
    public long remainingMillis(){var s=mutate(true,x->{});long own=Math.max(0,Math.min(number(s.get("deadlineEpochMillis"))-System.currentTimeMillis(),TimeUnit.NANOSECONDS.toMillis(monotonicDeadline-System.nanoTime())));return aggregate==null?own:Math.min(own,aggregate.remainingMillis());}
    public Map<String,Object> snapshot(){return mutate(true,s->{});}
}
