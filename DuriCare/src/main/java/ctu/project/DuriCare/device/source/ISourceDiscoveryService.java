package ctu.project.DuriCare.device.source;
import java.util.Map;
import static ctu.project.DuriCare.device.source.SourceDiscoveryDtos.*;
public interface ISourceDiscoveryService {
 Inventory<Provider> providers(Map<String,String[]> query);
 Inventory<Stream> streams(Map<String,String[]> query);
 Stream detail(String id,Map<String,String[]> query);
 Map<String,Object> contract(Map<String,String[]> query);
}
