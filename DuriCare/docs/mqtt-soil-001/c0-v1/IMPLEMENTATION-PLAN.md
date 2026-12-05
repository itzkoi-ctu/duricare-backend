# Proposed implementation packages — all NOT IMPLEMENTED

Use dedicated HUMAN-authorized clean worktree from selected or newly reviewed backend base. No worktree was created here.
Root ctu.project.duricare; telemetry owns MQTT/source/provisioning. Thin DTO controllers, constructor injection,
service interfaces where there is a real boundary; repository SQL; no public helper widening, new framework/dependency,
extra tool registry or architecture exception. Existing exact SQL literals/catalogs are not reformatted.

| Package | Dependencies | Proposed modules/files | Verification / exit gate |
| --- | --- | --- | --- |
| A Parser | C0 approved | SensorRequest legacy boundary; new MqttSoilPayload/decoder/validator under telemetry.mqtt dto/service; MqttMessageListener transport limits | MS01–23; exact Jackson/Paho version tests, old payload/new image and pinned old image/new payload |
| B Sensor | A API constants | new telemetry SensorProvision controller/DTO/service/repository; SensorRepository; IotLabMappingService common creation | MS24–36/78; two connections/replicas, rollback/unknown timeout;ADMIN epoch checks |
| C Source routing | A/B | SourceDiscoveryService/repository/DTO; ZoneSourceCodec/Service/Reader; SourceRegistry/SourceRoutingService; coordinator; shared eligibility | MS37–52/79/80; new–new/new–legacy/Sensor locks, same-topic ambiguity and allowed multi-source |
| D Storage | A/C/G expansion | MqttIdentityAdapter, IdempotentReadingWriter+repository, IoTLab adapter/unit gates, new capability check; DTO read projections | MS47–63/81–84; real PG trigger+stale writer, exact basis/unit, no new fallback;archive SQL unchanged |
| E Consumers | D | SoilProfileService/Projection/DTO, ReadingQueryService/repository/response, HardAlertRuleEngine evidence, SoilProfileTool/current evidence adapter | MS64–72/85–90; existing means/latest and auth,source labels,freshness,grounding regression; no live LLM |
| F FE/firmware | B/C/E | Antigravity separate FE task; Wokwi diagram and private-config firmware by firmware owner | MS88–93, mobile/light/dark designs+fake fixture E2E distinct from controlled runtime;no public secrets |
| G Expansion/release | structure before D runtime | new explicit db/mqtt-soil-expand.sql+verifier/catalog successor; SourceSchemaCheck capability-aware; application.yml/.env.example mqtt.soil.enabled OFF documentation | MS73–84/94–100; base/off,expanded/off,on prereqs,PG/images rollback and no-DDL probe |

G schema design/code is developed before D writes in disposable tests, although final release follows all packages.
Existing source schema functions keep old compatible catalog pins; add successor definitions, don't mutate historical SQL.
No dependency,CI/CD,Compose,browser origin,role,credential,broker ACL change in any package without new review.

Required named suite cohorts to rerun/adapt: MQTT routing/ingest, source routing/assignment/registry/coordinator/
schema catalog/provenance, IoTLab mapping/unit/dedup/health, SoilProfile/overview/reading history,
HardAlert/ToolScope/auth/current-account epoch, architecture/path guard, offline broad regression.
Inspect actual test names at implementation baseline; historical PASS is not current evidence.
PostgreSQL must use disposable DB guards and isolated labels/volumes. Do not start a full backend with default real endpoints.
Image/JAR subprocess needs MQTT/provider/LLM/Telegram stub/disabled capabilities and no real cloud connectivity.
No live broker or physical simulator/provider acceptance without separate concrete execution record/HUMAN approval.

Review candidate full diff/files, named tests and all SKIP/NOT RUN; include thesis delta before Git approval.
HUMAN owns PR/merge/deployment. No stage/commit/push authorized by this C0 or later implementation approval alone.
