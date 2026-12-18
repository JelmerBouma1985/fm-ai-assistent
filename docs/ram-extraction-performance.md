# RAM extraction performance

The extraction optimizations use the existing native readers and export interfaces:

- Player/staff decoders read one bounded payload window per record (maximum 4 KiB), derived from the selected layouts. Unreadable surrounding memory falls back to narrow reads. No new game offsets are introduced.
- Player/staff maps share field indices and store values in arrays. Insertion order, explicit nulls, mutable enrichment fields and JSON output remain supported.
- The fitness page cache uses page numbers as keys, retaining its size limit, phase lifetime and narrow-read fallback.
- Fixture scanning compares primitive managed-team addresses instead of allocating boxed keys for each candidate.
- Windows readers reuse native read-count bookkeeping, reset it before every call, retain failure/short-read checks and release temporary large buffers immediately. Each worker retains its own reader.

The payload and cache changes run on Windows and Linux, including Wine/Proton. Linux continues to use its `/proc` reader. Fresh person identity, registry and game-date checks remain outside payload buffering. Cancellation and existing optional-data warnings remain enforced. Atomic database replacement guarantees remain unchanged.

## Linux small-save streaming comparison, 2026-12-18

On the same FM27 save under Proton, Java 25 with a 6 GiB heap refreshed 37,441 people slots, including 4,770 players and 4,805 staff. The capture included 8,473 contracts and 18,138 terms. Both modes used the same optimized code and disposable PostgreSQL database. After one warm-up per mode, four paired runs reversed the order twice. Timing covered `loadAll` through commit.

| Contract loading | Full refresh times (seconds) | Median |
| --- | --- | ---: |
| JDBC batches | 5.583, 5.534, 5.418, 5.448 | 5.491 s |
| Streaming | 5.231, 5.323, 5.253, 5.042 | 5.242 s |

Streaming reduced median refresh time by 249 ms (4.5%) on this save. Row counts and fingerprints matched for all seven main tables across all ten imports. Game date, warning text and contract counts also matched.

## Linux large-save refresh, 2026-12-18

Compared commit `2d7e43d` with the optimized implementation on the same loaded FM27 save under Proton. Each run used a fresh Java 25 process, compact headers, a 6 GiB heap limit, Flight Recorder and a disposable embedded PostgreSQL database. The timer covered `loadAll` through commit. Heap samples were taken every 25 ms and exclude native memory, PostgreSQL and FM.

| Measurement | Before | After |
| --- | ---: | ---: |
| Parallel RAM extraction including any concurrent staging | 77.0 s | 14.5 s |
| Snapshot replacement through commit | 20.9 s | 13.1 s |
| Full refresh including validation | 98.5 s | 28.3 s |
| Peak sampled JVM heap | 1,710 MiB | 631 MiB |

These figures compare one full run of each version. Save size, available CPU, disk activity and garbage collection affect timings and heap peaks. Row counts and order-independent PostgreSQL row fingerprints matched for 82,651 players, 45,626 staff, 36,275 clubs, 6,643 competitions, 39 fixtures, 96,913 contracts and 220,979 terms. Both captures had empty optional-data warnings.

A separate run with `-Xms512m -Xmx4g -XX:+UseG1GC -XX:+UseStringDeduplication` and compact headers took 28.9 s and peaked at 799 MiB with matching fingerprints. That run overlapped automated tests. It verifies this save fits the smaller heap, with no clear benefit from changing the launcher defaults.

- Compact rows store insertion order and common attributes in bytes. Out-of-range values and extra keys retain ordinary map semantics. Captured contract and staff profile bytes become hex at existing text boundaries.
- Fixture scans reuse one buffer. Fitness workers reuse evicted pages, build a lazy first-match index of training schedules and stage four output columns until all workers succeed. Source identity checks still compare complete prefixes.
- A bounded queue overlaps contract capture with [transactional staging](embedded-postgresql.md#snapshot-replacement). The reader keeps player and staff rows, name references and future offers available through validation. Full refresh memory still scales with save size.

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

## Further optimizations, 2026-11-22

Contract owner UID/link fields now use one bounded window before decoding and a separate fresh window afterwards. Only the UID and links are compared; unrelated bytes in the window are not treated as identity. Unreadable surrounding bytes still fall back to narrow reads. Contract registry, payload and additional-slot checks remain unchanged. On the full save, contract reads fell from **10,076,991 to 7,622,135**, and the phase took approximately **23.0 to 17.6 seconds**. Reading wider windows increases bytes transferred; fewer system calls account for the saving.

Fitness calculations build a bounded previous-injury index once per worker/phase, instead of repeatedly scanning the same list. Duplicate player indices retain the first match. A partially unreadable index falls back to the original short-circuit scan; ordinary live reader calls do not enable this cache. The vector cap remains 100,000 entries.

For at least 4,096 players and more than one available processor, the main exporter uses up to four fitness workers. Each owns a process reader, a page cache capped at 8,192 pages (32 MiB) and a private compact result buffer. All tasks must complete before results are copied into the unpublished snapshot. Worker failures cannot leak partial results; cancellation stops the workers, closes readers and leaves the normal global identity/date checks enforced. Optional per-player calculation failures still preserve independent fields, with one shared set of failure counts and first-failure warnings. Additional worker caches and temporary results trade some heap space for speed; the full diagnostic still completed with a 3 GiB heap.

Fitness-only experiments against the same 425,887 players measured **36.9 seconds** for one worker before the index, **22.7 seconds** with the index, and approximately **10.5 seconds** with the index and four workers. Every run produced the same calculated-field SHA-256: `a45390ffa273768657318748f9887a5c01490c3ab5c22ed2d4d92fad775f5422`. The final integrated diagnostic, including staging and global guards, measured **12.637 seconds** for fitness and **51.006 seconds** for the complete people export, still using a 3 GiB heap. Ordered JSON hashes of every exported player/staff row, including contracts, also matched the pre-change code: `ec835fa269887e9268478ea1fd7b5cff6197f10bf06d21b93e11b896f4423492`. Diagnostic totals include checksum work and exclude application database writes, other exports and UI work.

An additional last-page cache shortcut was tested but not retained: improvements were small (under about 3%) and could not be separated confidently from run variation. The existing bounded page-number LRU remains.

### Database measurements

The main snapshot tables now stream binary PostgreSQL `COPY` on the existing transaction/connection, with a 64 KiB output buffer. Contracts, terms and metadata retain JDBC batches of 500; contract and term parameter lists are now bounded to one batch. Validation and name resolution complete before writing, and all contract parents precede terms. No indexes, durability settings or atomic replacement guarantees were removed. The Hibernate batch setting is independent of these paths.

Two isolated PostgreSQL 19 benchmarks retained indexes, transaction commits and batched-insert rewriting. Measurements include three repetitions after creating each database; neither benchmark touched the user's application database.

| Workload | Before | Implemented |
| --- | ---: | ---: |
| 100,000 synthetic wide rows, 129 columns, 15 secondary indexes | JDBC 500: 2.85–3.01 s | COPY: 1.68–1.71 s |
| Actual snapshot writer: 10,000 players, 10,000 captured contracts, 70,000 terms | 0.96–1.07 s | 0.90–1.02 s |
| Allocated bytes during warmed writer runs | 128.8 MB | 92.9 MB |

The representative writer benchmark used the real changelog, normalizers and captured contract fixtures, repeated across synthetic owners; every run verified the same row counts. Its smaller time improvement (about 6–7%) and allocation reduction (about 28%) are more representative of a contract-heavy import than the pure wide-row COPY benchmark. No universal percentage or end-to-end refresh speedup is claimed.

## Verification

Regression tests cover map mutation/order/null/JSON compatibility, bounded windows, sparse-memory fallback, cancellation, fresh source reads and decoding with Windows/Linux readers. Contract window tests include Linux/Windows labels and changed links. Fitness tests cover bounded worker counts, reader closure, unpublished failed results, interruption, index lifetime/duplicates and fallback. PostgreSQL integration tests cover COPY nulls, numeric widths, UTF-8/control characters, server/client failures with connection recovery, transaction rollback and multi-batch contract/term ownership. Windows tests exercise successful and failed native reads against the test JVM itself. A Linux-only test exercises the payload window against real `/proc` memory in CI.

The Maven verification workflow runs on both `ubuntu-latest` and `windows-latest`. Local Windows `clean verify` passed on 2026-11-22: **815 tests, zero failures/errors, 18 skipped**, including frontend, integration and architecture checks and coverage gates. The skips include the Linux native-memory test. No Linux runtime is installed on the development host (WSL is unavailable), so local Linux execution and live Linux FM performance have not been verified. Platform-labelled fixture tests are not a substitute for those runtime checks.
