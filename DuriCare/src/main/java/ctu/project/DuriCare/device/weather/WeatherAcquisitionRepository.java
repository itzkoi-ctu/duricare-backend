package ctu.project.DuriCare.device.weather;

import java.sql.*;
import java.time.*;
import java.util.*;
import static ctu.project.DuriCare.device.weather.WeatherTypes.*;

/** Acquisition identity and immutable rows; fenced job writer owns the transaction. */
public final class WeatherAcquisitionRepository {
    private final WeatherDatabase db;
    public WeatherAcquisitionRepository(WeatherDatabase db){this.db=db;}
    public Location currentLocation(long farmId,boolean create){
        var farms=db.jdbc.query("SELECT id,weather_location_revision,latitude,longitude FROM "+db.table("farm")+" WHERE id=? FOR SHARE",(r,n)->{
            Double lat=(Double)r.getObject(3),lon=(Double)r.getObject(4);WeatherPlanner.coordinates(lat,lon);
            return new Location(null,r.getLong(1),r.getLong(2),lat,lon,false);
        },farmId);
        if(farms.isEmpty())throw new WeatherFailure(404,"farm_not_found");var farm=farms.get(0);
        var found=locations(farmId,farm.revision());if(!found.isEmpty())return found.get(0);
        if(!create)return farm;
        var id=UUID.randomUUID();db.jdbc.update("INSERT INTO "+db.table("wx_location_version")+"(id,farm_id,location_revision,latitude,longitude,coordinate_sha256,request_timezone,enrolled,created_at) VALUES(?,?,?,?,?,?,'UTC',false,clock_timestamp()) ON CONFLICT(farm_id,location_revision) DO NOTHING",id,farmId,farm.revision(),farm.latitude(),farm.longitude(),WeatherPlanner.coordinateHash(farmId,farm.revision(),farm.latitude(),farm.longitude()));
        return locations(farmId,farm.revision()).get(0);
    }
    public List<Location> locations(long farm,long revision){return db.jdbc.query("SELECT id,farm_id,location_revision,latitude,longitude,enrolled FROM "+db.table("wx_location_version")+" WHERE farm_id=? AND location_revision=?",(r,n)->location(r),farm,revision);}
    public Location byId(UUID id){var rows=db.jdbc.query("SELECT id,farm_id,location_revision,latitude,longitude,enrolled FROM "+db.table("wx_location_version")+" WHERE id=?",(r,n)->location(r),id);if(rows.isEmpty())throw WeatherFailure.unavailable();return rows.get(0);}
    static Location location(ResultSet r)throws SQLException{return new Location(r.getObject(1,UUID.class),r.getLong(2),r.getLong(3),r.getDouble(4),r.getDouble(5),r.getBoolean(6));}
    public void assertCurrent(Location location){
        var current=currentLocation(location.farmId(),false);
        if(current.revision()!=location.revision()||Double.compare(current.latitude(),location.latitude())!=0||Double.compare(current.longitude(),location.longitude())!=0)throw new WeatherFailure(409,"location_changed");
        if(!byId(location.id()).enrolled())throw new WeatherFailure(409,"location_changed");
    }
    List<UUID> insert(UUID job,int chunk,UUID attempt,Location location,List<Batch> batches){
        var ids=new ArrayList<UUID>();
        for(var batch:batches){
            if(batch.points().size()>5000)throw WeatherFailure.invalid("invalid_payload");
            UUID capture=UUID.randomUUID();
            int count=db.jdbc.update("INSERT INTO "+db.table("wx_capture")+"(id,location_id,job_id,chunk_index,attempt_id,provider,dataset_key,kind,requested_model,request_started_at,fetched_at,from_time,to_time,request_start_date,request_end_date_inclusive,grid_latitude,grid_longitude,grid_elevation,returned_timezone,returned_utc_offset_seconds,adapter_version,request_sha256,payload_sha256,content_sha256,quality) VALUES(?,?,?,?,?,'OPEN_METEO',?,?,?,?,?,?,?,?,?,?,?,?,?,?,'WX-ADAPTER-1',?,?,?,?) ON CONFLICT(job_id,chunk_index,attempt_id,kind) DO NOTHING",
                capture,location.id(),job,chunk,attempt,batch.dataset().name(),batch.kind().name(),batch.dataset().requestedModel,Timestamp.from(batch.requestStartedAt()),Timestamp.from(batch.fetchedAt()),Timestamp.from(batch.window().from()),Timestamp.from(batch.window().to()),batch.requestStartDate(),batch.requestEndDateInclusive(),batch.gridLatitude(),batch.gridLongitude(),batch.elevation(),batch.returnedTimezone(),batch.offset(),batch.requestHash(),batch.payloadHash(),batch.contentHash(),batch.complete()?"COMPLETE":"PARTIAL");
            if(count==0){
                var existing=db.jdbc.queryForMap("SELECT id,payload_sha256,content_sha256 FROM "+db.table("wx_capture")+" WHERE job_id=? AND chunk_index=? AND attempt_id=? AND kind=?",job,chunk,attempt,batch.kind().name());
                if(!batch.payloadHash().equals(existing.get("payload_sha256"))||!batch.contentHash().equals(existing.get("content_sha256")))throw new WeatherFailure(409,"idempotency_conflict");
                ids.add((UUID)existing.get("id"));continue;
            }
            for(var point:batch.points()){
                UUID value=UUID.randomUUID();var hash=point.contentHash();
                db.jdbc.update("INSERT INTO "+db.table("wx_value_revision")+"(id,location_id,kind,dataset_key,variable,unit,time_support,interval_start,interval_end,status,value,content_sha256) VALUES(?,?,?,?,?,?,?,?,?,?,?,?) ON CONFLICT(location_id,kind,dataset_key,variable,interval_start,interval_end,content_sha256) DO NOTHING",value,location.id(),batch.kind().name(),batch.dataset().name(),point.variable().name(),point.variable().unit,point.support(),Timestamp.from(point.start()),Timestamp.from(point.end()),point.status(),point.value(),hash);
                value=db.jdbc.queryForObject("SELECT id FROM "+db.table("wx_value_revision")+" WHERE location_id=? AND kind=? AND dataset_key=? AND variable=? AND interval_start=? AND interval_end=? AND content_sha256=?",UUID.class,location.id(),batch.kind().name(),batch.dataset().name(),point.variable().name(),Timestamp.from(point.start()),Timestamp.from(point.end()),hash);
                db.jdbc.update("INSERT INTO "+db.table("wx_capture_value")+"(capture_id,value_id,location_id,kind,dataset_key,variable,interval_start,interval_end) VALUES(?,?,?,?,?,?,?,?)",capture,value,location.id(),batch.kind().name(),batch.dataset().name(),point.variable().name(),Timestamp.from(point.start()),Timestamp.from(point.end()));
            }
            ids.add(capture);
        }
        return List.copyOf(ids);
    }
}
