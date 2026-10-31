"""Materialize a new publication test from the integrated synthetic HTTP fixture.
Does not edit that existing fixture or any tests/expectations.
"""
from pathlib import Path
r=Path(__file__).resolve().parents[2];tests=r/'src/test/java/ctu/project/DuriCare/knowledge/governance'
base=(tests/'KnowledgeReviewIntegrationTest.java').read_text(encoding='utf8')
header=base.split('    @Test\n',1)[0].replace('KnowledgeReviewIntegrationTest','PublicationIntegrationTest').replace('target/gov-002/package-b-http','target/publication/http')
header=header.replace('"spring.profiles.active=local",','"knowledge.publication.api-enabled=true", "knowledge.publication.embedding-model-id=TEST-model",\n        "knowledge.publication.embedding-model-revision=TEST-fixed", "knowledge.publication.dimension=3", "spring.profiles.active=local",')
header=header.replace('GovernanceHttpFixture.createModel(SCHEMA);','''GovernanceHttpFixture.createModel(SCHEMA);
        try (var db=TestDatabaseGuard.connection(); var statement=db.createStatement()) {
            // Existing fixture explicitly creates ORM schema. Remove only the NEW
            // empty mappings here so this test exercises our explicit expansion.
            statement.execute("DROP TABLE "+SCHEMA+".knowledge_publication_event,"+SCHEMA+".knowledge_publication_run,"+SCHEMA+".knowledge_publication_job,"+SCHEMA+".knowledge_publication,"+SCHEMA+".knowledge_publication_head CASCADE");
            statement.execute(sql("knowledge-publication-foundation.sql"));
        }''')
tail=base[base.index('    @AfterAll\n'):]
extra=(r/'docs/knowledge-publication/integration-cases.java.txt').read_text(encoding='utf8')
(tests/'PublicationIntegrationTest.java').write_bytes((header+extra+'\n'+tail).encode())
print('New publication HTTP/PG fixture materialized without changing old tests')
