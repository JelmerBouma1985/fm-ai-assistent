# Embedded PostgreSQL

The application uses [Zonky Embedded PostgreSQL](https://github.com/zonkyio/embedded-postgres) 2.2.2 with PostgreSQL 19.0 binaries bundled for Windows and Linux x64. The binary version is selected through Zonky's `embedded-postgres-binaries-bom` (19.0.0), independently of the Java library version. No separate database installation or download at application startup is required. On Linux, run the app as your normal desktop user; PostgreSQL does not run as root.

The server starts before Liquibase and JPA, listens only on loopback on an automatically chosen port, and stops after the connection pool closes. The data directory is persistent: stopping, restarting or updating the app does not initialize it again. Disk durability settings (`fsync`, `synchronous_commit`, and `full_page_writes`) are enabled rather than Zonky's testing defaults.

New clusters use `--locale=C --locale-provider=builtin --builtin-locale=C.UTF-8` with UTF-8 encoding. This avoids inheriting Windows locale names such as `Turkish_Türkiye.1254`, which `initdb` rejects because they contain non-ASCII characters. Turkish text remains supported. Existing clusters retain their original locale; these initialization options do not recreate or modify them.

Default storage is `~/.fm-ai-assistent/postgresql-19/` (on Windows, `%USERPROFILE%\.fm-ai-assistent\postgresql-19\`). This is the same parent folder previously used by H2. A sibling lock file prevents concurrent application instances from opening the same cluster. An incompatible PostgreSQL major version or incomplete data directory produces a startup error; the application does not erase it.

This change starts with an empty database. After a successful startup with embedded PostgreSQL, the app automatically deletes the obsolete H2 `fm-ai-assistent.mv.db` file and its `.trace.db`, `.lock.db` and `.temp.db` companion files from `~/.fm-ai-assistent/`. Cleanup failures are logged and retried on the next startup; other files and PostgreSQL directories are preserved. The H2 data is not imported. Use **Load data** to populate the new PostgreSQL snapshot. The role catalogue is installed automatically by Liquibase. Previous H2-based app versions cannot recover the deleted snapshot; load FM data again if reverting to one.

Any previous `postgresql-14/` directory is also preserved. PostgreSQL 19 starts its own cluster in `postgresql-19/`; it does not open or upgrade PostgreSQL 14 files. Reload the FM snapshot into the new database. To retain other PostgreSQL 14 data, use PostgreSQL's dump/restore upgrade procedure separately; copying a PostgreSQL 14 cluster into the new directory is not compatible.

Override the cluster directory using `-Dfmaiassistent.database.directory=/path/to/postgresql-19` or `--fmaiassistent.database.directory=/path/to/postgresql-19`. To move an existing cluster, stop the app cleanly before copying its entire directory. Keep a backup and preserve its permissions. Do not point different PostgreSQL major versions at the same files.

For an external PostgreSQL database, configure `--app.database.embedded=false`, `--spring.datasource.url=jdbc:postgresql://host/database`, and the corresponding Spring datasource username/password. Automatic desktop updates require the default embedded location so their backup covers the database; use manual app updates for external or relocated databases.

Desktop updates close the database before copying the whole app data folder. The helper refuses to back up a cluster that still has `postmaster.pid`. Keep PostgreSQL files outside the app installation directory. For a manual backup, stop the app and copy the complete data directory; copying a running cluster is not a consistent backup.

Repository integration tests use isolated real PostgreSQL databases. H2 remains a test-only dependency for historical H2 migration checks and is not part of the shipped application. There is no H2 web console.

## Snapshot replacement

Full refreshes capture and validate the main RAM exports before replacing the published snapshot. A single PostgreSQL `TRUNCATE ... RESTART IDENTITY RESTRICT` clears the explicitly listed snapshot tables, including contracts and contract terms. It does not cascade into tactics, recruitment cases or role-catalogue tables. Truncation, inserts and metadata are in one transaction; a later failure rolls them all back. PostgreSQL holds exclusive table locks until that transaction completes, so concurrent snapshot reads can wait during replacement. Manager context is resolved after insertion so it uses the new club details.

The main snapshot tables (players, staff, clubs, competitions and fixtures) use streaming PostgreSQL binary `COPY` on the existing transaction's connection. The stream has a 64 KiB buffer and preserves the existing normalization, nulls, UTF-8 text, explicit IDs and foreign-key ordering. Encoding/server failures cancel the COPY operation and roll back the replacement. Historical non-PostgreSQL test paths retain JDBC inserts.

Full refreshes stream contracts and terms into temporary PostgreSQL tables for every save size by default. The snapshot transaction owns these tables. Only a verified capture can populate the final contract tables, after both owner tables have been written. An optional capture failure discards staged data. A database failure rolls back the refresh. Tables drop automatically at commit. The default `fmaiassistent.contracts.streamingThreshold` is zero. Set `-Dfmaiassistent.contracts.streamingThreshold=100000` to restrict streaming to saves with at least 100,000 people slots or use `9223372036854775807` to disable it.

With streaming disabled or below a configured threshold, contracts and terms use JDBC batches of up to 500 rows with pgJDBC `reWriteBatchedInserts=true`. Native records and metadata also use these batches. Contract parents precede their terms. Contract-name identity checks query at most 500 IDs together, and already verified identical names are not rewritten. Hibernate remains responsible for ordinary repository access and is configured for ordered batches of 500 where the entity's identifier strategy supports batching. That Hibernate setting does not control the COPY/JDBC snapshot paths. See [performance measurements](ram-extraction-performance.md).

Before committing, `ANALYZE` refreshes statistics for the populated snapshot tables so searches can use current row counts and distributions immediately. Durability settings remain enabled.
