package org.sproutdi.core.context;

import org.sproutdi.core.definition.BeanDefinition;

import java.util.ArrayList;
import java.util.List;

public class PrimaryCandidateHandler extends CandidateResolutionHandler {
    @Override
    BeanDefinition handle(Class<?> requiredType, String qualifier, List<BeanDefinition> candidates) {
        List<BeanDefinition> primaries = new ArrayList<>();
        for (BeanDefinition candidate : candidates) {
            if (candidate.isPrimary()) {
                primaries.add(candidate);
            }
        }

        if (primaries.size() == 1) {
            return primaries.getFirst();
        }

        return passToNext(requiredType, qualifier, candidates);
    }
}
