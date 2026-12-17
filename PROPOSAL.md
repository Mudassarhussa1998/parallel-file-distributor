# Semester Project Proposal

**Project title:** Parallel File Distributor — LAN File Sharing with Parallel Chunked Transfer

**Course:** Parallel and Distributed Computing Lab (CS426L) — Section VII-B
**Instructor:** Dr. Saeed Akbar
**Student:** Mudassar Hussain (233000)
**Repository:** https://github.com/Mudassarhussa1998/parallel-file-distributor

---

## 1. Problem Statement
Moving a large file from one PC to several others on the same network is slow when
done one connection at a time, and copying by USB is manual and repetitive. This
project builds a desktop tool that sends a file from one PC to one or more
receiving PCs over the local network, using **multiple parallel connections** to
speed up the transfer, and reassembles the file on each receiver with an
integrity check.

## 2. Objectives
- Send a file from a **sender** PC to one or more **receiver** PCs over a LAN.
- Split the file into chunks and transfer them over **several parallel TCP streams**.
- **Reassemble** the file correctly on each receiver and **verify** it with a checksum.
- Let the sender **discover receivers automatically**, with a manual-IP fallback.
- **Measure speedup** as the number of parallel streams increases.

## 3. Scope
**In scope:** one sender to many receivers, parallel chunked transfer, auto-discovery,
progress display, SHA-256 verification, and a speedup study.
**Out of scope:** encryption, internet (WAN) transfer, and peer-to-peer chunk
swapping between receivers (noted as a possible future extension).

## 4. PDC Concepts Applied
| Concept | Where it is used | Related Lab |
|---|---|---|
| Threads, concurrent server | parallel streams, per-connection handlers | Lab 3, 5, 10 |
| Socket programming, client–server | all transfer code | Lab 10 |
| Shared work queue / load balancing | chunk queue feeding the streams | Lab 7, 11 |
| Reassembly (merge/reduce style) | positional writes to the output file | Lab 12 |
| Speedup, efficiency, Amdahl's Law | stream-count experiment | Lab 12 |

## 5. Methodology / Architecture
1. **Discovery:** the sender UDP-broadcasts a request; each receiver replies with its
   name and port (auto-discovery). Manual add-by-IP is the fallback.
2. **Metadata:** the sender sends the file name, size, chunk size, chunk count and a
   SHA-256 hash on a control connection.
3. **Parallel transfer:** all chunk indices go into a shared queue; *N* worker threads
   each open their own socket and keep sending the next chunk until the queue empties.
4. **Reassembly:** the receiver pre-sizes the file and writes each chunk directly at
   `index × chunkSize`, so out-of-order chunks still land correctly, with no locking.
5. **Verification:** the receiver re-hashes the file and reports whether it matches.

## 6. Tools
Java (JDK), Java Swing for the two GUI apps, TCP sockets and UDP for networking.
No external libraries. Runs on Windows; tested across PCs on the same WiFi.

## 7. Expected Outcomes
- A working sender and receiver application with live progress bars.
- Correct, verified file delivery to multiple PCs at once.
- A **speedup table and graph** (1, 2, 4, 8 streams) with discussion against
  Amdahl's Law — including the finding that speedup plateaus once **network
  bandwidth**, not CPU, becomes the limit.

## 8. Deliverables
Source code (on GitHub), build/run scripts, a short report with the speedup
results, and a live demonstration with viva.

## 9. Tentative Plan
- **Week 1:** single-file transfer between two PCs (basic sockets).
- **Week 2:** concurrent/multi-receiver server + auto-discovery.
- **Week 3:** parallel chunked transfer + reassembly + checksum.
- **Week 4:** speedup experiments, report, and demo preparation.
