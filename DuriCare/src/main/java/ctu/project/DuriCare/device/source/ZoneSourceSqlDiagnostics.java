package ctu.project.DuriCare.device.source;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.turbo.TurboFilter;
import ch.qos.logback.core.spi.FilterReply;
import org.slf4j.LoggerFactory;
import org.slf4j.Marker;

/** A receipted source command reports typed failures, never Hibernate SQL causes or bound values. */
final class ZoneSourceSqlDiagnostics {
    private static final ThreadLocal<Integer> DEPTH=new ThreadLocal<>();
    private ZoneSourceSqlDiagnostics() { }

    static Scope suppressSqlCauses() {
        if(LoggerFactory.getILoggerFactory() instanceof LoggerContext context) {
            synchronized(context) {
                if(context.getTurboFilterList().stream().noneMatch(SourceSqlFilter.class::isInstance)) {
                    var filter=new SourceSqlFilter();filter.setContext(context);filter.start();context.addTurboFilter(filter);
                }
            }
        }
        Integer previous=DEPTH.get();DEPTH.set(previous==null?1:previous+1);
        return ()->{if(previous==null)DEPTH.remove();else DEPTH.set(previous);};
    }
    interface Scope extends AutoCloseable { @Override void close(); }
    private static final class SourceSqlFilter extends TurboFilter {
        @Override public FilterReply decide(Marker marker,Logger logger,Level level,String format,Object[] arguments,Throwable failure) {
            String name=logger.getName();
            Integer depth=DEPTH.get();
            return depth!=null&&depth>0&&(name.equals("org.hibernate.orm.jdbc.error")||name.equals("org.hibernate.engine.jdbc.spi.SqlExceptionHelper"))
                    ?FilterReply.DENY:FilterReply.NEUTRAL;
        }
    }
}
