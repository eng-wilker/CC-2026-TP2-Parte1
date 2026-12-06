# Cloud Computing Project 2 — Part 2

Part 2 moves the application's database and search into the cluster: MongoDB
replaces Cosmos DB, MongoDB Search (`mongot`) replaces Azure AI Search, and a
key-protected HTTP maintenance endpoint replaces the timer binding. Part 1 and
its report remain in `tp2-part1/`.

**Status:** Java migration and both maintenance endpoints/CronJobs are
implemented and evaluated. The copied Part 1 source contains only one timer:
`auction-cache-refresh`, every minute. At the requester's direction, Part 2
adds a second operation to close expired auctions; it runs every minute as a
chosen schedule because the missing original timer's operation and schedule
were not present in the copied source. See `VALIDATION.md`.

## What changed

- The data layer uses the synchronous MongoDB Java driver and POJO codecs.
  IDs are MongoDB `_id` values; unknown IDs return 404 and duplicate IDs 409.
- Auction versions are stored as ETags. Bid persistence uses one conditional
  MongoDB replacement that checks the current version, open status, end time
  against MongoDB's `$$NOW`, minimum price, and current winning bid.
- Auction search uses `$search` on the `lab5-auctions` index over `title` and
  `description`; ranked IDs are then hydrated through the existing Redis
  object cache. Search operations have a short server-side deadline and map
  MongoDB/Search errors to 503 without disabling other routes.
- MongoDB is a one-member replica set in a StatefulSet with an 8 GiB
  persistent volume and a headless, cluster-only Service. `mongot` is a
  cluster-only Deployment. The bootstrap creates the replica set, the
  `searchCoordinator` user, the `auctions` collection, and the search index.
- `/rest/maintenance/auction-cache-refresh` accepts POST only when it carries
  the configured `X-Maintenance-Key`. The current CronJob calls it once per
  minute. `AzureWebJobsStorage` and the timer trigger are removed.
- `/rest/maintenance/expired-auction-close` uses the same key and closes
  expired open auctions using a MongoDB-server-time/ETag conditional update.
  Concurrently changed auctions are skipped and picked up on a later run.
  Its CronJob also runs once per minute (a new schedule chosen for Part 2).
- Redis and `/data/media` retain the Part 1 cluster configuration.

## Build and tests

Use JDK 21 and Maven 3.9 or later:

```sh
mvn -f functions/pom.xml clean test
docker build -t cc-tp2-part2:local functions
```

The local Java suite checks the shared cache behavior, maintenance-key gate,
search-outage status, and bid-operation retry behavior. The test log includes
expected SEVERE records from existing media tests that deliberately exercise
missing/corrupt files; those are not test failures.

## Recreate the Kubernetes setup

The script expects an existing cluster/context and an image already available
to Kubernetes. Confirm the context before running it; it does not create Azure
resources.

```powershell
kubectl config current-context
.\scripts\prepare-cluster.ps1 -Image <registry/image:tag-or-digest> `
  -ExpectedContext <confirmed-context>
```

The script creates random local-only credentials in ignored `cluster.env`,
derives ignored env files, applies the Secrets and manifests, initializes the
replica set/user/index, and waits for deployments. It does not write
credentials to the repository or image. Keep the env files private. The
MongoDB application connection is cluster-internal and unauthenticated; the
separate `mongotUser` password is held in a Kubernetes Secret and mounted only
in the `mongot` and MongoDB pods.

After the setup, load or recreate the Part 1 lab 5 dataset using the included
workloads (do not run a cleanup against a shared Project 1 database):

```sh
cd workloads/cc-proj-test-lab5
npm ci
artillery run -t http://<application-service>/rest create-users-fun.yml
artillery run -t http://<application-service>/rest create-auctions-fun.yml
artillery run -t http://<application-service>/rest create-bids-fun.yml
artillery run -t http://<application-service>/rest search-fun.yml
```

The MongoDB PVC is the durable source of database data. `mongot` index files
are derived and use ephemeral storage; after a `mongot` restart, wait for
re-indexing and record the time until a newly created auction is searchable.

## Evaluation report

See `PART2-REPORT.md` for the assignment-based evaluation, including Project 1
and Part 2 workload comparisons, search freshness, MongoDB/`mongot`/application
memory samples, persistence and recovery checks, CronJob evidence, cost
estimates and limitations. `VALIDATION.md` summarizes local and live-cluster
verification. The assignment PDF and generated Artillery result files are not
included; workload scripts and the measured report are.

The evaluation used an AKS cluster in Belgium Central and a separate Project 1
Functions comparison deployment. Azure denied the Y1 Consumption plan quota,
so Project 1 used Linux Basic B1 with `always_on=true`; see the report for the
resulting comparison limitations. These Azure resources remain deployed at
the requester's direction and may continue accruing charges.
