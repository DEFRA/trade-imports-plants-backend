# trade-imports-plants-backend: design notes

## Build

- `spring-boot-devtools` gives hot reload in the Dockerfile's dev-run stage. It is `optional`, so it never ships to consumers.
- Surefire and Failsafe both run tests with `@{argLine} -javaagent:${org.mockito:mockito-core:jar}`. The `@{argLine}` late-binds JaCoCo's `-javaagent`, which `prepare-agent` sets after the plugin configuration is read. The `dependency-paths` execution of `dependency:properties` sets the Mockito jar's path, so Mockito loads as an agent at start-up instead of attaching itself, which a future JDK will refuse.

### Toolchain

- The Maven wrapper (`mvnw`, `.mvn/wrapper/maven-wrapper.properties`) is the Maven every build runs: CI, the Dockerfile, `docker/dev-run.sh` and the commands in `README.md`. `distributionSha256Sum` is the SHA-256 of the Maven zip `distributionUrl` names, so the wrapper refuses a download that differs. Dependabot's `maven` ecosystem reads only `pom.xml`, so nothing moves the wrapper yet: a Maven upgrade changes `distributionUrl` and `distributionSha256Sum` together, by hand, with `./mvnw wrapper:wrapper -Dmaven=<version> -Dtype=only-script` and the new checksum. The `build-tools` Enforcer execution refuses a Maven older than 3.9.0 and a JDK older than `<java.version>`.
- The Java major is written in three places that cannot read each other: `.java-version`, which CI's `setup-java` and local version managers read; `<java.version>` in `pom.xml`, which Spring Boot turns into the compiler's `release`; and the `amazoncorretto` tag in the Dockerfile, because the CDP build action passes no build arguments. `JavaVersionPinsTest` fails when they name different majors.
- Every Dockerfile stage starts `FROM corretto`, a stage named once from a full `amazoncorretto` tag such as `25.0.5-alpine3.24`. Dependabot's `docker` ecosystem reads only a `FROM` line with a literal tag, so the tag cannot sit in an `ARG`.

### Dependencies

- The service runs on Spring Boot 4.1. Boot manages Jackson 3 (`tools.jackson`), Tomcat 11, Testcontainers 2 and `maven-dependency-plugin`, and the pom overrides none of them. Netty is not on the classpath.
- The `dependency-convergence` Enforcer execution fails the build when two paths bring different versions of one Jackson 2 or Jackson 3 family.
- Each version family takes its version from one property: `mapstruct.version` and `lombok.version`.
- `spring-retry` carries its own version, because Spring Boot 4 no longer manages it. `CommitRetryingMongoTransactionManager` uses it.
- Jackson 2 (`com.fasterxml.jackson`) is still on the compile classpath, through `aws-embedded-metrics` and springdoc, so an old import compiles and silently bypasses Boot's mapper settings. The `noJackson2DataBinding` Checkstyle rule refuses imports from `com.fasterxml.jackson.databind` and `com.fasterxml.jackson.core`. `com.fasterxml.jackson.annotation` is the package Jackson 3 reads too, so it stays allowed. `CapturingEmfEnvironment` is exempt, because the metrics library's `serialize()` still throws Jackson 2's exception.
- `src/lombok.config` sets `lombok.jacksonized.jacksonVersion += 3`, so `@Jacksonized` builders carry Jackson 3's `@JsonPOJOBuilder`. Without it Jackson 3 cannot build `SaveNotificationDto` or `ActorRequest` and saves answer 500. The file sits under `src` because the Dockerfile copies `src` but not the repository root, and builds with `-DskipTests`: a file at the root would pass `verify` and ship a broken image.
- Publish submits the resolved Maven tree to GitHub's dependency graph, so Dependabot alerts cover transitive dependencies.

### Test container images

- Each image an integration test starts is named once, in `src/test/resources/containers/<name>.Dockerfile`, a single `FROM` line Dependabot's `docker` ecosystem moves. Tests read it with `ContainerImages.named("<name>")`, and the `containerImageFromDockerfile` Checkstyle rules refuse an image written in Java: a string passed to a container's constructor, `DockerImageName.parse` or `RemoteDockerImage`, and any string shaped like `owner/name:tag`, `owner/name@sha256:…` or `name:latest`, wherever it is. A bare official image such as `"mongo:7.0"` is not caught by shape, because `host:port` strings look the same. `ContainerImagesTest` fails on a missing tag, on `latest`, and on a tag that is only a major or a major and minor, such as `7.0`, because the image behind it changes with each patch release.
- Mongo runs `7.0.50`, the release the workspace stack runs.
- `compose.yml` runs Floci and Mongo at the releases the workspace stack runs, so Dependabot's `docker-compose` ecosystem moves them with the test images.

## Default profile test

- `DefaultProfileIT` boots the service with no Spring profile, configured only through the variable names CDP sets: `MONGO_URI`, `TRUSTSTORE_CDP_ROOT_CA` and `ENVIRONMENT`, and the cdp-app-config variables the service reads, `NOTIFICATION_TTL_DAYS` and `NOTIFICATION_TTL_EXPIRY_ENABLED`. A cdp-app-config key the service does not read, such as `TRADE_IMPORTS_ADDRESS_BOOK_URL`, is left out. So `application.yml` is what it reads, as on CDP. Every other integration test runs on the `integration-test` profile, which turns Mongo TLS off.
- Its Mongo requires TLS, with a certificate for `localhost` that `LocalhostTlsCertificate` makes with the JDK's `keytool` at test time, so no private key is kept in the repo. The certificate reaches the service as `TRUSTSTORE_CDP_ROOT_CA`, Base64-encoded PEM, as CDP passes its root certificate, so a Mongo client that stopped trusting `TrustStoreConfiguration`'s context fails the test.
- It sets `logging.config` to `logback-integration-test.xml`, as the `integration-test` profile does. Spring Boot configures Logback once for the whole test JVM, from whichever context starts first and until that context closes, so a context on another logging configuration changes the console format the other integration tests read.
- It sets `AWS_EMF_ENVIRONMENT` to `Local`, the EMF environment `EmfMeterRegistryIT` writes to. The EMF library resolves its environment once per JVM and keeps it, so a context that left it to be detected would send every later test's metrics to an agent that is not there.

## MongoDB connection

- AWS IAM authentication comes from the connection string: `mongodb://host:port/database?authMechanism=MONGODB-AWS&authSource=$external`.

## Metrics and dependency calls

- Every metric is a Micrometer meter, and `EmfMeterRegistry` publishes them to CloudWatch as Embedded Metric Format once a minute (`aws.emf.step`). `management.metrics.enable` is the allowlist: a meter whose name is not on it is a no-op.
- `aws.emf.environment` is blank by default, so the EMF library detects the environment: on CDP that is ECS, sending to the platform's `AWS_EMF_AGENT_ENDPOINT`. `Local` writes the EMF documents to stdout.
- MongoDB is the service's one dependency. Every command is timed at the transport by a driver `CommandListener` (`MongoCallRecorder`), published as `external.call.duration` and `external.call.failure`, tagged `dependency` and `operation`, and logged as one line with nested `event.*` fields, which `EcsEventEncoder` writes so CDP's OpenSearch keeps them.
- A MongoDB command counts as a failed call when it errors with anything but a duplicate key, or when its reply reports a `writeConcernError` or a write error other than a duplicate key. A duplicate key is recorded as a success, because the service expects and handles it: a reference number that collides is retried with a new one. Counting it would raise `external.call.failure` while the database is healthy.
- `external.dependency.available` for MongoDB comes from the driver's server checks, which run every 10 seconds whether or not the service makes a call.
- `/health` does not check any dependency. CDP restarts a task whose health check fails, so a dependency outage there would restart every task.

## Dates and times in MongoDB

- MongoDB has no date-only type. Its `Date` is a moment, so storing a calendar date as one means choosing a zone. Spring Data's built-in converter chooses the JVM default zone, so under `Europe/London` in summer `2026-07-21` is stored as `2026-07-20T23:00:00Z`, a day early.
- `LocalDateStringConverters` stores every `LocalDate` as its ISO-8601 string instead. No zone takes part, and `YYYY-MM-DD` strings sort in date order, so sorts and range queries work as string comparisons.
- Moments are `Instant` fields, stored as BSON dates. They need no custom converter.
- The application pins the JVM default zone to UTC, and the images set `TZ=UTC`.
- BSON dates hold milliseconds, so an `Instant` loses any finer precision when stored.

## Testing dates and times

- `PersistedTimestampZoneIT` sets the JVM zone to `Europe/London` and uses summer dates. On a UTC host any zone drift would be zero, so a test there would pass without proving anything.
- Its storage tests read the raw BSON. A round trip through the repository decodes with the zone that encoded it, so it would hide any drift.
- It reads the original zone in `setUp`, after the Spring context has pinned it to UTC, so the restore puts back UTC and not the host zone.
- No document has a typed date-only property yet, so the `LocalDate` converters are proved against a test-only `DateProbe` document.

## JSON serialisation

- `spring.jackson.serialization.fail-on-empty-beans` is `false` because the `Notification` content sub-object has no fields until the plants data model is agreed, and Jackson refuses to serialise a bean with no properties by default. Remove the setting once `Notification` carries fields.
- `spring.jackson.use-jackson2-defaults` keeps Jackson 2's reading and writing defaults for Boot's mapper: text after the JSON body is ignored (`NotificationIT` proves a save still succeeds), a missing primitive reads as its default, and properties keep their declared order. It turns off `detect-parameter-names`, which Spring Boot otherwise sets, so `application.yml` turns it back on. It also turns the empty-bean check back on, which is why `fail-on-empty-beans: false` stays.
- Dates are written as ISO-8601 strings, Spring Boot's default, so the service sets nothing for them. In Jackson 3, `WRITE_DATES_AS_TIMESTAMPS` is a `DateTimeFeature`, which Boot sets as `spring.jackson.datatype.datetime.write-dates-as-timestamps`. The `spring.jackson.serialization.write-dates-as-timestamps` key does not bind, and the application will not start with it. `NotificationIT` proves an `Instant` is written as text.

## Error responses

- `GlobalExceptionHandler` handles only application exceptions. Spring's own exceptions, such as a 404 for an unknown path, keep Spring's responses.
- A request body the parser cannot read answers 400, not 500. The parser message is logged but not returned, because it quotes the submitted value and names internal types.
- A write against a stale concurrency token answers 409 with code `STALE_CONCURRENCY_TOKEN`. The frontend re-reads and retries on that code.

## Notification content and amendments

- `NotificationAggregate` holds identity and metadata at the top, the typed content in its `Notification` sub-object, and the obligation fulfilments as an opaque payload. The backend stores fulfilments as given and never interprets them.
- `submittedAt` is the most recent submission. Submitting from `DRAFT` sets it and submitting from `AMEND` refreshes it. Starting or cancelling an amendment leaves it alone, so cancelling keeps the time of the submission it returns to.
- `submittedNotificationBaseline` and `submittedFulfilmentsBaseline` snapshot the two sub-objects independently. Starting an amendment takes them, cancelling restores from them and clears them, and submitting from `AMEND` clears them. A soft delete from `AMEND` leaves them in place, so a `DELETED` notification can still hold them.
- A repeat soft delete changes nothing and returns the notification, so a repeat call after a lost response does no harm.
- The write endpoints accept an optional `ActorRequest`: save and replace as `actor` in the body, the others as the body itself. Its `id` is logged as `user.id` on the request line, and nothing else reads it. The shared journey frontend sends one to every journey's backend, so accepting it keeps one request shape across journeys.

## Organisation scope

- Trader routes under `/notifications` require `Trade-Imports-Organisation-Id`. The admin routes are exempt, because an admin caller acts across organisations rather than within one.

## Automatic expiry outside prod

Two independent safeguards keep expiry out of prod; both must fail before prod loses a notification:

- Stamping: `expireAt` is set at creation only when `NOTIFICATION_TTL_DAYS` is configured and `ENVIRONMENT` is not `prod`, in any letter case.
- Removal: `NotificationExpiryIndex` creates the Mongo TTL index on `expireAt` only when `NOTIFICATION_TTL_EXPIRY_ENABLED=true`, with no `matchIfMissing`, and refuses in prod.

Both default to off: `NOTIFICATION_TTL_DAYS` unset and `NOTIFICATION_TTL_EXPIRY_ENABLED=false`. An environment opts in by setting both.

`expireAt` counts from `created`, so later edits do not extend it. The window is elapsed time, not wall-clock days: `NOTIFICATION_TTL_DAYS` days are always that many 24-hour periods, even across a clock change. A notification can be removed once its `expireAt` has passed and the TTL index exists. Mongo's TTL monitor runs about once a minute and does not promise when it deletes, so removal starts at `expireAt` and can lag behind it. Without the TTL index, a notification stays even after its `expireAt`. A notification with no `expireAt` is never removed. Removal writes no audit record, because it is not a user action.

- The index is created at startup rather than with `@Indexed(expireAfter)`, because `auto-index-creation` would build an annotated index in every environment, prod included.
- Switching the flag back off does not drop the TTL index.

## Logging

- Every message is fixed text. The field keys of its key-value pairs live in `LogFields`, and `EcsEventEncoder` nests the keys under the prefixes CDP keeps. `tenant.id` comes from `TraderOrganisationHeaderFilter` through the MDC, and `NamedValuesText` writes the text of `tenant.message`.
- A call recorded by `ExternalCallRecorder` writes a failure's `error.type` and `error.message` as key-value pairs. Any other failed call or unexpected error is logged with its throwable, and the encoder writes the flat `error.type`, `error.message` and `error.stack_trace` from it.
- The build writes every line the tests log to `target/ecs-logs/`, and `.github/scripts` runs them through `@defra/cdp-log-pipeline` in the `Log check` job, after the `build` job's Maven run, so a field CDP would drop fails that job.
- The field choice for every service is in the workspace's `docs/best-practices/logging.md`.
