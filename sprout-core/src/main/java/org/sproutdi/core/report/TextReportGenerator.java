package org.sproutdi.core.report;

import org.sproutdi.core.config.SproutConfig;
import org.sproutdi.core.definition.BeanDefinition;
import org.sproutdi.core.exception.SproutException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

public class TextReportGenerator implements ContainerListener {
    private static final DateTimeFormatter TIMESTAMP_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final List<BeanDefinition> createdBeans = new ArrayList<>();
    private final List<InjectionEvent> injectionEvents = new ArrayList<>();
    private final boolean includeDuplicates;

    public TextReportGenerator() {
        this(false);
    }

    public TextReportGenerator(boolean includeDuplicates) {
        this.includeDuplicates = includeDuplicates;
    }

    @Override
    public void onBeanCreated(BeanDefinition definition) {
        if (definition == null) {
            return;
        }
        if (includeDuplicates || !createdBeans.contains(definition)) {
            createdBeans.add(definition);
        }
    }

    @Override
    public void onDependencyInjected(InjectionEvent event) {
        if (event == null) {
            return;
        }
        if (!injectionEvents.contains(event)) {
            injectionEvents.add(event);
        }
    }

    public String buildReport(SproutConfig config, Collection<BeanDefinition> allDefinitions) {
        StringBuilder sb = new StringBuilder();
        sb.append("=== Sprout DI Container Report ===\n");
        sb.append("Generated at: ").append(LocalDateTime.now().format(TIMESTAMP_FORMAT)).append('\n');

        appendConfigSection(sb, config);
        appendDefinitionsSection(sb, allDefinitions);
        appendCreatedBeansSection(sb);
        appendInjectionsSection(sb);

        return sb.toString();
    }

    public void exportToFile(Path outputPath, SproutConfig config, Collection<BeanDefinition> allDefinitions) {
        String content = buildReport(config, allDefinitions);
        try {
            if (outputPath.getParent() != null) {
                Files.createDirectories(outputPath.getParent());
            }
            Files.writeString(outputPath, content);
        } catch (IOException e) {
            throw new SproutException("Failed to write DI report to file: " + outputPath, e);
        }
    }

    private void appendConfigSection(StringBuilder sb, SproutConfig config) {
        sb.append("\n--- Configuration ---\n");
        if (config == null) {
            sb.append("(none)\n");
            return;
        }
        sb.append("scanPackages: ").append(config.getScanPackages()).append('\n');
        sb.append("cache.enabled: ").append(config.getCache().isEnabled()).append('\n');
        sb.append("cache.defaultTtlMillis: ").append(config.getCache().getDefaultTtlMillis()).append('\n');
        sb.append("report.enabled: ").append(config.getReport().isEnabled()).append('\n');
        sb.append("report.outputPath: ").append(config.getReport().getOutputPath()).append('\n');
    }

    private void appendDefinitionsSection(StringBuilder sb, Collection<BeanDefinition> allDefinitions) {
        sb.append("\n--- Registered Bean Definitions (")
                .append(allDefinitions == null ? 0 : allDefinitions.size())
                .append(") ---\n");
        if (allDefinitions == null || allDefinitions.isEmpty()) {
            sb.append("(none)\n");
            return;
        }
        for (BeanDefinition def : allDefinitions) {
            sb.append("- ").append(def.getName())
                    .append(" | class=").append(def.getBeanClass().getName())
                    .append(" | scope=").append(def.getScope())
                    .append(" | source=").append(def.getSource());
            if (def.isPrimary()) {
                sb.append(" | @Primary");
            }
            if (def.isHasCachedMethods()) {
                sb.append(" | @Cached");
            }
            sb.append('\n');
        }
    }

    private void appendCreatedBeansSection(StringBuilder sb) {
        sb.append("\n--- Created Bean Instances (").append(createdBeans.size()).append(") ---\n");
        if (createdBeans.isEmpty()) {
            sb.append("(none)\n");
            return;
        }
        for (BeanDefinition def : createdBeans) {
            sb.append("- ").append(def.getName())
                    .append(" (").append(def.getBeanClass().getSimpleName())
                    .append(", ").append(def.getScope()).append(")\n");
        }
    }

    private void appendInjectionsSection(StringBuilder sb) {
        sb.append("\n--- Dependency Injections (").append(injectionEvents.size()).append(") ---\n");
        if (injectionEvents.isEmpty()) {
            sb.append("(none)\n");
            return;
        }
        for (InjectionEvent event : injectionEvents) {
            sb.append("- [").append(event.injectionType()).append("] ")
                    .append(event.targetBean())
                    .append(" <- ")
                    .append(event.injectedBean())
                    .append('\n');
        }
    }
}
