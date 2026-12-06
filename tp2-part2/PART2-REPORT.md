# Project 2, Part 2 — Evaluation report

- **Evaluation date:** 6 December 2026 (UTC)
- **Requirements source:** TP2 2026–27 Part 2 assignment PDF (not included in this repository submission)
- **Commit point:** Part 2 implementation and report are in commits `78f5a6a` and `2a87418`.
- **Status:** Measurements are complete. All evaluation resource groups were deleted after testing on 6 December 2026;

## Introduction and deployment

Part 2 moves auction data from Cosmos DB to MongoDB, search from Azure AI Search to MongoDB Search (`mongot`), and periodic work from timer functions to Kubernetes CronJobs. It aims to reduce application dependence on Azure-specific services while accepting responsibility for the database, search process, cache, storage and cluster operations.

| Component | Part 2 | Project 1 comparison deployment |
|---|---|---|
| Application | Two replicas on AKS, Belgium Central; Kubernetes 1.36; two `Standard_B2als_v2` nodes | Azure Functions on Linux Basic B1, Belgium Central, `always_on=true` |
| Database | One MongoDB replica-set member; 8-GiB persistent volume | Cosmos DB Free Tier |
| Search | `mongot` with an ephemeral index volume | Azure AI Search Basic, one replica and partition |
| Cache / media | Redis in the cluster; shared 1-GiB media volume | Managed Redis `Balanced_B0`; Blob Storage |
| Registry | Azure Container Registry Basic, Germany West Central | — |

Azure denied the Project 1 Y1 Consumption plan quota, so the B1 app is a fallback, not an equivalent Consumption baseline. It cannot represent Consumption cold starts or scaling. The same client location and the same supplied Artillery scripts were used against each deployment. Part 2 requests used `http://9.160.153.6/rest`; Project 1 used its HTTPS Functions endpoint.

## Evaluation

The required [`workload1-fun.yml`](./workloads/cc-proj-test-lab3/workload1-fun.yml) and [`search-fun.yml`](./workloads/cc-proj-test-lab5/search-fun.yml) were run against both deployments. Percentiles below are milliseconds. Per-endpoint percentiles include responses of any HTTP status; timed-out requests have no latency sample.

Raw Artillery result files are retained locally but excluded from the repository; the required workload scripts and measured summaries are included here.

### Mixed workload

At 250 virtual users, Part 2 ran for 2m12s and produced 6,156 requests: 6,059 HTTP 200, 15 HTTP 403, 82 HTTP 409, and no failed virtual users. The 403s were bid rejections during concurrent/stale bid state; the 409s were duplicate-media-content responses. Overall latency was 48.9 / 89.1 / 159.2 ms (median / p95 / p99).

The Project 1 B1 fallback ran for about 2m10s and produced 1,905 requests: 1,727 HTTP 200, two HTTP 403, and 176 socket timeouts. Only 74 of 250 virtual users completed. Its response-only percentiles were 854.2 / 6,838 / 8,692.8 ms; these exclude all timed-out requests and therefore understate the observed tail.

| Endpoint | Project 1 B1: median / p95 / p99 (errors) | Part 2 AKS: median / p95 / p99 (errors) |
|---|---:|---:|
| POST authentication | 3,534.1 / 8,186.6 / 9,416.8 (46 timeouts) | 45.2 / 85.6 / 165.7 (0) |
| GET popular | 3,328.3 / 7,260.8 / 8,186.6 (65 timeouts) | 53 / 108.9 / 267.8 (0) |
| GET recent | 3,984.7 / 7,709.8 / 9,230.4 (12 timeouts) | 51.9 / 92.8 / 138.4 (0) |
| GET media | 219.2 / 788.5 / 1,224.4 (0) | 53 / 77.5 / 130.3 (0) |
| GET auction | 820.7 / 6,064.7 / 7,260.8 (6 timeouts) | 40 / 67.4 / 115.6 (0) |
| GET questions | 507.8 / 4,492.8 / 6,702.6 (3 timeouts) | 40 / 57.4 / 108.9 (0) |
| GET user auctions | 1,176.4 / 6,064.7 / 6,187.2 (1 timeout) | 43.4 / 64.7 / 125.2 (0) |
| GET bids | 1,274.3 / 7,709.8 / 8,186.6 (0) | 44.3 / 63.4 / 74.4 (0) |
| POST bid | 1,224.4 / 7,117 / 8,520.7 (23 timeouts, 2 HTTP 403) | 67.4 / 108.9 / 206.5 (15 HTTP 403) |
| POST question | 1,755 / 5,378.9 / 5,378.9 (2 timeouts) | 44.3 / 61 / 85.6 (0) |
| POST media | 237.5 / 742.6 / 1,085.9 (0) | 89.1 / 120.3 / 135.7 (82 HTTP 409) |
| GET search | 2,671 / 9,416.8 / 9,416.8 (2 timeouts) | 53 / 100.5 / 135.7 (0) |
| GET about-to-close | 3,752.7 / 5,711.5 / 5,711.5 (4 timeouts) | 53 / 130.3 / 153 (0) |
| POST auction | 2,276.1 / 9,047.6 / 9,047.6 (12 timeouts) | 63.4 / 98.5 / 149.9 (0) |
| POST reply | 1,978.7 / 1,978.7 / 1,978.7 (0) | 45.2 / 56.3 / 56.3 (0) |

### Search workload and freshness

`search-fun.yml` returned 610/610 HTTP 200 responses with no failed virtual users on each deployment. Project 1 latency was 67.4 / 252.2 / 459.5 ms; Part 2 was 48.9 / 102.5 / 278.7 ms (median / p95 / p99).

New-auction freshness was measured from the successful create response until search returned the auction ID. Part 2 found it in **665 ms**. Project 1 found it in **79.77 seconds** in the successful trial; a separate trial did not find it within 60 seconds. The Project 1 Cosmos indexer is configured on a five-minute schedule, so this one-trial result is schedule-dependent and not a stable latency guarantee.

### Data correctness, recovery and scheduled work

- **MongoDB persistence/restart:** After pod recreation, the 8-GiB PVC retained 382 auction documents. The initial recreation did not elect a primary because the persisted replica-set config used a short pod hostname. The manifest was corrected to use the stable Kubernetes FQDN; a later recreation elected a primary with the same document count. Mongot then completed an initial sync of the 382 documents in 1.95 seconds.
- **Search outage:** With `mongot` scaled to zero, search returned HTTP 503 in 2.14 seconds. A MongoDB-backed bid-list request still returned HTTP 200 in 340 ms. After `mongot` was restored, search returned HTTP 200 in 356 ms.
- **CronJobs:** Both one-minute CronJobs had 12 consecutive successful runs after MongoDB recovery (03:19–03:30 UTC). Each also had two failed runs during the no-primary interval. Thus, per-period execution was observed after recovery, but not during the database outage.
- **Unknown/duplicate IDs:** An unknown auction read returned HTTP 404; creating an already-existing user ID returned HTTP 409.
- **Concurrent bids:** Two simultaneous bids of the same value returned HTTP 200 and 403. The auction recorded exactly one bid and its winner matched the accepted bidder.
- **Resource usage:** `kubectl top` samples before load were MongoDB 271 MiB, mongot 286 MiB and app pods 162/132 MiB. During bid seeding they were 140/321/201/186 MiB. During the search workload at 02:56 UTC: MongoDB 309 MiB / 187m CPU, mongot 341 MiB / 41m CPU, and app pods 209/211 MiB / 29/32m CPU. These are point-in-time samples, not peaks.
- **Build:** Part 2 Maven package completed successfully: 41 tests, zero failures/errors, one skipped MongoDB integration test (gated by `MONGODB_INTEGRATION_TESTS=true`). The Project 1 Functions fallback also built successfully: 26 tests, zero failures/errors/skips.

The test exposed two recovery issues and the manifests were updated: MongoDB and mongot now use the stable MongoDB pod FQDN, and mongot Kubernetes probes use TCP because its HTTP health listener binds only to loopback. The app code itself was not changed during these evaluation fixes.

### Cost and break-even estimate

All figures are **USD retail estimates**, not invoice-confirmed charges; 730 hours/month is assumed. The Azure Retail Prices API for Belgium Central listed `Standard_B2als_v2` Linux at $0.0524/hour per node and Azure AI Search Basic at $0.101/hour per search unit. The registry’s Basic unit is $0.1666/day. Cosmos DB is Free Tier while within its allowance; Managed Redis `Balanced_B0` is estimated at $0.019/hour.

| Configuration | Estimated cost |
|---|---:|
| Part 2 AKS running: two nodes, registry, load balancer/IP, disks and volumes | ~$0.1416/hour; ~$103.36/month |
| Part 2 AKS stopped/deallocated, retaining billable storage/network/registry resources | ~$40.29/month; application unavailable |
| Project 1 Azure AI Search Basic, one unit | $0.101/hour; ~$73.73/month |
| Project 1 Managed Redis `Balanced_B0` | $0.019/hour; ~$13.87/month |
| Project 1 Cosmos DB Free Tier | $0 while within allowance |
| Actual Project 1 comparison host, Linux B1 | ~$0.01802/hour; ~$13.15/month (retail estimate, not an invoice) |

For the assignment’s Consumption-plan comparison, the fixed Project 1 Search + Redis + Cosmos estimate is ~$87.60/month, versus ~$103.36/month for running Part 2, a ~$15.76/month difference before request charges. Assuming an unmeasured **0.15 GB-second/request**, $0.20 per million executions and $0.000016 per GB-second, the estimated break-even is about **2.3 requests/second without free grants** or **3.3 requests/second with the typical Consumption grants**. This model is not derived from the B1 benchmark deployment. When AKS is stopped it is cheaper even at zero load, but it cannot serve requests. Estimates exclude variable egress, monitoring, transactions and actual billing adjustments.

## Discussion and conclusion

Part 2 met the tested functional goals: a new auction was searchable in under a second, data survived MongoDB pod recreation, concurrent bids left one accepted winner, and search degraded independently when mongot was unavailable. The observed Part 2 workload percentiles were lower than those of the Project 1 fallback, but the B1 fallback had extensive timeouts and is not equivalent to the intended Consumption plan; these runs do not establish a controlled hosting-only performance advantage.

The MongoDB deployment is a single member. A persistent volume protects against pod replacement, not disk or region loss; no backup/restore test was performed. MongoDB itself has no authentication enabled in the manifest (the mongot search-coordinator account is separate), and the deployment has no replica redundancy. During the initial recovery incident, MongoDB lacked a primary until the replica-set address was corrected. Part 2 still relies on Azure AKS, disks/file storage, networking and the registry; portability would require equivalent Kubernetes, storage, load-balancing and registry services in another cloud.

**AI tools:** Copilot SDK in VS Code assisted with configuration, debugging, test execution and this report. Changes and conclusions were checked against Maven output, live HTTP responses, Artillery results, Kubernetes job/pod evidence and Azure resource/pricing data.

**Conclusion:** The Part 2 deployment and required workloads were evaluated, and the reported recovery issues were corrected in the Kubernetes manifests. More time should be spent on MongoDB backups/authentication and multi-member recovery, repeat freshness trials, and a Consumption-plan comparison. All evaluation resources were deleted after testing; Azure CLI verification returned zero resource groups and zero resources.
