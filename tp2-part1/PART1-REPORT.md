# TP2 Part 1 — Cloud measurement report

- **Test date:** 2026-12-06 (UTC)
- **Deployment region:** Belgium Central; private ACR in Germany West Central
- **Group:** TP2 membership was not recorded in this workspace
- **Project 1 source:** Part 4, commit `b193bf1`
- **Part 1 code commit:** Not created; this report-only commit does not include the Part 1 implementation.
**Image tested:** `cc26tp2run2acr.azurecr.io/tp2-part1:run2`, digest `sha256:7490b83762c5c57621b735888fe1fe8c8487a4c561a63f972d6081dc2ed040ab`

## Summary and scope

The Part 4 Functions application was packaged and run in Azure Container Apps (ACA) and in a two-node AKS cluster. AKS passed the cross-replica media checks, observed timer singleton checks, and Redis restart test. Its B-series nodes retained more CPU credits than they started with. Three alternating mixed-workload and search-only runs were completed against ACA and AKS; an additional 15-minute quiet-period probe was run once against each.

The Project 1 comparison below uses the measured results in the saved Project 1 Part 3 and Part 4 reports. TP2 Part 1 results are measured in the current runs; the Project 1 results are reported measurements from those earlier tests. ACA is the same TP2 image, not Project 1, so ACA-versus-AKS figures remain supplemental. The Project 1 comparisons are descriptive rather than controlled because the test profiles, regions, deployment configurations, and data differ.

## Introduction and design

TP2 Part 1 moves the Part 4 Azure Functions application into containers and AKS. Redis moves from Azure Managed Redis to an in-cluster, non-persistent Redis pod; media moves from Blob storage to an Azure Files RWX volume. Cosmos DB, Azure AI Search, and timer storage remain Azure dependencies. Redis retains the `10000`/TLS-on defaults and uses `6379`/TLS-off in AKS. The media implementation uses `/data/media`, refuses invalid IDs, does not create the directory, and atomically publishes files.

| Component | Tested configuration |
|---|---|
| AKS | Free control plane; two `Standard_B2als_v2` nodes; 32-GiB Premium SSD OS disks |
| Functions | Two replicas on separate nodes; requests 250m CPU/768 MiB; limits 1 CPU/1536 MiB |
| Redis | One internal pod; 128-MiB cache, `allkeys-lru`, no persistence; requests 100m/128 MiB, limits 500m/256 MiB |
| Media | 1-GiB ReadWriteMany Azure Files share, mounted at `/data/media` |
| ACA comparison target | Same TP2 image; one replica, 0.5 CPU/1 GiB |
| Shared services | Cosmos DB Free Tier, Azure AI Search Basic, and timer storage in Belgium Central |

The local Maven package completed with 36 tests passing and no failures. The image was built locally and pushed to private Basic ACR; ACR admin access was disabled.

## Evaluation method and results

Artillery 2.0.34 / Node.js 22.20 on Linux ran both provided workloads from the same client. Each workload used a 10-second warm-up, a 120-second test phase, and a 10-second HTTP timeout. Three repetitions alternated the ACA/AKS order. Each mixed run created 250 virtual users; each search-only run created 610. The seeded dataset had 100 users, 300 auctions, 1,500 bids, and 41 images.

The mixed workload mutates shared auction data; state was not reset between runs. ACA and AKS also share Cosmos, Search, and timer storage, so background timers and changing data are possible confounders. The targets differ in replica count, resource allocation, Redis/media implementation, and HTTPS versus HTTP. These runs cannot isolate the effect of any single component.

### Mixed workload

| Target | VUs created / completed / failed | HTTP 200 | HTTP 403 | HTTP 409 | Socket timeouts | HTTP 429 / 5xx |
|---|---:|---:|---:|---:|---:|---|
| ACA (supplemental) | 750 / 382 / 368 | 8,402 | 43 | 141 | 368 | None recorded |
| AKS | 750 / 750 / 0 | 16,061 | 13 | 205 | 0 | None recorded |

The 409 responses are duplicate-media conflicts from the workload and are expected. The 403 responses were concentrated on bid POSTs but were not independently classified, so they are not labelled expected. ACA’s 368 failed VUs (49.1%) all reported `ERR_SOCKET_TIMEOUT`. Its single 0.5-CPU/1-GiB replica may be a constraint, but the available evidence does not establish the cause. Socket timeouts do not contribute a response-latency sample.

### Per-endpoint latency and non-200/error counts

Each latency cell is `p50 / p95 / p99` in milliseconds, calculated as the median of the three run-level percentile values. Percentiles include received HTTP responses regardless of status, including 403/409; timed-out requests have no response sample. ACA values are therefore censored by its socket timeouts and may understate its tail latency. `—` means no non-200 status or client error was recorded for that endpoint.

| Endpoint | ACA p50/p95/p99 | ACA non-200/errors | AKS p50/p95/p99 | AKS non-200/errors |
|---|---:|---|---:|---|
| `GET /auction/any/popular` | 2618 / 6312 / 8521 | timeout 131 | 50 / 66 / 95 | — |
| `GET /auction/any/recent` | 3012 / 5712 / 8352 | timeout 6 | 49 / 62 / 74 | — |
| `GET /auction/any/about-to-close` | 2566 / 4867 / 5379 | timeout 10 | 51 / 63 / 74 | — |
| `GET /auction/search` (mixed) | 3534 / 8352 / 8352 | timeout 33 | 56 / 97 / 109 | — |
| `GET /user/*/auctions` | 2101 / 6570 / 7866 | timeout 4 | 46 / 55 / 63 | — |
| `GET /auction/*` | 983 / 4771 / 7557 | timeout 3 | 39 / 43 / 52 | — |
| `GET /auction/*/bid` | 478 / 4231 / 7117 | timeout 6 | 45 / 52 / 67 | — |
| `GET /auction/*/question` | 400 / 4771 / 7710 | timeout 9 | 44 / 52 / 72 | — |
| `GET /media` | 284 / 498 / 699 | — | 49 / 59 / 65 | — |
| `POST /user/auth` | 2276 / 6976 / 9230 | timeout 25 | 47 / 54 / 81 | — |
| `POST /auction` | 4965 / 8868 / 9230 | timeout 33 | 63 / 86 / 97 | — |
| `POST /auction/*/bid` | 3606 / 8868 / 9607 | timeout 106; 403 × 43 | 78 / 105 / 150 | 403 × 13 |
| `POST /auction/*/question` | 1901 / 6838 / 7117 | timeout 1 | 45 / 50 / 51 | — |
| `POST /auction/*/question/*/reply` | 1002 / 3198 / 4867 | timeout 1 | 46 / 52 / 55 | — |
| `POST /media` | 284 / 400 / 400 | 409 × 141 | 87 / 120 / 125 | 409 × 205 |

### Search-only workload

Each target completed 1,830 virtual users across the three repetitions, with 610 HTTP 200 responses per run and no failed VUs.

| Target | `GET /auction/search` p50 / p95 / p99 (ms) |
|---|---:|
| ACA (supplemental) | 58.6 / 83.9 / 100.5 |
| AKS | 47.9 / 71.5 / 83.9 |

These search-only values compare ACA and AKS; the Project 1 reference comparison follows below.

## Comparison with Project 1 measurements

The reference values below are taken from the saved Project 1 Part 3 and Part 4 reports in the local workspace; those source reports are not included in this report-only commit. Part 3 includes measurements before and after Redis caching; Part 4 includes the Cosmos `CONTAINS` baseline and Azure AI Search results at 600 auctions. For each percentile, the descriptive difference is `(Project 1 − TP2 AKS) / Project 1`; positive values mean the recorded TP2 AKS latency was lower.

| Listing endpoint | Project 1 before Redis p50/p95/p99 (ms) | Project 1 with Redis p50/p95/p99 (ms) | TP2 Part 1 AKS p50/p95/p99 (ms) | TP2 AKS lower vs Project 1 with Redis |
|---|---:|---:|---:|---:|
| Popular auctions | 685.5 / 2,143.5 / 4,065.2 | 108.9 / 183.1 / 247.2 | 50 / 66 / 95 | 54.1% / 64.0% / 61.6% |
| Recent auctions | 450.4 / 1,525.7 / 2,566.3 | 108.9 / 162.4 / 247.2 | 49 / 62 / 74 | 55.0% / 61.8% / 70.1% |
| About-to-close auctions | 424.2 / 1,465.9 / 1,901.1 | 106.7 / 127.8 / 133.0 | 51 / 63 / 74 | 52.2% / 50.7% / 44.4% |

| Search implementation / target | Project 1 p50/p95/p99 (ms) | Project 1 test volume | TP2 Part 1 AKS p50/p95/p99 (ms) | TP2 AKS lower vs Project 1 |
|---|---:|---:|---:|---:|
| Cosmos `CONTAINS`, 600 auctions | 347.3 / 391.6 / 391.6 | 60 requests; one run | 47.9 / 71.5 / 83.9 | 86.2% / 81.7% / 78.6% |
| Azure AI Search, 600 auctions | 376.2 / 415.8 / 424.2 | 60 requests/run; median of 3 runs | 47.9 / 71.5 / 83.9 | 87.3% / 82.8% / 80.2% |

Project 1 Part 3 used one new virtual user per second for 120 seconds after a 10-second warm-up. Part 4 used one new virtual user per second for 60 seconds with no warm-up. TP2 Part 1's mixed workload used 250 VUs per run; its search-only workload used 610 VUs per run, with three runs per target. Project 1 Part 3's Functions/Redis were in Germany West Central/Austria East; Part 4's Functions/Search were in Germany West Central/Norway East. TP2 ran in Belgium Central. Dataset state, cache conditions, network path, and deployment resources also differ. Therefore, the percentages describe the recorded results only; they do not establish that the TP2 deployment caused the latency differences. The Project 1 values are measured results recorded in the source reports, not estimates.

## Assignment-specific checks

| Check | Result |
|---|---|
| Cross-replica media | **PASS.** Both replicas read files written through the other. Eight simultaneous duplicate uploads returned 1×200 and 7×409. Invalid and missing IDs returned 400 and 404. All 41 supplied images were seeded into the Azure Files share. |
| Timer singleton | **PASS for the observed window.** Nine unique `auction-cache-refresh` invocations started and completed, one per minute from 00:03 to 00:11 UTC, all logged by one pod while two application replicas were ready. This is evidence for those periods, not a universal exactly-once guarantee. |
| Redis restart during load | **PASS for this run.** Redis pod UID changed after deletion/recreation; a proof key present before restart was absent after. The concurrent mixed workload completed 250/250 VUs: 5,549 HTTP 200, 74 expected media 409, 9 unclassified 403, zero failed VUs and no socket timeouts. The version endpoint returned 200 after recovery; captured app logs showed no exception/error lines. |
| First request after quiet | After 900 seconds with no external client traffic, `GET /rest/ctrl/version` returned 200 on both targets. ACA: 364.0 ms first, 91.3 ms immediate repeat. AKS: 184.4 ms first, 41.7 ms immediate repeat. One repetition only. Background timers continued, so this is not evidence of a true cold start; ACA was configured with one minimum replica. |
| Node CPU credits | Azure Monitor one-minute Average samples over 00:06–01:16 UTC: see the per-node table below. Credits increased on both nodes; no credit exhaustion was observed. |

| AKS node / VMSS instance | CPU credit remaining: start / minimum / end | CPU percentage: minimum–maximum 1-min average | Samples |
|---|---:|---:|---:|
| `aks-nodepool1-42845468-vmss000000` / 0 | 90.42 / 90.42 / 118.12 | 6.62%–24.94% | 70 |
| `aks-nodepool1-42845468-vmss000001` / 1 | 90.55 / 90.55 / 118.93 | 5.63%–23.07% | 71 |

## Cost estimate and conclusion

Prices are illustrative USD estimates from the Azure Retail Prices API, checked 2026-12-06; they are not an Azure bill. The model uses 730 hours/month, the AKS Free tier, two Linux `Standard_B2als_v2` VMs at $0.0432/hour each, two Premium SSD P4 OS disks at $5.807138/month each, one estimated Standard Load Balancer rule at $0.025/hour, two estimated public IPs at $0.0036/hour each, an estimated $0.10/month 1-GiB Azure Files share, and Basic ACR at $0.1666/day in Germany West Central. Load-balancer, IP, Azure Files transaction, logging, and data-transfer charges are not billing-confirmed and are excluded where not represented by these estimates.

| Configuration | Estimated cost |
|---|---:|
| AKS running, including ACR | **$0.1416/hour; $103.36 per 730-hour month** |
| AKS stopped/deallocated, retained disks/network/files/ACR | **$40.29/month** |
| Project 1 Managed Redis Balanced_B0 | **$0.019/hour; $13.87/month** |
| Project 1 Functions Consumption Y1 | **$0.20/million executions + $0.000016/GB-second**, before free grants |

The Cosmos DB Free Tier, Search Basic, and timer storage remain shared Azure dependencies and are excluded from the replacement comparison. Actual subscription charges were not available from the billing query. The stopped estimate is retained-resource cost, not a serving configuration.

For an illustrative Function request using 1.5 GB for 100 ms (`0.15 GB-second/request`), the estimated running-cluster break-even is about **13.1 requests/second without free grants** and **14.1 requests/second with the 1-million-execution / 400,000-GB-second monthly grants**. This workload cost is assumed, not measured; no Project 1 execution billing or per-request GB-seconds were available. The threshold is economic only and is not a measured capacity guarantee.

The measured AKS runs completed without socket timeouts and retained CPU credits; the ACA mixed run did not complete reliably at its tested single-replica size. The cloud media, timer, and Redis checks passed for the observed tests. The saved Project 1 reports provide measured reference values for the comparisons above, while the TP2-versus-Project 1 differences remain descriptive rather than controlled. Group authorship and the Part 1 implementation/submission commit still need confirmation. The Part 1 evaluation did not change Part 2 source files.

### Evidence retained locally

- Artillery run manifests, JSONs, percentiles, and counters: `results/load/`
- Quiet-period measurements: `results/quiet.csv`
- CPU metrics: `results/cpu/`
- Cross-replica media proof: `results/media-check-aks.json`
- AKS timer logs: `results/aks-timers.log`
- Redis restart proof and workload output: `results/redis-restart-evidence.log`, `results/redis-restart-aks.json`, and `results/redis-restart-artillery.log`

The raw `results/` directory is ignored by Git. Do not commit generated credentials or private app settings.
