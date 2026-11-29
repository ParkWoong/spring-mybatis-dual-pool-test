# MyBatis dual connection pools / MyBatis 커넥션 풀 분리

## 공통 풀과 분리 풀 비교 실험 (2026-11-28)

같은 업무 조회와 감사 로그 저장 로직을 사용한다. `shared`는 Hikari 풀 한 개(최대 3개)를
두 MyBatis 매퍼가 공유하고, 기본 `split`은 업무 2개와 감사 로그 1개로 나눈다.
두 설정 모두 연결 대기 제한은 500ms이며 H2 인메모리 DB에 연결한다.

### 시나리오와 실행

- 정상 상태: `GET /api/items/1` 32회, 동시 작업자 8명.
- 로그 지연: 감사 로그 작업 3개를 동시에 시작한다. 각각 `SELECT 1` 후 커넥션을
  4초간 점유하는 인위적 장애다. 풀이 점유된 뒤 같은 업무 요청 32회를 실행한다.
  분리 풀에서는 로그용 커넥션 1개만 점유되고 나머지 로그 작업은 대기 후 시간 초과된다.
- 각 설정을 독립적인 H2 DB로 실행하고, 업무 요청을 한 번 예열한 뒤 측정한다.
- 실행 도구: JUnit 5 + Spring MockMvc + Java 동시 실행기. HTTP 포트 없이 재현 가능하다.

```sh
mvn -q -Dtest=SharedPoolBenchmarkTest,SplitPoolBenchmarkTest test
```

결과 JSON은 `target/benchmark-{shared,split}-{healthy,stall}.json`에 저장된다.
로컬 포트를 사용할 수 있는 환경에서는 `mvn -q package` 후
`python3 benchmark.py`로 실제 HTTP 요청을 보내는 동일한 시나리오도 실행할 수 있다.
이 스크립트는 Python 표준 라이브러리만 쓴다.

### 이번 측정 결과 (MockMvc 1회 실행)

| 상태 | 풀 | HTTP 200/32 | 응답 p50 / p95 | 업무 SELECT 성공/실패 | 로그 INSERT 성공/실패 |
| --- | --- | ---: | ---: | ---: | ---: |
| 정상 | 공통 | 32/32 | 2.6 / 6.0ms | 32/0 | 32/0 |
| 정상 | 분리 | 32/32 | 2.6 / 5.5ms | 32/0 | 32/0 |
| 로그 점유 | 공통 | 0/32 | 506.7 / 514.8ms | 0/32 | 0/0 |
| 로그 점유 | 분리 | 32/32 | 507.7 / 515.3ms | 32/0 | 0/32 |

로그 점유 시 공통 풀은 조회 전에 연결 대기에서 실패했다. 분리 풀은 조회를 마쳤지만
감사 로그 쓰기가 모두 실패해 업무 응답만 200으로 돌려줬다. 따라서 분리로 확인한
효과는 **장애 격리와 업무 응답률 유지**이며, 로그 유실을 별도로 해결해야 한다.
정상 상태의 지연 시간 차이는 짧은 1회 실행 결과로, 속도 개선을 입증하지 않는다.

`readSuccess`, `auditSuccess`, `auditRows`는 성공한 SQL 작업과 기록 건수다.
`readElapsedMs`와 `auditElapsedMs`는 연결 대기까지 포함한 애플리케이션 실행 시간이다.
H2가 메모리 DB라서 이 실험으로 물리적 DB 디스크 I/O나 SQL Server의 파티션 잠금,
운영 환경의 트래픽 패턴은 측정할 수 없다. 실제 DB I/O를 비교하려면 운영 DB의
논리 읽기·물리 읽기·쓰기량과 커넥션 풀 대기 지표를 같은 부하에서 수집해야 한다.

`/api/bench/audit-stall`은 `sample.benchmark.enabled=true`일 때만 등록되는
실험용 엔드포인트다. 기본 실행에서는 비활성화된다.

[ENG](#eng) | [KR](#kr)

## ENG

### Project structure

```text
pom.xml
src/main/java/io/github/parkwoong/dualpool/Application.java
src/main/java/io/github/parkwoong/dualpool/Item.java
src/main/java/io/github/parkwoong/dualpool/config/DatabaseConfig.java
src/main/java/io/github/parkwoong/dualpool/mapper/business/ItemMapper.java
src/main/java/io/github/parkwoong/dualpool/mapper/audit/AuditMapper.java
src/main/java/io/github/parkwoong/dualpool/ItemService.java
src/main/java/io/github/parkwoong/dualpool/ItemController.java
src/main/resources/application.yml
src/main/resources/schema.sql
src/test/java/io/github/parkwoong/dualpool/DualPoolTest.java
```

### Code explanation

`DatabaseConfig` creates two Hikari pools and binds each MyBatis mapper to its own
`SqlSessionFactory`. Both pools connect to the same in-memory H2 database. The business pool
has two connections; the audit pool has one.
Constructor parameter qualifiers select the correct pool when injecting two `HikariDataSource`
beans of the same type.

`ItemService` reads an item through `business-pool`, then writes an access record through
`audit-pool`. An audit failure writes an application warning and does not change a successful
item response. The mapper statements, H2 lock wait, and pool connection wait have separate
timeouts. Pool separation cannot remove a database lock shared by both pools.

### Run and test

Use JDK 8 and Maven 3.6.3+ from the repository root:

```sh
java -version
mvn clean verify
mvn spring-boot:run
```

The app listens on `127.0.0.1:8080`. The test closes the audit pool after a successful request
and checks that the business request still returns 200.

#### Postman API

##### 1. Read an item

**Request**

- Method: GET
- URL: http://localhost:8080/api/items/1
- Body: none

**Response**

- Status: 200 OK

~~~json
{
  "id": 1,
  "name": "sample item"
}
~~~

Look for `pool=business-pool` and `pool=audit-pool` in the application log.

##### 2. Check the audit count

**Request**

- Method: GET
- URL: http://localhost:8080/api/audit/count
- Body: none

**Response after one item request**

- Status: 200 OK

~~~json
{
  "count": 1
}
~~~

The application log includes `audit count pool=audit-pool count=1`.

##### 3. Inspect both pools

**Request**

- Method: GET
- URL: http://localhost:8080/api/pools
- Body: none

**Response after one item request**

- Status: 200 OK

~~~json
{
  "business": {
    "name": "business-pool",
    "active": 0,
    "idle": 2,
    "waiting": 0
  },
  "audit": {
    "name": "audit-pool",
    "active": 0,
    "idle": 1,
    "waiting": 0
  }
}
~~~

Connection counts can vary while the app is running. H2 does not reproduce SQL Server
partition maintenance or its exact locking behavior.

## KR

### 프로젝트 구조

```text
pom.xml
src/main/java/io/github/parkwoong/dualpool/Application.java
src/main/java/io/github/parkwoong/dualpool/Item.java
src/main/java/io/github/parkwoong/dualpool/config/DatabaseConfig.java
src/main/java/io/github/parkwoong/dualpool/mapper/business/ItemMapper.java
src/main/java/io/github/parkwoong/dualpool/mapper/audit/AuditMapper.java
src/main/java/io/github/parkwoong/dualpool/ItemService.java
src/main/java/io/github/parkwoong/dualpool/ItemController.java
src/main/resources/application.yml
src/main/resources/schema.sql
src/test/java/io/github/parkwoong/dualpool/DualPoolTest.java
```

### 코드 설명

`DatabaseConfig`가 Hikari 풀 2개를 만들고 MyBatis 매퍼를 각각의
`SqlSessionFactory`에 연결한다. 두 풀은 같은 인메모리 H2 DB를 사용한다.
업무용 풀은 최대 2개, 로깅용 풀은 최대 1개의 커넥션을 사용한다.
같은 `HikariDataSource` 타입 두 개는 생성자 인자의 `@Qualifier`로 구분한다.

`ItemService`는 `business-pool`에서 항목을 조회하고 `audit-pool`에 조회 기록을
저장한다. 로깅이 실패하면 애플리케이션 경고 로그를 남기고 조회 성공 응답은 유지한다.
매퍼 쿼리, H2 락 대기, 풀 커넥션 대기에 각각 시간 제한을 설정했다.
두 풀이 같은 DB를 사용하므로 풀 분리만으로 DB 잠금이 풀리지는 않는다.

### 실행과 테스트

JDK 8, Maven 3.6.3 이상 사용. 저장소 루트에서 실행.

```sh
java -version
mvn clean verify
mvn spring-boot:run
```

앱은 `127.0.0.1:8080`에서 실행된다. 테스트는 정상 조회 후 로깅용 풀을 닫고,
업무 조회가 여전히 200으로 응답하는지 확인한다.

#### Postman API

##### 1. 항목 조회

**요청**

- 메서드: GET
- URL: http://localhost:8080/api/items/1
- 본문: 없음

**응답**

- 상태: 200 OK

~~~json
{
  "id": 1,
  "name": "sample item"
}
~~~

애플리케이션 로그에서 `pool=business-pool`, `pool=audit-pool` 확인.

##### 2. 조회 기록 건수 확인

**요청**

- 메서드: GET
- URL: http://localhost:8080/api/audit/count
- 본문: 없음

**항목 조회 1회 후 응답**

- 상태: 200 OK

~~~json
{
  "count": 1
}
~~~

애플리케이션 로그에서 `audit count pool=audit-pool count=1` 확인.

##### 3. 두 풀 상태 확인

**요청**

- 메서드: GET
- URL: http://localhost:8080/api/pools
- 본문: 없음

**항목 조회 1회 후 응답**

- 상태: 200 OK

~~~json
{
  "business": {
    "name": "business-pool",
    "active": 0,
    "idle": 2,
    "waiting": 0
  },
  "audit": {
    "name": "audit-pool",
    "active": 0,
    "idle": 1,
    "waiting": 0
  }
}
~~~

실제 커넥션 수는 실행 시점에 따라 달라진다. H2는 SQL Server의 파티션 작업과
잠금 동작을 그대로 재현하지 않는다.
