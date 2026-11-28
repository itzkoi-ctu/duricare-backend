package ctu.project.DuriCare.device.iotlab.sample;
import ctu.project.DuriCare.device.iotlab.*;
import java.time.*;
import java.util.*;
public final class SampleTestSupport {
    public static SampleTransport transport(IotLabProperties p){return new SampleTransport(p,true);}
    public static String snapshot(SampleStore s,SampleCatalog c){return s.tx(true,()->c.snapshot(s.jdbc));}
    public static Object admit(SampleStore s,SampleCodec.Command c){return s.admit(c);}
    public static void start(SampleStore s,Object a){s.start((SampleStore.Admission)a);}
    public static Duration reserve(SampleStore s,Object a){return s.reserve((SampleStore.Admission)a);}
    public static void page(SampleStore s,Object a,int n){s.page((SampleStore.Admission)a,n,n);}

    public static Object permit(SampleStore s,Object value,String forged)throws Exception{
        var a=(SampleStore.Admission)value;
        if(forged.equals("claim"))a=new SampleStore.Admission(a.fresh(),a.actor(),a.op(),UUID.randomUUID(),a.command(),a.target());
        if(forged.equals("actor"))a=new SampleStore.Admission(a.fresh(),a.actor()+999,a.op(),a.token(),a.command(),a.target());
        if(forged.equals("run"))a=new SampleStore.Admission(a.fresh(),a.actor(),UUID.randomUUID(),a.token(),a.command(),a.target());
        var constructor=SampleService.Permit.class.getDeclaredConstructor(SampleStore.class,SampleStore.Admission.class);constructor.setAccessible(true);return constructor.newInstance(s,a);
    }
    public static void writeWithPermit(SampleStore s,ctu.project.DuriCare.device.source.IdempotentReadingWriter w,Object value,Object token,String changed,boolean transaction){
        var a=(SampleStore.Admission)value;var c=a.command();var now=Instant.now();
        var reading=new ctu.project.DuriCare.device.source.IdempotentReadingWriter.Acquisition(c.id("sourceStreamId"),c.id("assignmentId")+(changed.equals("assignment")?1:0),c.id("sensorId"),"IOTLAB","TEST-forged-"+UUID.randomUUID(),27,c.from().plusSeconds(5),now,now,UUID.randomUUID(),"PROVIDER_RESULT_TIME","PROVIDER_AUTH","C",c.id("mappingId")+(changed.equals("mapping")?1:0),c.id("expectedMappingVersion"));
        if(transaction)s.tx(false,()->w.writeSample(reading,(SampleService.Permit)token));else w.writeSample(reading,(SampleService.Permit)token);
    }
}
