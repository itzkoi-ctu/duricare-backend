from pathlib import Path
root=Path(__file__).resolve().parents[2];docs=Path(__file__).parent
s=(root/'src/test/java/ctu/project/DuriCare/knowledge/governance/GovernedGateIntegrationTest.java').read_text(encoding='utf8')
head=s[:s.index('    @MockitoSpyBean PublicationWorkerStore workerStore;')];tail=s[s.index('    @AfterAll\n'):]
head=head.replace('GovernedGateIntegrationTest','GovernedConsumerIntegrationTest').replace('target/rag-int-001/gates','target/rag-int-001/consumers')
head=head.replace('"knowledge.publication.api-enabled=true",','"knowledge.publication.api-enabled=true", "knowledge.governed-retrieval.enabled=true", "knowledge.publication.activation-enabled=true",')
head=head.replace('    @MockitoBean\n    ctu.project.DuriCare.agent.service.AgentChatService chat;','    @Autowired\n    ctu.project.DuriCare.agent.service.AgentChatService chat;')
helpers=(root/'docs/knowledge-publication-worker/worker-integration-cases.java.txt').read_text(encoding='utf8');helpers=helpers[:helpers.index('    @Test void verifiedWorker')]
helpers=helpers.replace('void openTestGate() {doReturn(true).when(activationGate).permitsActivation();doReturn(true).when(apiConfig).activationRequested();}','void openTestGate() {assertThat(activationGate.permitsActivation()).isTrue();assertThat(apiConfig.activationRequested()).isTrue();}')
cases=(docs/'consumer-integration-cases.java.txt').read_text(encoding='utf8').rstrip()+'\n\n'
(root/'src/test/java/ctu/project/DuriCare/knowledge/governance/GovernedConsumerIntegrationTest.java').write_text(head+helpers+cases+tail,encoding='utf8',newline='\n')
print('Generated actual HTTP/PG chat + scheduler governed consumer fixture; synthetic ports/models only')
