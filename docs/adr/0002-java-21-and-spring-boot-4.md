# 2. Java 21 and Spring Boot 4.1

- **Status:** Accepted
- **Date:** 2026-12-11

## Context

A new project should start on versions that are supported and widely adopted.
Spring Boot 3.5, the last 3.x line, reached the end of its open-source support in
June 2026. Spring Boot 4 has been generally available since November 2025.

## Decision

- **Java 21**, the LTS release most used in the industry today.
- **Spring Boot 4.1.x** (Spring Framework 7, Hibernate 7, Jackson 3).
- **Maven** with the Maven Wrapper, so every machine and the CI build with the same Maven version.

## Alternatives considered

- **Spring Boot 3.5:** more tutorials available, but starting a new project on an
  unsupported line means an unavoidable migration soon.
- **Java 25 (also LTS):** newer, but still less adopted; this project does not need any
  Java 25 feature.
- **Gradle:** excellent, but Maven is more common in the job market and adds no drawback here.

## Consequences

- Supported versions with security fixes.
- The concepts (MVC, JPA, Security, transactions) are the same as in Spring Boot 3, so
  the knowledge transfers both ways.
- Some Boot 4 details differ from older tutorials (modular starters such as
  `spring-boot-starter-webmvc` and `spring-boot-starter-flyway`, new test packages).
