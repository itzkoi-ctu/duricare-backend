# Antigravity/firmware handoff — proposal, not implemented

FE baseline is pinned in SOURCE-TRACE; no FE changes/design/browser tests in C0.
Use existing Zone settings/source modal, Soil Profile/history/overview rather than new parallel management pages.

| Surface | Required binding | Empty/error/recovery and scope |
| --- | --- | --- |
| Zone settings / Sensor list | Add missing chemistry Sensor action, five-type picker, read-only canonical unit, reason | ADMIN only; selected actual Zone;409 units never auto-fix;GET recovery after timeout |
| Existing source picker | shared API eligibility incl flag/basis; expose REGISTRY_ONLY reason | no Sensor, no eligible source and feature OFF distinct; avoid treating support as acquisition |
| Register stream form | same explicit external ID; topic mode; optional dataBasis selector for topic MQTT only | default unverified; Wokwi must deliberately choose synthetic; immutable warning;no automatic ID |
| Assign/replace form | existing versions/unit/topic and UUID command; unit-history preflight errors | reuse current receipt recovery;404 uncertain; no re-register after a partial success |
| Current/history/receipt | live basis vs actual recording basis, OPEN/CLOSED, server-processing age | historical receipt stays historical; NEVER_RECORDED not stale real sensor;unknown remains unknown |
| Soil Profile / history | pH no unit,NPKmg/kg,ECµS/cm; basis badges per latest/row; stats dataBases/containsSynthetic/unitAssurance | no deficit/excess/accuracy claim; preserve mean/count,min/max;unverified stats visible with warning |
| Overview / ZoneDetail | same projection basis/status, canonical unit labels | source-inclusive semantics; no new thresholds |
| Chat/tool evidence | show synthetic/unknown/declared unverified; preserve saved snapshot basis | no model decision inferred from a “real” badge; no fertilizer/control recommendations added |
| Mobile/light/dark | unit and warning labels wrap; modal focus/back/close;disabled actions explained | separate visual approval/browser tests; fake API tests not runtime acceptance |

Candidate FE modules (existing): src/api/zoneSource.ts, src/types/zoneSource.ts, src/utils/zoneSourceValidation.ts,
src/utils/zoneSourceOperationStorage.ts, src/types/sensor.ts, source modal components, Soil Profile/history/overview
types and components. Exact new files owned/decided by Antigravity after visual design approval; no hidden FE scope approval.
Stale comments referring to old Java package are documentation debt, not wire contract changes.

## MQTT fixture format

```
{"zone":"TEST-WOKWI-SOIL","temperature":26,"humidity":70,"soil_moisture":50,
 "soil_ph":7,"soil_ec":2500,"soil_n":500,"soil_p":500,"soil_k":500,
 "soil_units":{"soil_ph":"NONE","soil_ec":"µS/cm","soil_n":"mg/kg","soil_p":"mg/kg","soil_k":"mg/kg"},
 "timestamp":123456}
```

Timestamp above is uptime example only and ignored. Serialized fixture has no credentials.
`wokwi-diagram.json` pins the prepared six-pot/DHT22 board wiring; static analysis only.
GPIO34 soil,32pH,33EC,35N,36/VP P,39/VN K; all ADC1 pins; DHT22 GPIO15. All grounds common,3V3 supplies.
ESP32 ADC configured12bits; mapping/rounding exactly CONTRACT D07, fixed unit entries must match byte-for-byte.
Allocate ≥1024-byte local output and set PubSubClient buffer1024; check actual serialized output fits both including topic/header.
This is a proposed firmware setting, not a change to the Maven/broker dependency/configuration.
Use non-retained publishing; reconnect does not imply a measurement is new. Sender should avoid blind retries after
an uncertain publish because duplicates are permitted. No exactly-once promise with QoS0 or application receipts.
Do not include earlier chat credentials, private endpoints/passwords or setInsecure as a production recommendation.

## Official source references, retrieved 2026-12-05

- Wokwi [ESP32 guide](https://docs.wokwi.com/guides/esp32): board/support context; actual board alias compile remains NOT RUN.
- Wokwi [potentiometer](https://docs.wokwi.com/parts/wokwi-potentiometer): SIG analog input,1023 UI attribute scale;
  simulator is not full analog electronics. This does not validate NPK sensing or calibration.
- Espressif [Arduino ADC](https://docs.espressif.com/projects/arduino-esp32/en/latest/api/adc.html): resolution/range API;
  12-bit mapping is an explicitly selected firmware behavior, not proof of physical accuracy.
