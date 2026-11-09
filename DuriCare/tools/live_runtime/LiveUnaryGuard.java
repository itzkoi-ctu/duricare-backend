package ctu.project.DuriCare.knowledge.governance;

import com.google.protobuf.Message;
import io.grpc.*;
import java.util.*;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import static ctu.project.DuriCare.knowledge.governance.LiveRecord.require;

/** Unary RPC headers are deferred until the actual collection-bearing body is validated. */
final class LiveUnaryGuard implements ClientInterceptor {
    private final LiveRecord record;private final LiveBudget budget;private final Runnable authority;
    LiveUnaryGuard(LiveRecord record,LiveBudget budget,Runnable authority){this.record=record;this.budget=budget;this.authority=authority;}
    void validate(String method,Object request){
        require(request instanceof Message,"VECTOR_REQUEST_TYPE");
        var msg=(Message)request;var field=msg.getDescriptorForType().findFieldByName("collection_name");
        require(field!=null,"VECTOR_COLLECTION_REQUIRED");
        var collection=msg.getField(field).toString();
        require(Set.of(record.text("target.collection"),record.text("target.legacyCollection")).contains(collection),"VECTOR_COLLECTION_SCOPE");
        boolean read=Set.of("qdrant.Collections/Get","qdrant.Points/Search").contains(method);
        require(read||collection.equals(record.text("target.collection")),"VECTOR_WRITE_SCOPE");
        if(method.equals("qdrant.Points/Delete"))require(record.text("stage").equals("CLEANUP"),"CLEANUP_NOT_APPROVED");
    }
    public <Q,S> ClientCall<Q,S> interceptCall(MethodDescriptor<Q,S> method,CallOptions options,Channel next){
        authority.run();String name=method.getFullMethodName();
        require(method.getType()==MethodDescriptor.MethodType.UNARY&&Set.of("qdrant.Collections/Get","qdrant.Points/Upsert","qdrant.Points/Get","qdrant.Points/Count","qdrant.Points/Delete","qdrant.Points/Search").contains(name),"VECTOR_METHOD_SCOPE");
        return new ClientCall<>(){
            Listener<S> listener;Metadata headers;ClientCall<Q,S> delegate;int requested;boolean done;boolean compression;
            public synchronized void start(Listener<S> l,Metadata h){require(listener==null,"RPC_ALREADY_STARTED");listener=l;headers=h;if(done)l.onClose(Status.CANCELLED.withDescription("CONTROL_CANCELLED"),new Metadata());}
            public synchronized void request(int n){require(n>0,"RPC_REQUEST_COUNT");if(delegate==null)requested=Math.addExact(requested,n);else delegate.request(n);}
            public synchronized void sendMessage(Q message){
                require(listener!=null&&!done&&delegate==null,"RPC_UNARY_STATE");
                try{
                    authority.run();validate(name,message);budget.reserve("vectorRpc");var first=new AtomicBoolean();
                    var attempts=new CallCredentials(){
                        public void applyRequestMetadata(RequestInfo info,Executor executor,MetadataApplier applier){
                            try{authority.run();if(!first.compareAndSet(false,true))budget.reserve("vectorRpc");applier.apply(new Metadata());}
                            catch(RuntimeException refused){applier.fail(Status.RESOURCE_EXHAUSTED.withDescription("CONTROLLED_ATTEMPT_REFUSED"));}
                        }
                        public void thisUsesUnstableApi(){}
                    };
                    delegate=next.newCall(method,options.withDeadlineAfter(Math.max(1,Math.min(10000,budget.remainingMillis())),TimeUnit.MILLISECONDS).withCallCredentials(attempts));
                    delegate.start(listener,headers);delegate.setMessageCompression(compression);if(requested>0)delegate.request(requested);delegate.sendMessage(message);
                }catch(RuntimeException refused){done=true;if(delegate!=null)delegate.cancel("CONTROL_REFUSED",null);else listener.onClose(Status.PERMISSION_DENIED.withDescription("CONTROL_REFUSED"),new Metadata());throw refused;}
            }
            public synchronized void halfClose(){if(!done){require(delegate!=null,"RPC_BODY_REQUIRED");delegate.halfClose();}}
            public synchronized void cancel(String ignored,Throwable cause){if(done)return;done=true;if(delegate!=null)delegate.cancel("CONTROL_CANCELLED",null);else if(listener!=null)listener.onClose(Status.CANCELLED.withDescription("CONTROL_CANCELLED"),new Metadata());}
            public synchronized void setMessageCompression(boolean enabled){compression=enabled;if(delegate!=null)delegate.setMessageCompression(enabled);}
            public synchronized boolean isReady(){return delegate!=null&&delegate.isReady();}
            public synchronized Attributes getAttributes(){return delegate==null?Attributes.EMPTY:delegate.getAttributes();}
        };
    }
}
