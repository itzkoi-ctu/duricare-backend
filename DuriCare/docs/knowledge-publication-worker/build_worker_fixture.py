from pathlib import Path
root=Path(__file__).resolve().parents[2]
source=root/'src/test/java/ctu/project/DuriCare/knowledge/governance/PublicationIntegrationTest.java'
s=source.read_text(encoding='utf8');head=s[:s.index('    @Test void approvedPublishReceipt')];tail=s[s.index('    @AfterAll\n'):]
head=head.replace('class PublicationIntegrationTest','class PublicationWorkerIntegrationTest').replace('PublicationIntegrationTest.class','PublicationWorkerIntegrationTest.class').replace('test_gov002_b_','test_gov002_c_').replace('target/publication/http','target/publication-worker/http')
head=head.replace('statement.execute(sql("knowledge-publication-foundation.sql"));','statement.execute(sql("knowledge-publication-foundation.sql"));\n            statement.execute(sql("knowledge-publication-worker.sql"));')
tail=tail.replace('test_gov002_b_','test_gov002_c_')
cases=(Path(__file__).parent/'worker-integration-cases.java.txt').read_text(encoding='utf8').rstrip()+'\n\n'
cases+=(Path(__file__).parent/'worker-recovery-cases.java.txt').read_text(encoding='utf8').rstrip()+'\n\n'
cases+=(Path(__file__).parent/'worker-remediation-cases.java.txt').read_text(encoding='utf8').rstrip()+'\n\n'
target=source.with_name('PublicationWorkerIntegrationTest.java');target.write_text(head+cases+tail,encoding='utf8',newline='\n')
print('Generated independent worker HTTP/PG fixture using existing synthetic setup helpers; original test unchanged')
