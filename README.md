# Parallel File Distributor (LAN)

A Java + Swing project for **Parallel and Distributed Computing (CS426)**.

One **Sender** PC picks a file, splits it into chunks, and sends those chunks
**in parallel** over several TCP streams to one or more **Receiver** PCs on the
same WiFi / LAN. Each receiver rebuilds the full file and checks it is intact.

Receivers are found **automatically** (UDP broadcast discovery), with a
**manual "add by IP"** fallback for networks that block broadcasts.

---

## What PDC concepts it uses

| Concept | Where | Lab |
|---|---|---|
| Threads / thread-per-connection | parallel streams, accept loop | Lab 3, 5 |
| Sockets, client–server, concurrent server | all transfer code | Lab 10 |
| Work queue / self-balancing load | shared chunk queue in `SenderCore` | Lab 7, 11 |
| Reassembly (like reduce/merge) | positional writes in `ReceiverServer` | Lab 12 |
| Speedup / efficiency / Amdahl's Law | "parallel streams" setting + timings | Lab 12 |
| Integrity check | SHA-256 verify on the receiver | — |

---

## Project structure

```
src/com/pdc/filedist/
  app/         MainUI                              (the single combined window)
  common/      Protocol, PeerInfo, Util            (shared constants & helpers)
  discovery/   DiscoveryResponder, DiscoveryClient (UDP auto-discovery)
  receiver/    ReceiverServer, Session             (gets & rebuilds files)
  sender/      SenderCore                          (splits & sends in parallel)
```

---

## How to build and run

The app is **one window** with a **Receive** tab and a **Send** tab. Run the same
app on every PC; each one can both receive and send at once.

**Windows**
1. Double-click **`build.bat`** (needs a JDK on PATH).
2. Double-click **`run_app.bat`**.

**macOS (one click)**
1. Double-click **`run_app.command`** — it compiles on first run, then starts.
   (First time only: if macOS blocks it, right-click the file → **Open** → **Open**.
   Needs Java — install with `brew install openjdk` if `java -version` fails.)

**Linux / terminal**
```bash
./build.sh && ./run_app.sh
```

**Then in the app:** on the **Receive** tab click **Start Listening**; on the
**Send** tab click **Refresh (Auto-Discover)**, tick a receiver, **Choose File**,
then **Send to Selected**.

> Testing on a single PC? Open the app twice — discovery still finds the other
> instance. (The Send tab hides your own PC from the receiver list.)

---

## How it works (short version)

1. **Discovery** — the sender UDP-broadcasts "who's there?"; each receiver
   replies with its name and TCP port. (Fallback: add the IP by hand.)
2. **Metadata** — the sender opens one connection and tells the receiver the
   file name, size, chunk size, chunk count and a SHA-256 hash.
3. **Parallel send** — all chunk indices go into one shared queue; N worker
   threads each open their own socket and keep grabbing and sending the next
   chunk until the queue is empty. Faster streams simply send more chunks.
4. **Reassembly** — the receiver pre-sizes the output file and writes each
   chunk straight to `index * chunkSize`, so chunks arriving out of order still
   land in the right place. No locking: the ranges never overlap.
5. **Verify** — once every chunk is in, the receiver re-hashes the file and
   reports whether it matches.

---

## The experiment (for your report & marks)

Send the **same large file** (e.g. 200 MB) and change **Parallel streams**:

| Streams | Time (s) | Speedup vs 1 |
|---|---|---|
| 1 | ... | 1.0x |
| 2 | ... | ... |
| 4 | ... | ... |
| 8 | ... | ... |

Plot speedup vs streams and compare with **Amdahl's Law**.

**Expected finding (and a great viva point):** speedup will *not* keep
doubling. On one WiFi link the limit is **network bandwidth**, not CPU — so
extra streams stop helping. Reporting this honestly is the right answer.

---

## Demo checklist

- [ ] Start 2–3 receivers on different PCs.
- [ ] Auto-discover them on the sender.
- [ ] Send a file to all of them at once; watch every progress bar.
- [ ] Show the received files open correctly and the "verified" message.
- [ ] Run 1 stream vs 8 streams; show the time difference.
- [ ] (Optional) Add a receiver by IP to show the manual fallback.

---

## Honest limitations (good to mention)

- One sender per receiver file at a time (no peer-to-peer chunk swapping yet —
  that would be the "BitTorrent-style" future upgrade).
- No encryption; it is meant for a trusted LAN and test files.
- Whole file is re-hashed at the end, which adds a little time for huge files.
