from pathlib import Path
root=Path(__file__).resolve().parents[2];docs=Path(__file__).parent
source=root/'src/test/java/ctu/project/DuriCare/knowledge/governance/PublicationWorkerIntegrationTest.java'
s=source.read_text(encoding='utf8');head=s[:s.index('    @MockitoSpyBean PublicationWorkerStore workerStore;')];tail=s[s.index('    @AfterAll\n'):]
head=head.replace('PublicationWorkerIntegrationTest','GovernedGateIntegrationTest').replace('target/publication-worker/http','target/rag-int-001/gates')
head=head.replace('.replace("__SCHEMA__", SCHEMA);','.replace("\\r\\n", "\\n").replace("__SCHEMA__", SCHEMA);')
head=head.replace('statement.execute(sql("knowledge-publication-worker.sql"));','statement.execute(sql("knowledge-publication-worker.sql"));\n            statement.execute(sql("governed-evidence-expand.sql"));')
helpers=(root/'docs/knowledge-publication-worker/worker-integration-cases.java.txt').read_text(encoding='utf8');helpers=helpers[:helpers.index('    @Test void verifiedWorker')]
cases=(docs/'gate-integration-cases.java.txt').read_text(encoding='utf8').rstrip()+'\n\n'
target=source.with_name('GovernedGateIntegrationTest.java');target.write_text(head+helpers+cases+tail,encoding='utf8',newline='\n')
print('Generated Gate A/B fixture from immutable baseline helpers; original worker tests unchanged')
