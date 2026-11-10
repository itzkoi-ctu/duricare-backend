# Import parser/boundary limits v1 — PROPOSED / NOT_GRANTED

No parser, controller, server customization or dependency is implemented by this
C0 packet. These numbers are acceptance requirements, not measured throughput.

| Boundary | Hard policy |
| --- | --- |
| Files/parts | Exactly1 part named file; no form text/extra part. Missing/empty400; more than1 part400. |
| Original file |1..5,242,880 bytes; enforce container maxFileSize and bounded copy of actual bytes, including absent/chunked Content-Length. |
| Multipart request |6,291,456 bytes including headers/boundaries; maxPartCount1, part-header8192 bytes. Unknown length still bounded by container parse. |
| Confirm JSON |2,097,152 bytes including unknown-length bodies; strict unknown/duplicate fields and no string-to-number/bool coercion. |
| Display filename |1..180 UTF-16 units; Unicode allowed; slash/backslash, control/NUL, . or .. names reject; never used in temp path. |
| Process |2 coordinator slots/children and2 physical direct connections per JVM;1 authorized actor-lock holder across same-primary replicas. Residual child cancellation after connection loss is bounded, not zero CPU overlap. Direct-only proof/fencing per ADMISSION-CONNECTION.md;429 import_busy/Retry-After5, no wait queue. |
| READY sessions |3 unexpired READY per actor; count/insertion serialized; expire old before count. |
| Extraction wall |15,000ms from child spawn, including format validation/output; on expiry terminate then force-kill, wait up to2,000ms for exit. No success/permit reuse before reaping. |
| Child JVM |Java17 target; -Xmx256m, MaxDirectMemorySize32m, MaxMetaspaceSize128m, -Xss512k. These do not cap native/total RSS or provide OS sandbox. |
| Process streams |stdout extraction JSON <=2,097,152 bytes; stderr<=16,384 captured bytes then discard with safe error code, never document text in parent logs. Drain both concurrently; overrun kills child. |
| Complete normalized text |<=120,000 UTF-16 units and UTF-8<=480,000 bytes; exceed413 extracted_text_limit; success never truncated. |
| Segments |<=2000, each offset valid/surrogate-safe, heading<=2000 units; count/offset overflow413. |
| PDF |<=100 pages; text-layer only. Encrypted422 pdf_encrypted; malformed422 pdf_corrupt; no text422 pdf_no_text+OCR_REQUIRED hint. Never accept empty success. |
| DOCX ZIP |<=128 entries; <=33,554,432 actual total inflated bytes; <=8,388,608 each; actual compression ratio<=100 per entry and aggregate using denominator max(1,compressed bytes). Stream limits, not trusted declared lengths. |
| DOCX XML |DTD/entities/external resolver/XInclude forbidden; depth64, attributes64 per element,2,000,000 parser events; no schema download. |
| DOCX structure |<=2000 body paragraphs;<=200 tables;<=2000 table cells total. No embedded/OLE/macro/altChunk/nested package. ZIP64/encrypted/symlink/duplicate/path-ambiguous entries rejected. |
| Chunks |Target6000/max8000 UTF-16 content units, max20; preserve order and boundary semantics. At least1 nonempty chunk to confirm. originalExcerpt12000/title200/locator500 as existing governance. |
| Session TTL |30min from PG creation; no extension on read/confirm retry. Tombstones/consumed receipt30days. |
| Cleanup |Original temp bytes removed before READY response. Sweep60s, batch100 DB rows /100 owned orphan directories; startup sweep before enabling admission. No physical TTL promise while app stopped. |

## Multipart and auth order

One import-only security guard runs after JWT authentication and before MVC body
resolution. It checks role/write eligibility, feature/schema/storage and permit
without reading document bytes. Conditional lazy multipart resolver ensures no
eager getParts before that check. Confirm gets the same existing actor/profile
transactional recheck. No global auth/CSRF exemption or new request header.

When import is ON, explicitly install maxFileSize5MiB/maxRequestSize6MiB and
fileSizeThreshold0/private temp location. Current source has no multipart endpoint
or custom multipart policy; effective limits must be verified against the pinned
Boot4.1.0/Tomcat runtime before enabling. These are explicit opt-in application
configuration changes, not silent production deployment. OFF preserves current
multipart defaults and manual JSON APIs. Stable mappings for multipart exception/
oversize/extra-parts must be tested with real loopback HTTP, including no length.

Use30s upload **inactivity** timeout on the supported connector, tested for effect.
It is not a total30s network-transfer guarantee. Parser15s hard wall begins only
after body copy completes. Authenticated slow uploads still hold admission slots;
replica/proxy overall request limits remain operator release considerations.
Do not claim Future cancellation stops a blocking container read or document parser.

## Format identification

Declared supported MIME vs extension mismatch415 media_mismatch. Missing MIME or
application/octet-stream is acceptable only after actual supported format check.
TXT/MD strict UTF-8, leading BOM allowed once; reject PDF/ZIP/OLE signatures, NUL
and disallowed C0 even when bytes happen to decode. TXT vs Markdown semantics
cannot be proven from bytes; extension chooses text adapter, raw syntax retained.
No false claim that MIME validates publisher/content authority.

PDF must begin with supported %PDF header and parse as PDF; junk-prefixed/polyglot
files rejected. DOCX needs ZIP signature, exact non-macro OOXML main content type,
root relationship and word/document.xml; arbitrary ZIP and renamed DOC/DOCM415.
Document active content/unsafe XML/ZIP failures422, size/time ceilings413/422.
Format-specific internal exceptions become safe codes, not parser stack/raw text.

## Isolation/cleanup evidence required after C0

Child is the fixed extractor entrypoint in the exact app JAR, not Spring main.
Parent supplies generated input/output IDs/private working directory and a tiny
allowlisted environment; no DB/JWT/cloud/provider credentials or .env. Child
user.home/java.io.tmpdir point inside that private directory. No arbitrary shell
or document-provided command/path/classpath. No network API, link retrieval,
XML resolver, script/action, embedded-file extraction or external plugin loading.
Allow read-only JAR/JDK resources and trusted installed fonts where PDFBox needs
them; document-selected filesystem targets are never followed. This is restricted
code paths plus resource isolation, not an OS filesystem/network jail.

Adversarial fixtures must prove no external loopback/file-canary lookup, child
termination/reaping on hang/overflow, safe logs and cleanup after all exits.
PDFBox upstream explicitly recommends resource controls for untrusted PDFs:
[official security model](https://pdfbox.apache.org/security.html).
If kill/reaping or temp cleanup fails, circuit import admission closed503,
quarantine only owned temp directory, expose no path and require operator review;
never return READY or silently spawn more workers. Missing process capability
keeps import OFF. Native RSS/OS sandbox/antivirus guarantees are NOT claimed.

## C0-v2 admission connection limits (P1 only)

ADMISSION-CONNECTION.md is normative: fresh unpooled direct session, explicit
mode/target/proof; reject SESSION/TRANSACTION/STATEMENT/unknown on admission.
No default/borrow from normal application datasource.2 slots include connecting/
cleanup/quarantine, not just child execution. loginTimeout3s/connectTimeout2s/
socketTimeout2s, verified session statement_timeout2s/idle_session_timeout5s;
serialized heartbeat1s. Final READY uses same physical connection, bounded client
5s/idle-in-transaction3s, no reconnect/fallback write. Effective driver/kill/close
bounds must be tested; unconfirmed resources retain/quarantine their slot.
Success/timeout/parser failure/observable disconnect explicitly unlock exactly
once then physically close after child/temp cleanup. DB loss fences work; remote
release is UNKNOWN until session closure/idle-timeout observation, never assumed
from a pooled Java handle close. Main pool exhaustion cannot borrow the channel.
No runtime/connection test has run at C0. All pre-existing extraction limits stay.
