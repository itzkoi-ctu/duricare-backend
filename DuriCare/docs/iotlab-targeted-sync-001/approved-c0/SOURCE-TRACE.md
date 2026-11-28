# Source trace — actually inspected inputs

Code source revision c1ae51bca85d726e942c26d87735f63584150c6c. Remote main d119597bb859978ad042440956da18ce2dafbb12 was verified via GitHub MCP; its merge object is not loaded locally. No assumption of local-main checkout. Exact source/doc hashes are in ../BASELINE.json.

- S01: `DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabAdminController.java` — SHA256 `2e0d7ae1dc66a12bd576e3c55e3633db41e81bb50ac4f0cae24ecbfc436ece5f`
- S02: `DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabPoller.java` — SHA256 `56c026f1f9159027f75bd39a16cc152a7288860b2d5c8a81cc320a7a92d7dcf3`
- S03: `DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabClient.java` — SHA256 `2bf2be5df2ba13e366ed4bf2f038c6922cddd2b62a48eaf3060ab832ff134cc0`
- S04: `DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabExecutionGate.java` — SHA256 `3f792e9b84c0a954c6cf3659e69f8dfda5cc181de19cb5650a12e49ac110be74`
- S05: `DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabMappingService.java` — SHA256 `6d8e32054ae25f7d12ae47c8a3d7e13ea8dfb6d3b5a864c8c1668f97daf74c84`
- S06: `DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabMappingProgress.java` — SHA256 `3faee01df1c448894520eda7a8ad71b17636468fe11357975cef85f075531f98`
- S07: `DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabAcquisitionBridge.java` — SHA256 `7ac6073958978352db759e65fc0ba5bd56a5a28dce2e5c73b6aae28cffbe37af`
- S08: `DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabIngestService.java` — SHA256 `905d20bd39cd913c84b0c114058dcac15200efc90bf885be62b1c7c3f530252e`
- S09: `DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabRunLogService.java` — SHA256 `02b8219c86274086e8941a9e97b520958b9f3c090d005c3f4ffdde39c0a94b5d`
- S10: `DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabProperties.java` — SHA256 `c8f093055fd97fd793332bfa892423877cf4fe2c5045df58c14531e9ed920250`
- S11: `DuriCare/src/main/java/ctu/project/DuriCare/device/source/IdempotentReadingWriter.java` — SHA256 `1dbbba11f5cc20c279a7386fcf7c6ab745d168fa2cdf0ff9750377e3aa54178c`
- S12: `DuriCare/src/main/java/ctu/project/DuriCare/device/source/SourceRoutingService.java` — SHA256 `83ec600cc6f4e39dd68e475d54a9fb99a0aabdade589cdb403c06ced8ce324f4`
- S13: `DuriCare/src/main/java/ctu/project/DuriCare/device/source/ZoneSourceService.java` — SHA256 `2feece490b066032cfc9e9dbbfde599ad6e1e941741e1c73f1b9f22bf8e933d2`
- S14: `DuriCare/src/main/java/ctu/project/DuriCare/device/source/ZoneSourceRoutingCoordinator.java` — SHA256 `0f48c8a65860dfe0fc8978316559d10a5106c51696305aa2742924e4356d6983`
- S15: `DuriCare/src/main/java/ctu/project/DuriCare/device/source/ZoneSourceDatabase.java` — SHA256 `e65ed802ab76873f037dc6cfe421809c3353c5a0cfd0127d1de921f576fb07c0`
- S16: `DuriCare/src/main/resources/db/iot-004-expand.sql` — SHA256 `bfff9d20a2888ed92b5bbee459dfba11819dcf2538caf2fc739c63d62174f241`
- S17: `DuriCare/docs/zone-source-002/approved-c0/CONTRACT.md` — SHA256 `148641d4ed73ec9f4a96e94960ed550452a4c2565149ece4bbdad4f9c720a3bd`
- S18: `DuriCare/src/test/java/ctu/project/DuriCare/device/source/ZoneSourceProtocolRecoveryTest.java` — SHA256 `05d5c1fd2a8657eef55f8b5705c655df19627bb5723401c39b4f126c30df3872`
- S19: `DuriCare/src/test/java/ctu/project/DuriCare/device/source/SourceAcquisitionIntegrationTest.java` — SHA256 `a13d35349290acfb78ed4474fa84e59ee8b1f2e050c17e1e6006c0859d90e119`
- S20: `AGENTS.md` — SHA256 `4524af147ded500e5aec59afd727912a171e4dfc541c30265d35040bd876f4b4`
- S21: `DuriCare/AGENTS.md` — SHA256 `3e73ecd265839e813dfd1a66a1f69654bf388afb83874a09a2f73ba4d3e09c78`
- S22: `DuriCare/SKILL.md` — SHA256 `086e88f0befe68041edddb695ff581c7d8c0abf78a550b81c46b160877e311ac`

Key observations: S01 sync accepts only days; S02 refuses globalOFF and iterates all enabled mappings; S03 auth401 may cause extra physical sends; S04 gate is JVM-local; S05 legacy put/delete reject bound mappings; S06 declares operational progress but does not implement the unused lease SQL fields; S07 acquisition requires existing active route; S08 parses/ingests and may collide with old external IDs; S09 prunes30-day legacy run logs; S11 normal writer requires enabled mapping and exact version, retains legacy uniqueness and unknown provenance rejection.

Existing accepted N state is documented in sibling zs-n-assignment-acceptance-20261128/REPORT.md. That historical receipt/UI/runtime evidence is not rerun by this C0. Existing ZoNE-SOURCE C0 says PROPOSED in its retained artifact; this task does not rewrite that historical wording or infer fresh deployment permission from it.

Shared DOCS_ROOT E:/CTU/LuanVan/duricare-worktrees/docs-rag-origin-chat-quality-20261123; approved immutable DOCS_REVISION8a3115ee23976b13f48b54662ed18940917a8d4f. All11 required shared files were loaded with git show and verified against prior approved hashes, including both thesis files. Older docs may describe previous API/lifecycle stages; current inspected implementation governs initial-state statements, and new behavior is clearly proposed.
