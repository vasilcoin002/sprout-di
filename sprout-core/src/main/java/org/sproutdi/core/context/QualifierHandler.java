package org.sproutdi.core.context;

import org.sproutdi.core.definition.BeanDefinition;
import org.sproutdi.core.exception.NoSuchBeanException;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

class QualifierHandler extends CandidateResolutionHandler {
    @Override
    BeanDefinition handle(Class<?> requiredType, String qualifier, List<BeanDefinition> candidates) {

        if (qualifier != null && !qualifier.isBlank()) {
            Optional<BeanDefinition> candidate = candidates.stream()
                    .filter(c -> Objects.equals(c.getName(), qualifier))
                    .findFirst();

            return candidate.orElseThrow(
                    () -> new NoSuchBeanException("No bean found with qualifier " + qualifier)
            );
        }

        return passToNext(requiredType, qualifier, candidates);
    }
}
