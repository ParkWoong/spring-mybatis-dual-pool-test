# MyBatis dual connection pools / MyBatis 커넥션 풀 분리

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
