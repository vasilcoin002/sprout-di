# Sprout DI — Design problems and chosen patterns

This chapter lists the problems we met while designing the framework and the solution chosen for each one. Diagrams referenced below are in `diagrams/` (rendered in `out/`).

## 1. Summary

| # | Problem | Solution / pattern | Main classes |
|---|---|---|---|
| P1 | Start-up consists of many steps; the user should not know them | **Facade** | `ApplicationContext`, `SproutApplicationContext` |
| P2 | Objects must not create their own dependencies | **Inversion of Control / Dependency Injection** | whole container |
| P3 | A bean can be created from a class or from a `@Bean` method | **Factory Method** (`@Bean`), static factory methods | `BeanDefinition`, `@Configuration` |
| P4 | Reflection is slow and error-prone at run time | Immutable metadata object (**Value Object**) computed once | `BeanDefinition`, `InjectionPoint`, `FieldInjection`, `SetterInjection` |
| P5 | One instance per container vs. a new instance per request | **Singleton** managed by the container (registry) | `SproutApplicationContext.singletonObjects` |
| P6 | Several beans match one injection point | Ordered selection rules (**Chain of Responsibility** — proposal) | `CandidateResolver` |
| P7 | `DependencyInjector` needs dependencies but must not depend on the context | **Strategy** / callback (`DependencyResolver`) — Dependency Inversion | `DependencyResolver`, `DependencyInjector` |
| P8 | Add caching to user classes without changing them | **Proxy** (JDK dynamic proxy) | `CachedInvocationHandler`, `JdkDynamicProxyFactory` |
| P9 | Proxy creation must be replaceable and switchable | **Abstract Factory / Strategy** behind an interface | `ProxyFactory`, `JdkDynamicProxyFactory` |
| P10 | The report needs data from many places of the container | **Observer** | `ContainerListener`, `TextReportGenerator`, `InjectionEvent` |
| P11 | Dependency cycles cause infinite recursion | Creation stack | `SproutApplicationContext.currentlyInCreation` |
| P12 | Cache key for arbitrary method arguments | Value Object (`record`) with list of arguments | `CacheKey`, `CacheEntry` |
| P13 | Strict encapsulation vs. Java packages | Package-by-feature, package-private internals | `context`, `cache` packages |
| P14 | Many-parameter constructor of `BeanDefinition` | **Builder** — proposal | `BeanDefinition` |

Patterns we plan to implement and defend in CP3: **Facade, Factory Method, Singleton, Proxy, Strategy, Observer, Chain of Responsibility, Builder** (+ the architectural pattern Dependency Injection itself).

## 2. Problems in detail

### P1 — Complex start-up hidden behind one entry point → Facade
**Problem.** Starting the container means: load YAML, scan packages, read bean definitions, create singletons, create proxies, collect report data. If the user had to call `YamlConfigLoader`, `PackageScanner`, `BeanDefinitionReader` … themselves, every application would duplicate this sequence and depend on internal classes.

**Solution.** `ApplicationContext` is the only interface the user works with (`getBean`, `getAllBeansOfType`, `exportReport`). `SproutApplicationContext` implements it and orchestrates the subsystems internally (see `04-startup-sequence`). The subsystems stay package-private or are not referenced by user code.

**Why it fits.** Facade gives a simple interface to a complex subsystem without hiding the subsystem from the framework itself; the internal classes can change without breaking user code.

### P2 — Objects must not create their dependencies → Inversion of Control / DI
**Problem.** In the demo, `ClimateController` needs sensors, a notifier, the weather service and irrigation. Creating them with `new` inside the controller couples it to concrete classes (e.g. `ConsoleNotifier`) and makes testing and configuration impossible.

**Solution.** Classes only declare what they need (constructor parameters, `@Autowired` fields and setters, by interface type). The container creates the objects and supplies dependencies — the control over object creation is inverted. All three injection styles from Fowler's article are supported: constructor, setter, field.

### P3 — Two ways of creating a bean → Factory Method
**Problem.** Some objects cannot be annotated with `@Component` (third-party classes such as Jackson's `ObjectMapper`) or need non-trivial construction (demo settings loaded from JSON). The container must still manage them.

**Solution.**
- `@Configuration` classes contain `@Bean` methods — user-defined **factory methods**. The container does not know how the product is created; it only calls the method and manages the returned object (scope, injection into other beans, report).
- Both kinds of beans are described by one type `BeanDefinition`. It is created only through the static factory methods `forComponent(...)` and `forBeanMethod(...)` (private constructor), which guarantee a consistent object for each `BeanSource`.

**Considered alternative.** Two subclasses of `BeanDefinition` (`ComponentBeanDefinition`, `FactoryMethodBeanDefinition`) with a polymorphic `createInstance()` would remove the `BeanSource` switch in the container. We keep one immutable class for now because the creation logic needs the context (dependency resolution, cycle detection) and would otherwise leak into the definition; we will revisit this during implementation.

### P4 — Reflection at run time → immutable metadata
**Problem.** Finding the right constructor, `@Autowired` fields and setters, qualifiers and `@Cached` methods by reflection on every `getBean` call (prototypes!) is slow and spreads validation over the run time.

**Solution.** `BeanDefinitionReader` inspects every class exactly once at start-up and stores the result in an immutable `BeanDefinition` (final fields, `List.copyOf`). Injection points are small immutable records (`InjectionPoint(type, qualifier)`, `FieldInjection`, `SetterInjection`). Invalid classes are reported at start-up, not at the first request (fail fast).

### P5 — Singleton vs. prototype scope → container-managed Singleton
**Problem.** Some services must exist only once (controller, weather service), others must be new for every use (`MeasurementLog`). The classic GoF Singleton (private constructor + static `getInstance()`) is not usable: it hides dependencies, cannot be replaced in tests and forces the class to know its own life cycle.

**Solution.** Scope is a property of the bean definition (`@Scope`). The container keeps a registry `Map<String, Object> singletonObjects`; for `SINGLETON` it creates the instance once and returns it from the registry, for `PROTOTYPE` it runs the whole creation pipeline again and does not store the instance (see `05-getbean-sequence`). The guarantee "one instance" is therefore given per container, which is the behaviour of the Singleton pattern without its drawbacks.

**Known limitation.** A prototype injected into a singleton is created only once (when the singleton is created). The demo therefore asks the context for a new `MeasurementLog` in every cycle.

### P6 — Several candidates for one injection point → Chain of Responsibility (proposal)
**Problem.** `Notifier` has two implementations (`ConsoleNotifier`, `SmsNotifier`), `Sensor` has two as well. The container must choose deterministically and report a clear error when it cannot.

**Current solution.** `CandidateResolver.resolve()` applies the rules in a fixed order: filter by type → `@Qualifier` → single candidate → single `@Primary` → `NoUniqueBeanException` (FR-08).

**Proposed refinement (Chain of Responsibility).** Each rule becomes a handler implementing `CandidateFilter`:

```
interface CandidateFilter {            // package-private
    Optional<BeanDefinition> select(InjectionPoint point, List<BeanDefinition> candidates);
}
QualifierFilter -> SingleCandidateFilter -> PrimaryFilter
```

`CandidateResolver` passes the candidates along the chain; the first handler that can decide returns the bean, otherwise the next one is asked; when nobody decides, `NoUniqueBeanException` is thrown. Adding a new rule (e.g. matching by parameter name, or `@Order`) means adding a handler, not editing a growing `if` cascade (Open/Closed principle).

### P7 — Injector needs the context, the context needs the injector → Strategy / callback
**Problem.** `DependencyInjector` creates instances and fills fields and setters. For each injection point it needs the dependency, which must come from the context (so that scopes, `@Primary` and cycle detection apply). A direct reference `DependencyInjector → SproutApplicationContext` would create a bidirectional dependency and make the injector impossible to test alone.

**Solution.** The injector depends only on the package-private functional interface `DependencyResolver { Object resolve(InjectionPoint) }`. The context passes `this::resolveDependency` when it creates the injector. The injector does not know where dependencies come from (the context in production, a map in unit tests) — the resolution strategy is injected (Dependency Inversion Principle).

### P8 — Response cache without modifying user classes → Proxy
**Problem.** `@Cached` must change the behaviour of a method (return a stored value until TTL expires) but the user's class must stay unchanged, and callers must not notice any difference.

**Solution.** When a bean has `@Cached` methods and the cache is enabled, the container does not inject the bean itself but a **proxy** created by `java.lang.reflect.Proxy`. The proxy implements the same interfaces; every call goes to `CachedInvocationHandler.invoke()`, which either returns a live `CacheEntry` (hit) or calls the real object and stores the result (miss) — see `06-cached-call-sequence`. The proxy controls access to the real subject, which is exactly the intent of the Proxy pattern.

**Consequences / decisions.**
- JDK proxies work only with interfaces → a bean with `@Cached` methods must implement an interface, and consumers must depend on the interface (`WeatherService`, not `SlowWeatherService`). Otherwise `BeanCreationException` with a clear message.
- The proxy is created **after** all injections and **before** the singleton is stored, so every consumer gets the proxy.
- Byte-code libraries (ByteBuddy, CGLIB) would allow class proxies but add dependencies; JDK proxies are sufficient and match the recommended literature.

### P9 — Replaceable and switchable proxy creation → Abstract Factory / Strategy
**Problem.** The context should not depend on the concrete proxy technology, and with `cache.enabled: false` no proxies may be created.

**Solution.** The context depends on the interface `ProxyFactory { Object createProxy(Object target) }`. `JdkDynamicProxyFactory` is the implementation; it creates the handler, owns the cache configuration (default TTL) and the shared `CacheStatistics`. When the cache is disabled, no factory is created and beans are injected directly. Another technology (or a logging proxy) would be a new implementation without touching the context.

### P10 — Collecting report data → Observer
**Problem.** The report needs information that appears in different places and at different times: created beans (context), performed injections (injector), cache hits and misses (proxy handler). Calling the report generator directly from all of them would couple the core logic to reporting and make reporting impossible to turn off or replace.

**Solution.** `ContainerListener` (`onBeanCreated`, `onInjection`) is the observer interface; `TextReportGenerator` is the concrete observer. The context and the injector only notify the listener with immutable `InjectionEvent` records. Cache statistics are collected in `CacheStatistics` and read when the report is generated. More listeners (e.g. console logging) can be added without changing the container.

### P11 — Circular dependencies → creation stack
**Problem.** `A → B → A` would cause infinite recursion and `StackOverflowError` without any useful message.

**Solution.** Before creating a bean, the context pushes its name to `Deque<String> currentlyInCreation`; after the bean is finished it pops it. If a requested name is already in the deque, `CircularDependencyException` is thrown with the path built from the deque (`a -> b -> a`). We report cycles; we do not resolve them with early references (out of scope).

### P12 — Cache key and expiry → Value Objects
**Problem.** Arguments come as `Object[]`; arrays use identity `equals`, and arguments can be `null`.

**Solution.** `record CacheKey(Method method, List<Object> args)` built with `Arrays.asList(args)` (or `List.of()` for no arguments) — records provide value-based `equals`/`hashCode`, the list compares elements and allows `null`. `record CacheEntry(Object value, long expiresAtMillis)` knows whether it is expired. Entries are stored in a `ConcurrentHashMap`; expired entries are replaced on the next miss (lazy eviction).

### P13 — Encapsulation vs. Java packages
**Problem.** The assignment requires internal classes and methods to be hidden. Java has no "friend" visibility; package-private works only inside one package.

**Solution.** Classes that cooperate closely live in the same package so they can be package-private: `BeanDefinitionReader`, `CandidateResolver`, `DependencyInjector`, `DependencyResolver` in `context`; `CachedInvocationHandler`, `CacheKey`, `CacheEntry` in `cache`. Only what another package really needs is public (`ProxyFactory`, `ContainerListener`, getters of `CacheStatistics`); the user-facing API is the annotations and `ApplicationContext`. All fields are private, collections are returned as unmodifiable copies, `BeanDefinition` and events are immutable.

### P14 — Constructor with many parameters → Builder (proposal)
**Problem.** The private constructor of `BeanDefinition` has 13 parameters, half of them `null` depending on `BeanSource`. Calls are hard to read and easy to get wrong (parameters of the same type next to each other).

**Proposed solution.** A static nested `BeanDefinition.Builder` used by `BeanDefinitionReader`: `BeanDefinition.builder(name, beanClass).scope(...).primary(...).constructor(ctor, args).field(...).build()`. `build()` validates the combination (component vs. factory method) and creates the immutable object. The static factory methods can remain as shortcuts.

## 3. Other design decisions

| Decision | Reason |
|---|---|
| Eager creation of singletons at start-up | Errors (missing beans, cycles) appear immediately, not at the first request. |
| Unchecked exceptions with a common parent `SproutException` | Configuration errors are programming errors; users can catch one type. |
| Configuration as Jackson-mapped POJOs with defaults | Missing YAML keys keep sensible defaults; adding a key = adding a field. |
| `@Cached` looked up on the interface method and on the implementing method | Users can annotate either; the proxy receives the interface `Method`. |
| Jackson as the only dependency | YAML for the framework, JSON for the demo, no byte-code libraries. |
