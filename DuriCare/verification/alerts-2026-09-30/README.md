# Live alert verification — 2026-09-30

Target: http://localhost:6767, rebuilt backend connected to the existing PostgreSQL database.

- Baseline: 162 unresolved alerts; ZONE-02 had 145 HARD alerts; latest insight dated 2026-09-09.
- POST `/api/admin/cleanup-alerts`: 153 duplicate HARD rows and 3 stale AGENTIC rows resolved; 6 HARD rows retained. See `cleanup.json`.
- GET `/api/overview`: 6 unresolved alerts and no expired latest insight. See `overview-after-cleanup.json`.
- Seed SQL committed: 1 zone row renamed to `Khu A (Lô 1)` and 1 tree variety corrected to `Monthong`.
- POST `/api/admin/agentic-alerts/evaluate`: real Gemini run from 08:35:38.059261600Z to 08:36:01.889994900Z. See `scheduler-run.json` and `scheduler-evidence.log`.
- Final GET `/api/overview`: 7 unresolved alerts, newest insight created at 08:35:41.676078Z, about 20 seconds before the response. All three zone names are distinct. See `overview-after-assessment.json` for the full response.
- 78 isolated regression tests and 1 opt-in PostgreSQL integration test passed (see `tests.json`). The live test sent 20 violations through the real rule engine: one alert row and one mocked notification; an in-range reading resolved it. Its test rows rolled back, and MQTT/Telegram were mocked in that test only.

## Advisory content discrepancy

Freshness is verified, but the new Gemini assessment for zoneA reports soil moisture 35%, temperature 28°C and humidity 75%; the overview's latest readings are 100%, 30.7°C and 64.5%. The message also contradicts the retrieved weather shown by overview. Do not treat this live run as validation of advisory accuracy. No readings or assessment timestamps were fabricated or changed to obtain freshness. This is a separate grounding issue in the agent response.

## Runtime and reproducibility

The original IntelliJ backend was replaced with the rebuilt JAR (PID 21232 at verification time), running on port 6767. Existing `.env` settings were loaded into its process. The Java launch required `-Djdk.net.unixdomain.tmpdir=E:/CTU/LuanVan/duricare-backend/DuriCare/target` to avoid a Windows local-socket initialization failure. Its initial scheduled run was delayed 10 minutes with `--agentic-alert.initial-delay-ms=600000` so cleanup could run first. The normal 4-hour interval remains unchanged.

Temporary launch and seed scripts are under ignored `target/`; seed updates are not permanent startup code. Cleanup is an explicit dev/admin endpoint and is not invoked automatically.

```powershell
mvn test '-Dtest=*,!DuriCareApplicationTests'
# Load the usual application environment first, then opt into the real database test:
$env:DURICARE_LIVE_DB_TEST='true'
mvn test '-Dtest=HardAlertRuleEngineLiveTest' '-DargLine=-Djdk.net.unixdomain.tmpdir=E:/CTU/LuanVan/duricare-backend/DuriCare/target'
```

The exact requested method/config changes are in `exact-method-diffs.patch`. No commits were created for this task.
