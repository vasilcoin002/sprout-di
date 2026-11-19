# Sprout DI — Functional description

Topic: **04 Dependency Injection Framework** (B6B36OMO, semester project, CP2).

The project consists of two Maven modules:

| Module | Purpose |
|---|---|
| `sprout-core` | The Dependency Injection Framework (DIF) itself: annotations, package scanning, bean definitions, the container, response cache and report generation. |
| `sprout-demo` | "Smart Greenhouse" — a small console application that uses every feature of the framework. |

## 1. Actors

| Actor | Description |
|---|---|
| **Application developer** | Writes classes annotated with Sprout annotations, prepares a YAML configuration and starts the container. Primary user of `sprout-core`. |
| **Demo user** | Runs `sprout-demo` from the command line, chooses one of the YAML configurations and reads the console output and the generated report. |
| **Container** (system) | `SproutApplicationContext` — scans, creates, wires and caches beans. |

Use case overview: `diagrams/07-use-cases.puml`.

## 2. Functional requirements — framework (`sprout-core`)

Priority: **M** = mandatory requirement of the assignment, **B** = bonus requirement.

### FR-01 Annotation-driven configuration (M)
The framework is controlled only by annotations placed inside the user's classes. Public annotations (package `org.sproutdi.core.annotation`, all `@Retention(RUNTIME)`):

| Annotation | Target | Meaning |
|---|---|---|
| `@Component(value = "")` | type | Class is a bean managed by the container; optional bean name. |
| `@Configuration` | type | Class is a source of beans defined by `@Bean` methods. It is itself a bean. |
| `@Bean(value = "")` | method | Factory method inside `@Configuration`; its return value is a bean. |
| `@Autowired` | constructor, field, method | Injection point. |
| `@Qualifier(value)` | parameter, field, method, type | Selects a bean by name (injection point) or names a bean (type). |
| `@Primary` | type, method | Preferred bean when several candidates match. |
| `@Scope(value = SINGLETON)` | type, method | Bean scope (`SINGLETON`, `PROTOTYPE`). |
| `@Cached(ttlMillis = -1)` | method | Response cache for the method (see FR-14). |

*Implemented by:* `annotation` package.

### FR-02 Package scanning (M)
- The container scans the list of packages given in the YAML configuration (`scanPackages`), including sub-packages.
- Only concrete classes annotated with `@Component` or `@Configuration` are registered; interfaces and annotations are skipped.
- Classes are loaded without static initialisation (`Class.forName(name, false, loader)`).
- An empty or missing list results in an empty container (no error).
- A package that cannot be read results in `SproutException`.

*Implemented by:* `PackageScanner`.

### FR-03 Bean naming
- `@Component("name")` or `@Qualifier("name")` on the class → that name.
- `@Bean("name")` → that name; otherwise the name of the `@Bean` method.
- Otherwise the simple class name with a lower-case first letter (`SlowWeatherService` → `slowWeatherService`).
- Two beans with the same name → `BeanCreationException` at start-up.

*Implemented by:* `BeanDefinitionReader`.

### FR-04 Source beans — `@Configuration` + `@Bean` (M)
- Each `@Bean` method of a `@Configuration` class produces one bean definition (`BeanSource.CONFIG_BEAN_METHOD`).
- The bean type is the method's return type; `@Scope`, `@Primary` on the method apply to the produced bean.
- Method parameters are dependencies and are resolved like constructor parameters (with optional `@Qualifier`).
- The bean is created by invoking the method on the (singleton) instance of the configuration class.

*Implemented by:* `BeanDefinitionReader`, `DependencyInjector`, `BeanDefinition.forBeanMethod`.

### FR-05 Constructor injection (M)
- If exactly one constructor is annotated `@Autowired`, it is used.
- If no constructor is annotated and the class has exactly one constructor, it is used (also the implicit no-arg constructor).
- More than one `@Autowired` constructor, or several constructors without `@Autowired` → `BeanCreationException`.
- Each parameter is resolved as a dependency; `@Qualifier` on a parameter selects the bean by name.

*Implemented by:* `BeanDefinitionReader.selectConstructor`, `DependencyInjector.instantiate`.

### FR-06 Field (property) injection (M)
- Every field annotated `@Autowired` (any visibility, including `private`) is set after the instance is created.
- `@Qualifier` on the field selects the bean by name.
- `final` and `static` fields annotated `@Autowired` → `BeanCreationException`.

*Implemented by:* `DependencyInjector.injectFields`.

### FR-07 Setter injection (M)
- Every method annotated `@Autowired` is invoked after field injection; each parameter is resolved as a dependency.
- `@Qualifier` on a parameter selects the bean by name.

*Implemented by:* `DependencyInjector.injectSetters`.

Order of injection for one bean: **constructor → fields → setters**.

### FR-08 Resolving ambiguous dependencies (M)
When an injection point (type + optional qualifier) is resolved, the container:
1. finds all bean definitions whose class is assignable to the required type;
2. if none → `NoSuchBeanException`;
3. if a qualifier is given → the candidate with that name, otherwise `NoSuchBeanException`;
4. if exactly one candidate → that one;
5. if exactly one candidate is `@Primary` → that one;
6. otherwise → `NoUniqueBeanException` (message lists the type and the number of candidates).

*Implemented by:* `CandidateResolver`.

### FR-09 Scopes (M)
- `SINGLETON` (default): one instance per container, created eagerly at start-up and returned for every request (`getBean(A) == getBean(A)`).
- `PROTOTYPE`: a new instance is created and fully wired on every request and on every injection (`getBean(A) != getBean(A)`). Prototypes are not stored by the container.

*Implemented by:* `SproutApplicationContext` (`singletonObjects`).

### FR-10 Bean lookup API
Public interface `ApplicationContext`:
- `getBean(Class<T> type)` — resolution according to FR-08;
- `getBean(String name, Class<T> type)` — by name, type is checked;
- `getAllBeansOfType(Class<T> type)` — map *name → bean* of all candidates;
- `exportReport(Path outputPath)` — see FR-13.

### FR-11 Circular dependency detection
- The container tracks beans currently being created.
- If a bean is requested while it is already in creation, `CircularDependencyException` is thrown with the full chain, e.g. `a -> b -> c -> a`.
- Detection covers constructor, `@Bean`, field and setter injection.

*Implemented by:* `SproutApplicationContext` (`currentlyInCreation`).

### FR-12 External YAML configuration (M)
The container is started with a path to a YAML file (file system first, then classpath). Missing file → `SproutException`. Supported keys:

```yaml
scanPackages:            # packages scanned by the container
  - org.sproutdi.demo
cache:
  enabled: true          # false = @Cached is ignored, no proxies are created
  defaultTtlMillis: 5000 # TTL used when @Cached has no ttlMillis
report:
  enabled: true
  outputPath: sprout-report.txt
```

Missing keys use the defaults above. The same application can be started with different configurations.

*Implemented by:* `YamlConfigLoader`, `SproutConfig`, `CacheConfig`, `ReportConfig`.

### FR-13 Text report (non-functional requirement "reports in text file")
`exportReport(path)` writes a `.txt` file containing:
1. the configuration used (scanned packages, cache settings);
2. the registry of beans: name, class, scope, source (class / `@Bean` method), primary flag, proxied flag;
3. the list of performed injections: target bean ← injected bean, injection type (`CONSTRUCTOR`, `FIELD`, `SETTER`, `FACTORY_METHOD`);
4. cache statistics: hits and misses.

*Implemented by:* `TextReportGenerator` (listener `ContainerListener`), `InjectionEvent`, `CacheStatistics`.

### FR-14 Response cache — `@Cached` (B)
- A method annotated `@Cached` (on the interface or on the implementing class) returns the stored value on the 2nd and further calls with equal arguments; the method body is not executed.
- After the TTL expires, the method is executed again and the new value is stored.
- TTL = `@Cached.ttlMillis` if > 0, otherwise `cache.defaultTtlMillis` from YAML.
- The cache key is *method + argument list* (`null` arguments allowed).
- The bean is wrapped in a JDK dynamic proxy, which implements the bean's interfaces. A bean with `@Cached` methods but no interface → `BeanCreationException`.
- With `cache.enabled: false` the container injects the original object (no proxy).
- Every hit / miss is counted for the report.

*Implemented by:* `ProxyFactory`, `JdkDynamicProxyFactory`, `CachedInvocationHandler`, `CacheKey`, `CacheEntry`, `CacheStatistics`.

### FR-15 Error reporting
All framework errors are unchecked and inherit from `SproutException`:

| Exception | When |
|---|---|
| `NoSuchBeanException` | no candidate for a type / qualifier |
| `NoUniqueBeanException` | several candidates, none or several `@Primary` |
| `CircularDependencyException` | dependency cycle |
| `BeanCreationException` | invalid bean (constructors, duplicate name, final field, no interface for `@Cached`) or failure while creating it (reflection error, exception in constructor / `@Bean` method) |
| `SproutException` | configuration or scanning failure |

Messages always contain the bean name / type concerned.

## 3. Non-functional requirements

| ID | Requirement |
|---|---|
| NFR-01 | Runs in a single JVM; no authentication or authorisation. |
| NFR-02 | **Encapsulation:** internal classes of the container (`BeanDefinitionReader`, `CandidateResolver`, `DependencyInjector`, `DependencyResolver`, `CachedInvocationHandler`, `CacheKey`, `CacheEntry`) are package-private; fields are `private`; collections are returned as unmodifiable copies; `BeanDefinition` is immutable. The only entry points for users are the annotations, `ApplicationContext` and `SproutApplicationContext`. |
| NFR-03 | Reports are generated into a text file (FR-13). |
| NFR-04 | Configuration of the demo application is loaded from an external **JSON** file (`app-config.json`). |
| NFR-05 | Java 21 (LTS), Maven multi-module build; the only runtime dependency is Jackson (YAML + JSON). |
| NFR-06 | All reflection metadata (constructors, fields, setters, `@Cached`) is collected once at start-up into `BeanDefinition`; requests at run time only read it. |
| NFR-07 | The response cache is safe for concurrent calls (`ConcurrentHashMap`, atomic counters). The rest of the container is not required to be thread-safe. |
| NFR-08 | `sprout-core` is covered by JUnit 5 tests for every functional requirement FR-02 – FR-14. |
| NFR-09 | Public API is documented with JavaDoc. |

## 4. Demo application — "Smart Greenhouse" (`sprout-demo`)

The demo simulates a greenhouse controlled by sensors. Each simulation cycle reads the sensors, asks the weather service for a forecast, switches irrigation on/off and writes the readings into a new measurement log. Design: `diagrams/03-demo-class-diagram.puml`.

| ID | Requirement | Framework feature shown |
|---|---|---|
| DR-01 | Greenhouse settings (name, city, target temperature, minimal humidity, number of cycles, weather latency) are loaded from `app-config.json` and provided as a bean by `GreenhouseConfiguration`. | `@Configuration`, `@Bean`, NFR-04 |
| DR-02 | `ClimateController` gets both sensors, the weather service and the settings through its constructor. | constructor injection, `@Qualifier` |
| DR-03 | `ClimateController` gets its `Notifier` through a field; the console notifier is used because it is `@Primary`. | field injection, `@Primary` |
| DR-04 | `ClimateController` gets the `IrrigationSystem` through a setter. | setter injection |
| DR-05 | `EmergencyAlarm` always uses the SMS notifier. | `@Qualifier` on constructor parameter |
| DR-06 | Every simulation cycle uses a new `MeasurementLog`; the demo prints that two logs are different objects while the controller is the same object. | `PROTOTYPE`, `SINGLETON` |
| DR-07 | `WeatherService.getForecast(city)` is slow (simulated latency). The demo prints the duration of each call: the first call is slow, repeated calls within 3 s are instant, after the TTL the call is slow again. | `@Cached(ttlMillis = 3000)` |
| DR-08 | The demo is started with `sprout-cache-on.yml` or `sprout-cache-off.yml` (command-line argument). With cache off every forecast call is slow. | two YAML configurations |
| DR-09 | At the end the demo writes the framework report to the path from the YAML file and prints the path. | report |

## 5. Usage scenarios

### UC1 Start the container
**Actor:** application developer. **Precondition:** YAML file exists, classes are annotated.
1. Developer creates `new SproutApplicationContext("sprout.yml")`.
2. Container loads the configuration, scans the packages and builds bean definitions.
3. Container creates and wires all singleton beans.
4. Developer obtains beans with `getBean(...)`.

**Alternatives:** 1a file not found → `SproutException`. 2a duplicate bean name or invalid constructors → `BeanCreationException`. 3a unresolvable or ambiguous dependency → `NoSuchBeanException` / `NoUniqueBeanException`. 3b cycle → `CircularDependencyException`.

### UC4 Resolve an ambiguous dependency
**Precondition:** `ConsoleNotifier` (`@Primary`) and `SmsNotifier` (`@Component("smsNotifier")`) implement `Notifier`.
1. `ClimateController` declares `@Autowired private Notifier notifier;` → receives `ConsoleNotifier`.
2. `EmergencyAlarm` declares a constructor parameter `@Qualifier("smsNotifier") Notifier` → receives `SmsNotifier`.

**Alternative:** `@Primary` removed → start-up fails with `NoUniqueBeanException` for `ClimateController`.

### UC5 Obtain beans of different scopes
1. Developer calls `getBean(ClimateController.class)` twice → the same instance.
2. Developer calls `getBean(MeasurementLog.class)` twice → two different, fully wired instances.

### UC6 Detect a circular dependency
**Precondition:** `A` needs `B` in its constructor, `B` needs `A` through a field.
1. Developer starts the container.
2. Start-up fails with `CircularDependencyException: a -> b -> a`.

### UC7 Call a cached method
**Precondition:** cache enabled in YAML, `WeatherService.getForecast` has `@Cached(ttlMillis = 3000)`.
1. Caller invokes `getForecast("Prague")` → method executed (miss), takes ≈ latency.
2. Caller invokes it again within 3 s → stored value returned immediately (hit).
3. Caller invokes `getForecast("Brno")` → miss (different argument).
4. After 3 s caller invokes `getForecast("Prague")` → miss, method executed again.

**Alternative:** cache disabled in YAML → every call executes the method.

### UC9 Run the demo and read the report (includes UC8)
**Actor:** demo user.
1. User runs `java -jar sprout-demo.jar sprout-cache-on.yml`.
2. Demo prints the simulation cycles, scope comparison and forecast timings.
3. Demo writes `sprout-report.txt` and prints its path.
4. User opens the report: bean registry, injection graph, cache hits/misses.

**Alternative:** run with `sprout-cache-off.yml` → no hits in the report, all forecasts slow.

## 6. Out of scope
- Bean life-cycle callbacks (`@PostConstruct`, `@PreDestroy`), lazy singletons, AOP other than `@Cached`.
- Scanning classes inside JAR files (only class directories on the classpath are scanned).
- Bonus `CachingProvider`, `CloningProvider` and the `CLONE` scope — possible extension if time allows.
- Circular dependencies are reported, not resolved (no early references).
