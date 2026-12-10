package org.sproutdi.core.context;

import org.sproutdi.core.annotation.ScopeType;
import org.sproutdi.core.cache.JdkDynamicProxyFactory;
import org.sproutdi.core.cache.ProxyFactory;
import org.sproutdi.core.config.SproutConfig;
import org.sproutdi.core.config.YamlConfigLoader;
import org.sproutdi.core.definition.BeanDefinition;
import org.sproutdi.core.definition.BeanSource;
import org.sproutdi.core.definition.InjectionPoint;
import org.sproutdi.core.exception.CircularDependencyException;
import org.sproutdi.core.exception.NoSuchBeanException;
import org.sproutdi.core.exception.SproutException;
import org.sproutdi.core.report.ContainerListener;
import org.sproutdi.core.report.InjectionEvent;
import org.sproutdi.core.report.InjectionType;
import org.sproutdi.core.report.TextReportGenerator;
import org.sproutdi.core.scanner.PackageScanner;
import org.sproutdi.core.scope.PrototypeScopeHandler;
import org.sproutdi.core.scope.ScopeHandler;
import org.sproutdi.core.scope.SingletonScopeHandler;

import java.nio.file.Path;
import java.util.*;

public class SproutApplicationContext implements ApplicationContext {
    private final SproutConfig config;
    private final Map<String, BeanDefinition> definitions;
    private final CandidateResolver candidateResolver = new CandidateResolver();
    private final DependencyInjector dependencyInjector = new DependencyInjector();
    private final Map<ScopeType, ScopeHandler> scopeHandlers;
    private final ProxyFactory proxyFactory;
    private final List<ContainerListener> listeners;
    private final TextReportGenerator reportGenerator;
    private final Set<String> currentlyInCreation = new LinkedHashSet<>();

    public static class Builder {
        private SproutConfig config;
        private String configPath;
        private final Map<ScopeType, ScopeHandler> scopeHandlers = new HashMap<>();
        private ProxyFactory proxyFactory = new JdkDynamicProxyFactory();
        private final List<ContainerListener> listeners = new ArrayList<>();
        private boolean includePrototypeDuplicates = false;

        public Builder config(SproutConfig config) {
            this.config = config;
            return this;
        }

        public Builder configPath(String configPath) {
            this.configPath = configPath;
            return this;
        }

        public Builder addScopeHandler(ScopeType type, ScopeHandler handler) {
            this.scopeHandlers.putIfAbsent(type, handler);
            return this;
        }

        public Builder proxyFactory(ProxyFactory proxyFactory) {
            this.proxyFactory = proxyFactory;
            return this;
        }

        public Builder addListener(ContainerListener listener) {
            this.listeners.add(listener);
            return this;
        }

        public Builder includePrototypeDuplicates(boolean includeDuplicates) {
            this.includePrototypeDuplicates = includeDuplicates;
            return this;
        }

        public SproutApplicationContext build() {
            return new SproutApplicationContext(this);
        }
    }

    private SproutApplicationContext(Builder builder) {
        this.config = resolveConfig(builder);

        Map<ScopeType, ScopeHandler> handlers = new HashMap<>(builder.scopeHandlers);
        handlers.putIfAbsent(ScopeType.SINGLETON, new SingletonScopeHandler());
        handlers.putIfAbsent(ScopeType.PROTOTYPE, new PrototypeScopeHandler());
        this.scopeHandlers = Map.copyOf(handlers);

        this.proxyFactory = builder.proxyFactory;
        this.reportGenerator = new TextReportGenerator(builder.includePrototypeDuplicates);

        List<ContainerListener> allListeners = new ArrayList<>(builder.listeners);
        if (this.config.getReport().isEnabled()) {
            allListeners.add(this.reportGenerator);
        }
        this.listeners = List.copyOf(allListeners);

        Set<Class<?>> scannedClasses = new PackageScanner().scan(this.config.getScanPackages());
        this.definitions = Map.copyOf(new BeanDefinitionReader().read(scannedClasses));

        initializeSingletons();
    }

    public SproutApplicationContext(String configPath) {
        this(builder().configPath(configPath));
    }

    public static Builder builder() {
        return new Builder();
    }

    @Override
    public <T> T getBean(Class<T> type) {
        return getBean(null, type);
    }

    @Override
    public <T> T getBean(String name, Class<T> type) {
        BeanDefinition def = candidateResolver.resolve(type, name, definitions.values());
        return type.cast(getOrCreateBean(def));
    }

    @Override
    public <T> Map<String, T> getAllBeansOfType(Class<T> type) {
        Map<String, T> result = new LinkedHashMap<>();
        for (BeanDefinition def : candidateResolver.findAllByType(type, definitions.values())) {
            result.put(def.getName(), type.cast(getOrCreateBean(def)));
        }
        return result;
    }

    @Override
    public void exportReport(Path outputPath) {
        reportGenerator.exportToFile(outputPath, config, definitions.values());
    }

    public void exportReport() {
        if (config.getReport().isEnabled()) {
            Path path = Path.of(config.getReport().getOutputPath());
            exportReport(path);
        }
    }

    private SproutConfig resolveConfig(Builder builder) {
        boolean pathProvided = builder.configPath != null && !builder.configPath.isBlank();
        if (builder.config == null && !pathProvided) {
            throw new SproutException("Either config or configPath must be provided");
        }
        if (pathProvided) {
            return new YamlConfigLoader().load(builder.configPath);
        }
        return builder.config;
    }

    private void initializeSingletons() {
        for (BeanDefinition def : definitions.values()) {
            if (def.getScope() == ScopeType.SINGLETON) {
                getOrCreateBean(def);
            }
        }
    }

    private Object getOrCreateBean(BeanDefinition def) {
        ScopeHandler handler = scopeHandlers.get(def.getScope());
        if (handler == null) {
            throw new SproutException("No ScopeHandler registered for scope: " + def.getScope());
        }

        return handler.get(def, () -> createAndConfigureBean(def));
    }

    private Object createAndConfigureBean(BeanDefinition def) {
        if (currentlyInCreation.contains(def.getName())) {
            String message = String.join(" -> ", currentlyInCreation) + " -> " + def.getName();
            throw new CircularDependencyException(message);
        }

        currentlyInCreation.add(def.getName());
        try {
            InjectionType creationType = def.getSource() == BeanSource.CONFIG_BEAN_METHOD
                    ? InjectionType.BEAN_METHOD
                    : InjectionType.CONSTRUCTOR;

            Object instance = dependencyInjector.createInstance(
                    def,
                    injectionPoint -> resolveDependency(def.getName(), injectionPoint, creationType),
                    this::getConfigBeanByName
            );
            dependencyInjector.injectFields(instance, def, point -> resolveDependency(def.getName(), point, InjectionType.FIELD));
            dependencyInjector.injectSetters(instance, def, point -> resolveDependency(def.getName(), point, InjectionType.SETTER));

            if (def.isHasCachedMethods() && config.getCache().isEnabled()) {
                instance = proxyFactory.createCacheProxy(instance, config.getCache().getDefaultTtlMillis());
            }

            for (ContainerListener listener : listeners) {
                listener.onBeanCreated(def);
            }

            return instance;
        } finally {
            currentlyInCreation.remove(def.getName());
        }
    }

    private Object resolveDependency(String targetBeanName, InjectionPoint point, InjectionType type) {
        BeanDefinition depDef = candidateResolver.resolve(point.type(), point.qualifier(), definitions.values());
        Object dependency = getOrCreateBean(depDef);
        for (ContainerListener listener : listeners) {
            listener.onDependencyInjected(new InjectionEvent(targetBeanName, depDef.getName(), type));
        }
        return dependency;
    }

    private Object getConfigBeanByName(String configBeanName) {
        BeanDefinition configDef = definitions.get(configBeanName);
        if (configDef == null) {
            throw new NoSuchBeanException("Configuration bean not found: " + configBeanName);
        }
        return getOrCreateBean(configDef);
    }
}
