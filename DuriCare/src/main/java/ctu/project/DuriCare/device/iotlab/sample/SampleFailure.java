package ctu.project.DuriCare.device.iotlab.sample;

/** Safe codes only: never wrap a provider body, SQL text or credentials. */
public final class SampleFailure extends RuntimeException {
    public final int status;
    public final String code;
    public java.util.UUID operationId;
    SampleFailure operation(java.util.UUID value){operationId=value;return this;}
    public SampleFailure(int status,String code){super(code);this.status=status;this.code=code;}
    static SampleFailure invalid(){return new SampleFailure(400,"ITS_REQUEST_INVALID");}
    static SampleFailure conflict(String code){return new SampleFailure(409,code);}
}
