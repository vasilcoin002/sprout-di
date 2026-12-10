package org.sproutdi.core.context;

import org.sproutdi.core.definition.BeanDefinition;

import java.util.List;

public class SingleCandidateHandler extends CandidateResolutionHandler {
    @Override
    BeanDefinition handle(Class<?> requiredType, String qualifier, List<BeanDefinition> candidates) {
        if (candidates.size() == 1) {
            return candidates.getFirst();
        }

        return passToNext(requiredType, qualifier, candidates);
    }
}
