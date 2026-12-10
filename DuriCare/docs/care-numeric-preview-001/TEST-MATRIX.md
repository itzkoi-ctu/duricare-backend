# Test matrix — C0 v1

Tất cả ca application/runtime sau đây **NOT RUN** tại lúc lập C0. Artifact schema/examples kiểm riêng trong ARTIFACT-VERIFICATION.json; không gộp thành runtime PASS.

## Java / service / API
T01 unbound COMPLETE ledger + rule hợp lệ → READY UNBOUND_RULE, 200-tree ceiling60000/40000/40000.
T02 candidate5000/5000/3750, zero completed/reserved → projected đúng; product grams không trộn vào nutrient totals.
T03 bound cycle cùng rule/cap → READY BOUND_CYCLE.
T04 bound khác rule/hash hoặc cap mismatch → BLOCKED, không đổi DB.
T05 missing/null completed/reserved → BLOCKED, không thay0.
T06 history epoch chưa reconcile/profile không đồng nhất → BLOCKED.
T07 malformed/negative/exponent/precision/bounds numbers → không READY.
T08 over ceiling ở từng chất → BLOCKED.
T09 ADOPT_DRAFT không release reservations của plan khác.
T10 candidate DRAFT không double count vào reserved.
T11 SUPERSEDE chỉ release đúng SCHEDULED của target; effective execution còn trong completed.
T12 release lớn hơn tổng reserved/missing basis → BLOCKED.
T13 thiếu replacement khi có ACTIVE cùng cycle → REPLACEMENT_REQUIRED.
T14 replacement khác scope/unknown →404 như nhau; same-scope wrong state/cycle →BLOCKED.
T15 EXPIRED/redacted/invalid state →không READY; không gọi model.
T16 Y1/Y2 window start/end/task mismatch →BLOCKED.
T17 source withdrawn/head/run/receipt invalid/unavailable →BLOCKED, không chỉ nhìn APPROVED.
T18 request/context/result/draft hash mismatch →BLOCKED hoặc lỗi integrity hiện hữu, không sửa hash.
T19 current profile/cycle/history thay đổi giữa snapshots →không ghép thành READY.
T20 actor proposal khác, OWNER farm khác, EXPERT/anonymous →đúng403/404 theo contract đang có.
T21 v1 fixed-event draft và v2 envelope draft revalidate theo schema tương ứng.
T22 GET lặp lại →no changes care/AI/rule/cycle state/version/hash/expiry; no attempt/provider calls.
T23 admission OFF vẫn đọc candidate còn hợp lệ theo policy cũ.
T24 query bounds/SQL timeout →503 core hoặc UNAVAILABLE hợp lệ; không catch aborted tx rồi giả success.
T25 source/cycle đổi giữa preview và mutation →mutation vẫn chặn; READY không là receipt.
T26 catalog/DDL privileges, command schema và mutation guards không đổi.

## FE contract/integration
F01 new FE+old BE missing preview fail closed numeric, nonnumeric vẫn dùng flow cũ.
F02 unknown version/status/reason/binding không dùng READY cũ.
F03 proposal unbound READY đủ review →adopt control đúng khi human checkbox trong fixture.
F04 draft unbound READY, ACTIVATE hoặc đúng SUPERSEDE →review controls đúng, không cần pre-bind cycle.
F05 missing/invalid/stale totals/preview →vẫn chặn, không null→0.
F06 replacement đổi, trả về preview cũ →bị bỏ.
F07 actor/farm/zone/date/candidate/hash đổi/logout →async fencing.
F08 F5 same id, zero create POST; timeout không auto-retry mutation.
F09 bảng ghi rõ prospective vs bound và g nutrients vs g product.
F10 summary không events không báo không có khung; detail v1/v2 phân loại, CTA chỉ mở AI form.
F11 i18n VI/EN, a11y/focus/controls>=44px/mobile và impacted regression.
F12 mock/live proof ghi riêng; live create/adopt/activate không chạy bằng quyền C0.

## Đóng gate

Artifact parse/schema/arithmetic PASS chỉ đủ chốt contract, không đủ chốt code hoặc nghiệm thu end-to-end. Sau implementation phải ghi named runtime results/skips, full diff, bindings và actual live limitations.
