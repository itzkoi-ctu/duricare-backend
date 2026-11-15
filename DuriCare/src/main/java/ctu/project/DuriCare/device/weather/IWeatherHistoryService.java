package ctu.project.DuriCare.device.weather;

import java.time.Instant;
import java.util.*;
import static ctu.project.DuriCare.device.weather.WeatherTypes.*;
import static ctu.project.DuriCare.device.weather.WeatherRequests.*;

public interface IWeatherHistoryService {
    Page<StoredValue> history(long farm,Kind kind,Instant from,Instant to,Long revision,Set<Variable> variables,Integer limit,Instant knownAt,String cursor);
    Summary summary(long farm,String direction,int hours,Kind kind,Instant asOf,Instant knownAt,Long revision);
    Page<WeatherQueryRepository.Forecast> forecasts(long farm,Instant targetFrom,Instant targetTo,Instant capturedFrom,Instant capturedTo,Instant knownAt,Long revision,Integer limit,boolean includeValues,String cursor);
    EvidenceWriteResult writeEvidence(long farm,UUID key,EvidenceRequest request);
    default EvidenceReceipt evidence(long farm,UUID key,EvidenceRequest request){return writeEvidence(farm,key,request).receipt();}
    EvidenceReceipt receipt(long farm,UUID id);
    Location enroll(long farm,EnrollmentRequest request);
    JobWriteResult backfill(long farm,UUID key,BackfillRequest request);
    Map<String,Object> job(UUID id);
    Map<String,Object> jobs(Long farm,String status,Instant from,Instant to,Integer limit,String cursor);
    Map<String,Object> cancel(UUID id,CancelRequest request);
    void linkReceipt(UUID receipt,String targetKind,String targetId);
}
