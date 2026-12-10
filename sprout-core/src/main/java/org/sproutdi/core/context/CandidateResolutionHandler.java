package org.sproutdi.core.context;

import org.sproutdi.core.definition.BeanDefinition;
import org.sproutdi.core.exception.NoUniqueBeanException;

import java.util.List;

abstract class CandidateResolutionHandler {
    private CandidateResolutionHandler next;

    abstract BeanDefinition handle(Class<?> requiredType, String qualifier, List<BeanDefinition> candidates);

    CandidateResolutionHandler setNext(CandidateResolutionHandler next) {
        this.next = next;
        return this.next;
    }

    protected BeanDefinition passToNext(Class<?> requiredType, String qualifier, List<BeanDefinition> candidates) {
        if (next != null) {
            return next.handle(requiredType, qualifier, candidates);
        }
        throw new NoUniqueBeanException(
                "Expected single primary bean for type " + requiredType.getName()
                        + ", found " + candidates.size() + " candidates"
        );
    }
}
