package org.sproutdi.core.context;

import org.sproutdi.core.definition.BeanDefinition;
import org.sproutdi.core.exception.NoSuchBeanException;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

class CandidateResolver {

    private final CandidateResolutionHandler chain;

    public CandidateResolver() {
        CandidateResolutionHandler head = new QualifierHandler();
        head.setNext(new SingleCandidateHandler())
                .setNext(new PrimaryCandidateHandler());
        this.chain = head;
    }

    BeanDefinition resolve(Class<?> requiredType, String qualifier, Collection<BeanDefinition> allDefinitions) {
        List<BeanDefinition> candidates = findAllByType(requiredType, allDefinitions);
        if (candidates.isEmpty()) {
            throw new NoSuchBeanException("No bean found of type " + requiredType.getName());
        }

        return chain.handle(requiredType, qualifier, candidates);
    }

    List<BeanDefinition> findAllByType(Class<?> requiredType, Collection<BeanDefinition> allDefinitions) {
        List<BeanDefinition> beans = new ArrayList<>();

        for (BeanDefinition def : allDefinitions) {
            if (requiredType.isAssignableFrom(def.getBeanClass())) {
                beans.add(def);
            }
        }

        return beans;
    }
}
