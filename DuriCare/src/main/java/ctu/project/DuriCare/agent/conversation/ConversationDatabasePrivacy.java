package ctu.project.DuriCare.agent.conversation;

import jakarta.persistence.EntityManagerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** After Hibernate DDL, deny Supabase Data API access. Only the backend owns these tables.
 * DuriCare JWT users are not Supabase Auth users, so auth.uid() policies would be incorrect. */
@Component
public class ConversationDatabasePrivacy implements InitializingBean {
    private final JdbcTemplate jdbc;
    public ConversationDatabasePrivacy(EntityManagerFactory initializedSchema, JdbcTemplate jdbc) { this.jdbc = jdbc; }
    @Override public void afterPropertiesSet() {
        // One atomic PostgreSQL statement. No grants/policies allowing browser access.
        jdbc.execute("""
                DO $$ BEGIN
                  ALTER TABLE agent_conversation ENABLE ROW LEVEL SECURITY;
                  ALTER TABLE agent_message ENABLE ROW LEVEL SECURITY;
                  REVOKE ALL ON agent_conversation, agent_message FROM PUBLIC;
                  IF EXISTS (SELECT FROM pg_roles WHERE rolname = 'anon') THEN
                    REVOKE ALL ON agent_conversation, agent_message FROM anon;
                  END IF;
                  IF EXISTS (SELECT FROM pg_roles WHERE rolname = 'authenticated') THEN
                    REVOKE ALL ON agent_conversation, agent_message FROM authenticated;
                  END IF;
                END $$;
                """);
    }
}
