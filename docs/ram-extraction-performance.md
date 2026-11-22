# RAM extraction performance

The extraction optimizations use the existing native readers and export interfaces:

- Player/staff decoders read one bounded payload window per record (maximum 4 KiB), derived from the selected layouts. Unreadable surrounding memory falls back to narrow reads. No new game offsets are introduced.
- Player/staff maps share field indices and store values in arrays. Insertion order, explicit nulls, mutable enrichment fields and JSON output remain supported.
- The fitness page cache uses page numbers as keys, retaining its size limit, phase lifetime and narrow-read fallback.
- Fixture scanning compares primitive managed-team addresses instead of allocating boxed keys for each candidate.
- Windows readers reuse native read-count bookkeeping, reset it before every call, retain failure/short-read checks and release temporary large buffers immediately. Each worker retains its own reader.

The payload and cache changes run on Windows and Linux, including Wine/Proton. Linux continues to use its `/proc` reader. Fresh person identity, registry and game-date checks remain outside payload buffering. Cancellation and existing optional-data warnings remain enforced. Database replacement behavior is unchanged.

## Measurements on Windows, 2026-11-21

Read-only diagnostics against the same loaded save and game date, using Java 25. The running application's database was not refreshed or replaced.

| Diagnostic | Before | Implemented |
| --- | ---: | ---: |
| First 100,000 people slots, including enrichment | 13.743 s | 10.176 s |
| Core decoding in that sample | 3.004 s | 0.890 s |
| Native reads during core decoding | 3,827,765 | 2,009,511 |
| Fixture export | 8.167 s | 7.542 s |

The people sample returned the same 31,784 players and 52,632 staff, with identical availability counts for the four calculated fitness fields. The fixture export returned 370 fixtures with the same serialized SHA-256: `7dc2e5ca8e87e3146c292cf1fc4925d4c62feac2c53a500fb3cf1e5f2f840c48`.

The complete implemented people diagnostic processed 741,785 slots and returned 425,887 players and 187,827 staff in **72.482 seconds**, with a 3 GiB maximum heap. This includes contracts, award/competition names, staff profiles, calculated fitness and person/table checks. Optional calculation failures continued with warnings. It excludes club/competition extraction, database writes and UI work; it is not an end-to-end application refresh measurement. Timing varies with the save and other running processes.

A separate warmed allocation measurement populated 10,000 rows with all 129 public player fields and shared scalar values. Per-row construction allocated approximately 7,300 bytes with `LinkedHashMap` and 1,171 bytes with the compact map (84% less). This measures row construction allocation, not total application memory or retained snapshot size.

## Verification

Regression tests cover map mutation/order/null/JSON compatibility, bounded windows, sparse-memory fallback, cancellation, fresh source reads and decoding with Windows/Linux readers. Windows tests exercise successful and failed native reads against the test JVM itself. A Linux-only test exercises the payload window against real `/proc` memory in CI.

The Maven verification workflow runs on both `ubuntu-latest` and `windows-latest`. Local Windows `clean verify` passed: **801 tests, zero failures/errors, 18 skipped**, including frontend, integration and architecture checks and coverage gates. The skips include the Linux native-memory test. No Linux runtime is installed on the development host, so local Linux execution and live Linux FM performance have not been verified. Platform-labelled fixture tests are not a substitute for those runtime checks.
