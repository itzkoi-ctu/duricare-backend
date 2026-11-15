# Supplemental disposable acceptance probes

These are test sources, outside the application compile path. No production
operation is authorized by keeping them here. The executed raw sources and
source/fixture bindings are under:

`E:/CTU/LuanVan/verification/weather-001-implementation-2026-11-14/`

- `WeatherAdditionalProbe.java`: six PG acceptance probes, including physical
  snapshot bounds and shutdown while waiting for HTTP.
- `WeatherFailureProbe.java`: transaction checkpoint failure and unavailable
  heartbeat connection; injected faults are confined to fresh disposable schemas.
- `WeatherArtifactProbe.java`: full JPA model only, separate JVM baseline JAR and
  candidate-class compatibility; no Boot providers, MQTT or schedulers.

The first two compile against the source-bound focused Maven test classpath and
the package-local `WeatherTestDatabase` helper. The artifact probe compiles against
the exact offline-built baseline JAR and the same dependency versions. Java
argument files avoid Windows command-length limits. The executable orchestration,
logs, input hashes and owned Docker IDs are retained in `run-extra-v2.py`,
`run-failure-probes.py`, `artifact-compatibility.py`, `ADDITIONAL-PROBES.json`,
`ADDITIONAL-FAILURE-PROBES.json`, and `ARTIFACT-COMPATIBILITY.json` in that evidence
directory. Maven XML counts and these supplemental probe counts remain separate.

All credentials used by these fixtures are explicit synthetic test literals.
Do not substitute a real database URL or weaken the helper's disposable guard.
An operator reproducing them must provision new task-owned local fixtures and
preserve old failed attempts, data and volumes; never reuse a production target.
