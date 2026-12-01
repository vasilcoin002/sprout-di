package org.sproutdi.core.context;

import org.sproutdi.core.definition.BeanDefinition;
import org.sproutdi.core.definition.FieldInjection;
import org.sproutdi.core.definition.InjectionPoint;
import org.sproutdi.core.definition.SetterInjection;
import org.sproutdi.core.exception.BeanCreationException;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.List;
import java.util.function.Function;

class DependencyInjector {

    Object createInstance(
            BeanDefinition def,
            Function<InjectionPoint, Object> dependencyResolver,
            Function<String, Object> configInstanceProvider
    ) {
        try {
            switch (def.getSource()) {
                case COMPONENT_CLASS -> {
                    List<InjectionPoint> args = def.getConstructorArgs();

                    Object[] resolvedArgs = resolveArgs(args, dependencyResolver);

                    Constructor<?> constructor = def.getTargetConstructor();
                    constructor.setAccessible(true);

                    return constructor.newInstance(resolvedArgs);
                }
                case CONFIG_BEAN_METHOD -> {
                    Object configInstance = configInstanceProvider.apply(def.getConfigBeanName());

                    List<InjectionPoint> args = def.getFactoryMethodArgs();
                    Object[] resolvedArgs = resolveArgs(args, dependencyResolver);


                    Method method = def.getFactoryMethod();
                    method.setAccessible(true);
                    return method.invoke(configInstance, resolvedArgs);
                }
                case null -> {
                    throw new BeanCreationException("Bean " + def.getName() + " cannot be created");
                }
            }
        } catch (ReflectiveOperationException e) {
            throw new BeanCreationException("Failed to create bean '" + def.getName() + "'", e);
        }
    }

    private Object[] resolveArgs(List<InjectionPoint> points, Function<InjectionPoint, Object> resolver) {
        Object[] resolved = new Object[points.size()];

        int counter = 0;
        for (InjectionPoint injectionPoint : points) {
            resolved[counter] = resolver.apply(injectionPoint);
            counter++;
        }

        return resolved;
    }

    void injectFields(Object instance, BeanDefinition def, Function<InjectionPoint, Object> dependencyResolver) {
        for (FieldInjection fi: def.getAutowiredFields()) {
            Object value = dependencyResolver.apply(fi.point());
            Field field = fi.field();
            field.setAccessible(true);
            try {
                field.set(instance, value);
            } catch (IllegalAccessException e) {
                throw new BeanCreationException(
                        "Failed to inject field '" + field.getName() + "' on bean '" + def.getName() + "'", e
                );
            }
        }
    }

    void injectSetters(Object instance, BeanDefinition def, Function<InjectionPoint, Object> dependencyResolver) {
        for (SetterInjection si: def.getAutowiredSetters()) {
            Object[] resolvedArgs = resolveArgs(si.args(), dependencyResolver);
            Method method = si.method();
            method.setAccessible(true);
            try {
                method.invoke(instance, resolvedArgs);
            } catch (ReflectiveOperationException e) {
                throw new BeanCreationException(
                        "Failed to invoke @Autowired setter '" + method.getName() + "' on bean '" + def.getName() + "'", e
                );
            }
        }
    }
}
