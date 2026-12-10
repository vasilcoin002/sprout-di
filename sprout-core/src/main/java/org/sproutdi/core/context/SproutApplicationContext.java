package org.sproutdi.core.context;

import org.sproutdi.core.annotation.ScopeType;
import org.sproutdi.core.cache.JdkDynamicProxyFactory;
import org.sproutdi.core.cache.ProxyFactory;
import org.sproutdi.core.config.SproutConfig;
import org.sproutdi.core.config.YamlConfigLoader;
import org.sproutdi.core.definition.BeanDefinition;
import org.sproutdi.core.exception.SproutException;
import org.sproutdi.core.report.ContainerListener;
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
        // TODO: walk through definitions.values() and for each SINGLETON call getOrCreateBean(def)
//        for (BeanDefinition definition : definitions.values()) {
//            if (definition.getScope() == ScopeType.SINGLETON) {
//
//            }
//        }
    }

    @Override
    public <T> T getBean(Class<T> type) {
        return null;
    }

    @Override
    public <T> T getBean(String name, Class<T> type) {
        return null;
    }

    @Override
    public <T> Map<String, T> getAllBeansOfType(Class<T> type) {
        return Map.of();
    }

    @Override
    public void exportReport(Path outputPath) {

    }
}
