# 30. Apache Kafka as the message broker

- **Status:** Accepted
- **Date:** 2026-12-13

## Context

Other parts of a payment system react to transfers: notifications, anti-fraud, accounting,
analytics. Calling each of them inside the transfer would make the transfer slow and make it fail
whenever any of them is down. The wallet should instead publish what happened as events, and let
each interested part consume them on its own (step 16).

That needs a message broker. The two usual choices are Apache Kafka and RabbitMQ.

## Decision

- **Apache Kafka 4.4**, the official `apache/kafka` image, in **KRaft** mode (no ZooKeeper),
  a single node in Docker Compose (`wallet-kafka`) and in the tests (Testcontainers
  `KafkaContainer`, same image, `@ServiceConnection`).
- Client: Spring for Apache Kafka through `spring-boot-starter-kafka` (`KafkaTemplate`,
  `@KafkaListener`).
- **Topic** `wallet.transfer-events`, 3 partitions, declared by the application (`NewTopic` bean).
  Automatic topic creation is off on the broker, so a typo cannot create a new topic.
- **Message key** = the transfer id. Kafka keeps order only within a partition, and the key picks
  the partition, so `transfer.completed` always arrives before `transfer.reversed` of the same
  transfer. (Keying by the payer's account was considered first and dropped: the order that
  matters is per transfer.)
- **Payload:** JSON (string serializer); event id and type travel as headers (`event-id`,
  `event-type`). The event type carries its version (`transfer.completed.v1`).
- **Producer:** `acks=all` and idempotence on (the defaults since Kafka 3, kept explicit);
  `max.block.ms`, `request.timeout.ms` 5 s and `delivery.timeout.ms` 10 s, so a send fails fast
  while the broker is down. The event waits in the outbox meanwhile (ADR 31).
- Spring Kafka's default producer listener is replaced by a silent one: it logged every failed
  record with its payload at ERROR. Callers handle failures and log one line.
- Two listeners in Compose: `kafka:29092` for containers, `localhost:9092` for the API run from
  the IDE (`KAFKA_BOOTSTRAP_SERVERS`, default `localhost:9092`).

## Alternatives considered

- **RabbitMQ:** simpler to start with and a good fit for work queues and routing. But a message
  is gone once consumed: a new consumer (say, anti-fraud added next year) cannot replay past
  transfers. Kafka keeps a log that each consumer group reads at its own pace, which matches
  "events that happened". Kafka is also what Brazilian fintechs and banks use most.
- **Kafka with ZooKeeper:** removed in Kafka 4.0; KRaft is the only mode now.
- **Redpanda** (Kafka API, single binary): lighter, but the official Apache image keeps the
  setup closest to what the project would meet in production.
- **Avro or Protobuf with a Schema Registry:** stronger contracts across teams, but one more
  service. Versioned JSON is enough while one application produces and consumes.
- **No broker, `@TransactionalEventListener` / in-memory events:** lost on a crash and invisible
  to any other service.

## Consequences

- One more container to run locally and in CI (Testcontainers starts it once for the suite).
- Topics use one replica because there is one broker. A production cluster would use 3 replicas
  with `min.insync.replicas=2`; with `acks=all` an acknowledged event then survives a broker loss.
- Three partitions allow up to three consumers of one group to work in parallel; raising it later
  changes which partition a key goes to, so it should be sized before production.
- The topic is plain JSON: consumers must tolerate fields they do not know, and incompatible
  changes need a new event version.
