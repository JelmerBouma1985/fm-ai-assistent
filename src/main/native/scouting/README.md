# Native scouting bridge

This is the source for the import-free Windows x64 runtime image in
`src/main/resources/native/scouting/scouting-bridge.properties`. The application
uses JNA directly; neither Cheat Engine nor a compiler is required at runtime.

Rebuild after changing the C source:

```powershell
uv run --python 3.13 --with capstone python src/main/native/scouting/build_bridge.py --tcc-dir 'C:/Program Files/Cheat Engine'
```

The developer-only generator uses the existing TCC DLL, normalizes source line
endings, compiles twice at different addresses, and checks relocation invariance
and absence of truncated absolute-address stores. The resource includes source
and image SHA-256 values. `ScoutingBridgeImageTest` checks both; Windows tests
execute the shipped image against mocked FM objects and Win32 callbacks.

The native ABI is selected by exact module SHA-256. Supported profiles are the
original FM27 `27.0.0+2486695` image
`bc940e472418fc5c214208d7cf30fecf600f689b6f9d71c11ba19a2df0fe057f`
and Steam builds `27154886`
`c986c4696bd672d0e78491d51fd5fb141268cfabc5fc13256879e54a1b2d95d4`
and `27314995`
`56f41570fc37ef339e31fa95646b5247c1c3d7fe2aea69f701a43d17783eb0e5`.
`ScoutingReportLayout` owns every supplied FM offset. Its validator rejects
layout drift before writes. IDs, manager, employer, team, club and game date are
checked again inside each UI-thread transaction.

The Steam 27314995 addresses are anchored by 17 native call edges, the
SCOUT_ASSIGNMENT_ENTRY RTTI/destructor, and the destructor's allocation-pool
references in `src/test/resources/fm27/scouting-27314995-anchors.json`.
`Steam27314995ScoutingLiveTest` is an opt-in write test: it creates or replaces
one explicitly selected player's report, replaces it in 20/20 mode, and checks
report ownership, recruitment enrollment, duplicate counts and scout attribute
restoration. It requires `fm27.live.scouting=true`, `fm27.live.pid`, and
`fm27.live.scouting.uid`.

The Steam 27154886 profile is anchored by retained native call instructions,
SCOUT_ASSIGNMENT_ENTRY RTTI and live ownership/pool checks. Its fixture is
`src/test/resources/fm27/scouting-27154886-anchors.json`. The current-build live
smoke created player UID 74059002's report with Ackeme Stearman, then replaced it
in 20/20 mode. Independent reads verified one profile report and one recruitment
entry, 100-percent knowledge, JCA 20, and restoration of the scout's original
judgement bytes `1d14`.

Generation calls the native factory; registration calls the native routine
which removes and destroys existing reports for that player before insertion.
The 20/20 option changes raw JCA/JPA to100/100 only during generation and restores
the original two bytes before attachment. FM retains its own native judgement
algorithm, including potential-estimate uncertainty.

Each live FM process owns one reused bridge allocation (about6.7KB RX image plus
4KB RW control). It remains allocated until FM exits: a forwarded, reentrant
WNDPROC frame can still hold an instruction pointer after the one-shot handler
has been restored. Pinning this bounded allocation avoids freeing its code while
such a frame could return. Active callback counts and an owner-thread message
barrier prevent control reuse while forwarded callbacks are active. The original
window procedure is restored before generation begins. Unknown timeout/read
completion poisons the session and prevents further jobs until FM restarts.

Live proof before integration: Abel Bretones UID67288450 displayed Extensive
Knowledge and a populated report by Feyenoord's Micha Jansen on3August2026.
Independent RAM verification confirmed manager/team ownership, 100/5 knowledge,
generated JCA20 and exact restoration of the original scout attributes.

Direct Java/JNA integration subsequently created an unscouted Aaron Ramsdale
report and replaced Abel's existing report in best-club-scout mode (Guido
Schoen), then refreshed both in20/20 mode without increasing duplicate counts.
The original source judgement bytes4242 were restored. The factory's PLAYER
argument also supports PLAYER_STAFF: live Paul Ifill UID109160, Joshua Mullin
UID215468 and James Murphy UID356951 each have PERSON displacement0x380 and
a virtual PERSON delta0x378 from complete+8. The host checks this native virtual
PERSON relationship for both pure players and hybrids before invoking FM.

Recruitment list enrollment additionally creates a native SCOUT_ASSIGNMENT_ENTRY
using its size-specific pool descriptor, initializes its owned report copy, and
passes ownership to the native recruitment context insertion routine. The pool
manager's descriptor table is checked before any report or judgement writes;
passing the manager itself to the freelist allocator is invalid. Regression
fixtures deliberately keep the manager and allocation pool as distinct objects.

In live PID13340, creating Aaron Hickey's report and cancelling before the next
player produced exactly one profile report and one recruitment entry. Repeating
the request replaced both copies without duplicating the entry. FM displayed
Aaron Hickey in Recruitment / Scouting, increasing recommended players7to8,
All8to9 and Players Scouted8to9. Independent reads confirmed both report copies
had JCA20 and100percent knowledge, separate owned extra-data allocations, and
the original scout attributes4242 restored. The native report-copy constructor
resets its cached category byte to0; the canonical profile report remains100/5.

FM's native recruitment feed keeps up to100 entries and evicts the oldest when
adding beyond that capacity. The companion does not change that engine limit;
individual player profile reports remain a separate collection.

## Linux / Proton transport

`proton_transport.c` supplies the Win32 transport from inside the running game's
Wine prefix. Linux Java still resolves the manager, scout and players, validates
the exact module profile, builds the existing control block, and independently
verifies the resulting report through `/proc/PID/mem`. No FM offsets or report
algorithms are duplicated in the transport. The helper loads the same relocated
bridge image as Windows, performs installation/removal on remote helper threads,
and dispatches generation on FM's window thread with `SendMessageTimeoutW`.

Rebuild the reviewed hex resource with MinGW-w64:

```sh
python3 src/main/native/scouting/build_proton_transport.py
```

The application verifies the resource hash and extracts the PE into a private
temporary directory. No compiler is needed on the user's machine. The helper
is reused per Linux PID and process start time. It requires exactly one FM
process in the prefix and checks its game-module base against the Linux reader
before allocating. Failures after dispatch or uncertain exchanges poison the session until FM exits;
the callback code and control page remain allocated until FM exits even if Java
or its helper stops. The game's Wine executable and prefix are auto-detected;
`fmaiassistent.scouting.wine` and `fmaiassistent.scouting.wineprefix` override them.

Live Linux verification on Steam build 27314995 created Kevin Busk Andreasen's
report (UID 27084749) with Cem Tuncel, then replaced it in 20/20 mode. The shared
opt-in live test verified exactly one profile report and one recruitment copy,
100-percent knowledge, JCA 20 and restoration of the original judgement bytes.
