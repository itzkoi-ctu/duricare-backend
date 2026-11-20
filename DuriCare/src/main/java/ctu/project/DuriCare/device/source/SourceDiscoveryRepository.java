package ctu.project.DuriCare.device.source;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import java.util.List;
/** Bound SQL inventory reads. Values are always JDBC parameters. */
@Repository
public class SourceDiscoveryRepository {
 private final JdbcTemplate jdbc;
 public SourceDiscoveryRepository(JdbcTemplate jdbc){this.jdbc=jdbc;}
 public <T>List<T> query(String sql,RowMapper<T> mapper,Object...args){return jdbc.query(sql,mapper,args);}
}
