# Proposed API / database — not implemented, no SQL executed

All app routes below require current enabled ADMIN/OWNER, use caller identity rather than userId in request. New IDs/versions use canonical unsigned decimal strings within positive signedBIGINT range; version0 represents no subscription yet. UUIDs are canonical lower-case for link intents. Existing APIs/ID types unchanged. Responses no-store. Current authentication/CSRF rules are retained; the one exact webhook path is independently secret-authenticated, never cookie/JWT authority.

## App routes

| Method / route | Request and response |
|---|---|
| GET /api/notifications/telegram | Own stateUNLINKED/PENDING/ACTIVE/BLOCKED/RELINK_REQUIRED, bindingVersion decimalstring, maskedTelegramLabel, no rawchatId/token. |
| POST /api/notifications/telegram/link-intents | Exact{} →201 intentId,version,expiresAt,deepLink. Random token returned once, never stored plaintext. Invalidate previous pending intent atomically; active binding unchanged until confirm. Unknown outcome: read status; if link token was lost, explicitly replace pending intent, never bind automatically. |
| GET /api/notifications/telegram/link-intents/{id} | Own intent only; statusISSUED/CANDIDATE/CONFIRMED/EXPIRED/REVOKED, version,expiresAt,maskedcandidateLabel. No challenge token. Other owner denied without exposing candidate. |
| POST /api/notifications/telegram/link-intents/{id}/confirm | {expectedVersion,expectedBindingVersion} →200 ownbindingstatus/version. Recheckactorenabled/role/currentepoch, intentownership/expiry/candidate. Replay alreadyconfirmed sameintent returns current compatible result; concurrentchangedbinding →409, no takeover. |
| POST /api/notifications/telegram/disconnect | {expectedBindingVersion} →200UNLINKED; atomicrevoke binding,intents and disable all own subscriptions. Lost response resolved by GET; no automatically repeated externalmessage. |
| GET /api/notifications/subscriptions | limit1..100 default20, afterZoneId decimal/null, optionalfarmId. OWNER scopedtoownfarm, conflictingrequestedfarm denied. ADMIN maylistownselectedzones acrossfarms; catalogtochoosezones reusesexistingauthorizedZoneAPI. Returnitems{zoneId,zoneCode,farmId,hardAlerts,agenticAlerts,version}; nootherusersubscription data. |
| PUT /api/notifications/zones/{zoneId}/subscription | {expectedVersion,hardAlerts,agenticAlerts} →200 currentsetting. No rowandexpected0 insertsversion1; CASupdatesincrement1, stale409. Alreadydesiredstatebutunknownfirstrequest: GETreadback, not automaticnewcommand. RequiresACTIVEbinding and zoneaccess, except settingbothfalse allowed toreduceownsettings even whenunlinked. |

Errors proposed envelope `{error:"notification_error",code,fieldErrors:[]}`; no token/chatId/rawTelegramresponse. Existing global401/403 remain. New codes: NF_VALIDATION400; NF_NOT_FOUND404; NF_VERSION_CONFLICT409; NF_LINK_CONFLICT409(genericnootheraccountinfo); NF_LINK_EXPIRED410; NF_LINK_REQUIRED409; NF_DISABLED503; NF_SCHEMA_NOT_READY503; NF_STORE_UNAVAILABLE503. Disabledroute still checks actor authorization before disclosure. Bot receives friendly equivalents without leaking anotheruser/zone.

## Telegram inbound

POST `/api/notifications/telegram/webhook`: exactpublicpath, HTTPS deployment, `X-Telegram-Bot-Api-Secret-Token` constant-time checked before decode/DB. Missing/wrongsecret403, malformedJSON400, rawbodycap64KiB413. Only privatechat message or callback_queryfromsameprivatechat considered. Unsupportedauthenticatedupdate acknowledges200 without writingbusinessstate; no publicuserinfo returned.

Dedup on(botAlias,update_id) and atomicmutation. SameID+differentbodyhash rejected/quarantinedwithout mutation; Telegram duplicate exactbody acknowledges200withoutreapplying. Lower/reorderedID is not discarded onlybecausea higheronearrived. No external HTTP inside inboundtransaction. DB failure beforecommit503 so Telegram mayredeliver. Do not persist rawupdatebody/messages; minimalhash/updateid/result only.

Commands: `/start dc_<43char-base64url-token>`, `/zones`, `/settings`, `/help`, `/stop` withconfirm. Barestartshowsgenericlinkinstructions, neverguessaccountfromemail. Callbackpayload uses base64urlcanonical26bytebinary: protocol1byte,bindinggeneration8,zoneId8,subscriptionVersion8,action1. <=64bytes; actionisexplicitseton/off, nottoggle. Decodebounds and recheck actor/Zone/subversion per update; payload is untrusted, no signed-authority assumption. Globalstopconfirm uses ownbindinggeneration, nozonegrant.

## Five additive tables — logical schema proposal only

| Table | Important fields / constraints / indexes |
|---|---|
| notification_telegram_binding | app_user_idPK/FK, telegram_user_idBIGINTnullable, private_chat_idBIGINTnullable, statusACTIVE/UNLINKED/BLOCKED/RELINK_REQUIRED, generationBIGINTnonnegative, owner_auth_epochBIGINT, linked_at,updated_at. Uniqueactiveprivate_chat_id andtelegram_user_id, status/matchingnullchecks. No externalchatId inputfromFE. |
| notification_telegram_link_intent | idUUIDPK, app_user_idFK, token_hashBYTEA32unique, statusISSUED/CANDIDATE/CONFIRMED/EXPIRED/REVOKED, expected_binding_generation, issuer_owner_epoch, versionBIGINT,expires_at,candidatechat/usernumeric, maskeddisplaydata, created_at. PartialuniqueoneISSUED/CANDIDATEperappUser; indexuser/created. ExpirycheckedusingserverClock, notjustbackgroundcleanup. |
| notification_zone_subscription | app_user_idFK, zone_idFK, hard_enabled,agentic_enabled, hard_since,agentic_since, versionBIGINTpositive, updated_at; compositePK(user,zone), index(zone_id,user_id)forrouting; false→true setsrespectiveeffective-since; true→true keepssince; falseclearsfutureeligibility. |
| notification_telegram_update | bot_aliasVARCHARstableconfigkey, update_idBIGINT, body_hashBYTEA32, processed_at,outcome_code; compositePK(bot_alias,update_id). No bot token,rawchatcontent,deepLink or fullPII. Retain dedup rows inMVP, noautomaticTTL or lifetimewritequota. |
| notification_delivery | idUUIDPK, alert_idBIGINTFK,zone_idBIGINT,source_farm_idBIGINT,destination_key(USER:<id>/LEGACY_ADMIN),recipient_user_idnullableFK,binding_generationnullable,kindHARD/AGENTIC, created_at,not_before,expires_at,statePENDING/ATTEMPTING/SENT/SUPPRESSED/FAILED/UNKNOWN,attempts,fence,lease_until,telegram_message_idnullable,safe_error_code. Unique(alert_id,destination_key), partialindex(not_before,id)wherePENDING, index(recipient_user_id,created_at). No copiedrawknowledgeEvidence, no plaintextprovidersecret. |

SnapshotFarm/Zone/eventtime and per-kind since enforce no cross-Farm leak/no oldbackfill. Delivery worker reloads committedalertpublicmessageand routing context; if alertdeleted/resolved/change invalidates, suppress ratherthan fabricate. Rows reference stableID; Zone rename doesnot grantaccess, Farm move cancelsoldqueued deliveries. FKdeletebehavior and existingcleanup need explicitintegration: proposeddelivery rows deleteonlywithapprovedparentdeletion, notnewbackgroundpurge; avoidFKblockingcurrentAdmincleanup. The exact additiveSQL and catalogguards are an implementation review deliverable before any real migration.

ON startup requires alltables/indexes/version and properDBgrants; OFF doesnot auto-DDL/readnewtables. No Flyway/Liquibaseinstall, no automaticinit resource, no providerrequestatstartup. No RLS claim without test: API/repositoryscope required even underowner/BYPASSRLS DBrole.

Locking: do not make alert-producingZone-lock transaction acquireapp_user/binding locks after notificationAPI acquiresreverseZone locks. Enqueue recipients via scoped INSERT…SELECT snapshot, no additionaluserrowFORUPDATE. Link/binding/subscriptionmutation uses user→binding→intent/subscription stableorder; Zoneauthorizationread is not a newZonewritelock. Worker claims job shorttx then reads currentroute beforeHTTPreservation. Tests must exercise disable/link/ZoneFarmmove races againstactualservice locks, not only testfake. ExternalHTTP holds noDBconnection.
