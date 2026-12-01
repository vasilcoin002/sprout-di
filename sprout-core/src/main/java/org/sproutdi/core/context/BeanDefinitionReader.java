package org.sproutdi.core.context;

import org.sproutdi.core.annotation.*;
import org.sproutdi.core.definition.BeanDefinition;
import org.sproutdi.core.definition.FieldInjection;
import org.sproutdi.core.definition.InjectionPoint;
import org.sproutdi.core.definition.SetterInjection;
import org.sproutdi.core.exception.BeanCreationException;

import java.lang.reflect.*;
import java.util.*;

class BeanDefinitionReader {

    Map<String, BeanDefinition> read(Set<Class<?>> classes) {
        Map<String, BeanDefinition> definitions = new LinkedHashMap<>();
        if (classes == null || classes.isEmpty()) {
            return definitions;
        }

        for (Class<?> clazz : classes) {
            BeanDefinition componentDef = readComponent(clazz);
            register(definitions, componentDef);

            if (clazz.isAnnotationPresent(Configuration.class)) {
                readBeanMethods(clazz, componentDef.getName(), definitions);
            }
        }
        return definitions;
    }

    private BeanDefinition readComponent(Class<?> clazz) {
        String name = resolveComponentName(clazz);
        ScopeType scope = resolveScope(clazz);
        boolean primary = clazz.isAnnotationPresent(Primary.class);
        boolean hasCached = hasCachedMethods(clazz);

        Constructor<?> constructor = selectConstructor(clazz);
        List<InjectionPoint> constructorArgs = extractParameters(constructor);
        List<FieldInjection> autowiredFields = extractAutowiredFields(clazz);
        List<SetterInjection> autowiredSetters = extractAutowiredSetters(clazz);

        return BeanDefinition.forComponent(
                name,
                clazz,
                scope,
                primary,
                hasCached,
                constructor,
                constructorArgs,
                autowiredFields,
                autowiredSetters
        );
    }

    private void readBeanMethods(Class<?> configClass, String configBeanName, Map<String, BeanDefinition> definitions) {
        for (Method method : configClass.getDeclaredMethods()) {
            if (!method.isAnnotationPresent(Bean.class)) {
                continue;
            }
            if (method.getReturnType() == void.class) {
                throw new BeanCreationException(
                        "@Bean method must not return void: " + configClass.getName() + "#" + method.getName()
                );
            }

            String name = resolveBeanMethodName(method);
            Class<?> returnType = method.getReturnType();
            ScopeType scope = resolveScope(method);
            boolean primary = method.isAnnotationPresent(Primary.class);
            boolean hasCached = hasCachedMethods(returnType);
            List<InjectionPoint> args = extractParameters(method);

            BeanDefinition beanDef = BeanDefinition.forBeanMethod(
                    name,
                    returnType,
                    scope,
                    primary,
                    hasCached,
                    method,
                    configBeanName,
                    args
            );
            register(definitions, beanDef);
        }
    }

    private void register(Map<String, BeanDefinition> definitions, BeanDefinition def) {
        if (definitions.containsKey(def.getName())) {
            throw new BeanCreationException("Duplicate bean name or qualifier: '" + def.getName() + "'");
        }
        definitions.put(def.getName(), def);
    }

    private String resolveComponentName(Class<?> clazz) {
        Component component = clazz.getAnnotation(Component.class);
        if (component != null && !component.value().isBlank()) {
            return component.value().trim();
        }
        String qualifier = extractQualifier(clazz);
        if (qualifier != null) {
            return qualifier;
        }
        return decapitalize(clazz.getSimpleName());
    }

    private String resolveBeanMethodName(Method method) {
        Bean bean = method.getAnnotation(Bean.class);
        if (bean != null && !bean.value().isBlank()) {
            return bean.value().trim();
        }
        String qualifier = extractQualifier(method);
        if (qualifier != null) {
            return qualifier;
        }
        return method.getName();
    }

    private ScopeType resolveScope(AnnotatedElement element) {
        Scope scope = element.getAnnotation(Scope.class);
        return scope != null ? scope.value() : ScopeType.SINGLETON;
    }

    private String extractQualifier(AnnotatedElement element) {
        Qualifier qualifier = element.getAnnotation(Qualifier.class);
        if (qualifier != null && !qualifier.value().isBlank()) {
            return qualifier.value().trim();
        }
        return null;
    }

    private Constructor<?> selectConstructor(Class<?> clazz) {
        Constructor<?>[] constructors = clazz.getDeclaredConstructors();
        List<Constructor<?>> autowired = Arrays.stream(constructors)
                .filter(c -> c.isAnnotationPresent(Autowired.class))
                .toList();

        if (autowired.size() > 1) {
            throw new BeanCreationException(
                    "Multiple @Autowired constructors found on class " + clazz.getName()
            );
        }
        if (autowired.size() == 1) {
            return autowired.getFirst();
        }
        if (constructors.length == 1) {
            return constructors[0];
        }
        throw new BeanCreationException(
                "No @Autowired constructor found and multiple constructors exist on class " + clazz.getName()
        );
    }

    private List<InjectionPoint> extractParameters(Executable executable) {
        List<InjectionPoint> points = new ArrayList<>();
        for (Parameter param : executable.getParameters()) {
            points.add(new InjectionPoint(param.getType(), extractQualifier(param)));
        }
        return points;
    }

    private List<FieldInjection> extractAutowiredFields(Class<?> clazz) {
        List<FieldInjection> fields = new ArrayList<>();
        for (Field field : clazz.getDeclaredFields()) {
            if (field.isAnnotationPresent(Autowired.class)) {
                fields.add(new FieldInjection(field, new InjectionPoint(field.getType(), extractQualifier(field))));
            }
        }
        return fields;
    }

    private List<SetterInjection> extractAutowiredSetters(Class<?> clazz) {
        List<SetterInjection> setters = new ArrayList<>();
        for (Method method : clazz.getDeclaredMethods()) {
            if (method.isAnnotationPresent(Autowired.class)) {
                setters.add(new SetterInjection(method, extractParameters(method)));
            }
        }
        return setters;
    }

    private boolean hasCachedMethods(Class<?> clazz) {
        for (Method method : clazz.getMethods()) {
            if (method.isAnnotationPresent(Cached.class)) {
                return true;
            }
        }
        for (Method method : clazz.getDeclaredMethods()) {
            if (method.isAnnotationPresent(Cached.class)) {
                return true;
            }
        }
        for (Class<?> iface : clazz.getInterfaces()) {
            if (hasCachedMethods(iface)) {
                return true;
            }
        }
        return false;
    }

    private String decapitalize(String name) {
        if (name == null || name.isEmpty()) {
            return name;
        }
        return Character.toLowerCase(name.charAt(0)) + name.substring(1);
    }
}
